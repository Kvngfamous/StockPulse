const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner_123";
const CASHIER_UID = "ada_cashier_789";
const BOB_UID = "bob_other_456";
const BIZ_ID = "biz_alice_owner_123";
const BRANCH_MAIN = "main";
const BRANCH_2 = "lekki";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function validShopProfile(uid, ts = pastDate()) {
  return {
    userId: uid,
    shopName: "StockPulse NG Store",
    ownerPhone: "08031234567",
    bankInfo: "Moniepoint • 8012345678",
    bridgeUrl: "",
    currency: "₦",
    printMode: "BROWSER",
    lang: "en",
    enableVat: false,
    vatRate: 7.5,
    pin: "1234",
    sellerMode: false,
    nextId: 10,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validSku(localId = 1, ts = pastDate(), extra = {}) {
  return {
    localId,
    skuCode: "GRO-001",
    barcode: "6151100001",
    name: "Peak Milk 170g",
    category: "Provisions",
    shelf: "Aisle 1",
    unit: "tin",
    bulkUnit: "carton",
    packSize: 24,
    costPrice: 620,
    sellingPrice: 750,
    wholesalePrice: 710,
    vipPrice: 700,
    minPrice: 690,
    bulkPrice: 17000,
    reorderLevel: 12,
    expiryDate: "2027-06-30",
    taxable: false,
    hasEmpty: false,
    trackSerial: false,
    serials: [],
    currentQty: 38,
    createdAt: ts,
    updatedAt: ts,
    ...extra,
  };
}

function validBusiness(ownerUid, ts = pastDate(), members = [ownerUid]) {
  return {
    ownerUid,
    memberUids: members,
    name: "Mama Nkechi Supermart",
    ownerPhone: "08031234567",
    bankInfo: "Moniepoint • 8012345678",
    bridgeUrl: "",
    currency: "₦",
    printMode: "BROWSER",
    lang: "en",
    enableVat: false,
    vatRate: 7.5,
    nextId: 10,
    defaultBranchId: BRANCH_MAIN,
    sourceLegacyUserId: ownerUid,
    migrationStatus: "PENDING",
    active: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validMember(uid, businessId, role, branchIds, allBranches, invitedBy, members, ts = pastDate()) {
  return {
    uid,
    businessId,
    memberUids: members,
    role,
    displayName: role === "OWNER" ? "Alice" : "Ada",
    allBranches,
    branchIds,
    active: true,
    invitedBy,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validBranch(businessId, ownerUid, members, ts = pastDate(), code = "MAIN") {
  return {
    businessId,
    ownerUid,
    memberUids: members,
    name: code === "MAIN" ? "Main Branch" : "Lekki Branch",
    code,
    address: "",
    phone: "08031234567",
    bankInfo: "",
    defaultBranch: code === "MAIN",
    active: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

// =========================================================
// LEGACY v1 COMPATIBILITY & BACKUP TESTS
// =========================================================
test("Legacy: unauthenticated users cannot read or write /users or /businesses", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("skus").get());
  await assertFails(unauth.collection("businesses").doc(BIZ_ID).get());
});

test("Legacy: owner can keep using /users/{uid} and record immutable legacyBackups", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(8000);
  const userRef = alice.collection("users").doc(ALICE_UID);

  await assertSucceeds(userRef.set(validShopProfile(ALICE_UID, ts)));
  await assertSucceeds(userRef.collection("skus").doc("1").set(validSku(1, ts)));
  await assertSucceeds(userRef.collection("skus").get());

  const bkpRef = userRef.collection("legacyBackups").doc("bkp_20261226_100000");
  await assertSucceeds(
    bkpRef.set({
      userId: ALICE_UID,
      targetBusinessId: BIZ_ID,
      targetBranchId: BRANCH_MAIN,
      shopName: "StockPulse NG Store",
      totalRecords: 1,
      collectionCounts: { skus: 1, sales: 0 },
      schemaVersion: 1,
      createdAtStr: "2026-12-26 10:00:00",
      createdAt: ts,
    })
  );
  // Immutable backup cannot be tampered with or deleted
  await assertFails(bkpRef.update({ totalRecords: 999 }));
  await assertFails(bkpRef.delete());
});

// =========================================================
// PHASE 1 MULTI-TENANT BUSINESS & BRANCH TESTS
// =========================================================
test("Business bootstrap: owner atomically creates business, OWNER member, and main branch", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(8000);
  const bizRef = alice.collection("businesses").doc(BIZ_ID);

  const batch = alice.batch();
  batch.set(bizRef, validBusiness(ALICE_UID, ts, [ALICE_UID]));
  batch.set(
    bizRef.collection("members").doc(ALICE_UID),
    validMember(ALICE_UID, BIZ_ID, "OWNER", [BRANCH_MAIN], true, ALICE_UID, [ALICE_UID], ts)
  );
  batch.set(
    bizRef.collection("branches").doc(BRANCH_MAIN),
    validBranch(BIZ_ID, ALICE_UID, [ALICE_UID], ts, "MAIN")
  );
  await assertSucceeds(batch.commit());

  await assertSucceeds(bizRef.get());
  await assertSucceeds(
    alice.collection("businesses").where("memberUids", "array-contains", ALICE_UID).get()
  );
  // Unfiltered list on root businesses collection MUST fail
  await assertFails(alice.collection("businesses").get());
});

test("RBAC isolation: Bob cannot read or hijack Alice's business; Cashier has branch and field limits", async () => {
  const ts = pastDate(10000);
  const members = [ALICE_UID, CASHIER_UID];
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const bizRef = db.collection("businesses").doc(BIZ_ID);
    await bizRef.set(validBusiness(ALICE_UID, ts, members));
    await bizRef
      .collection("members")
      .doc(ALICE_UID)
      .set(validMember(ALICE_UID, BIZ_ID, "OWNER", [BRANCH_MAIN], true, ALICE_UID, members, ts));
    await bizRef
      .collection("members")
      .doc(CASHIER_UID)
      .set(validMember(CASHIER_UID, BIZ_ID, "CASHIER", [BRANCH_MAIN], false, ALICE_UID, members, ts));
    await bizRef.collection("branches").doc(BRANCH_MAIN).set(validBranch(BIZ_ID, ALICE_UID, members, ts, "MAIN"));
    await bizRef.collection("branches").doc(BRANCH_2).set(validBranch(BIZ_ID, ALICE_UID, [ALICE_UID], ts, "LEK"));
    await bizRef
      .collection("branches")
      .doc(BRANCH_MAIN)
      .collection("skus")
      .doc("1")
      .set(validSku(1, ts, { businessId: BIZ_ID, branchId: BRANCH_MAIN, memberUids: members }));
  });

  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const cashier = testEnv.authenticatedContext(CASHIER_UID).firestore();

  // Cross-business denial
  await assertFails(bob.collection("businesses").doc(BIZ_ID).get());
  await assertFails(bob.collection("businesses").doc(BIZ_ID).collection("branches").doc(BRANCH_MAIN).collection("skus").doc("1").get());
  // Self-assigned OWNER escalation blocked
  await assertFails(
    bob.collection("businesses").doc(BIZ_ID).collection("members").doc(BOB_UID).set(
      validMember(BOB_UID, BIZ_ID, "OWNER", [BRANCH_MAIN], true, BOB_UID, [BOB_UID], ts)
    )
  );

  // Cashier can query assigned branch with memberUids filter
  const mainRef = cashier.collection("businesses").doc(BIZ_ID).collection("branches").doc(BRANCH_MAIN);
  await assertSucceeds(mainRef.collection("skus").where("memberUids", "array-contains", CASHIER_UID).get());
  // Unfiltered list fails
  await assertFails(mainRef.collection("skus").get());

  // Cashier CAN update currentQty during a sale
  await assertSucceeds(mainRef.collection("skus").doc("1").update({ currentQty: 37, updatedAt: pastDate(1000) }));
  // Cashier CANNOT alter sellingPrice or costPrice
  await assertFails(mainRef.collection("skus").doc("1").update({ sellingPrice: 100, updatedAt: pastDate(1000) }));
  // Cashier CANNOT access unassigned branch
  await assertFails(cashier.collection("businesses").doc(BIZ_ID).collection("branches").doc(BRANCH_2).get());
  // Cashier CANNOT self-promote to OWNER
  await assertFails(
    cashier.collection("businesses").doc(BIZ_ID).collection("members").doc(CASHIER_UID).update({
      role: "OWNER",
      updatedAt: pastDate(1000),
    })
  );

  // Founding owner CANNOT be demoted or deactivated even by owner
  await assertFails(
    alice.collection("businesses").doc(BIZ_ID).collection("members").doc(ALICE_UID).update({
      role: "CASHIER",
      updatedAt: pastDate(1000),
    })
  );

  // Immutable branch sale & ledger cannot be updated or deleted even by OWNER
  const saleRef = alice.collection("businesses").doc(BIZ_ID).collection("branches").doc(BRANCH_MAIN).collection("sales").doc("2");
  await assertSucceeds(
    saleRef.set({
      businessId: BIZ_ID,
      branchId: BRANCH_MAIN,
      memberUids: members,
      source: "ANDROID",
      createdBy: ALICE_UID,
      localId: 2,
      ref: "INV-0001",
      items: [{ skuId: 1, name: "Peak Milk", qty: 1, unitPrice: 750 }],
      total: 750,
      method: "CASH",
      custName: "Walk-in",
      createdAtStr: "2026-12-26 10:00",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(saleRef.update({ total: 1 }));
  await assertFails(saleRef.delete());

  // Phase 4 WhatsApp link: owner allowed with hashed phone, cashier denied
  const waRef = alice.collection("businesses").doc(BIZ_ID).collection("whatsappLinks").doc("wa_1");
  await assertSucceeds(
    waRef.set({
      businessId: BIZ_ID,
      branchId: BRANCH_MAIN,
      memberUids: members,
      phoneHash: "a1b2c3d4e5f6g7h8i9j0k1l2m3n4",
      displayLabel: "Main Shop Line",
      role: "OWNER",
      pairingStatus: "PENDING",
      createdBy: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    cashier.collection("businesses").doc(BIZ_ID).collection("whatsappLinks").doc("wa_1").get()
  );
});

// =========================================================
// PHASE 3 STAFF INVITES, ATOMIC CLAIM, ROLE & ACCESS SYNC
// =========================================================
test("Phase 3: owner creates invite code, staff claims atomically, reuse/escalation blocked", async () => {
  const ts = pastDate(10000);
  const STAFF_UID = "chidi_staff_321";
  const ATTACKER_UID = "eve_attacker_999";
  const INVITE_CODE = "SP8K4M9Q2X";
  const REVOKED_CODE = "SPREVOKED9";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const bizRef = db.collection("businesses").doc(BIZ_ID);
    await bizRef.set(validBusiness(ALICE_UID, ts, [ALICE_UID]));
    await bizRef
      .collection("members")
      .doc(ALICE_UID)
      .set(validMember(ALICE_UID, BIZ_ID, "OWNER", [BRANCH_MAIN], true, ALICE_UID, [ALICE_UID], ts));
    await bizRef.collection("branches").doc(BRANCH_MAIN).set(validBranch(BIZ_ID, ALICE_UID, [ALICE_UID], ts, "MAIN"));
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const staff = testEnv.authenticatedContext(STAFF_UID).firestore();
  const attacker = testEnv.authenticatedContext(ATTACKER_UID).firestore();

  // Owner creates PENDING invite for CASHIER on main branch
  const inviteRef = alice.collection("businessInvites").doc(INVITE_CODE);
  await assertSucceeds(
    inviteRef.set({
      inviteCode: INVITE_CODE,
      businessId: BIZ_ID,
      memberUids: [ALICE_UID],
      displayName: "Chidi",
      role: "CASHIER",
      allBranches: false,
      branchIds: [BRANCH_MAIN],
      status: "PENDING",
      createdBy: ALICE_UID,
      claimedBy: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cannot create an invite with OWNER role
  await assertFails(
    alice.collection("businessInvites").doc("SPOWNER999").set({
      inviteCode: "SPOWNER999",
      businessId: BIZ_ID,
      memberUids: [ALICE_UID],
      displayName: "Fake Owner",
      role: "OWNER",
      allBranches: true,
      branchIds: [],
      status: "PENDING",
      createdBy: ALICE_UID,
      claimedBy: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Unfiltered list on businessInvites MUST fail
  await assertFails(staff.collection("businessInvites").get());

  // Staff cannot escalate role while claiming invite
  const badBatch = staff.batch();
  badBatch.update(staff.collection("businessInvites").doc(INVITE_CODE), {
    status: "CLAIMED",
    claimedBy: STAFF_UID,
    updatedAt: pastDate(500),
  });
  badBatch.set(
    staff.collection("businesses").doc(BIZ_ID).collection("members").doc(STAFF_UID),
    {
      ...validMember(STAFF_UID, BIZ_ID, "MANAGER", [BRANCH_MAIN], false, ALICE_UID, [ALICE_UID, STAFF_UID], pastDate(500)),
      inviteCode: INVITE_CODE,
    }
  );
  await assertFails(badBatch.commit());

  // Valid atomic claim succeeds
  const claimTs = pastDate(500);
  const goodBatch = staff.batch();
  goodBatch.update(staff.collection("businessInvites").doc(INVITE_CODE), {
    status: "CLAIMED",
    claimedBy: STAFF_UID,
    updatedAt: claimTs,
  });
  goodBatch.set(
    staff.collection("businesses").doc(BIZ_ID).collection("members").doc(STAFF_UID),
    {
      ...validMember(STAFF_UID, BIZ_ID, "CASHIER", [BRANCH_MAIN], false, ALICE_UID, [ALICE_UID, STAFF_UID], claimTs),
      displayName: "Chidi",
      inviteCode: INVITE_CODE,
    }
  );
  await assertSucceeds(goodBatch.commit());

  // Reusing a CLAIMED invite MUST fail
  const reuseBatch = attacker.batch();
  reuseBatch.update(attacker.collection("businessInvites").doc(INVITE_CODE), {
    status: "CLAIMED",
    claimedBy: ATTACKER_UID,
    updatedAt: pastDate(200),
  });
  reuseBatch.set(
    attacker.collection("businesses").doc(BIZ_ID).collection("members").doc(ATTACKER_UID),
    {
      ...validMember(ATTACKER_UID, BIZ_ID, "CASHIER", [BRANCH_MAIN], false, ALICE_UID, [ALICE_UID, ATTACKER_UID], pastDate(200)),
      inviteCode: INVITE_CODE,
    }
  );
  await assertFails(reuseBatch.commit());

  // Owner creates and revokes an invite; staff cannot claim REVOKED invite
  const revRef = alice.collection("businessInvites").doc(REVOKED_CODE);
  await assertSucceeds(
    revRef.set({
      inviteCode: REVOKED_CODE,
      businessId: BIZ_ID,
      memberUids: [ALICE_UID],
      displayName: "Temp",
      role: "AUDITOR",
      allBranches: true,
      branchIds: [],
      status: "PENDING",
      createdBy: ALICE_UID,
      claimedBy: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(revRef.update({ status: "REVOKED", updatedAt: pastDate(200) }));
  const revokedBatch = attacker.batch();
  revokedBatch.update(attacker.collection("businessInvites").doc(REVOKED_CODE), {
    status: "CLAIMED",
    claimedBy: ATTACKER_UID,
    updatedAt: pastDate(100),
  });
  revokedBatch.set(
    attacker.collection("businesses").doc(BIZ_ID).collection("members").doc(ATTACKER_UID),
    {
      ...validMember(ATTACKER_UID, BIZ_ID, "AUDITOR", [], true, ALICE_UID, [ALICE_UID, ATTACKER_UID], pastDate(100)),
      inviteCode: REVOKED_CODE,
    }
  );
  await assertFails(revokedBatch.commit());

  // Owner can sync ONLY memberUids on immutable financial sales; financial edits still fail
  const saleRef = alice.collection("businesses").doc(BIZ_ID).collection("branches").doc(BRANCH_MAIN).collection("sales").doc("1");
  await assertSucceeds(
    saleRef.set({
      businessId: BIZ_ID,
      branchId: BRANCH_MAIN,
      memberUids: [ALICE_UID],
      source: "ANDROID",
      createdBy: ALICE_UID,
      localId: 1,
      ref: "INV-0001",
      items: [{ skuId: 1, name: "Peak Milk", qty: 1, unitPrice: 750 }],
      total: 750,
      method: "CASH",
      custName: "Walk-in",
      createdAtStr: "2026-12-26 10:00",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(saleRef.update({ memberUids: [ALICE_UID, STAFF_UID] }));
  await assertFails(saleRef.update({ memberUids: [ALICE_UID, STAFF_UID], total: 10 }));
  await assertFails(
    staff.collection("businesses").doc(BIZ_ID).collection("branches").doc(BRANCH_MAIN).collection("sales").doc("1").update({
      memberUids: [ALICE_UID],
    })
  );
});

