// StockPulse NG — Real-time Firebase Sync Engine
// 100% schema & security-rule parity with Android FirestoreRepository.kt + firestore.rules

import { initializeApp, getApps, deleteApp } from 'https://www.gstatic.com/firebasejs/11.0.2/firebase-app.js';
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  signOut as fbSignOut,
  onAuthStateChanged,
} from 'https://www.gstatic.com/firebasejs/11.0.2/firebase-auth.js';
import {
  getFirestore,
  doc,
  collection,
  getDoc,
  getDocs,
  query,
  where,
  setDoc,
  updateDoc,
  writeBatch,
  onSnapshot,
  serverTimestamp,
} from 'https://www.gstatic.com/firebasejs/11.0.2/firebase-firestore.js';

const MAX_BATCH_OPS = 450;

const VALID_METHODS = new Set(['CASH', 'TRANSFER', 'POS', 'POS_PUSH', 'WALLET', 'CREDIT', 'SPLIT']);
const VALID_LANGS = new Set(['en', 'ig', 'ha', 'yo']);
const VALID_PRINT = new Set(['BROWSER', 'RAWBT', 'BLUETOOTH']);
const VALID_ST_STATUS = new Set(['DRAFT', 'COUNTED', 'RECONCILED']);

const safeStr = (v, max = 160, fallback = '') => String(v ?? fallback).slice(0, max);
const safePin = (v) => (/^\d{4}$/.test(String(v || '')) ? String(v) : '1234');
const safeCurrency = (v) => (v === '$' || v === '₦' ? v : '₦');
const safeLang = (v) => (VALID_LANGS.has(v) ? v : 'en');
const safePrint = (v) => (VALID_PRINT.has(v) ? v : 'BROWSER');
const safeMethod = (v) => (VALID_METHODS.has(v) ? v : 'CASH');
const safeInt = (v, min = 0, max = 2147483647) => {
  const n = Math.floor(Number(v) || 0);
  return Math.max(min, Math.min(max, n));
};
const safeNum = (v, min = 0) => {
  const n = Number(v);
  return Number.isFinite(n) ? Math.max(min, n) : min;
};

export function emptyAppState() {
  return {
    shopName: 'StockPulse NG Store',
    ownerPhone: '',
    bankInfo: '',
    bridgeUrl: '',
    currency: '₦',
    printMode: 'BROWSER',
    lang: 'en',
    enableVat: false,
    vatRate: 7.5,
    pin: '1234',
    sellerMode: false,
    nextId: 1,
    activeStockTakeId: null,
    staffNames: [],
    activeCashier: '',
    skus: [],
    sales: [],
    customers: [],
    suppliers: [],
    expenses: [],
    cashback: [],
    dayCloses: [],
    stockTakes: [],
    ledger: [],
  };
}

function profileChanged(a, b) {
  return (
    a.shopName !== b.shopName ||
    a.ownerPhone !== b.ownerPhone ||
    a.bankInfo !== b.bankInfo ||
    a.bridgeUrl !== b.bridgeUrl ||
    a.currency !== b.currency ||
    a.printMode !== b.printMode ||
    a.lang !== b.lang ||
    Boolean(a.enableVat) !== Boolean(b.enableVat) ||
    Number(a.vatRate) !== Number(b.vatRate) ||
    a.pin !== b.pin ||
    Boolean(a.sellerMode) !== Boolean(b.sellerMode) ||
    Number(a.nextId) !== Number(b.nextId) ||
    (a.activeStockTakeId ?? null) !== (b.activeStockTakeId ?? null) ||
    JSON.stringify(a.staffNames || []) !== JSON.stringify(b.staffNames || []) ||
    (a.activeCashier || '') !== (b.activeCashier || '')
  );
}

function profileMutableMap(st) {
  const staffNames = Array.isArray(st.staffNames)
    ? st.staffNames.map((s) => safeStr(String(s).trim(), 60)).filter(Boolean).slice(0, 30)
    : [];
  const map = {
    shopName: safeStr((st.shopName || '').trim() || 'StockPulse NG Store', 120),
    ownerPhone: safeStr(st.ownerPhone, 40),
    bankInfo: safeStr(st.bankInfo, 200),
    bridgeUrl: safeStr(st.bridgeUrl, 300),
    currency: safeCurrency(st.currency),
    printMode: safePrint(st.printMode),
    lang: safeLang(st.lang),
    enableVat: Boolean(st.enableVat),
    vatRate: Math.max(0, Math.min(50, safeNum(st.vatRate, 0))),
    pin: safePin(st.pin),
    sellerMode: Boolean(st.sellerMode),
    nextId: safeInt(st.nextId, 1),
    activeStockTakeId: st.activeStockTakeId == null ? null : safeInt(st.activeStockTakeId, 1),
    staffNames,
    activeCashier: safeStr((st.activeCashier || '').trim(), 60),
    updatedAt: serverTimestamp(),
  };
  return map;
}

function skuMutableMap(s) {
  const rawPhoto = String(s.photoBase64 || '').replace(/^data:image\/[a-zA-Z0-9+.-]+;base64,/, '');
  return {
    barcode: safeStr(s.barcode, 128),
    name: safeStr((s.name || '').trim() || 'Item', 160),
    category: safeStr((s.category || '').trim() || 'General', 80),
    shelf: safeStr(s.shelf, 80),
    unit: safeStr((s.unit || '').trim() || 'pcs', 40),
    bulkUnit: safeStr(s.bulkUnit || 'carton', 40),
    packSize: safeInt(s.packSize, 1, 100000),
    costPrice: safeNum(s.costPrice, 0),
    sellingPrice: safeNum(s.sellingPrice, 0),
    wholesalePrice: safeNum(s.wholesalePrice, 0),
    vipPrice: safeNum(s.vipPrice, 0),
    minPrice: safeNum(s.minPrice, 0),
    bulkPrice: safeNum(s.bulkPrice, 0),
    reorderLevel: safeInt(s.reorderLevel, 0),
    expiryDate: safeStr(s.expiryDate, 20),
    taxable: Boolean(s.taxable),
    hasEmpty: Boolean(s.hasEmpty),
    trackSerial: Boolean(s.trackSerial),
    serials: Array.isArray(s.serials) ? s.serials.map((x) => String(x)).slice(0, 500) : [],
    currentQty: safeInt(s.currentQty, 0),
    photoBase64: rawPhoto.slice(0, 45000),
    updatedAt: serverTimestamp(),
  };
}

function skuCreateMap(s) {
  const id = safeInt(s.localId ?? s.id, 1);
  return {
    ...skuMutableMap(s),
    localId: id,
    skuCode: safeStr((s.skuCode || '').trim() || `SKU-${id}`, 64),
    createdAt: serverTimestamp(),
  };
}

function saleCreateMap(s) {
  const id = safeInt(s.localId ?? s.id, 1);
  const items = (s.items || []).slice(0, 200).map((c) => ({
    skuId: safeInt(c.skuId, 0),
    skuCode: String(c.skuCode || ''),
    name: String(c.name || ''),
    mode: c.mode === 'BULK' ? 'BULK' : 'UNIT',
    unitLabel: String(c.unitLabel || 'pcs'),
    multiplier: safeInt(c.multiplier, 1),
    qty: safeInt(c.qty, 1),
    unitPrice: safeNum(c.unitPrice, 0),
    basePrice: safeNum(c.basePrice, 0),
    minPrice: safeNum(c.minPrice, 0),
    baseCost: safeNum(c.baseCost, 0),
    taxable: Boolean(c.taxable),
    hasEmpty: Boolean(c.hasEmpty),
    trackSerial: Boolean(c.trackSerial),
    serial: String(c.serial || ''),
  }));
  return {
    localId: id,
    ref: safeStr(s.ref || `INV-${id}`, 64),
    items,
    subtotal: safeNum(s.subtotal, 0),
    vatTotal: safeNum(s.vatTotal, 0),
    total: safeNum(s.total, 0),
    costTotal: safeNum(s.costTotal, 0),
    method: safeMethod(s.method),
    paidCash: safeNum(s.paidCash, 0),
    paidBank: safeNum(s.paidBank, 0),
    paidWallet: safeNum(s.paidWallet, 0),
    creditAmt: safeNum(s.creditAmt, 0),
    custId: safeInt(s.custId, 0),
    custName: safeStr((s.custName || '').trim() || 'Walk-in Customer', 160),
    custPhone: safeStr(s.custPhone, 40),
    cashierName: safeStr((s.cashierName || '').trim(), 60),
    createdAtStr: safeStr(s.createdAtStr ?? s.createdAt, 40),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
}

function customerMutableMap(c) {
  return {
    name: safeStr((c.name || '').trim() || 'Customer', 160),
    phone: safeStr(c.phone, 40),
    totalBought: safeNum(c.totalBought, 0),
    totalPaid: safeNum(c.totalPaid, 0),
    balance: safeNum(c.balance, 0),
    wallet: safeNum(c.wallet, 0),
    emptiesOwed: safeInt(c.emptiesOwed, 0),
    layawayNote: safeStr(c.layawayNote, 200),
    updatedAt: serverTimestamp(),
  };
}

function customerCreateMap(c) {
  return {
    ...customerMutableMap(c),
    localId: safeInt(c.localId ?? c.id, 1),
    createdAt: serverTimestamp(),
  };
}

function supplierMutableMap(sp) {
  return {
    name: safeStr((sp.name || '').trim() || 'Supplier', 160),
    phone: safeStr(sp.phone, 40),
    balance: safeNum(sp.balance, 0),
    updatedAt: serverTimestamp(),
  };
}

function supplierCreateMap(sp) {
  return {
    ...supplierMutableMap(sp),
    localId: safeInt(sp.localId ?? sp.id, 1),
    createdAt: serverTimestamp(),
  };
}

function expenseCreateMap(ex) {
  const id = safeInt(ex.localId ?? ex.id, 1);
  return {
    localId: id,
    desc: safeStr((ex.desc || '').trim() || 'Expense', 240),
    amount: Math.max(0.01, safeNum(ex.amount, 0.01)),
    fromTill: Boolean(ex.fromTill),
    createdAtStr: safeStr(ex.createdAtStr ?? ex.createdAt, 40),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
}

function cashbackCreateMap(cb) {
  const id = safeInt(cb.localId ?? cb.id, 1);
  return {
    localId: id,
    type: cb.type === 'DEPOSIT' ? 'DEPOSIT' : 'WITHDRAWAL',
    amount: safeNum(cb.amount, 0),
    fee: safeNum(cb.fee, 0),
    feeInCash: Boolean(cb.feeInCash),
    createdAtStr: safeStr(cb.createdAtStr ?? cb.createdAt, 40),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
}

function dayCloseCreateMap(dc) {
  const id = safeInt(dc.localId ?? dc.id, 1);
  return {
    localId: id,
    expected: Number(dc.expected) || 0,
    counted: Number(dc.counted) || 0,
    diff: Number(dc.diff) || 0,
    createdAtStr: safeStr(dc.createdAtStr ?? dc.createdAt, 40),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
}

function stockTakeItemsToArray(items) {
  return (items || []).slice(0, 500).map((it) => {
    const out = {
      skuId: safeInt(it.skuId, 0),
      skuCode: String(it.skuCode || ''),
      barcode: String(it.barcode || ''),
      name: String(it.name || ''),
      unit: String(it.unit || 'pcs'),
      unitCost: safeNum(it.unitCost, 0),
      systemQty: safeInt(it.systemQty, 0),
      reasonCode: String(it.reasonCode || ''),
    };
    if (it.countedQty !== null && it.countedQty !== undefined && it.countedQty !== '') {
      out.countedQty = safeInt(it.countedQty, 0);
    }
    if (it.recSysQty !== null && it.recSysQty !== undefined) {
      out.recSysQty = safeInt(it.recSysQty, 0);
    }
    return out;
  });
}

function stockTakeCreateMap(st) {
  const id = safeInt(st.localId ?? st.id, 1);
  return {
    localId: id,
    refCode: safeStr(st.refCode || `ST-${id}`, 64),
    title: safeStr((st.title || '').trim() || 'Shelf Count', 160),
    scope: safeStr((st.scope || '').trim() || 'All', 80),
    status: VALID_ST_STATUS.has(st.status) ? st.status : 'DRAFT',
    createdAtStr: safeStr(st.createdAtStr ?? st.createdAt, 40),
    items: stockTakeItemsToArray(st.items),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
}

function stockTakeUpdateMap(st) {
  return {
    status: VALID_ST_STATUS.has(st.status) ? st.status : 'DRAFT',
    items: stockTakeItemsToArray(st.items),
    updatedAt: serverTimestamp(),
  };
}

function ledgerCreateMap(lg) {
  const id = safeInt(lg.localId ?? lg.id, 1);
  const out = {
    localId: id,
    movementType: safeStr((lg.movementType || '').trim() || 'ENTRY', 40),
    ref: safeStr(lg.ref, 160),
    reason: safeStr(lg.reason, 300),
    createdAtStr: safeStr(lg.createdAtStr ?? lg.createdAt, 40),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
  if (lg.skuId != null) out.skuId = safeInt(lg.skuId, 0);
  if (lg.skuCode != null) out.skuCode = safeStr(lg.skuCode, 64);
  if (lg.skuName != null) out.skuName = safeStr(lg.skuName, 160);
  if (lg.qtyBefore != null) out.qtyBefore = Math.trunc(Number(lg.qtyBefore) || 0);
  if (lg.qtyChange != null) out.qtyChange = Math.trunc(Number(lg.qtyChange) || 0);
  if (lg.qtyAfter != null) out.qtyAfter = Math.trunc(Number(lg.qtyAfter) || 0);
  if (lg.unitCost != null) out.unitCost = Number(lg.unitCost) || 0;
  if (lg.amount != null) out.amount = Number(lg.amount) || 0;
  if (lg.method != null) out.method = safeStr(lg.method, 40);
  return out;
}

// Normalizers for incoming Firestore snapshots
function readProfile(d) {
  return {
    shopName: d.shopName || 'StockPulse NG Store',
    ownerPhone: d.ownerPhone || '',
    bankInfo: d.bankInfo || '',
    bridgeUrl: d.bridgeUrl || '',
    currency: safeCurrency(d.currency),
    printMode: safePrint(d.printMode),
    lang: safeLang(d.lang),
    enableVat: Boolean(d.enableVat),
    vatRate: Number.isFinite(Number(d.vatRate)) ? Number(d.vatRate) : 7.5,
    pin: safePin(d.pin),
    sellerMode: Boolean(d.sellerMode),
    nextId: Math.max(1, Number(d.nextId) || 1),
    activeStockTakeId: d.activeStockTakeId != null ? Number(d.activeStockTakeId) : null,
    staffNames: Array.isArray(d.staffNames) ? d.staffNames.filter((x) => typeof x === 'string') : [],
    activeCashier: d.activeCashier || '',
  };
}

function readSku(docSnap) {
  const d = docSnap.data();
  const id = Number(d.localId ?? docSnap.id) || 0;
  if (id <= 0) return null;
  return {
    id,
    localId: id,
    skuCode: d.skuCode || `SKU-${id}`,
    barcode: d.barcode || '',
    name: d.name || '',
    category: d.category || 'General',
    shelf: d.shelf || '',
    unit: d.unit || 'pcs',
    bulkUnit: d.bulkUnit || 'carton',
    packSize: Math.max(1, Number(d.packSize) || 1),
    costPrice: Number(d.costPrice) || 0,
    sellingPrice: Number(d.sellingPrice) || 0,
    wholesalePrice: Number(d.wholesalePrice) || 0,
    vipPrice: Number(d.vipPrice) || 0,
    minPrice: Number(d.minPrice) || 0,
    bulkPrice: Number(d.bulkPrice) || 0,
    reorderLevel: Number(d.reorderLevel) ?? 5,
    expiryDate: d.expiryDate || '',
    taxable: Boolean(d.taxable),
    hasEmpty: Boolean(d.hasEmpty),
    trackSerial: Boolean(d.trackSerial),
    serials: Array.isArray(d.serials) ? d.serials.filter((x) => typeof x === 'string') : [],
    currentQty: Number(d.currentQty) || 0,
    photoBase64: d.photoBase64 || '',
  };
}

function readSale(docSnap) {
  const d = docSnap.data();
  const id = Number(d.localId ?? docSnap.id) || 0;
  if (id <= 0) return null;
  return {
    id,
    localId: id,
    ref: d.ref || `INV-${id}`,
    items: Array.isArray(d.items) ? d.items : [],
    subtotal: Number(d.subtotal) || 0,
    vatTotal: Number(d.vatTotal) || 0,
    total: Number(d.total) || 0,
    costTotal: Number(d.costTotal) || 0,
    method: d.method || 'CASH',
    paidCash: Number(d.paidCash) || 0,
    paidBank: Number(d.paidBank) || 0,
    paidWallet: Number(d.paidWallet) || 0,
    creditAmt: Number(d.creditAmt) || 0,
    custId: Number(d.custId) || 0,
    custName: d.custName || 'Walk-in Customer',
    custPhone: d.custPhone || '',
    cashierName: d.cashierName || '',
    createdAt: d.createdAtStr || '',
    createdAtStr: d.createdAtStr || '',
  };
}

function readCustomer(docSnap) {
  const d = docSnap.data();
  const id = Number(d.localId ?? docSnap.id) || 0;
  if (id <= 0) return null;
  return {
    id,
    localId: id,
    name: d.name || '',
    phone: d.phone || '',
    totalBought: Number(d.totalBought) || 0,
    totalPaid: Number(d.totalPaid) || 0,
    balance: Number(d.balance) || 0,
    wallet: Number(d.wallet) || 0,
    emptiesOwed: Number(d.emptiesOwed) || 0,
    layawayNote: d.layawayNote || '',
  };
}

function readSupplier(docSnap) {
  const d = docSnap.data();
  const id = Number(d.localId ?? docSnap.id) || 0;
  if (id <= 0) return null;
  return {
    id,
    localId: id,
    name: d.name || '',
    phone: d.phone || '',
    balance: Number(d.balance) || 0,
  };
}

function readExpense(docSnap) {
  const d = docSnap.data();
  const id = Number(d.localId ?? docSnap.id) || 0;
  if (id <= 0) return null;
  return {
    id,
    localId: id,
    desc: d.desc || '',
    amount: Number(d.amount) || 0,
    fromTill: Boolean(d.fromTill ?? true),
    createdAt: d.createdAtStr || '',
    createdAtStr: d.createdAtStr || '',
  };
}

function readCashback(docSnap) {
  const d = docSnap.data();
  const id = Number(d.localId ?? docSnap.id) || 0;
  if (id <= 0) return null;
  return {
    id,
    localId: id,
    type: d.type || 'WITHDRAWAL',
    amount: Number(d.amount) || 0,
    fee: Number(d.fee) || 0,
    feeInCash: Boolean(d.feeInCash ?? true),
    createdAt: d.createdAtStr || '',
    createdAtStr: d.createdAtStr || '',
  };
}

function readDayClose(docSnap) {
  const d = docSnap.data();
  const id = Number(d.localId ?? docSnap.id) || 0;
  if (id <= 0) return null;
  return {
    id,
    localId: id,
    expected: Number(d.expected) || 0,
    counted: Number(d.counted) || 0,
    diff: Number(d.diff) || 0,
    createdAt: d.createdAtStr || '',
    createdAtStr: d.createdAtStr || '',
  };
}

function readStockTake(docSnap) {
  const d = docSnap.data();
  const id = Number(d.localId ?? docSnap.id) || 0;
  if (id <= 0) return null;
  return {
    id,
    localId: id,
    refCode: d.refCode || `ST-${id}`,
    title: d.title || 'Shelf Count',
    scope: d.scope || 'All',
    status: d.status || 'DRAFT',
    createdAt: d.createdAtStr || '',
    createdAtStr: d.createdAtStr || '',
    items: Array.isArray(d.items) ? d.items : [],
  };
}

function readLedger(docSnap) {
  const d = docSnap.data();
  const id = Number(d.localId ?? docSnap.id) || 0;
  if (id <= 0) return null;
  return {
    id,
    localId: id,
    skuId: d.skuId != null ? Number(d.skuId) : null,
    skuCode: d.skuCode ?? null,
    skuName: d.skuName ?? null,
    movementType: d.movementType || '',
    qtyBefore: d.qtyBefore != null ? Number(d.qtyBefore) : null,
    qtyChange: d.qtyChange != null ? Number(d.qtyChange) : null,
    qtyAfter: d.qtyAfter != null ? Number(d.qtyAfter) : null,
    unitCost: d.unitCost != null ? Number(d.unitCost) : null,
    amount: d.amount != null ? Number(d.amount) : null,
    method: d.method ?? null,
    ref: d.ref || '',
    reason: d.reason || '',
    createdAt: d.createdAtStr || '',
    createdAtStr: d.createdAtStr || '',
  };
}

export class FirebaseSyncClient {
  constructor() {
    this.app = null;
    this.auth = null;
    this.db = null;
    this.unsubs = [];
    this.initializedConfigKey = '';
  }

  async init(cfg) {
    const key = `${cfg.projectId}|${cfg.apiKey}|${cfg.appId}|${cfg.databaseId}`;
    if (this.app && this.initializedConfigKey === key) return;
    this.stopListeners();
    if (this.app) {
      try {
        await deleteApp(this.app);
      } catch (_) {}
      this.app = null;
    }
    const existing = getApps().find((a) => a.name === 'stockpulse-ng');
    this.app = existing || initializeApp({
      apiKey: cfg.apiKey,
      authDomain: cfg.authDomain,
      projectId: cfg.projectId,
      storageBucket: cfg.storageBucket,
      messagingSenderId: cfg.messagingSenderId,
      appId: cfg.appId,
    }, 'stockpulse-ng');
    this.auth = getAuth(this.app);
    // Critical: bind to the EXACT named Firestore database shared with Android
    this.db = getFirestore(this.app, cfg.databaseId);
    this.initializedConfigKey = key;
    try {
      await getRedirectResult(this.auth);
    } catch (_) {}
  }

  watchAuth(callback) {
    if (!this.auth) return () => {};
    return onAuthStateChanged(this.auth, callback);
  }

  async signInWithGoogle() {
    const provider = new GoogleAuthProvider();
    provider.setCustomParameters({ prompt: 'select_account' });
    const isStandaloneIOS = window.navigator.standalone === true ||
      window.matchMedia('(display-mode: standalone)').matches;
    try {
      if (isStandaloneIOS) {
        await signInWithRedirect(this.auth, provider);
        return null;
      }
      const res = await signInWithPopup(this.auth, provider);
      return res.user;
    } catch (err) {
      if (
        err?.code === 'auth/popup-blocked' ||
        err?.code === 'auth/operation-not-supported-in-this-environment'
      ) {
        await signInWithRedirect(this.auth, provider);
        return null;
      }
      throw err;
    }
  }

  async signOut() {
    this.stopListeners();
    if (this.auth) await fbSignOut(this.auth);
  }

  stopListeners() {
    this.unsubs.forEach((u) => {
      try { u(); } catch (_) {}
    });
    this.unsubs = [];
  }

  async ensureProfile(userId) {
    const ref = doc(this.db, 'users', userId);
    const snap = await getDoc(ref);
    if (!snap.exists()) {
      await setDoc(ref, {
        userId,
        ...profileMutableMap(emptyAppState()),
        createdAt: serverTimestamp(),
      });
    }
  }

  subscribeAppState(userId, onState, onError) {
    this.stopListeners();
    const parts = {
      profile: null,
      skus: [],
      sales: [],
      customers: [],
      suppliers: [],
      expenses: [],
      cashback: [],
      dayCloses: [],
      stockTakes: [],
      ledger: [],
    };
    let loadedCount = 0;
    const seen = new Set();

    const emit = (partKey) => {
      seen.add(partKey);
      loadedCount = seen.size;
      const base = parts.profile || emptyAppState();
      const maxId = Math.max(
        0,
        ...parts.skus.map((x) => x.id),
        ...parts.sales.map((x) => x.id),
        ...parts.customers.map((x) => x.id),
        ...parts.suppliers.map((x) => x.id),
        ...parts.expenses.map((x) => x.id),
        ...parts.cashback.map((x) => x.id),
        ...parts.dayCloses.map((x) => x.id),
        ...parts.stockTakes.map((x) => x.id),
        ...parts.ledger.map((x) => x.id)
      );
      onState({
        ...base,
        nextId: Math.max(base.nextId || 1, maxId + 1, 1),
        skus: parts.skus,
        sales: parts.sales,
        customers: parts.customers,
        suppliers: parts.suppliers,
        expenses: parts.expenses,
        cashback: parts.cashback,
        dayCloses: parts.dayCloses,
        stockTakes: parts.stockTakes,
        ledger: parts.ledger,
      }, loadedCount >= 10);
    };

    const userRef = doc(this.db, 'users', userId);
    this.unsubs.push(onSnapshot(userRef, (snap) => {
      parts.profile = snap.exists() ? readProfile(snap.data()) : emptyAppState();
      emit('profile');
    }, onError));

    const bindCol = (name, reader, sorter) => {
      const colRef = collection(this.db, 'users', userId, name);
      this.unsubs.push(onSnapshot(colRef, (qs) => {
        const list = qs.docs.map(reader).filter(Boolean);
        list.sort(sorter);
        parts[name] = list;
        emit(name);
      }, onError));
    };

    bindCol('skus', readSku, (a, b) => a.id - b.id);
    bindCol('sales', readSale, (a, b) => b.id - a.id);
    bindCol('customers', readCustomer, (a, b) => a.id - b.id);
    bindCol('suppliers', readSupplier, (a, b) => a.id - b.id);
    bindCol('expenses', readExpense, (a, b) => b.id - a.id);
    bindCol('cashback', readCashback, (a, b) => b.id - a.id);
    bindCol('dayCloses', readDayClose, (a, b) => b.id - a.id);
    bindCol('stockTakes', readStockTake, (a, b) => b.id - a.id);
    bindCol('ledger', readLedger, (a, b) => b.id - a.id);
  }

  async syncDelta(userId, oldState, newState) {
    if (!this.auth?.currentUser || this.auth.currentUser.uid !== userId) {
      throw new Error('Please sign in with Google to sync changes.');
    }
    const ops = [];
    const userRef = doc(this.db, 'users', userId);

    if (profileChanged(oldState, newState)) {
      const snap = await getDoc(userRef);
      if (!snap.exists()) {
        await setDoc(userRef, {
          userId,
          ...profileMutableMap(newState),
          createdAt: serverTimestamp(),
        });
      } else {
        ops.push((b) => b.update(userRef, profileMutableMap(newState)));
      }
    }

    const syncMutable = (colName, oldArr, newArr, createFn, updateFn, canUpdate = () => true) => {
      const oldMap = new Map((oldArr || []).map((x) => [x.id, x]));
      for (const item of newArr || []) {
        const ref = doc(this.db, 'users', userId, colName, String(item.id));
        const prev = oldMap.get(item.id);
        if (!prev) {
          ops.push((b) => b.set(ref, createFn(item)));
        } else if (JSON.stringify(prev) !== JSON.stringify(item) && canUpdate(prev, item)) {
          ops.push((b) => b.update(ref, updateFn(item)));
        }
      }
    };

    syncMutable('skus', oldState.skus, newState.skus, skuCreateMap, skuMutableMap);
    syncMutable('customers', oldState.customers, newState.customers, customerCreateMap, customerMutableMap);
    syncMutable('suppliers', oldState.suppliers, newState.suppliers, supplierCreateMap, supplierMutableMap);
    syncMutable(
      'stockTakes',
      oldState.stockTakes,
      newState.stockTakes,
      stockTakeCreateMap,
      stockTakeUpdateMap,
      (prev) => prev.status !== 'RECONCILED'
    );

    const syncImmutable = (colName, oldArr, newArr, createFn, guard = () => true) => {
      const oldIds = new Set((oldArr || []).map((x) => x.id));
      for (const item of newArr || []) {
        if (!oldIds.has(item.id) && guard(item)) {
          const ref = doc(this.db, 'users', userId, colName, String(item.id));
          ops.push((b) => b.set(ref, createFn(item)));
        }
      }
    };

    syncImmutable('sales', oldState.sales, newState.sales, saleCreateMap, (s) => (s.items || []).length > 0);
    syncImmutable('expenses', oldState.expenses, newState.expenses, expenseCreateMap);
    syncImmutable('cashback', oldState.cashback, newState.cashback, cashbackCreateMap);
    syncImmutable('dayCloses', oldState.dayCloses, newState.dayCloses, dayCloseCreateMap);
    syncImmutable('ledger', oldState.ledger, newState.ledger, ledgerCreateMap);

    if (ops.length === 0) return;

    for (let i = 0; i < ops.length; i += MAX_BATCH_OPS) {
      const batch = writeBatch(this.db);
      for (const fn of ops.slice(i, i + MAX_BATCH_OPS)) fn(batch);
      await batch.commit();
    }
  }

  // ---- Phase 2 Multi-Tenant Business & Branch Support ----

  async discoverBusinessContext(userId, preferredBusinessId = '') {
    if (!this.db || !userId) return null;
    const bizQuery = query(
      collection(this.db, 'businesses'),
      where('memberUids', 'array-contains', userId)
    );
    const bizSnap = await getDocs(bizQuery);
    const businesses = bizSnap.docs.map((d) => ({ businessId: d.id, ...d.data() }));
    if (!businesses.length) return null;

    const targetBiz =
      businesses.find((b) => preferredBusinessId && b.businessId === preferredBusinessId) ||
      businesses.find((b) => b.businessId === `biz_${String(userId).slice(0, 100)}`) ||
      businesses[0];

    const memSnap = await getDoc(doc(this.db, 'businesses', targetBiz.businessId, 'members', userId));
    if (!memSnap.exists()) return null;
    const member = { uid: memSnap.id, ...memSnap.data() };

    const brQuery = query(
      collection(this.db, 'businesses', targetBiz.businessId, 'branches'),
      where('memberUids', 'array-contains', userId)
    );
    const brSnap = await getDocs(brQuery);
    const allBranches = brSnap.docs
      .map((d) => ({ branchId: d.id, ...d.data() }))
      .sort((a, b) => Number(Boolean(b.defaultBranch)) - Number(Boolean(a.defaultBranch)) || String(a.name).localeCompare(String(b.name)));

    const branches = member.allBranches
      ? allBranches
      : allBranches.filter((br) => Array.isArray(member.branchIds) && member.branchIds.includes(br.branchId));

    const memQuery = query(
      collection(this.db, 'businesses', targetBiz.businessId, 'members'),
      where('memberUids', 'array-contains', userId)
    );
    const memListSnap = await getDocs(memQuery);
    const members = memListSnap.docs
      .map((d) => ({ uid: d.id, ...d.data() }))
      .sort((a, b) => String(a.role).localeCompare(String(b.role)));

    return { business: targetBiz, member, branches, members };
  }

  subscribeBusinessState(businessId, branchId, userId, getLocalMeta, onState, onError) {
    this.stopListeners();
    const parts = {
      biz: null,
      branch: null,
      skus: [],
      sales: [],
      customers: [],
      suppliers: [],
      expenses: [],
      cashback: [],
      dayCloses: [],
      stockTakes: [],
      ledger: [],
    };
    const seen = new Set();

    const emit = (key) => {
      seen.add(key);
      const local = getLocalMeta ? getLocalMeta() : {};
      const biz = parts.biz || {};
      const br = parts.branch || {};
      const maxId = Math.max(
        0,
        ...parts.skus.map((x) => x.id),
        ...parts.sales.map((x) => x.id),
        ...parts.customers.map((x) => x.id),
        ...parts.suppliers.map((x) => x.id),
        ...parts.expenses.map((x) => x.id),
        ...parts.cashback.map((x) => x.id),
        ...parts.dayCloses.map((x) => x.id),
        ...parts.stockTakes.map((x) => x.id),
        ...parts.ledger.map((x) => x.id)
      );
      onState({
        ...emptyAppState(),
        shopName: biz.name || local.shopName || 'StockPulse NG Store',
        ownerPhone: biz.ownerPhone || '',
        bankInfo: br.bankInfo || biz.bankInfo || '',
        bridgeUrl: biz.bridgeUrl || '',
        currency: safeCurrency(biz.currency),
        printMode: safePrint(biz.printMode),
        lang: safeLang(biz.lang),
        enableVat: Boolean(biz.enableVat),
        vatRate: Number.isFinite(Number(biz.vatRate)) ? Number(biz.vatRate) : 7.5,
        pin: safePin(local.pin || '1234'),
        sellerMode: Boolean(local.sellerMode),
        staffNames: Array.isArray(local.staffNames) ? local.staffNames : [],
        activeCashier: local.activeCashier || '',
        activeStockTakeId: br.activeStockTakeId != null ? Number(br.activeStockTakeId) : null,
        nextId: Math.max(Number(biz.nextId) || 1, maxId + 1, 1),
        skus: parts.skus,
        sales: parts.sales,
        customers: parts.customers,
        suppliers: parts.suppliers,
        expenses: parts.expenses,
        cashback: parts.cashback,
        dayCloses: parts.dayCloses,
        stockTakes: parts.stockTakes,
        ledger: parts.ledger,
      }, seen.size >= 11);
    };

    const bizRef = doc(this.db, 'businesses', businessId);
    const brRef = doc(this.db, 'businesses', businessId, 'branches', branchId);
    this.unsubs.push(onSnapshot(bizRef, (snap) => {
      parts.biz = snap.exists() ? snap.data() : null;
      emit('biz');
    }, onError));
    this.unsubs.push(onSnapshot(brRef, (snap) => {
      parts.branch = snap.exists() ? snap.data() : null;
      emit('branch');
    }, onError));

    const bindCol = (name, reader, sorter) => {
      const q = query(
        collection(this.db, 'businesses', businessId, 'branches', branchId, name),
        where('memberUids', 'array-contains', userId)
      );
      this.unsubs.push(onSnapshot(q, (qs) => {
        const list = qs.docs.map(reader).filter(Boolean);
        list.sort(sorter);
        parts[name] = list;
        emit(name);
      }, onError));
    };

    bindCol('skus', readSku, (a, b) => a.id - b.id);
    bindCol('sales', readSale, (a, b) => b.id - a.id);
    bindCol('customers', readCustomer, (a, b) => a.id - b.id);
    bindCol('suppliers', readSupplier, (a, b) => a.id - b.id);
    bindCol('expenses', readExpense, (a, b) => b.id - a.id);
    bindCol('cashback', readCashback, (a, b) => b.id - a.id);
    bindCol('dayCloses', readDayClose, (a, b) => b.id - a.id);
    bindCol('stockTakes', readStockTake, (a, b) => b.id - a.id);
    bindCol('ledger', readLedger, (a, b) => b.id - a.id);
  }

  async syncBusinessDelta(businessId, branchId, userId, memberUids, role, oldState, newState) {
    if (!this.auth?.currentUser || this.auth.currentUser.uid !== userId) {
      throw new Error('Please sign in with Google to sync changes.');
    }
    const scopeUids = Array.from(new Set([...(memberUids || []), userId])).slice(0, 50);
    const canManage = role === 'OWNER' || role === 'MANAGER';
    const canOps = canManage || role === 'CASHIER';
    const scoped = (obj, opts = {}) => ({
      ...obj,
      businessId,
      branchId,
      memberUids: scopeUids,
      ...(opts.tagSource ? { source: 'WEB_PWA' } : {}),
      ...(opts.tagCreator ? { createdBy: userId } : {}),
    });

    const ops = [];
    const bizRef = doc(this.db, 'businesses', businessId);
    const brRef = doc(this.db, 'businesses', businessId, 'branches', branchId);

    const bizChanged =
      oldState.shopName !== newState.shopName ||
      oldState.ownerPhone !== newState.ownerPhone ||
      oldState.bankInfo !== newState.bankInfo ||
      oldState.bridgeUrl !== newState.bridgeUrl ||
      oldState.currency !== newState.currency ||
      oldState.printMode !== newState.printMode ||
      oldState.lang !== newState.lang ||
      Boolean(oldState.enableVat) !== Boolean(newState.enableVat) ||
      Number(oldState.vatRate) !== Number(newState.vatRate) ||
      Number(oldState.nextId) !== Number(newState.nextId);

    if (role === 'OWNER' && bizChanged) {
      ops.push((b) => b.update(bizRef, {
        name: safeStr((newState.shopName || '').trim() || 'StockPulse NG Store', 120),
        ownerPhone: safeStr(newState.ownerPhone, 40),
        bankInfo: safeStr(newState.bankInfo, 200),
        bridgeUrl: safeStr(newState.bridgeUrl, 300),
        currency: safeCurrency(newState.currency),
        printMode: safePrint(newState.printMode),
        lang: safeLang(newState.lang),
        enableVat: Boolean(newState.enableVat),
        vatRate: Math.max(0, Math.min(50, safeNum(newState.vatRate, 0))),
        nextId: safeInt(newState.nextId, 1),
        updatedAt: serverTimestamp(),
      }));
    }

    if (canManage && (oldState.activeStockTakeId ?? null) !== (newState.activeStockTakeId ?? null)) {
      ops.push((b) => b.update(brRef, {
        activeStockTakeId: newState.activeStockTakeId == null ? null : safeInt(newState.activeStockTakeId, 1),
        updatedAt: serverTimestamp(),
      }));
    }

    // SKUs (Cashiers may only update currentQty & serials)
    const oldSkus = new Map((oldState.skus || []).map((x) => [x.id, x]));
    for (const item of newState.skus || []) {
      const ref = doc(this.db, 'businesses', businessId, 'branches', branchId, 'skus', String(item.id));
      const prev = oldSkus.get(item.id);
      if (!prev && canManage) {
        ops.push((b) => b.set(ref, scoped(skuCreateMap(item))));
      } else if (prev && JSON.stringify(prev) !== JSON.stringify(item)) {
        if (canManage) {
          ops.push((b) => b.update(ref, scoped(skuMutableMap(item))));
        } else if (canOps && (prev.currentQty !== item.currentQty || JSON.stringify(prev.serials) !== JSON.stringify(item.serials))) {
          ops.push((b) => b.update(ref, {
            currentQty: safeInt(item.currentQty, 0),
            serials: Array.isArray(item.serials) ? item.serials.map((x) => String(x)).slice(0, 500) : [],
            updatedAt: serverTimestamp(),
          }));
        }
      }
    }

    const syncMutable = (colName, oldArr, newArr, createFn, updateFn, allowed, canUpd = () => true, tagCreator = false) => {
      if (!allowed) return;
      const oldMap = new Map((oldArr || []).map((x) => [x.id, x]));
      for (const item of newArr || []) {
        const ref = doc(this.db, 'businesses', businessId, 'branches', branchId, colName, String(item.id));
        const prev = oldMap.get(item.id);
        if (!prev) ops.push((b) => b.set(ref, scoped(createFn(item), { tagCreator })));
        else if (JSON.stringify(prev) !== JSON.stringify(item) && canUpd(prev, item)) {
          ops.push((b) => b.update(ref, scoped(updateFn(item))));
        }
      }
    };

    syncMutable('customers', oldState.customers, newState.customers, customerCreateMap, customerMutableMap, canOps);
    syncMutable('suppliers', oldState.suppliers, newState.suppliers, supplierCreateMap, supplierMutableMap, canManage);
    syncMutable('stockTakes', oldState.stockTakes, newState.stockTakes, stockTakeCreateMap, stockTakeUpdateMap, canManage, (prev) => prev.status !== 'RECONCILED', true);

    const syncImmutable = (colName, oldArr, newArr, createFn, allowed, guard = () => true, tagSource = false) => {
      if (!allowed) return;
      const oldIds = new Set((oldArr || []).map((x) => x.id));
      for (const item of newArr || []) {
        if (!oldIds.has(item.id) && guard(item)) {
          const ref = doc(this.db, 'businesses', businessId, 'branches', branchId, colName, String(item.id));
          ops.push((b) => b.set(ref, scoped(createFn(item), { tagSource, tagCreator: true })));
        }
      }
    };

    syncImmutable('sales', oldState.sales, newState.sales, saleCreateMap, canOps, (s) => (s.items || []).length > 0, true);
    syncImmutable('expenses', oldState.expenses, newState.expenses, expenseCreateMap, canOps);
    syncImmutable('cashback', oldState.cashback, newState.cashback, cashbackCreateMap, canOps);
    syncImmutable('dayCloses', oldState.dayCloses, newState.dayCloses, dayCloseCreateMap, canManage);
    syncImmutable('ledger', oldState.ledger, newState.ledger, ledgerCreateMap, canOps, () => true, true);

    if (ops.length === 0) return;
    for (let i = 0; i < ops.length; i += MAX_BATCH_OPS) {
      const batch = writeBatch(this.db);
      for (const fn of ops.slice(i, i + MAX_BATCH_OPS)) fn(batch);
      await batch.commit();
    }
  }

  // ---- Phase 3 Staff Invite Codes, Roles & Access Sync ----

  generateInviteCode() {
    const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    const bytes = new Uint8Array(10);
    crypto.getRandomValues(bytes);
    let out = 'SP';
    for (const b of bytes) out += alphabet[b % alphabet.length];
    return out;
  }

  async createInvite(businessId, memberUids, displayName, role, allBranches, branchIds) {
    const uid = this.auth?.currentUser?.uid;
    if (!uid) throw new Error('Please sign in with Google first.');
    if (role === 'OWNER') throw new Error('Cannot invite another OWNER.');
    const safeName = safeStr((displayName || '').trim(), 80);
    if (!safeName) throw new Error('Staff display name is required.');
    const safeBranches = allBranches ? [] : Array.from(new Set(branchIds || [])).slice(0, 50);
    if (!allBranches && safeBranches.length === 0) {
      throw new Error('Select at least one branch or enable All Branches.');
    }
    const code = this.generateInviteCode();
    const scopeUids = Array.from(new Set([...(memberUids || []), uid])).slice(0, 50);
    const docData = {
      inviteCode: code,
      businessId,
      memberUids: scopeUids,
      displayName: safeName,
      role,
      allBranches: Boolean(allBranches),
      branchIds: safeBranches,
      status: 'PENDING',
      createdBy: uid,
      claimedBy: '',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    };
    await setDoc(doc(this.db, 'businessInvites', code), docData);
    return { ...docData, status: 'PENDING' };
  }

  async fetchInvites(businessId, userId) {
    const uid = this.auth?.currentUser?.uid;
    if (!uid || uid !== userId) throw new Error('Please sign in with Google first.');
    const q = query(collection(this.db, 'businessInvites'), where('memberUids', 'array-contains', uid));
    const snap = await getDocs(q);
    return snap.docs
      .map((d) => ({ inviteCode: d.id, ...d.data() }))
      .filter((x) => x.businessId === businessId)
      .sort((a, b) => {
        const rank = (s) => (s === 'PENDING' ? 0 : s === 'CLAIMED' ? 1 : 2);
        return rank(a.status) - rank(b.status) || String(a.displayName).localeCompare(String(b.displayName));
      });
  }

  async revokeInvite(inviteCode) {
    const uid = this.auth?.currentUser?.uid;
    if (!uid) throw new Error('Please sign in with Google first.');
    const code = String(inviteCode || '').trim().toUpperCase();
    await updateDoc(doc(this.db, 'businessInvites', code), {
      status: 'REVOKED',
      updatedAt: serverTimestamp(),
    });
  }

  async claimInvite(inviteCodeRaw, displayNameOverride = '') {
    const uid = this.auth?.currentUser?.uid;
    if (!uid) throw new Error('Please sign in with Google first.');
    const code = String(inviteCodeRaw || '').trim().toUpperCase().replace(/\s+/g, '');
    if (code.length < 8 || code.length > 32 || !/^[A-Z0-9_-]+$/.test(code)) {
      throw new Error('Enter a valid invite code (e.g. SP8K4M9Q2X).');
    }
    const invRef = doc(this.db, 'businessInvites', code);
    const snap = await getDoc(invRef);
    if (!snap.exists()) throw new Error('Invite code not found.');
    const inv = snap.data();
    if (inv.status === 'CLAIMED') throw new Error('This invite code has already been used.');
    if (inv.status === 'REVOKED') throw new Error('This invite code was revoked by the owner.');
    if (!inv.businessId || !inv.createdBy || inv.role === 'OWNER') {
      throw new Error('Invite record is invalid.');
    }
    const finalName = safeStr((displayNameOverride || '').trim() || inv.displayName || 'Staff Member', 80);
    const memberUids = Array.from(new Set([inv.createdBy, uid])).slice(0, 50);
    const memberRef = doc(this.db, 'businesses', inv.businessId, 'members', uid);

    const batch = writeBatch(this.db);
    batch.update(invRef, {
      status: 'CLAIMED',
      claimedBy: uid,
      updatedAt: serverTimestamp(),
    });
    batch.set(memberRef, {
      uid,
      businessId: inv.businessId,
      memberUids,
      role: inv.role,
      displayName: finalName,
      allBranches: Boolean(inv.allBranches),
      branchIds: Array.isArray(inv.branchIds) ? inv.branchIds : [],
      active: true,
      invitedBy: inv.createdBy,
      inviteCode: code,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    await batch.commit();
    return {
      businessId: inv.businessId,
      role: inv.role,
      branchIds: inv.branchIds || [],
      allBranches: Boolean(inv.allBranches),
    };
  }

  async updateMemberAccess(businessId, ownerUid, memberUid, role, displayName, allBranches, branchIds, active) {
    if (memberUid === ownerUid && (role !== 'OWNER' || !active || !allBranches)) {
      throw new Error('Founding owner cannot be demoted or suspended.');
    }
    const safeBranches = allBranches ? [] : Array.from(new Set(branchIds || [])).slice(0, 50);
    if (memberUid !== ownerUid && !allBranches && active && safeBranches.length === 0) {
      throw new Error('Assign at least one branch or enable All Branches.');
    }
    await updateDoc(doc(this.db, 'businesses', businessId, 'members', memberUid), {
      role,
      displayName: safeStr((displayName || '').trim() || 'Member', 80),
      allBranches: Boolean(allBranches),
      branchIds: safeBranches,
      active: Boolean(active),
      updatedAt: serverTimestamp(),
    });
  }

  async syncBusinessMemberUids(businessId, ownerUid) {
    const uid = this.auth?.currentUser?.uid;
    if (!uid || uid !== ownerUid) throw new Error('Only the founding Owner can sync branch access.');
    const memSnap = await getDocs(
      query(collection(this.db, 'businesses', businessId, 'members'), where('memberUids', 'array-contains', ownerUid))
    );
    const parsedMembers = memSnap.docs.map((d) => {
      const data = d.data();
      return {
        uid: data.uid || d.id,
        active: Boolean(data.active ?? true),
        allBranches: Boolean(data.allBranches),
        branchIds: Array.isArray(data.branchIds) ? data.branchIds : [],
        ref: d.ref,
      };
    });
    const activeBusinessUids = Array.from(
      new Set([ownerUid, ...parsedMembers.filter((m) => m.active).map((m) => m.uid)])
    ).slice(0, 50);

    const ops = [];
    ops.push((b) => b.update(doc(this.db, 'businesses', businessId), {
      memberUids: activeBusinessUids,
      updatedAt: serverTimestamp(),
    }));
    for (const m of parsedMembers) {
      ops.push((b) => b.update(m.ref, { memberUids: activeBusinessUids, updatedAt: serverTimestamp() }));
    }
    const invSnap = await getDocs(
      query(collection(this.db, 'businessInvites'), where('memberUids', 'array-contains', ownerUid))
    );
    for (const invDoc of invSnap.docs) {
      if (invDoc.data().businessId === businessId) {
        ops.push((b) => b.update(invDoc.ref, { memberUids: activeBusinessUids, updatedAt: serverTimestamp() }));
      }
    }

    const waSnap = await getDocs(
      query(collection(this.db, 'businesses', businessId, 'whatsappLinks'), where('memberUids', 'array-contains', ownerUid))
    );
    for (const waDoc of waSnap.docs) {
      ops.push((b) => b.update(waDoc.ref, { memberUids: activeBusinessUids, updatedAt: serverTimestamp() }));
    }

    const brSnap = await getDocs(
      query(collection(this.db, 'businesses', businessId, 'branches'), where('memberUids', 'array-contains', ownerUid))
    );
    const mutableCols = ['skus', 'customers', 'suppliers'];
    const accessOnlyCols = ['sales', 'expenses', 'cashback', 'dayCloses', 'stockTakes', 'ledger'];
    for (const brDoc of brSnap.docs) {
      const branchId = brDoc.id;
      const branchUids = Array.from(
        new Set([
          ownerUid,
          ...parsedMembers
            .filter((m) => m.active && (m.allBranches || m.branchIds.includes(branchId)))
            .map((m) => m.uid),
        ])
      ).slice(0, 50);
      ops.push((b) => b.update(brDoc.ref, { memberUids: branchUids, updatedAt: serverTimestamp() }));
      for (const colName of mutableCols) {
        const snap = await getDocs(query(collection(brDoc.ref, colName), where('memberUids', 'array-contains', ownerUid)));
        for (const d of snap.docs) {
          ops.push((b) => b.update(d.ref, { memberUids: branchUids, updatedAt: serverTimestamp() }));
        }
      }
      for (const colName of accessOnlyCols) {
        const snap = await getDocs(query(collection(brDoc.ref, colName), where('memberUids', 'array-contains', ownerUid)));
        for (const d of snap.docs) {
          ops.push((b) => b.update(d.ref, { memberUids: branchUids }));
        }
      }
    }

    for (let i = 0; i < ops.length; i += 400) {
      const batch = writeBatch(this.db);
      for (const fn of ops.slice(i, i + 400)) fn(batch);
      await batch.commit();
    }
    return ops.length;
  }

  // ---- Phase 4 WhatsApp Business Platform Pairing (hashed codes only) ----

  async hashPairingCode(code) {
    const clean = String(code || '').trim().toUpperCase().replace(/[^A-Z0-9_-]/g, '');
    const data = new TextEncoder().encode(`PAIR:${clean}`);
    const digest = await crypto.subtle.digest('SHA-256', data);
    return Array.from(new Uint8Array(digest)).map((b) => b.toString(16).padStart(2, '0')).join('');
  }

  async fetchWhatsappLinks(businessId, userId) {
    const uid = this.auth?.currentUser?.uid;
    if (!uid || uid !== userId) throw new Error('Please sign in with Google first.');
    const q = query(
      collection(this.db, 'businesses', businessId, 'whatsappLinks'),
      where('memberUids', 'array-contains', uid)
    );
    const snap = await getDocs(q);
    const rank = (s) => (s === 'ACTIVE' ? 0 : s === 'PENDING' ? 1 : 2);
    return snap.docs
      .map((d) => ({ linkId: d.id, ...d.data() }))
      .sort((a, b) => rank(a.pairingStatus) - rank(b.pairingStatus) || String(a.displayLabel).localeCompare(String(b.displayLabel)));
  }

  async createWhatsappPairing(businessId, branchId, memberUids, displayLabel, role) {
    const uid = this.auth?.currentUser?.uid;
    if (!uid) throw new Error('Please sign in with Google first.');
    const safeLabel = safeStr((displayLabel || '').trim(), 80);
    if (!safeLabel) throw new Error('Enter a label for this WhatsApp line.');
    const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    const bytes = new Uint8Array(10);
    crypto.getRandomValues(bytes);
    let code = 'WA';
    for (const b of bytes) code += alphabet[b % alphabet.length];
    const phoneHash = await this.hashPairingCode(code);
    const linkId = `wa_${Date.now()}_${Math.floor(1000 + Math.random() * 9000)}`;
    const scopeUids = Array.from(new Set([...(memberUids || []), uid])).slice(0, 50);
    await setDoc(doc(this.db, 'businesses', businessId, 'whatsappLinks', linkId), {
      businessId,
      branchId,
      memberUids: scopeUids,
      phoneHash,
      displayLabel: safeLabel,
      role,
      pairingStatus: 'PENDING',
      createdBy: uid,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    return { linkId, pairingCode: code, displayLabel: safeLabel, branchId, role, pairingStatus: 'PENDING' };
  }

  async revokeWhatsappLink(businessId, linkId) {
    const uid = this.auth?.currentUser?.uid;
    if (!uid) throw new Error('Please sign in with Google first.');
    await updateDoc(doc(this.db, 'businesses', businessId, 'whatsappLinks', linkId), {
      pairingStatus: 'REVOKED',
      updatedAt: serverTimestamp(),
    });
  }
}
