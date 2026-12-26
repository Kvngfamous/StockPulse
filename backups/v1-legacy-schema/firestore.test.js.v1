const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_shop_123";
const BOB_UID = "bob_shop_456";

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

function validSku(localId = 1, ts = pastDate()) {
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

test("Unauthenticated users cannot read or write any StockPulse data", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).set(validShopProfile(ALICE_UID))
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("skus").get()
  );
});

test("Owner can create and partially update ShopProfile; rejects invalid PIN, ghost field, and immutable changes", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate(10000);
  const profileRef = alice.collection("users").doc(ALICE_UID);

  await assertSucceeds(profileRef.set(validShopProfile(ALICE_UID, created)));
  await assertSucceeds(profileRef.get());
  await assertSucceeds(
    profileRef.update({
      shopName: "Mama Nkechi Provisions",
      sellerMode: true,
      staffNames: ["Ada", "Musa"],
      activeCashier: "Ada",
      updatedAt: pastDate(1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    profileRef.update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Reject non-4-digit PIN
  await assertFails(
    profileRef.update({
      pin: "12ab",
      updatedAt: pastDate(500),
    })
  );

  // Reject ghost field
  await assertFails(
    profileRef.update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Reject future timestamp
  await assertFails(
    profileRef.update({
      shopName: "Future Shop",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Owner can manage SKUs, Sales, Customers, Suppliers, Expenses, Cashback, DayCloses, and Ledger", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(5000);
  const userRef = alice.collection("users").doc(ALICE_UID);

  // Empty list query succeeds on user-scoped subcollection
  await assertSucceeds(userRef.collection("skus").get());

  // SKU create + partial update
  await assertSucceeds(userRef.collection("skus").doc("1").set(validSku(1, ts)));
  await assertSucceeds(
    userRef.collection("skus").doc("1").update({
      currentQty: 37,
      photoBase64: "dGVzdA==",
      updatedAt: pastDate(1000),
    })
  );
  // Reject immutable skuCode change
  await assertFails(
    userRef.collection("skus").doc("1").update({
      skuCode: "NEW-999",
      updatedAt: pastDate(1000),
    })
  );

  // Sale create (immutable after create)
  await assertSucceeds(
    userRef.collection("sales").doc("2").set({
      localId: 2,
      ref: "INV-0001",
      items: [
        {
          skuId: 1,
          skuCode: "GRO-001",
          name: "Peak Milk 170g",
          mode: "UNIT",
          unitLabel: "tin",
          multiplier: 1,
          qty: 1,
          unitPrice: 750,
        },
      ],
      subtotal: 750,
      vatTotal: 0,
      total: 750,
      costTotal: 620,
      method: "CASH",
      paidCash: 750,
      paidBank: 0,
      paidWallet: 0,
      creditAmt: 0,
      custId: 0,
      custName: "Walk-in Customer",
      custPhone: "",
      cashierName: "Ada",
      createdAtStr: "2026-12-18 14:00",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    userRef.collection("sales").doc("2").update({ total: 0 })
  );

  // Customer create + wallet update
  await assertSucceeds(
    userRef.collection("customers").doc("3").set({
      localId: 3,
      name: "Mama Chinedu",
      phone: "08031234567",
      totalBought: 18500,
      totalPaid: 12000,
      balance: 6500,
      wallet: 0,
      emptiesOwed: 2,
      layawayNote: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    userRef.collection("customers").doc("3").update({
      wallet: 5000,
      layawayNote: "Christmas Rice",
      updatedAt: pastDate(1000),
    })
  );

  // Supplier create
  await assertSucceeds(
    userRef.collection("suppliers").doc("4").set({
      localId: 4,
      name: "Wuse Distributors",
      phone: "08025551122",
      balance: 15000,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Expense create
  await assertSucceeds(
    userRef.collection("expenses").doc("5").set({
      localId: 5,
      desc: "Generator Fuel",
      amount: 3500,
      fromTill: true,
      createdAtStr: "2026-12-18 14:00",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cashback create
  await assertSucceeds(
    userRef.collection("cashback").doc("6").set({
      localId: 6,
      type: "WITHDRAWAL",
      amount: 10000,
      fee: 200,
      feeInCash: true,
      createdAtStr: "2026-12-18 14:00",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // DayClose create
  await assertSucceeds(
    userRef.collection("dayCloses").doc("7").set({
      localId: 7,
      expected: 5000,
      counted: 5000,
      diff: 0,
      createdAtStr: "2026-12-18 21:00",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Ledger create
  await assertSucceeds(
    userRef.collection("ledger").doc("8").set({
      localId: 8,
      skuId: 1,
      skuCode: "GRO-001",
      skuName: "Peak Milk 170g",
      movementType: "SALE",
      qtyBefore: 38,
      qtyChange: -1,
      qtyAfter: 37,
      unitCost: 620,
      ref: "INV-0001",
      reason: "Sold 1 tin",
      createdAtStr: "2026-12-18 14:00",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("StockTake transitions to RECONCILED and blocks further updates", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(5000);
  const stRef = alice.collection("users").doc(ALICE_UID).collection("stockTakes").doc("9");

  await assertSucceeds(
    stRef.set({
      localId: 9,
      refCode: "ST-20261218-001",
      title: "Shelf Count",
      scope: "All",
      status: "DRAFT",
      createdAtStr: "2026-12-18 14:00",
      items: [{ skuId: 1, skuCode: "GRO-001", systemQty: 38, countedQty: 37 }],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    stRef.update({
      status: "RECONCILED",
      updatedAt: pastDate(1000),
    })
  );

  // Terminal state lock: cannot update once RECONCILED
  await assertFails(
    stRef.update({
      status: "DRAFT",
      updatedAt: pastDate(500),
    })
  );
});

test("Cross-user isolation: Bob cannot read, list, update, or delete Alice's shop data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set(validShopProfile(ALICE_UID));
    await db.collection("users").doc(ALICE_UID).collection("skus").doc("1").set(validSku(1));
  });

  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("skus").get());
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("skus").doc("1").update({
      currentQty: 0,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("skus").doc("1").delete()
  );
  // Cannot list root users collection
  await assertFails(bob.collection("users").get());
});
