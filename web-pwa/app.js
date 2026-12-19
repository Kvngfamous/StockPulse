// StockPulse NG — Main PWA Controller (iPhone & iPad optimized, synced with Android Firestore)
import { getFirebaseConfig, saveFirebaseConfig, isFirebaseConfigured } from './firebase-config.js';
import { FirebaseSyncClient, emptyAppState } from './firebase-sync.js';
import {
  esc, getLabels, LANG_ORDER, money, secret, todayStr, nowStr, photoDataUrl,
  findSkuByCode, isExpiring, getDeadStock, getTillNumbers,
  buildReceiptText, buildOgaSummary, waUrl, downloadTextFile,
} from './utils.js';
import { openBarcodeScanner } from './scanner.js';
import { openSkuModal, renderStockTab, renderCountTab, renderCashTab } from './tabs-manage.js';

const sync = new FirebaseSyncClient();

const ctx = {
  user: null,
  state: emptyAppState(),
  lastSyncedTime: '',
  syncStatus: 'idle', // idle | syncing | synced | error
  syncError: '',
  authReady: false,
  cart: [],
  ui: {
    tab: 'SELL', // HOME | SELL | STOCK | COUNT | CASH
    tier: 'RETAIL', // RETAIL | WHOLESALE | VIP
    posSearch: '',
    posCat: 'All',
    skuSearch: '',
    skuCategory: 'All',
    skuAlert: 'ALL',
    countSub: 'COUNT',
    cashSub: 'TILL',
  },
  getState: () => ctx.state,
  get t() { return getLabels(ctx.state.lang); },
  toast(msg, isError = false) {
    const root = document.getElementById('toast-root');
    const el = document.createElement('div');
    el.className = `toast ${isError ? 'error' : ''}`;
    el.textContent = msg;
    root.innerHTML = '';
    root.appendChild(el);
    clearTimeout(ctx._toastTimer);
    ctx._toastTimer = setTimeout(() => el.remove(), 2900);
  },
  requireOwner(actionLabel, onAllowed) {
    if (!ctx.state.sellerMode) { onAllowed(); return; }
    openPinModal(`Owner PIN required to ${actionLabel}`, onAllowed);
  },
  async commit(transform) {
    if (!ctx.user) { ctx.toast('Please sign in first', true); return; }
    const oldState = ctx.state;
    const nextState = transform(oldState);
    ctx.state = nextState;
    ctx.syncStatus = 'syncing';
    render();
    try {
      await sync.syncDelta(ctx.user.uid, oldState, nextState);
      ctx.syncStatus = 'synced';
      ctx.syncError = '';
      ctx.lastSyncedTime = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
    } catch (err) {
      ctx.syncStatus = 'error';
      ctx.syncError = err?.message || 'Sync error';
      ctx.toast(`Sync failed: ${ctx.syncError}`, true);
    }
    render();
  },
  render,
};

function tierUnitPrice(sku, tier = ctx.ui.tier) {
  if (tier === 'WHOLESALE' && sku.wholesalePrice > 0) return sku.wholesalePrice;
  if (tier === 'VIP' && sku.vipPrice > 0) return sku.vipPrice;
  return Number(sku.sellingPrice) || 0;
}

function usedInCart(skuId) {
  return ctx.cart.filter((l) => l.skuId === skuId).reduce((a, l) => a + l.qty * l.multiplier, 0);
}

function addToCart(skuId, mode = 'UNIT', qtyAdd = 1) {
  const sku = ctx.state.skus.find((s) => s.id === skuId);
  if (!sku) return false;
  if (sku.currentQty <= 0) { ctx.toast('SOLD OUT! Restock under Stock tab.', true); return false; }
  const ps = Math.max(1, Number(sku.packSize) || 1);
  const mult = mode === 'BULK' ? ps : 1;
  const need = qtyAdd * mult;
  if (usedInCart(sku.id) + need > sku.currentQty) {
    ctx.toast(`Only ${sku.currentQty - usedInCart(sku.id)} ${sku.unit} left!`, true);
    return false;
  }
  const uPrice = mode === 'BULK'
    ? (sku.bulkPrice > 0 ? sku.bulkPrice : tierUnitPrice(sku) * ps)
    : tierUnitPrice(sku);
  const uLabel = mode === 'BULK' ? (sku.bulkUnit || 'carton') : (sku.unit || 'pcs');

  const existing = ctx.cart.find((l) => l.skuId === sku.id && l.mode === mode);
  if (existing && !sku.trackSerial) {
    existing.qty += qtyAdd;
  } else {
    ctx.cart.push({
      skuId: sku.id, skuCode: sku.skuCode, name: sku.name, mode, unitLabel: uLabel,
      multiplier: mult, qty: qtyAdd, unitPrice: uPrice, basePrice: uPrice,
      minPrice: sku.minPrice || 0, baseCost: sku.costPrice || 0,
      taxable: Boolean(sku.taxable), hasEmpty: Boolean(sku.hasEmpty),
      trackSerial: Boolean(sku.trackSerial), serial: '',
    });
  }
  try { navigator.vibrate?.(25); } catch (_) {}
  render();
  return true;
}

// Barcode scan on Sell tab: NEVER auto-opens Edit Product on unmatched scan!
function handleBarcodeScanForSell(code) {
  const cleaned = String(code || '').trim();
  if (!cleaned) return;
  const match = findSkuByCode(ctx.state.skus, cleaned);
  if (match) {
    if (addToCart(match.id, 'UNIT', 1)) {
      ctx.toast(`Added ${match.name} (${match.currentQty} ${match.unit} left)`);
      ctx.ui.posSearch = '';
      render();
    }
    return;
  }
  ctx.toast(`Barcode not found: ${cleaned}`, true);
  if (!ctx.state.sellerMode) {
    const root = document.getElementById('modal-root');
    const b = document.createElement('div');
    b.className = 'modal-backdrop';
    b.innerHTML = `
      <div class="modal-sheet">
        <div class="modal-header"><h3>Barcode Not Found</h3><button class="icon-btn" id="bnf-x">✕</button></div>
        <div class="modal-body">
          <p style="margin-top:0;">No product matches barcode <strong>"${esc(cleaned)}"</strong> yet. You can add it as a new product or save this barcode on an existing item under Stock.</p>
        </div>
        <div class="modal-footer">
          <button class="btn btn-secondary" id="bnf-close">Cancel</button>
          <button class="btn btn-primary" id="bnf-add">＋ Add Product</button>
        </div>
      </div>`;
    root.appendChild(b);
    const close = () => b.remove();
    b.querySelector('#bnf-x').addEventListener('click', close);
    b.querySelector('#bnf-close').addEventListener('click', close);
    b.querySelector('#bnf-add').addEventListener('click', () => { close(); openSkuModal(ctx, null, cleaned); });
  }
}

function cartTotals() {
  const subtotal = ctx.cart.reduce((a, l) => a + l.qty * l.unitPrice, 0);
  const vatRate = ctx.state.enableVat ? (Number(ctx.state.vatRate) || 7.5) / 100 : 0;
  const vatTotal = ctx.cart.reduce((a, l) => a + (l.taxable ? l.qty * l.unitPrice * vatRate : 0), 0);
  return { subtotal, vatTotal, total: subtotal + vatTotal };
}

function openPinModal(subtitle, onSuccess) {
  const root = document.getElementById('modal-root');
  const b = document.createElement('div');
  b.className = 'modal-backdrop';
  b.innerHTML = `
    <div class="modal-sheet">
      <div class="modal-header"><h3>🔒 Owner PIN</h3><button class="icon-btn" id="pin-x">✕</button></div>
      <div class="modal-body">
        <p class="text-muted" style="font-size:13px;margin-top:0;">${esc(subtitle)}</p>
        <input id="pin-inp" type="password" inputmode="numeric" maxlength="4" placeholder="••••"
          style="font-size:26px;text-align:center;letter-spacing:12px;" autofocus />
      </div>
      <div class="modal-footer">
        <button class="btn btn-secondary" id="pin-cancel">Cancel</button>
        <button class="btn btn-primary" id="pin-ok">Unlock</button>
      </div>
    </div>`;
  root.appendChild(b);
  const close = () => b.remove();
  b.querySelector('#pin-x').addEventListener('click', close);
  b.querySelector('#pin-cancel').addEventListener('click', close);
  const check = () => {
    const val = b.querySelector('#pin-inp').value.trim();
    if (val === (ctx.state.pin || '1234')) {
      close();
      onSuccess();
    } else {
      ctx.toast('Wrong PIN', true);
    }
  };
  b.querySelector('#pin-ok').addEventListener('click', check);
  b.querySelector('#pin-inp').addEventListener('keydown', (e) => { if (e.key === 'Enter') check(); });
}

function openFirebaseSetupModal() {
  const cfg = getFirebaseConfig();
  const root = document.getElementById('modal-root');
  const b = document.createElement('div');
  b.className = 'modal-backdrop';
  b.innerHTML = `
    <div class="modal-sheet">
      <div class="modal-header"><h3>🔗 Connect Firebase Web App</h3><button class="icon-btn" id="fb-x">✕</button></div>
      <div class="modal-body">
        <p class="text-muted" style="font-size:12.5px;margin-top:0;">
          Project ID & Database ID are pre-configured to sync with your Android StockPulse NG app.
          Paste your Web App <strong>apiKey</strong> and <strong>appId</strong> from Firebase Console → Project Settings → Your Apps.
        </p>
        <div class="field"><label>Project ID</label><input id="fb-proj" value="${esc(cfg.projectId)}" /></div>
        <div class="field"><label>Firestore Database ID</label><input id="fb-db" value="${esc(cfg.databaseId)}" /></div>
        <div class="field"><label>Auth Domain</label><input id="fb-auth" value="${esc(cfg.authDomain)}" /></div>
        <div class="field"><label>Web API Key *</label><input id="fb-key" value="${esc(cfg.apiKey)}" placeholder="AIza..." /></div>
        <div class="field"><label>Web App ID *</label><input id="fb-appid" value="${esc(cfg.appId)}" placeholder="1:517633466184:web:..." /></div>
      </div>
      <div class="modal-footer">
        <button class="btn btn-secondary" id="fb-cancel">Cancel</button>
        <button class="btn btn-primary" id="fb-save">Save & Connect</button>
      </div>
    </div>`;
  root.appendChild(b);
  const close = () => b.remove();
  b.querySelector('#fb-x').addEventListener('click', close);
  b.querySelector('#fb-cancel').addEventListener('click', close);
  b.querySelector('#fb-save').addEventListener('click', async () => {
    const nextCfg = saveFirebaseConfig({
      projectId: b.querySelector('#fb-proj').value,
      databaseId: b.querySelector('#fb-db').value,
      authDomain: b.querySelector('#fb-auth').value,
      apiKey: b.querySelector('#fb-key').value,
      appId: b.querySelector('#fb-appid').value,
    });
    if (!isFirebaseConfigured(nextCfg)) {
      ctx.toast('Please fill both API Key and App ID', true);
      return;
    }
    close();
    await bootFirebase();
    ctx.toast('Firebase connected — tap Sign in with Google');
  });
}

function openSettingsModal() {
  const st = ctx.state;
  const root = document.getElementById('modal-root');
  const b = document.createElement('div');
  b.className = 'modal-backdrop';
  b.innerHTML = `
    <div class="modal-sheet">
      <div class="modal-header"><h3>⚙️ Shop Settings</h3><button class="icon-btn" id="set-x">✕</button></div>
      <div class="modal-body">
        <div class="field"><label>Shop Name</label><input id="st-name" value="${esc(st.shopName)}" /></div>
        <div class="form-grid-2">
          <div class="field"><label>Owner Phone (WA)</label><input id="st-phone" value="${esc(st.ownerPhone)}" /></div>
          <div class="field"><label>Currency</label>
            <select id="st-cur">
              <option value="₦" ${st.currency === '₦' ? 'selected' : ''}>₦ (NGN)</option>
              <option value="$" ${st.currency === '$' ? 'selected' : ''}>$ (USD)</option>
            </select>
          </div>
        </div>
        <div class="field"><label>Bank Info (on receipts)</label><input id="st-bank" value="${esc(st.bankInfo)}" placeholder="GTBank 0123456789 - Shop Name" /></div>
        <div class="form-grid-2">
          <div class="field"><label>Language</label>
            <select id="st-lang">
              <option value="en" ${st.lang === 'en' ? 'selected' : ''}>English / Pidgin</option>
              <option value="ig" ${st.lang === 'ig' ? 'selected' : ''}>Igbo</option>
              <option value="ha" ${st.lang === 'ha' ? 'selected' : ''}>Hausa</option>
              <option value="yo" ${st.lang === 'yo' ? 'selected' : ''}>Yoruba</option>
            </select>
          </div>
          <div class="field"><label>Owner 4-digit PIN</label><input id="st-pin" maxlength="4" inputmode="numeric" value="${esc(st.pin)}" /></div>
        </div>
        <div class="form-grid-2">
          <label class="checkbox-row"><input type="checkbox" id="st-vat-en" ${st.enableVat ? 'checked' : ''} /> Enable VAT</label>
          <div class="field"><label>VAT Rate %</label><input id="st-vat-rate" type="number" step="0.1" value="${esc(st.vatRate)}" /></div>
        </div>
        <div class="field"><label>Cashier / Staff Names (comma-separated)</label><input id="st-staff" value="${esc((st.staffNames || []).join(', '))}" placeholder="Chidi, Amina, Tunde" /></div>
        <div class="divider"></div>
        <div class="gap-6">
          <button class="btn btn-secondary btn-sm" id="st-export">Export JSON Backup</button>
          <button class="btn btn-secondary btn-sm" id="st-fb">Firebase Config</button>
          <button class="btn btn-danger btn-sm" id="st-signout">Sign Out</button>
        </div>
      </div>
      <div class="modal-footer">
        <button class="btn btn-secondary" id="set-cancel">Close</button>
        <button class="btn btn-primary" id="set-save">Save Settings</button>
      </div>
    </div>`;
  root.appendChild(b);
  const close = () => b.remove();
  b.querySelector('#set-x').addEventListener('click', close);
  b.querySelector('#set-cancel').addEventListener('click', close);
  b.querySelector('#st-export').addEventListener('click', () => {
    downloadTextFile(`stockpulse-backup-${todayStr()}.json`, JSON.stringify(ctx.state, null, 2), 'application/json');
    ctx.toast('Backup downloaded');
  });
  b.querySelector('#st-fb').addEventListener('click', () => { close(); openFirebaseSetupModal(); });
  b.querySelector('#st-signout').addEventListener('click', async () => {
    close();
    await sync.signOut();
    ctx.user = null;
    ctx.cart = [];
    ctx.state = emptyAppState();
    render();
  });
  b.querySelector('#set-save').addEventListener('click', () => {
    const pin = b.querySelector('#st-pin').value.trim();
    if (!/^\d{4}$/.test(pin)) { ctx.toast('PIN must be 4 digits', true); return; }
    const staffNames = b.querySelector('#st-staff').value.split(',').map((s) => s.trim()).filter(Boolean).slice(0, 30);
    ctx.commit((prev) => ({
      ...prev,
      shopName: b.querySelector('#st-name').value.trim() || prev.shopName,
      ownerPhone: b.querySelector('#st-phone').value.trim(),
      bankInfo: b.querySelector('#st-bank').value.trim(),
      currency: b.querySelector('#st-cur').value,
      lang: b.querySelector('#st-lang').value,
      enableVat: b.querySelector('#st-vat-en').checked,
      vatRate: Math.max(0, Math.min(50, Number(b.querySelector('#st-vat-rate').value) || 7.5)),
      pin,
      staffNames,
      activeCashier: staffNames.includes(prev.activeCashier) ? prev.activeCashier : (staffNames[0] || ''),
    }));
    close();
    ctx.toast('Settings saved');
  });
}

function openCheckoutModal() {
  if (!ctx.cart.length) return;
  const st = ctx.state;
  const root = document.getElementById('modal-root');
  const b = document.createElement('div');
  b.className = 'modal-backdrop';
  root.appendChild(b);

  let method = 'CASH';
  let custId = 0;
  let splitCash = 0;
  let splitBank = 0;

  const paint = () => {
    const { subtotal, vatTotal, total } = cartTotals();
    b.innerHTML = `
      <div class="modal-sheet">
        <div class="modal-header">
          <h3>${esc(ctx.t.checkout)} (${ctx.cart.reduce((a, l) => a + l.qty, 0)} items)</h3>
          <button class="icon-btn" id="ck-x">✕</button>
        </div>
        <div class="modal-body">
          ${ctx.cart.map((l, idx) => `
            <div class="list-row">
              <div class="list-row-body">
                <div class="list-row-title">${esc(l.name)} <span class="badge ${l.mode === 'BULK' ? 'badge-blue' : 'badge-ok'}">${esc(l.unitLabel)}</span></div>
                <div class="list-row-sub">
                  ${money(l.unitPrice, st.currency)} × ${l.qty} = <strong class="text-mint">${money(l.unitPrice * l.qty, st.currency)}</strong>
                </div>
                ${l.trackSerial ? `<input class="ck-serial" data-idx="${idx}" value="${esc(l.serial)}" placeholder="IMEI / Serial #" style="margin-top:5px;min-height:36px;padding:6px 8px;font-size:12px;" />` : ''}
              </div>
              <div class="stepper">
                <button data-step="${idx}" data-d="-1">−</button>
                <span>${l.qty}</span>
                <button data-step="${idx}" data-d="1">+</button>
              </div>
            </div>`).join('')}

          <div class="divider"></div>
          <div class="field">
            <label>Customer</label>
            <select id="ck-cust">
              <option value="0">Walk-in Customer</option>
              ${st.customers.map((c) => `<option value="${c.id}" ${custId === c.id ? 'selected' : ''}>${esc(c.name)} ${c.wallet > 0 ? `(Wallet: ${money(c.wallet, st.currency)})` : ''}</option>`).join('')}
            </select>
          </div>
          <div class="field">
            <label>Payment Method</label>
            <select id="ck-method">
              <option value="CASH" ${method === 'CASH' ? 'selected' : ''}>Cash</option>
              <option value="TRANSFER" ${method === 'TRANSFER' ? 'selected' : ''}>Bank Transfer</option>
              <option value="POS" ${method === 'POS' ? 'selected' : ''}>POS Card</option>
              <option value="WALLET" ${method === 'WALLET' ? 'selected' : ''}>Customer Advance Wallet</option>
              <option value="CREDIT" ${method === 'CREDIT' ? 'selected' : ''}>Credit (Pay Later)</option>
              <option value="SPLIT" ${method === 'SPLIT' ? 'selected' : ''}>Split (Cash + Transfer)</option>
            </select>
          </div>
          ${method === 'SPLIT' ? `
            <div class="form-grid-2">
              <div class="field"><label>Cash Paid</label><input id="ck-scash" type="number" step="0.01" value="${splitCash}" /></div>
              <div class="field"><label>Bank/POS Paid</label><input id="ck-sbank" type="number" step="0.01" value="${splitBank}" /></div>
            </div>` : ''}

          <div class="card" style="margin-top:8px;margin-bottom:0;background:#062118;">
            <div class="flex-between"><span class="text-muted">Subtotal</span><strong>${money(subtotal, st.currency)}</strong></div>
            ${vatTotal > 0 ? `<div class="flex-between"><span class="text-muted">VAT</span><strong>${money(vatTotal, st.currency)}</strong></div>` : ''}
            <div class="flex-between" style="margin-top:6px;font-size:18px;"><span class="fw-bold">TOTAL</span><strong class="text-mint">${money(total, st.currency)}</strong></div>
          </div>
        </div>
        <div class="modal-footer">
          <button class="btn btn-danger btn-sm" id="ck-clear" style="flex:0.45;">Clear</button>
          <button class="btn btn-primary" id="ck-go">✅ ${esc(ctx.t.completeSale)}</button>
        </div>
      </div>`;

    b.querySelector('#ck-x').addEventListener('click', () => b.remove());
    b.querySelector('#ck-clear').addEventListener('click', () => { ctx.cart = []; b.remove(); render(); });
    b.querySelector('#ck-cust').addEventListener('change', (e) => { custId = Number(e.target.value); });
    b.querySelector('#ck-method').addEventListener('change', (e) => { method = e.target.value; paint(); });
    b.querySelector('#ck-scash')?.addEventListener('input', (e) => { splitCash = Number(e.target.value) || 0; });
    b.querySelector('#ck-sbank')?.addEventListener('input', (e) => { splitBank = Number(e.target.value) || 0; });
    b.querySelectorAll('.ck-serial').forEach((inp) => inp.addEventListener('input', () => {
      ctx.cart[Number(inp.dataset.idx)].serial = inp.value;
    }));
    b.querySelectorAll('[data-step]').forEach((btn) => btn.addEventListener('click', () => {
      const idx = Number(btn.dataset.step);
      const d = Number(btn.dataset.d);
      const line = ctx.cart[idx];
      if (!line) return;
      if (d > 0) {
        const sku = st.skus.find((s) => s.id === line.skuId);
        if (sku && usedInCart(sku.id) + line.multiplier > sku.currentQty) {
          ctx.toast(`Only ${sku.currentQty} ${sku.unit} available`, true);
          return;
        }
        line.qty += 1;
      } else {
        line.qty -= 1;
        if (line.qty <= 0) ctx.cart.splice(idx, 1);
      }
      if (!ctx.cart.length) { b.remove(); render(); } else { paint(); render(); }
    }));

    b.querySelector('#ck-go').addEventListener('click', () => {
      const { subtotal, vatTotal, total } = cartTotals();
      const cust = st.customers.find((c) => c.id === custId) || null;
      let paidCash = 0, paidBank = 0, paidWallet = 0, creditAmt = 0;
      if (method === 'CASH') paidCash = total;
      else if (method === 'TRANSFER' || method === 'POS') paidBank = total;
      else if (method === 'WALLET') {
        if (!cust || cust.wallet < total) { ctx.toast('Select customer with enough wallet balance', true); return; }
        paidWallet = total;
      } else if (method === 'CREDIT') {
        if (!cust) { ctx.toast('Select a customer for Credit sale', true); return; }
        creditAmt = total;
      } else if (method === 'SPLIT') {
        paidCash = Math.max(0, splitCash);
        paidBank = Math.max(0, splitBank);
        if (paidCash + paidBank < total) {
          if (!cust) { ctx.toast('Split sum is less than total', true); return; }
          creditAmt = total - (paidCash + paidBank);
        }
      }

      const costTotal = ctx.cart.reduce((a, l) => a + l.qty * l.multiplier * (l.baseCost || 0), 0);
      const itemsCopy = ctx.cart.map((l) => ({ ...l }));
      let createdSale = null;
      const remainingList = [];

      ctx.commit((prev) => {
        let nextId = prev.nextId;
        const saleId = nextId++;
        const ts = nowStr();
        const skus = [...prev.skus];
        const ledger = [...prev.ledger];

        for (const line of itemsCopy) {
          const i = skus.findIndex((s) => s.id === line.skuId);
          if (i >= 0) {
            const before = skus[i].currentQty;
            const deduct = line.qty * line.multiplier;
            const after = Math.max(0, before - deduct);
            skus[i] = { ...skus[i], currentQty: after };
            remainingList.push({ name: skus[i].name, left: after, unit: skus[i].unit, reorder: skus[i].reorderLevel });
            const lid = nextId++;
            ledger.unshift({
              id: lid, localId: lid, skuId: skus[i].id, skuCode: skus[i].skuCode, skuName: skus[i].name,
              movementType: 'SALE', qtyBefore: before, qtyChange: -(before - after), qtyAfter: after,
              unitCost: skus[i].costPrice, amount: line.qty * line.unitPrice, method,
              ref: `INV-${saleId}`, reason: prev.activeCashier ? `Sold by ${prev.activeCashier}` : 'POS sale',
              createdAt: ts, createdAtStr: ts,
            });
          }
        }

        const customers = cust ? prev.customers.map((c) => c.id !== cust.id ? c : {
          ...c,
          totalBought: (c.totalBought || 0) + total,
          totalPaid: (c.totalPaid || 0) + paidCash + paidBank + paidWallet,
          balance: (c.balance || 0) + creditAmt,
          wallet: Math.max(0, (c.wallet || 0) - paidWallet),
        }) : prev.customers;

        createdSale = {
          id: saleId, localId: saleId, ref: `INV-${saleId}`, items: itemsCopy,
          subtotal, vatTotal, total, costTotal, method, paidCash, paidBank, paidWallet, creditAmt,
          custId: cust ? cust.id : 0, custName: cust ? cust.name : 'Walk-in Customer',
          custPhone: cust ? cust.phone : '', cashierName: prev.activeCashier || '',
          createdAt: ts, createdAtStr: ts,
        };
        return { ...prev, nextId, skus, customers, ledger, sales: [createdSale, ...prev.sales] };
      });

      ctx.cart = [];
      b.remove();
      render();
      if (createdSale) openReceiptModal(createdSale, remainingList);
    });
  };
  paint();
}

function openReceiptModal(sale, remainingList = []) {
  const txt = buildReceiptText(ctx.state, sale);
  const root = document.getElementById('modal-root');
  const b = document.createElement('div');
  b.className = 'modal-backdrop';
  b.innerHTML = `
    <div class="modal-sheet">
      <div class="modal-header"><h3>✅ Sale Complete • ${esc(sale.ref)}</h3><button class="icon-btn" id="rcp-x">✕</button></div>
      <div class="modal-body">
        ${remainingList.length ? `
          <div class="card" style="padding:10px;background:#062118;">
            <div class="fw-bold text-mint" style="font-size:12px;margin-bottom:5px;">STOCK REMAINING</div>
            ${remainingList.map((r) => `
              <div class="flex-between" style="font-size:12.5px;margin:2px 0;">
                <span>${esc(r.name)}</span>
                <span class="badge ${r.left <= 0 ? 'badge-out' : r.left <= r.reorder ? 'badge-low' : 'badge-ok'}">${r.left} ${esc(r.unit)} left</span>
              </div>`).join('')}
          </div>` : ''}
        <div class="receipt-pre">${esc(txt)}</div>
      </div>
      <div class="modal-footer">
        <button class="btn btn-secondary" id="rcp-print">🖨️ Print</button>
        <a class="btn btn-wa" style="text-decoration:none;" target="_blank" rel="noopener" href="${waUrl(sale.custPhone, txt)}">WhatsApp</a>
      </div>
    </div>`;
  root.appendChild(b);
  b.querySelector('#rcp-x').addEventListener('click', () => b.remove());
  b.querySelector('#rcp-print').addEventListener('click', () => {
    const p = document.getElementById('print-area');
    p.textContent = txt;
    p.classList.remove('hidden');
    window.print();
    setTimeout(() => p.classList.add('hidden'), 300);
  });
}

// ---------- HOME TAB ----------
function renderHomeTab(container) {
  const st = ctx.state;
  const td = todayStr();
  const todaySales = st.sales.filter((s) => String(s.createdAt).startsWith(td));
  const rev = todaySales.reduce((a, s) => a + (Number(s.total) || 0), 0);
  const cogs = todaySales.reduce((a, s) => a + (Number(s.costTotal) || 0), 0);
  const exp = st.expenses.filter((e) => String(e.createdAt).startsWith(td)).reduce((a, e) => a + (Number(e.amount) || 0), 0);
  const cbFee = st.cashback.filter((c) => String(c.createdAt).startsWith(td)).reduce((a, c) => a + (Number(c.fee) || 0), 0);
  const till = getTillNumbers(st);
  const debtors = st.customers.reduce((a, c) => a + (Number(c.balance) || 0), 0);
  const lowSkus = st.skus.filter((s) => s.currentQty <= s.reorderLevel);
  const expSkus = st.skus.filter((s) => isExpiring(s.expiryDate));
  const deadSkus = getDeadStock(st);

  container.innerHTML = `
    <div class="kpi-grid">
      <div class="kpi-card"><div class="kpi-label">${esc(ctx.t.tSales)}</div><div class="kpi-value mint">${money(rev, st.currency)}</div></div>
      <div class="kpi-card"><div class="kpi-label">${esc(ctx.t.tillCash)}</div><div class="kpi-value">${money(till.expectedCash, st.currency)}</div></div>
      <div class="kpi-card"><div class="kpi-label">${esc(ctx.t.netProf)}</div><div class="kpi-value mint">${secret(rev - cogs - exp + cbFee, st.currency, st.sellerMode)}</div></div>
      <div class="kpi-card"><div class="kpi-label">${esc(ctx.t.debtOwe)}</div><div class="kpi-value ${debtors > 0 ? 'amber' : ''}">${money(debtors, st.currency)}</div></div>
    </div>

    <div class="quick-grid">
      <button class="btn btn-primary" id="hm-sell">🛒 ${esc(ctx.t.newSale)}</button>
      <button class="btn btn-secondary" id="hm-count">📋 ${esc(ctx.t.countShelf)}</button>
      <button class="btn btn-secondary" id="hm-market">📦 ${esc(ctx.t.marketRun)}</button>
      <a class="btn btn-wa" style="text-decoration:none;" target="_blank" rel="noopener" href="${waUrl(st.ownerPhone, buildOgaSummary(st))}">📲 ${esc(ctx.t.ogaWa)}</a>
    </div>

    <div class="card">
      <div class="card-title">${esc(ctx.t.alerts)} <span class="badge ${lowSkus.length || expSkus.length ? 'badge-low' : 'badge-ok'}">${lowSkus.length + expSkus.length}</span></div>
      ${(!lowSkus.length && !expSkus.length)
        ? `<div class="text-mint" style="font-size:13px;">✅ ${esc(ctx.t.allHealthy)}</div>`
        : `${lowSkus.slice(0, 6).map((s) => `<div class="list-row"><span>${esc(s.name)}</span><span class="badge ${s.currentQty <= 0 ? 'badge-out' : 'badge-low'}">${s.currentQty} ${esc(s.unit)} left</span></div>`).join('')}
           ${expSkus.slice(0, 4).map((s) => `<div class="list-row"><span>${esc(s.name)}</span><span class="badge badge-out">${isExpiring(s.expiryDate)} ${esc(s.expiryDate)}</span></div>`).join('')}`}
      ${deadSkus.length ? `<div class="text-muted" style="font-size:12px;margin-top:8px;">💤 Dead stock (no sales 30d): ${deadSkus.length} item(s)</div>` : ''}
    </div>

    <div class="card" style="padding:8px 14px;">
      <div class="card-title" style="margin-bottom:4px;">Recent Sales</div>
      ${st.sales.length ? st.sales.slice(0, 6).map((s) => `
        <div class="list-row" style="cursor:pointer;" data-open-sale="${s.id}">
          <div class="list-row-body">
            <div class="list-row-title">${esc(s.ref)} • ${esc(s.custName)}</div>
            <div class="list-row-sub">${esc(s.createdAt)} • ${esc(s.method)}${s.cashierName ? ` • ${esc(s.cashierName)}` : ''}</div>
          </div>
          <strong class="text-mint">${money(s.total, st.currency)}</strong>
        </div>`).join('') : `<div class="text-muted" style="padding:12px 0;">No sales yet.</div>`}
    </div>
  `;

  container.querySelector('#hm-sell').addEventListener('click', () => { ctx.ui.tab = 'SELL'; render(); });
  container.querySelector('#hm-count').addEventListener('click', () => { ctx.ui.tab = 'COUNT'; render(); });
  container.querySelector('#hm-market').addEventListener('click', () => { ctx.ui.tab = 'STOCK'; ctx.ui.skuAlert = 'LOW'; render(); });
  container.querySelectorAll('[data-open-sale]').forEach((row) => row.addEventListener('click', () => {
    const s = st.sales.find((x) => x.id === Number(row.dataset.openSale));
    if (s) openReceiptModal(s, []);
  }));
}

// ---------- SELL TAB ----------
function renderSellTab(container) {
  const st = ctx.state;
  const ui = ctx.ui;
  const cats = ['All', ...Array.from(new Set(st.skus.map((s) => s.category || 'General')))];
  const q = (ui.posSearch || '').trim().toLowerCase();
  const filtered = st.skus.filter((s) => {
    if (ui.posCat !== 'All' && s.category !== ui.posCat) return false;
    if (!q) return true;
    return `${s.name} ${s.skuCode} ${s.barcode} ${s.category}`.toLowerCase().includes(q);
  });

  container.innerHTML = `
    <div class="segmented">
      <button class="${ui.tier === 'RETAIL' ? 'active' : ''}" data-tier="RETAIL">Retail</button>
      <button class="${ui.tier === 'WHOLESALE' ? 'active' : ''}" data-tier="WHOLESALE">Wholesale</button>
      <button class="${ui.tier === 'VIP' ? 'active' : ''}" data-tier="VIP">VIP</button>
    </div>

    ${st.staffNames?.length ? `
      <div class="flex-between" style="margin-bottom:8px;">
        <span class="text-muted" style="font-size:12px;font-weight:700;">Cashier:</span>
        <select id="sell-cashier" style="width:auto;min-width:160px;min-height:38px;padding:4px 10px;font-size:13px;">
          <option value="">(Unassigned)</option>
          ${st.staffNames.map((n) => `<option value="${esc(n)}" ${st.activeCashier === n ? 'selected' : ''}>${esc(n)}</option>`).join('')}
        </select>
      </div>` : ''}

    <div class="search-bar">
      <input id="sell-search" value="${esc(ui.posSearch)}" placeholder="Search or enter barcode..." autocomplete="off" />
      <button class="scan-btn" id="sell-scan" aria-label="Scan barcode">📷 Scan</button>
    </div>

    <div class="chip-row">
      ${cats.map((c) => `<button class="chip ${ui.posCat === c ? 'active' : ''}" data-pcat="${esc(c)}">${esc(c)}</button>`).join('')}
    </div>

    ${filtered.length ? `
      <div class="product-grid">
        ${filtered.map((s) => {
          const ps = Math.max(1, Number(s.packSize) || 1);
          const uPrice = tierUnitPrice(s);
          const bPrice = s.bulkPrice > 0 ? s.bulkPrice : uPrice * ps;
          const isOut = s.currentQty <= 0;
          const isLow = !isOut && s.currentQty <= s.reorderLevel;
          const inCart = usedInCart(s.id);
          const badge = isOut
            ? `<span class="badge badge-out">OUT</span>`
            : isLow ? `<span class="badge badge-low">LOW: ${s.currentQty}</span>`
            : `<span class="badge badge-neutral">Qty: ${s.currentQty}</span>`;
          return `
            <div class="sku-tile ${isOut ? 'out' : isLow ? 'low' : ''}">
              <div class="sku-tile-top"><span>${esc(s.skuCode)}</span>${badge}</div>
              ${s.photoBase64 ? `<img src="${photoDataUrl(s.photoBase64)}" class="sku-thumb" alt="${esc(s.name)}" loading="lazy" />` : ''}
              <div class="sku-name">${esc(s.name)}</div>
              <div class="sku-price-row">
                <span class="sku-price">${money(uPrice, st.currency)}</span>
                <span class="sku-unit-label">/ ${esc(s.unit || 'pcs')}</span>
              </div>
              <div class="sku-left-row ${isOut ? 'out' : isLow ? 'low' : ''}">
                <span>${s.currentQty} ${esc(s.unit || 'pcs')} left</span>
                ${inCart > 0 ? `<span class="badge badge-ok">${inCart} in cart</span>` : ''}
              </div>
              <div class="tile-actions">
                <button class="btn-unit-add" data-add="${s.id}" data-mode="UNIT" ${isOut ? 'disabled' : ''}>
                  ＋1 ${esc(s.unit || 'unit')}
                </button>
                ${ps > 1 ? `
                  <button class="btn-carton-add" data-add="${s.id}" data-mode="BULK" ${s.currentQty < ps ? 'disabled' : ''}>
                    <span>＋1 ${esc(s.bulkUnit || 'carton')} (${ps})</span>
                    <span style="font-size:11.5px;opacity:0.95;">${money(bPrice, st.currency)}</span>
                  </button>` : ''}
              </div>
            </div>`;
        }).join('')}
      </div>` : `<div class="empty-state"><div class="emoji">🛍️</div><div>No products yet. Add items under the <strong>Stock</strong> tab.</div></div>`}
  `;

  container.querySelectorAll('[data-tier]').forEach((b) => b.addEventListener('click', () => { ui.tier = b.dataset.tier; render(); }));
  container.querySelector('#sell-cashier')?.addEventListener('change', (e) => {
    const val = e.target.value;
    ctx.commit((prev) => ({ ...prev, activeCashier: val }));
  });
  const sInp = container.querySelector('#sell-search');
  sInp.addEventListener('input', (e) => { ui.posSearch = e.target.value; render(); });
  sInp.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && sInp.value.trim()) {
      handleBarcodeScanForSell(sInp.value);
    }
  });
  container.querySelector('#sell-scan').addEventListener('click', () => {
    openBarcodeScanner({
      title: 'Scan to Add to Cart',
      onScan: (code) => handleBarcodeScanForSell(code),
    });
  });
  container.querySelectorAll('[data-pcat]').forEach((b) => b.addEventListener('click', () => { ui.posCat = b.dataset.pcat; render(); }));
  container.querySelectorAll('[data-add]').forEach((b) => b.addEventListener('click', () => {
    addToCart(Number(b.dataset.add), b.dataset.mode, 1);
  }));
}

// ---------- ROOT RENDER ----------
function render() {
  const prevActive = document.activeElement;
  const restoreId = prevActive && (prevActive.id === 'sell-search' || prevActive.id === 'stk-search') ? prevActive.id : null;
  const restoreStart = restoreId ? prevActive.selectionStart : null;
  const restoreEnd = restoreId ? prevActive.selectionEnd : null;

  const app = document.getElementById('app');
  const configured = isFirebaseConfigured();

  if (!ctx.user) {
    app.innerHTML = `
      <div class="auth-screen">
        <div class="auth-card">
          <img src="./icon-192.png" class="auth-logo" alt="StockPulse NG" />
          <h1 class="auth-title">StockPulse NG</h1>
          <p class="auth-subtitle">Nigerian POS & Carton Inventory • iPhone / iPad PWA</p>
          <div class="auth-features">
            <div>✅ Real-time sync with your Android StockPulse NG app</div>
            <div>✅ Retail / Wholesale / VIP tiers & carton buttons</div>
            <div>✅ Camera barcode scanning & product photo capture</div>
            <div>✅ Owner / Seller 4-digit PIN protection</div>
          </div>
          ${configured
            ? `<button class="btn-google" id="btn-google-signin">Sign in with Google</button>`
            : `<button class="btn btn-primary btn-full" id="btn-setup-fb">🔗 Connect Firebase Web App</button>`}
          <button class="btn btn-secondary btn-full btn-sm" id="btn-fb-edit" style="margin-top:8px;">⚙️ Firebase Project Settings</button>
          <div class="auth-install-tip">
            <strong>Install on iPhone / iPad:</strong> Open in Safari → tap <strong>Share</strong> → <strong>Add to Home Screen</strong> to launch full-screen like a native app.
          </div>
        </div>
      </div>`;
    app.querySelector('#btn-google-signin')?.addEventListener('click', async () => {
      try { await sync.signInWithGoogle(); }
      catch (err) { ctx.toast(err?.message || 'Sign-in failed', true); }
    });
    app.querySelector('#btn-setup-fb')?.addEventListener('click', openFirebaseSetupModal);
    app.querySelector('#btn-fb-edit')?.addEventListener('click', openFirebaseSetupModal);
    return;
  }

  const st = ctx.state;
  const t = ctx.t;
  const cartQty = ctx.cart.reduce((a, l) => a + l.qty, 0);
  const { total } = cartTotals();

  app.innerHTML = `
    <header class="app-header">
      <div class="brand-block">
        <div class="shop-name">${esc(st.shopName)}</div>
        <div class="sync-status">
          <span class="sync-dot ${ctx.syncStatus}"></span>
          <span>${ctx.syncStatus === 'syncing' ? 'Syncing...' : ctx.syncStatus === 'error' ? 'Sync error' : `Synced ${ctx.lastSyncedTime || 'live'} • Cartons`}</span>
        </div>
      </div>
      <div class="header-actions">
        <button class="pill-btn" id="hd-lang">${esc(t.code)}</button>
        <button class="pill-btn ${st.sellerMode ? 'seller' : 'owner'}" id="hd-mode">${st.sellerMode ? 'Seller' : 'Owner'}</button>
        <button class="icon-btn" id="hd-settings" aria-label="Settings">⚙️</button>
      </div>
    </header>

    <main class="main-content" id="tab-container"></main>

    ${cartQty > 0 && ctx.ui.tab === 'SELL' ? `
      <button class="checkout-bar" id="floating-checkout">
        <div class="checkout-bar-left">
          <strong>${cartQty} item(s)</strong>
          <span>Tap to checkout →</span>
        </div>
        <div class="checkout-bar-total">${money(total, st.currency)}</div>
      </button>` : ''}

    <nav class="bottom-nav">
      ${[
        ['HOME', '🏠', t.home],
        ['SELL', '🛒', t.sell],
        ['STOCK', '📦', t.stock],
        ['COUNT', '✅', t.count],
        ['CASH', '💳', t.cash],
      ].map(([key, icon, lbl]) => `
        <button class="nav-item ${ctx.ui.tab === key ? 'active' : ''}" data-nav="${key}">
          <span class="nav-icon">${icon}</span>
          <span>${esc(lbl)}</span>
        </button>`).join('')}
    </nav>
  `;

  app.querySelector('#hd-lang').addEventListener('click', () => {
    const nextLang = LANG_ORDER[(LANG_ORDER.indexOf(st.lang) + 1) % LANG_ORDER.length];
    ctx.commit((prev) => ({ ...prev, lang: nextLang }));
  });
  app.querySelector('#hd-mode').addEventListener('click', () => {
    if (st.sellerMode) {
      openPinModal('Enter 4-digit PIN to switch to Owner mode', () => {
        ctx.commit((prev) => ({ ...prev, sellerMode: false }));
      });
    } else {
      ctx.commit((prev) => ({ ...prev, sellerMode: true }));
    }
  });
  app.querySelector('#hd-settings').addEventListener('click', () => ctx.requireOwner('open Settings', openSettingsModal));
  app.querySelector('#floating-checkout')?.addEventListener('click', openCheckoutModal);
  app.querySelectorAll('[data-nav]').forEach((b) => b.addEventListener('click', () => {
    ctx.ui.tab = b.dataset.nav;
    render();
    window.scrollTo({ top: 0, behavior: 'instant' });
  }));

  const tabContainer = app.querySelector('#tab-container');
  if (ctx.ui.tab === 'HOME') renderHomeTab(tabContainer);
  else if (ctx.ui.tab === 'SELL') renderSellTab(tabContainer);
  else if (ctx.ui.tab === 'STOCK') renderStockTab(tabContainer, ctx);
  else if (ctx.ui.tab === 'COUNT') renderCountTab(tabContainer, ctx);
  else renderCashTab(tabContainer, ctx);

  if (restoreId) {
    const nextInp = document.getElementById(restoreId);
    if (nextInp) {
      nextInp.focus();
      if (restoreStart != null && restoreEnd != null) {
        try { nextInp.setSelectionRange(restoreStart, restoreEnd); } catch (_) {}
      }
    }
  }
}

async function bootFirebase() {
  const cfg = getFirebaseConfig();
  if (!isFirebaseConfigured(cfg)) {
    ctx.authReady = true;
    render();
    return;
  }
  await sync.init(cfg);
  sync.watchAuth(async (user) => {
    ctx.user = user || null;
    ctx.authReady = true;
    if (!user) {
      sync.stopListeners();
      render();
      return;
    }
    ctx.syncStatus = 'syncing';
    render();
    try {
      await sync.ensureProfile(user.uid);
      sync.subscribeAppState(user.uid, (nextState) => {
        ctx.state = nextState;
        ctx.syncStatus = 'synced';
        ctx.syncError = '';
        ctx.lastSyncedTime = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
        render();
      }, (err) => {
        ctx.syncStatus = 'error';
        ctx.syncError = err?.message || 'Permission denied';
        ctx.toast(ctx.syncError, true);
        render();
      });
    } catch (err) {
      ctx.syncStatus = 'error';
      ctx.syncError = err?.message || 'Could not load shop';
      ctx.toast(ctx.syncError, true);
      render();
    }
  });
}

bootFirebase().catch((err) => {
  ctx.toast(err?.message || 'Startup error', true);
  render();
});
