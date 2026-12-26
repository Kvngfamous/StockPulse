// StockPulse NG — Formatting, Barcode Normalization, CSV, WhatsApp, Language & Image Utils

export const RECONCILIATION_REASONS = [
  '',
  'Miscount Correction',
  'Damaged / Broken',
  'Expired Goods',
  'Shrinkage / Missing',
  'Unrecorded Sale',
  'Unrecorded Delivery',
];

export const LABELS = {
  en: {
    code: 'EN', home: 'Home', sell: 'Sell', stock: 'Stock', count: 'Count', cash: 'Cash',
    tSales: 'Today Sales', tillCash: 'Expected Till Cash', netProf: 'Today Net Profit',
    debtOwe: 'Debtors Owe', newSale: 'New Sale (POS)', countShelf: 'Count Shelf',
    marketRun: 'Market Run', ogaWa: '9PM Oga WA', alerts: 'Alerts', checkout: 'Checkout',
    completeSale: 'Complete Sale', allHealthy: 'All stock healthy.', dayClose: 'Day Close',
    posCb: 'POS Cashback', cust: 'Customers', supp: 'Suppliers', exp: 'Expenses',
    salesTax: 'Sales & Tax', stTake: 'Stock Taking', recon: 'Reconciliation',
    ledger: 'Audit Ledger',
  },
  ig: {
    code: 'IG', home: 'Ụlọ', sell: 'Ree', stock: 'Ngwa', count: 'Gụọ', cash: 'Ego',
    tSales: 'Ahịa Taa', tillCash: 'Ego Igbe', netProf: 'Uru Taa',
    debtOwe: 'Ndị Ji Ụgwọ', newSale: 'Ree Ahịa', countShelf: 'Gụọ Ngwa',
    marketRun: 'Ịzụ Ahịa', ogaWa: 'Ozi Oga WA', alerts: 'Ọkwa', checkout: 'Kwụọ Ụgwọ',
    completeSale: 'Mechaa Ahịa', allHealthy: 'Ngwa niile dị mma.', dayClose: 'Mechie Igbe',
    posCb: 'POS Ego', cust: 'Ndị Ahịa', supp: 'Ndị Na-ebubata', exp: 'Mmefu',
    salesTax: 'Ahịa & Tax', stTake: 'Ịgụ Ngwa', recon: 'Ndozi Ngwa',
    ledger: 'Akwụkwọ Ego',
  },
  ha: {
    code: 'HA', home: 'Gida', sell: 'Sayar', stock: 'Kaya', count: 'Kirga', cash: 'Kuɗi',
    tSales: 'Cinikin Yau', tillCash: 'Kuɗin Akwati', netProf: 'Ribar Yau',
    debtOwe: 'Masu Bashi', newSale: 'Sabon Ciniki', countShelf: 'Kirga Kaya',
    marketRun: 'Sayen Kaya', ogaWa: 'Sakon Oga WA', alerts: 'Gargaɗi', checkout: 'Biya Kuɗi',
    completeSale: 'Kammala Ciniki', allHealthy: 'Duk kaya suna da kyau.', dayClose: 'Rufe Akwati',
    posCb: 'POS Kuɗi', cust: 'Abokan Ciniki', supp: 'Masu Kaya', exp: 'Kashe Kuɗi',
    salesTax: 'Ciniki & Haraji', stTake: 'Kirga Kaya', recon: 'Daidaita Kaya',
    ledger: 'Littafin Tarihi',
  },
  yo: {
    code: 'YO', home: 'Ilé', sell: 'Tà', stock: 'Ọjà', count: 'Kà', cash: 'Owó',
    tSales: 'Títà Òní', tillCash: 'Owó Àpótí', netProf: 'Èrè Òní',
    debtOwe: 'Onígbèsè', newSale: 'Tà Tuntun', countShelf: 'Ka Ọjà',
    marketRun: 'Ríra Ọjà', ogaWa: 'Ìfitónilétí WA', alerts: 'Ìkìlọ̀', checkout: 'Sanwó',
    completeSale: 'Parí Títà', allHealthy: 'Gbogbo ọjà dára.', dayClose: 'Tì Àpótí',
    posCb: 'POS Owó', cust: 'Àwọn Oníbàárà', supp: 'Olùpèsè', exp: 'Ìnáwó',
    salesTax: 'Títà & Owó-orí', stTake: 'Kíkà Ọjà', recon: 'Àtúnṣe Ọjà',
    ledger: 'Ìwé Àkọsílẹ̀',
  },
};

export const LANG_ORDER = ['en', 'ig', 'ha', 'yo'];

export function getLabels(code) {
  return LABELS[code] || LABELS.en;
}

export function esc(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export function todayStr() {
  const d = new Date();
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function nowStr() {
  const d = new Date();
  const hh = String(d.getHours()).padStart(2, '0');
  const mm = String(d.getMinutes()).padStart(2, '0');
  return `${todayStr()} ${hh}:${mm}`;
}

export function money(amount, currency = '₦') {
  const n = Number(amount) || 0;
  return `${currency}${n.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

export function secret(amount, currency, sellerMode) {
  return sellerMode ? '••••' : money(amount, currency);
}

export function formatQty(sku) {
  const ps = Math.max(1, Number(sku.packSize) || 1);
  const qty = Number(sku.currentQty) || 0;
  if (ps <= 1) return `${qty} ${sku.unit || 'pcs'}`;
  const bulk = sku.bulkUnit || 'ctn';
  return `${Math.floor(qty / ps)} ${bulk} + ${qty % ps} ${sku.unit || 'pcs'} (${qty})`;
}

// Exact Android barcode normalization: ignore spaces, dashes, case & leading zeros (for numeric codes)
export function normalizeBarcode(raw) {
  const stripped = String(raw || '').trim().replace(/[\s-]/g, '').toLowerCase();
  if (stripped.length > 0 && /^\d+$/.test(stripped)) {
    return stripped.replace(/^0+/, '') || '0';
  }
  return stripped;
}

export function findSkuByCode(skus, code) {
  const raw = String(code || '').trim().toLowerCase();
  const norm = normalizeBarcode(code);
  if (!raw) return null;
  return (skus || []).find((it) => {
    const skuRaw = String(it.skuCode || '').trim().toLowerCase();
    const bcRaw = String(it.barcode || '').trim().toLowerCase();
    return (
      skuRaw === raw ||
      bcRaw === raw ||
      (norm.length > 0 && (normalizeBarcode(it.barcode) === norm || normalizeBarcode(it.skuCode) === norm))
    );
  }) || null;
}

export function photoDataUrl(base64) {
  if (!base64) return '';
  if (base64.startsWith('data:image/')) return base64;
  return `data:image/jpeg;base64,${base64}`;
}

export function normalizeNaijaPhone(phone) {
  const digits = String(phone || '').replace(/[^0-9]/g, '');
  return digits.startsWith('0') ? '234' + digits.slice(1) : digits;
}

export function waUrl(phone, message) {
  return `https://wa.me/${normalizeNaijaPhone(phone)}?text=${encodeURIComponent(message)}`;
}

export function isExpiring(expiryDate) {
  if (!expiryDate) return null;
  const exp = Date.parse(`${expiryDate}T00:00:00`);
  const today = Date.parse(`${todayStr()}T00:00:00`);
  if (!Number.isFinite(exp) || !Number.isFinite(today)) return null;
  const days = Math.floor((exp - today) / 86400000);
  if (days < 0) return 'EXPIRED';
  if (days <= 30) return 'SOON';
  return null;
}

export function getDeadStock(state) {
  const cutoffMs = Date.now() - 30 * 86400000;
  const d = new Date(cutoffMs);
  const cutoff = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  const sold = new Set();
  for (const sale of state.sales || []) {
    if (String(sale.createdAt || '').slice(0, 10) >= cutoff) {
      for (const line of sale.items || []) sold.add(Number(line.skuId));
    }
  }
  return (state.skus || []).filter((s) => s.currentQty > 0 && !sold.has(s.id));
}

export function getSlowMovingStock(state, days = 14) {
  const threshold = Math.max(1, Number(days) || 14);
  const todayMs = Date.parse(`${todayStr()}T00:00:00`);
  const lastSoldBySku = new Map();
  for (const sale of state.sales || []) {
    const iso = String(sale.createdAt || '').slice(0, 10);
    if (!/^\d{4}-\d{2}-\d{2}$/.test(iso)) continue;
    for (const line of sale.items || []) {
      const id = Number(line.skuId);
      const prev = lastSoldBySku.get(id);
      if (!prev || iso > prev) lastSoldBySku.set(id, iso);
    }
  }
  const results = [];
  for (const s of state.skus || []) {
    if ((Number(s.currentQty) || 0) <= 0) continue;
    const lastDate = lastSoldBySku.get(Number(s.id)) || null;
    const daysAgo = lastDate
      ? Math.max(0, Math.floor((todayMs - Date.parse(`${lastDate}T00:00:00`)) / 86400000))
      : null;
    if (daysAgo === null || daysAgo >= threshold) {
      results.push({
        sku: s,
        lastSoldDate: lastDate,
        daysSinceLastSale: daysAgo,
        trappedCostValue: (Number(s.currentQty) || 0) * (Number(s.costPrice) || 0),
      });
    }
  }
  results.sort((a, b) => {
    const aNever = a.daysSinceLastSale === null ? 1 : 0;
    const bNever = b.daysSinceLastSale === null ? 1 : 0;
    if (aNever !== bNever) return bNever - aNever;
    if ((a.daysSinceLastSale || 0) !== (b.daysSinceLastSale || 0)) {
      return (b.daysSinceLastSale || 0) - (a.daysSinceLastSale || 0);
    }
    return b.trappedCostValue - a.trappedCostValue;
  });
  return results;
}

export function getTillNumbers(state) {
  const lastClose = (state.dayCloses || [])[0]?.createdAt || '';
  const cashSales = (state.sales || []).filter((s) => s.createdAt > lastClose).reduce((a, s) => a + (Number(s.paidCash) || 0), 0);
  const bankSales = (state.sales || []).filter((s) => s.createdAt > lastClose).reduce((a, s) => a + (Number(s.paidBank) || 0), 0);
  const debtCashIn = (state.ledger || []).filter((l) =>
    (l.movementType === 'DEBT_PAY' || l.movementType === 'WALLET_IN') && l.method === 'CASH' && l.createdAt > lastClose
  ).reduce((a, l) => a + (Number(l.amount) || 0), 0);
  const suppCashOut = (state.ledger || []).filter((l) =>
    l.movementType === 'SUPP_PAY' && l.method === 'CASH' && l.createdAt > lastClose
  ).reduce((a, l) => a + (Number(l.amount) || 0), 0);
  const expCashOut = (state.expenses || []).filter((e) => e.createdAt > lastClose && e.fromTill)
    .reduce((a, e) => a + (Number(e.amount) || 0), 0);
  const cbNet = (state.cashback || []).filter((cb) => cb.createdAt > lastClose).reduce((a, tx) => {
    if (tx.type === 'DEPOSIT') return a + (Number(tx.amount) || 0) + (Number(tx.fee) || 0);
    return a - (Number(tx.amount) || 0) + (tx.feeInCash ? (Number(tx.fee) || 0) : 0);
  }, 0);
  return {
    cashSales,
    bankSales,
    debtCashIn,
    suppCashOut,
    expCashOut,
    cbNet,
    expectedCash: cashSales + debtCashIn + cbNet - expCashOut - suppCashOut,
  };
}

function padLine(left, right, width = 32) {
  let l = left;
  if (l.length + right.length + 1 > width) l = l.slice(0, Math.max(1, width - right.length - 1));
  return l + ' '.repeat(Math.max(1, width - l.length - right.length)) + right;
}

export function buildReceiptText(state, sale) {
  const fm = (v) => money(v, state.currency);
  const sep = '-'.repeat(32);
  const lines = [
    String(state.shopName || 'STOCKPULSE NG').toUpperCase(),
  ];
  if (state.bankInfo) lines.push(state.bankInfo);
  lines.push(sep);
  lines.push(`Receipt: ${sale.ref}`);
  lines.push(`Date:    ${sale.createdAt}`);
  lines.push(`Cust:    ${sale.custName}`);
  if (sale.cashierName) lines.push(`Sold by: ${sale.cashierName}`);
  lines.push(sep);
  for (const i of sale.items || []) {
    const ser = i.serial ? ` #${i.serial}` : '';
    lines.push(`${i.name} (${i.unitLabel})${ser}`);
    lines.push(padLine(`  ${i.qty} x ${fm(i.unitPrice)}`, fm(i.qty * i.unitPrice)));
  }
  lines.push(sep);
  if (sale.vatTotal > 0) lines.push(padLine('VAT:', fm(sale.vatTotal)));
  lines.push(padLine('TOTAL:', fm(sale.total)));
  lines.push(padLine(`PAID (${sale.method}):`, fm((sale.paidCash || 0) + (sale.paidBank || 0) + (sale.paidWallet || 0))));
  if (sale.creditAmt > 0) lines.push(padLine('OWED:', fm(sale.creditAmt)));
  lines.push(sep);
  lines.push('Thank you for your patronage!');
  return lines.join('\n');
}

export function buildOgaSummary(state) {
  const td = todayStr();
  const ts = (state.sales || []).filter((s) => String(s.createdAt).startsWith(td));
  const rev = ts.reduce((a, s) => a + (Number(s.total) || 0), 0);
  const cogs = ts.reduce((a, s) => a + (Number(s.costTotal) || 0), 0);
  const exp = (state.expenses || []).filter((e) => String(e.createdAt).startsWith(td)).reduce((a, e) => a + (Number(e.amount) || 0), 0);
  const cbFee = (state.cashback || []).filter((c) => String(c.createdAt).startsWith(td)).reduce((a, c) => a + (Number(c.fee) || 0), 0);
  const till = getTillNumbers(state);
  const low = (state.skus || []).filter((s) => s.currentQty <= s.reorderLevel).length;
  return `*${state.shopName} - OGA SUMMARY (${td})*\n` +
    `- Sales (${ts.length}): ${money(rev, state.currency)}\n` +
    `- Profit: ${money(rev - cogs - exp + cbFee, state.currency)}\n` +
    `- Till Cash: ${money(till.expectedCash, state.currency)}\n` +
    `- Bank/POS: ${money(till.bankSales, state.currency)}\n` +
    `- Expenses: ${money(exp, state.currency)} | Low Stock: ${low}`;
}

export function buildCatalogMessage(state) {
  const lines = (state.skus || []).filter((s) => s.currentQty > 0).map((s) => {
    const ps = Math.max(1, Number(s.packSize) || 1);
    const bulkPart = ps > 1
      ? ` | ${s.bulkUnit || 'Ctn'}(${ps}): ${money(s.bulkPrice > 0 ? s.bulkPrice : s.sellingPrice * ps, state.currency)}`
      : '';
    return `- *${s.name}*: ${money(s.sellingPrice, state.currency)}/${s.unit}${bulkPart}`;
  }).join('\n');
  return `*${state.shopName} - PRICE LIST*\n${lines}\n\nReply to order!`;
}

export function buildTaxCsv(state) {
  const rows = ['Date,Receipt,Customer,SoldBy,Method,Subtotal,VAT,Total,COGS,GrossProfit'];
  for (const s of state.sales || []) {
    const sub = s.subtotal > 0 ? s.subtotal : s.total;
    rows.push(
      `${s.createdAt},${s.ref},"${String(s.custName || '').replace(/"/g, '""')}","${String(s.cashierName || '').replace(/"/g, '""')}",${s.method},${sub.toFixed(2)},${(s.vatTotal || 0).toFixed(2)},${(s.total || 0).toFixed(2)},${(s.costTotal || 0).toFixed(2)},${(sub - (s.costTotal || 0)).toFixed(2)}`
    );
  }
  return rows.join('\n');
}

export function buildRecCsv(st) {
  const rows = ['Ref,SKU,Name,System,Counted,Variance,CostImpact,Reason'];
  for (const i of st.items || []) {
    const base = st.status === 'RECONCILED' && i.recSysQty != null ? i.recSysQty : i.systemQty;
    const diff = i.countedQty != null ? i.countedQty - base : '';
    const impact = diff !== '' ? (diff * (Number(i.unitCost) || 0)).toFixed(2) : '';
    rows.push(
      `${st.refCode},${i.skuCode},"${String(i.name || '').replace(/"/g, '""')}",${base},${i.countedQty ?? ''},${diff},${impact},"${i.reasonCode || ''}"`
    );
  }
  return rows.join('\n');
}

export function downloadTextFile(filename, content, mime = 'text/csv;charset=utf-8;') {
  const blob = new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

// Parse simple Bulk Paste CSV lines: Name, Category, Cost, Selling, Qty, Unit, Barcode, PackSize, CartonPrice
export function parseBulkCsv(text) {
  const rows = [];
  const lines = String(text || '').split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
  for (const line of lines) {
    const parts = line.split(',').map((p) => p.trim().replace(/^"|"$/g, ''));
    if (parts.length < 2) continue;
    // Skip header line if detected
    if (parts[0].toLowerCase() === 'name' && (parts[1].toLowerCase() === 'category' || parts[1].toLowerCase() === 'cost')) {
      continue;
    }
    rows.push({
      name: parts[0],
      category: parts[1] || 'General',
      costPrice: Math.max(0, Number(parts[2]) || 0),
      sellingPrice: Math.max(0, Number(parts[3]) || 0),
      qty: Math.max(0, Math.floor(Number(parts[4]) || 0)),
      unit: parts[5] || 'pcs',
      barcode: parts[6] || '',
      packSize: Math.max(1, Math.floor(Number(parts[7]) || 1)),
      bulkPrice: Math.max(0, Number(parts[8]) || 0),
    });
  }
  return rows;
}

// Compress image File or HTMLVideoElement frame into RAW base64 JPEG (<=180px, <=42000 chars)
// Matches Android ImageUtils.kt 1:1 so photos sync seamlessly between Android & iPhone/iPad!
const MAX_DIM_PX = 180;
const MAX_B64_LEN = 42000;

export function compressDrawableToRawBase64(source, srcW, srcH) {
  const scale = Math.min(1, MAX_DIM_PX / Math.max(srcW, srcH, 1));
  const w = Math.max(1, Math.round(srcW * scale));
  const h = Math.max(1, Math.round(srcH * scale));
  const canvas = document.createElement('canvas');
  canvas.width = w;
  canvas.height = h;
  const ctx = canvas.getContext('2d');
  ctx.drawImage(source, 0, 0, w, h);

  let raw = '';
  for (const q of [0.72, 0.55, 0.4, 0.28]) {
    const dataUrl = canvas.toDataURL('image/jpeg', q);
    raw = dataUrl.replace(/^data:image\/jpeg;base64,/, '');
    if (raw.length <= MAX_B64_LEN) break;
  }
  return raw.length <= MAX_B64_LEN ? raw : null;
}

export function compressFileToRawBase64(file) {
  return new Promise((resolve, reject) => {
    const img = new Image();
    const url = URL.createObjectURL(file);
    img.onload = () => {
      try {
        const b64 = compressDrawableToRawBase64(img, img.naturalWidth, img.naturalHeight);
        resolve(b64);
      } catch (e) {
        reject(e);
      } finally {
        URL.revokeObjectURL(url);
      }
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      reject(new Error('Could not read image file'));
    };
    img.src = url;
  });
}
