// StockPulse NG — Stock, Count & Cash tabs + management modals
import {
  esc, money, secret, formatQty, photoDataUrl, isExpiring, getSlowMovingStock, getTillNumbers,
  RECONCILIATION_REASONS, buildRecCsv, buildTaxCsv, buildOgaSummary, buildCatalogMessage,
  downloadTextFile, parseBulkCsv, compressFileToRawBase64, findSkuByCode, normalizeBarcode,
  nowStr, todayStr, waUrl,
} from './utils.js';
import { openBarcodeScanner, openCameraPhotoCapture } from './scanner.js';

function openModal(html, onBind) {
  const root = document.getElementById('modal-root');
  const backdrop = document.createElement('div');
  backdrop.className = 'modal-backdrop';
  backdrop.innerHTML = `<div class="modal-sheet">${html}</div>`;
  root.appendChild(backdrop);
  const close = () => backdrop.remove();
  backdrop.addEventListener('click', (e) => { if (e.target === backdrop) close(); });
  backdrop.querySelectorAll('[data-close]').forEach((b) => b.addEventListener('click', close));
  if (onBind) onBind(backdrop, close);
  return { close, el: backdrop };
}

export function openSkuModal(ctx, editSku = null, prefillBarcode = '') {
  const st = ctx.getState();
  const isEdit = Boolean(editSku);
  let currentPhoto = editSku?.photoBase64 || '';

  const html = `
    <div class="modal-header">
      <h3>${isEdit ? 'Edit Product' : 'Add Product / SKU'}</h3>
      <button class="icon-btn" data-close aria-label="Close">✕</button>
    </div>
    <div class="modal-body">
      <div class="card" style="padding:11px;margin-bottom:12px;">
        <div class="photo-preview-wrap" id="sku-photo-preview">
          ${currentPhoto
            ? `<img src="${photoDataUrl(currentPhoto)}" class="photo-preview-img" alt="Product" />`
            : `<div class="list-row-thumb-empty" style="width:72px;height:72px;font-size:26px;">📦</div>`}
          <div style="flex:1;min-width:0;">
            <div class="fw-bold" style="font-size:13px;">Product Photo (Optional)</div>
            <div class="text-muted" style="font-size:11.5px;">Syncs with Android Sell tiles (auto-compressed).</div>
            ${currentPhoto ? `<button type="button" class="btn btn-danger btn-sm" id="sku-photo-clear" style="margin-top:6px;">Remove Photo</button>` : ''}
          </div>
        </div>
        <div class="form-grid-2">
          <button type="button" class="btn btn-primary btn-sm" id="sku-take-photo">📷 Take Photo</button>
          <button type="button" class="btn btn-secondary btn-sm" id="sku-pick-gallery">🖼️ Gallery</button>
          <input type="file" id="sku-gallery-input" accept="image/*" class="hidden" />
        </div>
      </div>

      <div class="form-grid-2">
        <div class="field">
          <label>SKU Code *</label>
          <input id="sf-code" value="${esc(editSku?.skuCode || `SKU-${String(st.nextId).padStart(3, '0')}`)}" ${isEdit ? 'readonly' : ''} />
        </div>
        <div class="field">
          <label>Barcode</label>
          <div style="display:flex;gap:5px;">
            <input id="sf-barcode" value="${esc(editSku?.barcode || prefillBarcode)}" placeholder="Scan or type" />
            <button type="button" class="scan-btn" id="sf-scan-bc" style="min-width:44px;padding:0 10px;">📷</button>
          </div>
        </div>
      </div>

      <div class="field">
        <label>Product Name *</label>
        <input id="sf-name" value="${esc(editSku?.name || '')}" placeholder="e.g. Peak Milk 170g" />
      </div>

      <div class="form-grid-2">
        <div class="field">
          <label>Category</label>
          <input id="sf-cat" value="${esc(editSku?.category || 'General')}" />
        </div>
        <div class="field">
          <label>Shelf / Location</label>
          <input id="sf-shelf" value="${esc(editSku?.shelf || '')}" placeholder="Aisle 2" />
        </div>
      </div>

      <div class="form-grid-3">
        <div class="field"><label>Base Unit *</label><input id="sf-unit" value="${esc(editSku?.unit || 'pcs')}" /></div>
        <div class="field"><label>Carton Name</label><input id="sf-bulkunit" value="${esc(editSku?.bulkUnit || 'carton')}" /></div>
        <div class="field"><label>Units/Ctn</label><input id="sf-pack" type="number" min="1" value="${esc(editSku?.packSize ?? 1)}" /></div>
      </div>

      <div class="form-grid-2">
        <div class="field"><label>Unit Cost (${esc(st.currency)})</label><input id="sf-cost" type="number" step="0.01" min="0" value="${esc(editSku?.costPrice ?? 0)}" /></div>
        <div class="field"><label>Unit Price (${esc(st.currency)}) *</label><input id="sf-sell" type="number" step="0.01" min="0" value="${esc(editSku?.sellingPrice ?? 0)}" /></div>
      </div>

      <div class="form-grid-3">
        <div class="field"><label>Wholesale</label><input id="sf-whs" type="number" step="0.01" min="0" value="${esc(editSku?.wholesalePrice ?? 0)}" /></div>
        <div class="field"><label>VIP Price</label><input id="sf-vip" type="number" step="0.01" min="0" value="${esc(editSku?.vipPrice ?? 0)}" /></div>
        <div class="field"><label>Last Price</label><input id="sf-min" type="number" step="0.01" min="0" value="${esc(editSku?.minPrice ?? 0)}" /></div>
      </div>

      <div class="form-grid-3">
        <div class="field"><label>Ctn Price</label><input id="sf-bulkp" type="number" step="0.01" min="0" value="${esc(editSku?.bulkPrice ?? 0)}" /></div>
        <div class="field"><label>Reorder At</label><input id="sf-reorder" type="number" min="0" value="${esc(editSku?.reorderLevel ?? 5)}" /></div>
        <div class="field">
          <label>${isEdit ? 'Stock Qty (Audited)' : 'Opening Qty'}</label>
          <input id="sf-qty" type="number" min="0" value="${esc(editSku?.currentQty ?? 0)}" />
        </div>
      </div>

      <div class="field"><label>Expiry Date (YYYY-MM-DD)</label><input id="sf-exp" type="date" value="${esc(editSku?.expiryDate || '')}" /></div>

      <label class="checkbox-row"><input type="checkbox" id="sf-tax" ${editSku?.taxable ? 'checked' : ''} /> Taxable (VAT)</label>
      <label class="checkbox-row"><input type="checkbox" id="sf-empty" ${editSku?.hasEmpty ? 'checked' : ''} /> Track Empty Crate / Cylinder / Jar Return</label>
      <label class="checkbox-row"><input type="checkbox" id="sf-serial" ${editSku?.trackSerial ? 'checked' : ''} /> Track IMEI / Serial Numbers</label>
    </div>
    <div class="modal-footer">
      <button class="btn btn-secondary" data-close>Cancel</button>
      <button class="btn btn-primary" id="sf-save">${isEdit ? 'Save Changes' : 'Save Product'}</button>
    </div>
  `;

  openModal(html, (el, close) => {
    const refreshPhoto = () => {
      const box = el.querySelector('#sku-photo-preview');
      box.innerHTML = `
        ${currentPhoto
          ? `<img src="${photoDataUrl(currentPhoto)}" class="photo-preview-img" alt="Product" />`
          : `<div class="list-row-thumb-empty" style="width:72px;height:72px;font-size:26px;">📦</div>`}
        <div style="flex:1;min-width:0;">
          <div class="fw-bold" style="font-size:13px;">Product Photo (Optional)</div>
          <div class="text-muted" style="font-size:11.5px;">Syncs with Android Sell tiles (auto-compressed).</div>
          ${currentPhoto ? `<button type="button" class="btn btn-danger btn-sm" id="sku-photo-clear" style="margin-top:6px;">Remove Photo</button>` : ''}
        </div>
      `;
      const clr = box.querySelector('#sku-photo-clear');
      if (clr) clr.addEventListener('click', () => { currentPhoto = ''; refreshPhoto(); });
    };

    const initClr = el.querySelector('#sku-photo-clear');
    if (initClr) initClr.addEventListener('click', () => { currentPhoto = ''; refreshPhoto(); });

    el.querySelector('#sku-take-photo').addEventListener('click', () => {
      openCameraPhotoCapture({
        onCaptured: (raw) => { currentPhoto = raw; refreshPhoto(); ctx.toast('Photo captured'); },
      });
    });

    const gInput = el.querySelector('#sku-gallery-input');
    el.querySelector('#sku-pick-gallery').addEventListener('click', () => gInput.click());
    gInput.addEventListener('change', async () => {
      const file = gInput.files?.[0];
      if (!file) return;
      try {
        const raw = await compressFileToRawBase64(file);
        if (!raw) { ctx.toast('Image too large — try another photo', true); return; }
        currentPhoto = raw;
        refreshPhoto();
        ctx.toast('Photo attached');
      } catch (_) {
        ctx.toast('Could not load image', true);
      }
    });

    el.querySelector('#sf-scan-bc').addEventListener('click', () => {
      openBarcodeScanner({
        title: 'Scan Product Barcode',
        onScan: (code) => { el.querySelector('#sf-barcode').value = code; },
      });
    });

    el.querySelector('#sf-save').addEventListener('click', () => {
      const name = el.querySelector('#sf-name').value.trim();
      if (!name) { ctx.toast('Product name is required', true); return; }
      const barcode = el.querySelector('#sf-barcode').value.trim();
      const normBc = normalizeBarcode(barcode);
      const curState = ctx.getState();
      if (normBc && curState.skus.some((s) => s.id !== editSku?.id && normalizeBarcode(s.barcode) === normBc)) {
        ctx.toast('Another product already uses this barcode', true);
        return;
      }

      const qtyVal = Math.max(0, Math.floor(Number(el.querySelector('#sf-qty').value) || 0));
      const data = {
        skuCode: el.querySelector('#sf-code').value.trim() || `SKU-${curState.nextId}`,
        barcode,
        name,
        category: el.querySelector('#sf-cat').value.trim() || 'General',
        shelf: el.querySelector('#sf-shelf').value.trim(),
        unit: el.querySelector('#sf-unit').value.trim() || 'pcs',
        bulkUnit: el.querySelector('#sf-bulkunit').value.trim() || 'carton',
        packSize: Math.max(1, Math.floor(Number(el.querySelector('#sf-pack').value) || 1)),
        costPrice: Math.max(0, Number(el.querySelector('#sf-cost').value) || 0),
        sellingPrice: Math.max(0, Number(el.querySelector('#sf-sell').value) || 0),
        wholesalePrice: Math.max(0, Number(el.querySelector('#sf-whs').value) || 0),
        vipPrice: Math.max(0, Number(el.querySelector('#sf-vip').value) || 0),
        minPrice: Math.max(0, Number(el.querySelector('#sf-min').value) || 0),
        bulkPrice: Math.max(0, Number(el.querySelector('#sf-bulkp').value) || 0),
        reorderLevel: Math.max(0, Math.floor(Number(el.querySelector('#sf-reorder').value) || 0)),
        expiryDate: el.querySelector('#sf-exp').value.trim(),
        taxable: el.querySelector('#sf-tax').checked,
        hasEmpty: el.querySelector('#sf-empty').checked,
        trackSerial: el.querySelector('#sf-serial').checked,
        currentQty: qtyVal,
        photoBase64: currentPhoto,
      };

      ctx.commit((prev) => {
        let nextId = prev.nextId;
        const ts = nowStr();
        const ledger = [...prev.ledger];
        if (!isEdit) {
          const newId = nextId++;
          const newSku = { ...data, id: newId, localId: newId, serials: [] };
          if (qtyVal > 0) {
            const lid = nextId++;
            ledger.unshift({
              id: lid, localId: lid, skuId: newId, skuCode: newSku.skuCode, skuName: newSku.name,
              movementType: 'OPENING', qtyBefore: 0, qtyChange: qtyVal, qtyAfter: qtyVal,
              unitCost: newSku.costPrice, ref: 'NEW_SKU', reason: 'Opening stock', createdAt: ts, createdAtStr: ts,
            });
          }
          return { ...prev, nextId, skus: [...prev.skus, newSku], ledger };
        }
        const diff = qtyVal - editSku.currentQty;
        const skus = prev.skus.map((s) => s.id === editSku.id ? { ...s, ...data, id: s.id, localId: s.id, skuCode: s.skuCode } : s);
        if (diff !== 0) {
          const lid = nextId++;
          ledger.unshift({
            id: lid, localId: lid, skuId: editSku.id, skuCode: editSku.skuCode, skuName: data.name,
            movementType: 'MANUAL_EDIT', qtyBefore: editSku.currentQty, qtyChange: diff, qtyAfter: qtyVal,
            unitCost: data.costPrice, ref: 'SKU_EDIT', reason: 'Direct qty edit', createdAt: ts, createdAtStr: ts,
          });
        }
        return { ...prev, nextId, skus, ledger };
      });
      close();
      ctx.toast(isEdit ? 'Product updated' : 'Product added');
    });
  });
}

function openAdjustStockModal(ctx, sku, mode = 'RESTOCK') {
  const st = ctx.getState();
  const isRestock = mode === 'RESTOCK';
  const html = `
    <div class="modal-header">
      <h3>${isRestock ? 'Restock' : 'Record Damage / Loss'}: ${esc(sku.name)}</h3>
      <button class="icon-btn" data-close>✕</button>
    </div>
    <div class="modal-body">
      <p class="text-muted" style="font-size:13px;margin-top:0;">Current Stock: <strong class="text-mint">${esc(formatQty(sku))}</strong></p>
      <div class="form-grid-2">
        <div class="field"><label>Quantity (${esc(sku.unit)})</label><input id="adj-qty" type="number" min="1" value="1" /></div>
        ${isRestock ? `<div class="field"><label>New Unit Cost (${esc(st.currency)})</label><input id="adj-cost" type="number" step="0.01" min="0" value="${esc(sku.costPrice)}" /></div>` : ''}
      </div>
      ${isRestock && st.suppliers.length ? `
        <div class="field">
          <label>Supplier (optional — adds to supplier balance)</label>
          <select id="adj-supp">
            <option value="0">— Cash / No credit —</option>
            ${st.suppliers.map((sp) => `<option value="${sp.id}">${esc(sp.name)}</option>`).join('')}
          </select>
        </div>` : ''}
      <div class="field"><label>Reason / Note</label><input id="adj-reason" value="${isRestock ? 'Delivery restock' : 'Damaged / Expired'}" /></div>
    </div>
    <div class="modal-footer">
      <button class="btn btn-secondary" data-close>Cancel</button>
      <button class="btn ${isRestock ? 'btn-primary' : 'btn-danger'}" id="adj-save">Confirm</button>
    </div>
  `;
  openModal(html, (el, close) => {
    el.querySelector('#adj-save').addEventListener('click', () => {
      const qty = Math.max(1, Math.floor(Number(el.querySelector('#adj-qty').value) || 0));
      const cost = isRestock ? Math.max(0, Number(el.querySelector('#adj-cost').value) || sku.costPrice) : sku.costPrice;
      const suppId = isRestock ? Number(el.querySelector('#adj-supp')?.value || 0) : 0;
      const reason = el.querySelector('#adj-reason').value.trim() || (isRestock ? 'Restock' : 'Damage');
      ctx.commit((prev) => {
        let nextId = prev.nextId;
        const ts = nowStr();
        const delta = isRestock ? qty : -qty;
        const after = Math.max(0, sku.currentQty + delta);
        const skus = prev.skus.map((s) => s.id === sku.id ? { ...s, currentQty: after, costPrice: isRestock ? cost : s.costPrice } : s);
        const suppliers = suppId > 0
          ? prev.suppliers.map((sp) => sp.id === suppId ? { ...sp, balance: (Number(sp.balance) || 0) + qty * cost } : sp)
          : prev.suppliers;
        const lid = nextId++;
        const ledger = [{
          id: lid, localId: lid, skuId: sku.id, skuCode: sku.skuCode, skuName: sku.name,
          movementType: isRestock ? 'RESTOCK' : 'DAMAGE',
          qtyBefore: sku.currentQty, qtyChange: after - sku.currentQty, qtyAfter: after,
          unitCost: cost, amount: qty * cost, ref: isRestock ? 'RESTOCK' : 'DAMAGE',
          reason, createdAt: ts, createdAtStr: ts,
        }, ...prev.ledger];
        return { ...prev, nextId, skus, suppliers, ledger };
      });
      close();
      ctx.toast(isRestock ? `Added +${qty} ${sku.unit}` : `Recorded -${qty} ${sku.unit}`);
    });
  });
}

function openBulkCsvModal(ctx) {
  const html = `
    <div class="modal-header">
      <h3>Bulk Paste CSV</h3>
      <button class="icon-btn" data-close>✕</button>
    </div>
    <div class="modal-body">
      <p class="text-muted" style="font-size:12.5px;margin-top:0;">
        One product per line:<br/><code>Name, Category, Cost, Selling, Qty, Unit, Barcode, PackSize, CartonPrice</code>
      </p>
      <textarea id="bulk-csv-text" rows="8" placeholder="Peak Milk 170g, Groceries, 620, 750, 24, tin, 6151100001, 24, 17000&#10;Indomie Onion 70g, Groceries, 220, 280, 40, pack, 6151100002, 40, 10400"></textarea>
    </div>
    <div class="modal-footer">
      <button class="btn btn-secondary" data-close>Cancel</button>
      <button class="btn btn-primary" id="bulk-import-go">Import Items</button>
    </div>
  `;
  openModal(html, (el, close) => {
    el.querySelector('#bulk-import-go').addEventListener('click', () => {
      const items = parseBulkCsv(el.querySelector('#bulk-csv-text').value);
      if (!items.length) { ctx.toast('No valid CSV rows found', true); return; }
      ctx.commit((prev) => {
        let nextId = prev.nextId;
        const ts = nowStr();
        const skus = [...prev.skus];
        const ledger = [...prev.ledger];
        for (const row of items) {
          const id = nextId++;
          const sku = {
            id, localId: id, skuCode: `SKU-${String(id).padStart(3, '0')}`,
            barcode: row.barcode, name: row.name, category: row.category, shelf: '',
            unit: row.unit, bulkUnit: 'carton', packSize: row.packSize,
            costPrice: row.costPrice, sellingPrice: row.sellingPrice,
            wholesalePrice: 0, vipPrice: 0, minPrice: 0, bulkPrice: row.bulkPrice,
            reorderLevel: 5, expiryDate: '', taxable: false, hasEmpty: false, trackSerial: false,
            serials: [], currentQty: row.qty, photoBase64: '',
          };
          skus.push(sku);
          if (row.qty > 0) {
            const lid = nextId++;
            ledger.unshift({
              id: lid, localId: lid, skuId: id, skuCode: sku.skuCode, skuName: sku.name,
              movementType: 'BULK_IMPORT', qtyBefore: 0, qtyChange: row.qty, qtyAfter: row.qty,
              unitCost: row.costPrice, ref: 'CSV', reason: 'Bulk CSV import', createdAt: ts, createdAtStr: ts,
            });
          }
        }
        return { ...prev, nextId, skus, ledger };
      });
      close();
      ctx.toast(`Imported ${items.length} products`);
    });
  });
}

function openMarketRunModal(ctx) {
  const st = ctx.getState();
  const low = st.skus.filter((s) => s.currentQty <= s.reorderLevel);
  const text = `*${st.shopName} - MARKET RUN (${todayStr()})*\n` + (
    low.length
      ? low.map((s) => `- ${s.name}: ${s.currentQty}/${s.reorderLevel} ${s.unit}`).join('\n')
      : 'All stock is above reorder level.'
  );
  openModal(`
    <div class="modal-header"><h3>🛒 Market Run List</h3><button class="icon-btn" data-close>✕</button></div>
    <div class="modal-body">
      ${low.length
        ? low.map((s) => `<div class="list-row"><div class="list-row-body"><div class="list-row-title">${esc(s.name)}</div><div class="list-row-sub">Left: ${s.currentQty} ${esc(s.unit)} • Reorder at: ${s.reorderLevel}</div></div><span class="badge badge-low">LOW</span></div>`).join('')
        : `<div class="empty-state"><div class="emoji">✅</div><div>All stock healthy!</div></div>`}
    </div>
    <div class="modal-footer">
      <button class="btn btn-secondary" id="mr-copy">Copy</button>
      <a class="btn btn-wa" style="text-decoration:none;" target="_blank" rel="noopener" href="${waUrl(st.ownerPhone, text)}">WhatsApp</a>
    </div>
  `, (el) => {
    el.querySelector('#mr-copy').addEventListener('click', () => {
      navigator.clipboard?.writeText(text).then(() => ctx.toast('Copied Market Run list'));
    });
  });
}

// ---------- STOCK TAB ----------
export function renderStockTab(container, ctx) {
  const st = ctx.getState();
  const ui = ctx.ui;
  const cats = ['All', ...Array.from(new Set(st.skus.map((s) => s.category || 'General')))];
  const q = (ui.skuSearch || '').trim().toLowerCase();

  const slowDays = Math.max(1, Number(localStorage.getItem('sp_slow_days')) || 14);
  const slowIds = new Set(getSlowMovingStock(st, slowDays).map((x) => x.sku.id));

  const filtered = st.skus.filter((s) => {
    if (ui.skuCategory !== 'All' && s.category !== ui.skuCategory) return false;
    if (ui.skuAlert === 'LOW' && !(s.currentQty > 0 && s.currentQty <= s.reorderLevel)) return false;
    if (ui.skuAlert === 'OUT' && s.currentQty > 0) return false;
    if (ui.skuAlert === 'SLOW' && !slowIds.has(s.id)) return false;
    if (ui.skuAlert === 'EXP' && !isExpiring(s.expiryDate)) return false;
    if (q) {
      return `${s.name} ${s.skuCode} ${s.barcode} ${s.category}`.toLowerCase().includes(q);
    }
    return true;
  });

  container.innerHTML = `
    <div class="search-bar">
      <input id="stk-search" value="${esc(ui.skuSearch)}" placeholder="Search product, SKU, barcode..." />
      <button class="scan-btn" id="stk-scan">📷 Scan</button>
    </div>

    <div class="gap-6" style="margin-bottom:10px;">
      <button class="btn btn-primary btn-sm" id="stk-add">＋ Add Product</button>
      <button class="btn btn-secondary btn-sm" id="stk-bulk">📋 Bulk CSV</button>
      <button class="btn btn-secondary btn-sm" id="stk-market">🛒 Market Run</button>
    </div>

    <div class="chip-row">
      ${['ALL', 'LOW', 'OUT', 'SLOW', 'EXP'].map((a) => `<button class="chip ${ui.skuAlert === a ? 'active' : ''}" data-alert="${a}">${a === 'ALL' ? 'All' : a === 'LOW' ? 'Low' : a === 'OUT' ? 'Out' : a === 'SLOW' ? `Not Sold (${slowDays}d+)` : 'Expiring'}</button>`).join('')}
    </div>
    <div class="chip-row">
      ${cats.map((c) => `<button class="chip ${ui.skuCategory === c ? 'active' : ''}" data-cat="${esc(c)}">${esc(c)}</button>`).join('')}
    </div>

    <div class="card" style="padding:4px 12px;">
      ${filtered.length ? filtered.map((s) => {
        const exp = isExpiring(s.expiryDate);
        return `
        <div class="list-row">
          ${s.photoBase64
            ? `<img src="${photoDataUrl(s.photoBase64)}" class="list-row-thumb" alt="" />`
            : `<div class="list-row-thumb-empty">📦</div>`}
          <div class="list-row-body">
            <div class="list-row-title">${esc(s.name)}</div>
            <div class="list-row-sub">
              ${esc(s.skuCode)} • ${esc(formatQty(s))}<br/>
              Sell: <strong class="text-mint">${money(s.sellingPrice, st.currency)}</strong>
              ${st.sellerMode ? '' : ` • Cost: ${money(s.costPrice, st.currency)}`}
              ${exp ? ` <span class="badge ${exp === 'EXPIRED' ? 'badge-out' : 'badge-low'}">${exp}</span>` : ''}
            </div>
            <div class="gap-6" style="margin-top:6px;">
              <button class="btn btn-secondary btn-sm" data-edit="${s.id}">Edit</button>
              <button class="btn btn-primary btn-sm" data-restock="${s.id}">+Restock</button>
              <button class="btn btn-danger btn-sm" data-damage="${s.id}">Damage</button>
            </div>
          </div>
        </div>`;
      }).join('') : `<div class="empty-state"><div class="emoji">📦</div><div>No products match. Tap <strong>Add Product</strong> to begin.</div></div>`}
    </div>
  `;

  container.querySelector('#stk-search').addEventListener('input', (e) => {
    ui.skuSearch = e.target.value;
    ctx.render();
  });
  container.querySelector('#stk-scan').addEventListener('click', () => {
    openBarcodeScanner({
      title: 'Find or Add by Barcode',
      onScan: (code) => {
        const m = findSkuByCode(ctx.getState().skus, code);
        if (m) ctx.requireOwner('edit product', () => openSkuModal(ctx, m));
        else ctx.requireOwner('add product', () => openSkuModal(ctx, null, code));
      },
    });
  });
  container.querySelector('#stk-add').addEventListener('click', () => ctx.requireOwner('add products', () => openSkuModal(ctx)));
  container.querySelector('#stk-bulk').addEventListener('click', () => ctx.requireOwner('import CSV', () => openBulkCsvModal(ctx)));
  container.querySelector('#stk-market').addEventListener('click', () => openMarketRunModal(ctx));

  container.querySelectorAll('[data-alert]').forEach((b) => b.addEventListener('click', () => { ui.skuAlert = b.dataset.alert; ctx.render(); }));
  container.querySelectorAll('[data-cat]').forEach((b) => b.addEventListener('click', () => { ui.skuCategory = b.dataset.cat; ctx.render(); }));
  container.querySelectorAll('[data-edit]').forEach((b) => b.addEventListener('click', () => {
    const s = st.skus.find((x) => x.id === Number(b.dataset.edit));
    if (s) ctx.requireOwner('edit product', () => openSkuModal(ctx, s));
  }));
  container.querySelectorAll('[data-restock]').forEach((b) => b.addEventListener('click', () => {
    const s = st.skus.find((x) => x.id === Number(b.dataset.restock));
    if (s) ctx.requireOwner('restock', () => openAdjustStockModal(ctx, s, 'RESTOCK'));
  }));
  container.querySelectorAll('[data-damage]').forEach((b) => b.addEventListener('click', () => {
    const s = st.skus.find((x) => x.id === Number(b.dataset.damage));
    if (s) ctx.requireOwner('record damage', () => openAdjustStockModal(ctx, s, 'DAMAGE'));
  }));
}

// ---------- COUNT TAB ----------
export function renderCountTab(container, ctx) {
  const st = ctx.getState();
  const ui = ctx.ui;
  const active = st.stockTakes.find((x) => x.id === st.activeStockTakeId) || st.stockTakes[0] || null;

  container.innerHTML = `
    <div class="segmented">
      <button class="${ui.countSub === 'COUNT' ? 'active' : ''}" data-csub="COUNT">${esc(ctx.t.stTake)}</button>
      <button class="${ui.countSub === 'RECON' ? 'active' : ''}" data-csub="RECON">${esc(ctx.t.recon)}</button>
      <button class="${ui.countSub === 'LEDGER' ? 'active' : ''}" data-csub="LEDGER">${esc(ctx.t.ledger)}</button>
    </div>
    <div id="count-sub-body"></div>
  `;

  container.querySelectorAll('[data-csub]').forEach((b) => b.addEventListener('click', () => { ui.countSub = b.dataset.csub; ctx.render(); }));
  const body = container.querySelector('#count-sub-body');

  if (ui.countSub === 'COUNT') {
    body.innerHTML = `
      <div class="card">
        <div class="flex-between" style="flex-wrap:wrap;">
          <div>
            <div class="fw-bold">${active ? esc(active.title) : 'No Stock Take Session'}</div>
            <div class="text-muted" style="font-size:12px;">${active ? `${esc(active.refCode)} • ${esc(active.status)} • ${active.items.length} items` : 'Start a count session to scan shelves.'}</div>
          </div>
          <div class="gap-6">
            ${active && active.status !== 'RECONCILED' ? `<button class="btn btn-primary btn-sm" id="ct-scan-plus">📷 Scan +1</button>` : ''}
            <button class="btn btn-secondary btn-sm" id="ct-new">＋ New Count</button>
          </div>
        </div>
      </div>

      ${active ? `
        <div class="card" style="padding:4px 12px;">
          ${active.items.map((it, idx) => `
            <div class="list-row">
              <div class="list-row-body">
                <div class="list-row-title">${esc(it.name)}</div>
                <div class="list-row-sub">${esc(it.skuCode)} • System: <strong>${it.systemQty}</strong> ${esc(it.unit)}</div>
              </div>
              <input type="number" min="0" class="ct-qty-inp" data-idx="${idx}" value="${it.countedQty ?? ''}" placeholder="Count"
                style="width:86px;min-height:42px;text-align:center;" ${active.status === 'RECONCILED' ? 'disabled' : ''} />
            </div>`).join('')}
        </div>` : `<div class="empty-state"><div class="emoji">📋</div><div>Tap <strong>New Count</strong> to start stock taking.</div></div>`}
    `;

    body.querySelector('#ct-new')?.addEventListener('click', () => {
      if (!st.skus.length) { ctx.toast('Add products first', true); return; }
      ctx.commit((prev) => {
        const nextId = prev.nextId + 1;
        const id = prev.nextId;
        const session = {
          id, localId: id, refCode: `ST-${id}`, title: `Shelf Count ${todayStr()}`,
          scope: 'All', status: 'DRAFT', createdAt: nowStr(), createdAtStr: nowStr(),
          items: prev.skus.map((s) => ({
            skuId: s.id, skuCode: s.skuCode, barcode: s.barcode, name: s.name,
            unit: s.unit, unitCost: s.costPrice, systemQty: s.currentQty,
            countedQty: null, reasonCode: '', recSysQty: null,
          })),
        };
        return { ...prev, nextId, activeStockTakeId: id, stockTakes: [session, ...prev.stockTakes] };
      });
      ctx.toast('Stock take session started');
    });

    body.querySelector('#ct-scan-plus')?.addEventListener('click', () => {
      if (!active) return;
      openBarcodeScanner({
        title: 'Scan +1 to Count',
        continuous: true,
        onScan: (code) => {
          const match = findSkuByCode(ctx.getState().skus, code);
          if (!match) { ctx.toast(`Not found: ${code}`, true); return; }
          ctx.commit((prev) => ({
            ...prev,
            stockTakes: prev.stockTakes.map((s) => {
              if (s.id !== active.id) return s;
              return {
                ...s,
                status: 'COUNTED',
                items: s.items.map((it) => it.skuId === match.id
                  ? { ...it, countedQty: (it.countedQty ?? 0) + 1 }
                  : it),
              };
            }),
          }));
          ctx.toast(`+1 ${match.name}`);
        },
      });
    });

    body.querySelectorAll('.ct-qty-inp').forEach((inp) => {
      inp.addEventListener('change', () => {
        const idx = Number(inp.dataset.idx);
        const raw = inp.value.trim();
        const val = raw === '' ? null : Math.max(0, Math.floor(Number(raw) || 0));
        ctx.commit((prev) => ({
          ...prev,
          stockTakes: prev.stockTakes.map((s) => {
            if (s.id !== active.id) return s;
            const items = s.items.map((it, i) => i === idx ? { ...it, countedQty: val } : it);
            return { ...s, status: 'COUNTED', items };
          }),
        }));
      });
    });
  } else if (ui.countSub === 'RECON') {
    if (!active) {
      body.innerHTML = `<div class="empty-state"><div class="emoji">⚖️</div><div>No stock take session to reconcile.</div></div>`;
      return;
    }
    let totalImpact = 0;
    const rows = active.items.map((it, idx) => {
      const base = active.status === 'RECONCILED' && it.recSysQty != null ? it.recSysQty : it.systemQty;
      const diff = it.countedQty != null ? it.countedQty - base : null;
      const impact = diff != null ? diff * (Number(it.unitCost) || 0) : 0;
      totalImpact += impact;
      const badge = diff == null ? `<span class="badge badge-neutral">PENDING</span>`
        : diff === 0 ? `<span class="badge badge-ok">OK</span>`
        : diff < 0 ? `<span class="badge badge-out">SHORT ${diff}</span>`
        : `<span class="badge badge-blue">OVER +${diff}</span>`;
      return `
        <tr>
          <td><strong>${esc(it.name)}</strong><br/><span class="text-muted">${esc(it.skuCode)}</span></td>
          <td>${base}</td>
          <td>${it.countedQty ?? '—'}</td>
          <td>${badge}</td>
          <td>${st.sellerMode ? '••••' : money(impact, st.currency)}</td>
          <td>
            <select class="rc-reason" data-idx="${idx}" style="min-height:36px;padding:4px;font-size:12px;" ${active.status === 'RECONCILED' ? 'disabled' : ''}>
              ${RECONCILIATION_REASONS.map((r) => `<option value="${esc(r)}" ${it.reasonCode === r ? 'selected' : ''}>${esc(r || 'Select reason')}</option>`).join('')}
            </select>
          </td>
        </tr>`;
    }).join('');

    body.innerHTML = `
      <div class="card">
        <div class="flex-between" style="flex-wrap:wrap;">
          <div>
            <div class="fw-bold">${esc(active.refCode)} — ${esc(active.status)}</div>
            <div class="text-muted" style="font-size:12.5px;">Net Cost Impact: <strong class="${totalImpact < 0 ? 'text-red' : 'text-mint'}">${secret(totalImpact, st.currency, st.sellerMode)}</strong></div>
          </div>
          <div class="gap-6">
            <button class="btn btn-secondary btn-sm" id="rc-csv">Export CSV</button>
            ${active.status !== 'RECONCILED' ? `<button class="btn btn-primary btn-sm" id="rc-apply">Reconcile Stock</button>` : ''}
          </div>
        </div>
      </div>
      <div class="table-wrap">
        <table>
          <thead><tr><th>Item</th><th>Sys</th><th>Cnt</th><th>Var</th><th>Cost</th><th>Reason</th></tr></thead>
          <tbody>${rows}</tbody>
        </table>
      </div>
    `;

    body.querySelector('#rc-csv').addEventListener('click', () => {
      downloadTextFile(`${active.refCode}-reconciliation.csv`, buildRecCsv(active));
      ctx.toast('Exported CSV');
    });
    body.querySelectorAll('.rc-reason').forEach((sel) => {
      sel.addEventListener('change', () => {
        const idx = Number(sel.dataset.idx);
        ctx.commit((prev) => ({
          ...prev,
          stockTakes: prev.stockTakes.map((s) => s.id !== active.id ? s : {
            ...s, items: s.items.map((it, i) => i === idx ? { ...it, reasonCode: sel.value } : it),
          }),
        }));
      });
    });
    body.querySelector('#rc-apply')?.addEventListener('click', () => {
      ctx.requireOwner('reconcile stock', () => {
        ctx.commit((prev) => {
          let nextId = prev.nextId;
          const ts = nowStr();
          const skus = [...prev.skus];
          const ledger = [...prev.ledger];
          const updatedSt = prev.stockTakes.map((s) => {
            if (s.id !== active.id) return s;
            const items = s.items.map((it) => {
              if (it.countedQty == null) return it;
              const sIdx = skus.findIndex((x) => x.id === it.skuId);
              if (sIdx < 0) return it;
              const before = skus[sIdx].currentQty;
              const diff = it.countedQty - before;
              if (diff !== 0) {
                skus[sIdx] = { ...skus[sIdx], currentQty: it.countedQty };
                const lid = nextId++;
                ledger.unshift({
                  id: lid, localId: lid, skuId: it.skuId, skuCode: it.skuCode, skuName: it.name,
                  movementType: 'RECONCILE', qtyBefore: before, qtyChange: diff, qtyAfter: it.countedQty,
                  unitCost: it.unitCost, ref: s.refCode, reason: it.reasonCode || 'Stock take adjustment',
                  createdAt: ts, createdAtStr: ts,
                });
              }
              return { ...it, recSysQty: before };
            });
            return { ...s, status: 'RECONCILED', items };
          });
          return { ...prev, nextId, skus, ledger, stockTakes: updatedSt };
        });
        ctx.toast('Stock reconciled & audit logged');
      });
    });
  } else {
    body.innerHTML = `
      <div class="card" style="padding:4px 12px;">
        ${st.ledger.length ? st.ledger.slice(0, 120).map((lg) => `
          <div class="list-row">
            <div class="list-row-body">
              <div class="list-row-title">${esc(lg.movementType)} ${lg.skuName ? `• ${esc(lg.skuName)}` : ''}</div>
              <div class="list-row-sub">${esc(lg.createdAt)} • ${esc(lg.ref)} ${lg.reason ? `• ${esc(lg.reason)}` : ''}</div>
            </div>
            <div class="text-right">
              ${lg.qtyChange != null ? `<span class="badge ${lg.qtyChange >= 0 ? 'badge-ok' : 'badge-out'}">${lg.qtyChange >= 0 ? '+' : ''}${lg.qtyChange}</span>` : ''}
              ${lg.amount != null ? `<div class="text-mint fw-bold" style="font-size:12.5px;">${money(lg.amount, st.currency)}</div>` : ''}
            </div>
          </div>`).join('') : `<div class="empty-state"><div class="emoji">📒</div><div>No audit entries yet.</div></div>`}
      </div>
    `;
  }
}

// ---------- CASH TAB ----------
export function renderCashTab(container, ctx) {
  const st = ctx.getState();
  const ui = ctx.ui;
  const till = getTillNumbers(st);

  container.innerHTML = `
    <div class="chip-row">
      ${[
        ['TILL', 'Till & Close'],
        ['CASHBACK', ctx.t.posCb],
        ['CUSTOMERS', ctx.t.cust],
        ['SUPPLIERS', ctx.t.supp],
        ['EXPENSES', ctx.t.exp],
        ['TAX', ctx.t.salesTax],
      ].map(([k, lbl]) => `<button class="chip ${ui.cashSub === k ? 'active' : ''}" data-ksub="${k}">${esc(lbl)}</button>`).join('')}
    </div>
    <div id="cash-sub-body"></div>
  `;

  container.querySelectorAll('[data-ksub]').forEach((b) => b.addEventListener('click', () => { ui.cashSub = b.dataset.ksub; ctx.render(); }));
  const body = container.querySelector('#cash-sub-body');

  if (ui.cashSub === 'TILL') {
    body.innerHTML = `
      <div class="card">
        <div class="card-title">Expected Till Cash <span class="text-mint">${money(till.expectedCash, st.currency)}</span></div>
        <div class="list-row"><span class="text-muted">Cash Sales</span><strong>+${money(till.cashSales, st.currency)}</strong></div>
        <div class="list-row"><span class="text-muted">Bank / POS Sales</span><strong class="text-mint">${money(till.bankSales, st.currency)}</strong></div>
        <div class="list-row"><span class="text-muted">Debt / Wallet Cash In</span><strong>+${money(till.debtCashIn, st.currency)}</strong></div>
        <div class="list-row"><span class="text-muted">POS Cashback Net</span><strong>${money(till.cbNet, st.currency)}</strong></div>
        <div class="list-row"><span class="text-muted">Till Expenses Out</span><strong class="text-red">-${money(till.expCashOut, st.currency)}</strong></div>
        <div class="list-row"><span class="text-muted">Supplier Cash Out</span><strong class="text-red">-${money(till.suppCashOut, st.currency)}</strong></div>
      </div>
      <div class="card">
        <div class="card-title">${esc(ctx.t.dayClose)}</div>
        <div class="field"><label>Actual Cash Counted (${esc(st.currency)})</label><input id="dc-counted" type="number" step="0.01" value="${till.expectedCash.toFixed(2)}" /></div>
        <button class="btn btn-primary btn-full" id="dc-save">Close Day & Save Till</button>
      </div>
      <div class="card" style="padding:4px 12px;">
        <div class="section-label" style="margin-top:8px;">Recent Day Closes</div>
        ${st.dayCloses.length ? st.dayCloses.slice(0, 10).map((d) => `
          <div class="list-row">
            <div><div class="fw-bold">${esc(d.createdAt)}</div><div class="text-muted" style="font-size:12px;">Exp: ${money(d.expected, st.currency)} • Cnt: ${money(d.counted, st.currency)}</div></div>
            <span class="badge ${d.diff === 0 ? 'badge-ok' : d.diff < 0 ? 'badge-out' : 'badge-blue'}">${money(d.diff, st.currency)}</span>
          </div>`).join('') : `<div class="text-muted" style="padding:10px 0;">No day closes yet.</div>`}
      </div>
    `;
    body.querySelector('#dc-save').addEventListener('click', () => {
      const counted = Number(body.querySelector('#dc-counted').value) || 0;
      const diff = counted - till.expectedCash;
      ctx.commit((prev) => {
        const id = prev.nextId;
        const dc = { id, localId: id, expected: till.expectedCash, counted, diff, createdAt: nowStr(), createdAtStr: nowStr() };
        return { ...prev, nextId: id + 1, dayCloses: [dc, ...prev.dayCloses] };
      });
      ctx.toast('Day closed & synced');
    });
  } else if (ui.cashSub === 'CASHBACK') {
    body.innerHTML = `
      <div class="card">
        <div class="card-title">Log POS Cashback</div>
        <div class="form-grid-3">
          <div class="field"><label>Type</label><select id="cb-type"><option value="WITHDRAWAL">Withdrawal</option><option value="DEPOSIT">Deposit</option></select></div>
          <div class="field"><label>Amount</label><input id="cb-amt" type="number" step="0.01" placeholder="5000" /></div>
          <div class="field"><label>Fee</label><input id="cb-fee" type="number" step="0.01" value="100" /></div>
        </div>
        <label class="checkbox-row"><input type="checkbox" id="cb-fee-cash" checked /> Fee paid in Cash</label>
        <button class="btn btn-primary btn-full" id="cb-save">Save Cashback</button>
      </div>
      <div class="card" style="padding:4px 12px;">
        ${st.cashback.length ? st.cashback.slice(0, 30).map((c) => `
          <div class="list-row">
            <div><div class="fw-bold">${esc(c.type)} ${money(c.amount, st.currency)}</div><div class="text-muted" style="font-size:12px;">${esc(c.createdAt)} • Fee: ${money(c.fee, st.currency)}</div></div>
            <span class="badge ${c.type === 'DEPOSIT' ? 'badge-ok' : 'badge-low'}">${c.feeInCash ? 'CASH FEE' : 'POS FEE'}</span>
          </div>`).join('') : `<div class="empty-state">No cashback entries yet.</div>`}
      </div>
    `;
    body.querySelector('#cb-save').addEventListener('click', () => {
      const amount = Math.max(0, Number(body.querySelector('#cb-amt').value) || 0);
      const fee = Math.max(0, Number(body.querySelector('#cb-fee').value) || 0);
      if (amount <= 0) { ctx.toast('Enter amount', true); return; }
      ctx.commit((prev) => {
        const id = prev.nextId;
        const cb = {
          id, localId: id, type: body.querySelector('#cb-type').value,
          amount, fee, feeInCash: body.querySelector('#cb-fee-cash').checked,
          createdAt: nowStr(), createdAtStr: nowStr(),
        };
        return { ...prev, nextId: id + 1, cashback: [cb, ...prev.cashback] };
      });
      ctx.toast('Cashback logged');
    });
  } else if (ui.cashSub === 'CUSTOMERS') {
    body.innerHTML = `
      <div class="card">
        <button class="btn btn-primary btn-full btn-sm" id="cust-add">＋ Add Customer</button>
      </div>
      <div class="card" style="padding:4px 12px;">
        ${st.customers.length ? st.customers.map((c) => `
          <div class="list-row">
            <div class="list-row-body">
              <div class="list-row-title">${esc(c.name)}</div>
              <div class="list-row-sub">${esc(c.phone || 'No phone')} • Debt: <strong class="${c.balance > 0 ? 'text-red' : 'text-mint'}">${money(c.balance, st.currency)}</strong> • Wallet: <strong class="text-mint">${money(c.wallet, st.currency)}</strong>${c.emptiesOwed > 0 ? ` • Empties: ${c.emptiesOwed}` : ''}</div>
              <div class="gap-6" style="margin-top:6px;">
                <button class="btn btn-secondary btn-sm" data-cpay="${c.id}">Pay Debt / Top-up</button>
                ${c.phone && c.balance > 0 ? `<a class="btn btn-wa btn-sm" style="text-decoration:none;" target="_blank" rel="noopener" href="${waUrl(c.phone, `Hello ${c.name}, reminder of your balance of ${money(c.balance, st.currency)} at ${st.shopName}. Thank you!`)}">WA Remind</a>` : ''}
              </div>
            </div>
          </div>`).join('') : `<div class="empty-state">No customers yet.</div>`}
      </div>
    `;
    body.querySelector('#cust-add').addEventListener('click', () => {
      openModal(`
        <div class="modal-header"><h3>Add Customer</h3><button class="icon-btn" data-close>✕</button></div>
        <div class="modal-body">
          <div class="field"><label>Name *</label><input id="cn-name" /></div>
          <div class="field"><label>Phone</label><input id="cn-phone" placeholder="080..." /></div>
          <div class="field"><label>Layaway / Note</label><input id="cn-note" /></div>
        </div>
        <div class="modal-footer"><button class="btn btn-secondary" data-close>Cancel</button><button class="btn btn-primary" id="cn-save">Save</button></div>
      `, (el, close) => {
        el.querySelector('#cn-save').addEventListener('click', () => {
          const name = el.querySelector('#cn-name').value.trim();
          if (!name) { ctx.toast('Enter name', true); return; }
          ctx.commit((prev) => {
            const id = prev.nextId;
            return {
              ...prev, nextId: id + 1,
              customers: [...prev.customers, {
                id, localId: id, name, phone: el.querySelector('#cn-phone').value.trim(),
                totalBought: 0, totalPaid: 0, balance: 0, wallet: 0, emptiesOwed: 0,
                layawayNote: el.querySelector('#cn-note').value.trim(),
              }],
            };
          });
          close();
          ctx.toast('Customer added');
        });
      });
    });
    body.querySelectorAll('[data-cpay]').forEach((b) => b.addEventListener('click', () => {
      const c = st.customers.find((x) => x.id === Number(b.dataset.cpay));
      if (!c) return;
      openModal(`
        <div class="modal-header"><h3>${esc(c.name)}</h3><button class="icon-btn" data-close>✕</button></div>
        <div class="modal-body">
          <p class="text-muted" style="font-size:13px;">Debt: <strong>${money(c.balance, st.currency)}</strong> • Wallet: <strong>${money(c.wallet, st.currency)}</strong></p>
          <div class="field"><label>Action</label><select id="cp-act"><option value="DEBT_PAY">Receive Debt Payment</option><option value="WALLET_IN">Wallet Top-up (Advance)</option></select></div>
          <div class="field"><label>Amount (${esc(st.currency)})</label><input id="cp-amt" type="number" step="0.01" min="1" /></div>
          <div class="field"><label>Method</label><select id="cp-m"><option value="CASH">Cash</option><option value="TRANSFER">Transfer</option><option value="POS">POS</option></select></div>
        </div>
        <div class="modal-footer"><button class="btn btn-secondary" data-close>Cancel</button><button class="btn btn-primary" id="cp-save">Record</button></div>
      `, (el, close) => {
        el.querySelector('#cp-save').addEventListener('click', () => {
          const amt = Math.max(0, Number(el.querySelector('#cp-amt').value) || 0);
          if (amt <= 0) { ctx.toast('Enter amount', true); return; }
          const act = el.querySelector('#cp-act').value;
          const m = el.querySelector('#cp-m').value;
          ctx.commit((prev) => {
            const lid = prev.nextId;
            const customers = prev.customers.map((x) => {
              if (x.id !== c.id) return x;
              if (act === 'DEBT_PAY') {
                return { ...x, balance: Math.max(0, x.balance - amt), totalPaid: (x.totalPaid || 0) + amt };
              }
              return { ...x, wallet: (x.wallet || 0) + amt };
            });
            const ts = nowStr();
            const ledger = [{
              id: lid, localId: lid, movementType: act, amount: amt, method: m,
              ref: c.name, reason: act === 'DEBT_PAY' ? 'Debt payment' : 'Wallet top-up',
              createdAt: ts, createdAtStr: ts,
            }, ...prev.ledger];
            return { ...prev, nextId: lid + 1, customers, ledger };
          });
          close();
          ctx.toast('Payment recorded');
        });
      });
    }));
  } else if (ui.cashSub === 'SUPPLIERS') {
    body.innerHTML = `
      <div class="card"><button class="btn btn-primary btn-full btn-sm" id="sp-add">＋ Add Supplier</button></div>
      <div class="card" style="padding:4px 12px;">
        ${st.suppliers.length ? st.suppliers.map((sp) => `
          <div class="list-row">
            <div class="list-row-body">
              <div class="list-row-title">${esc(sp.name)}</div>
              <div class="list-row-sub">${esc(sp.phone || '')} • Owed: <strong class="text-amber">${money(sp.balance, st.currency)}</strong></div>
            </div>
            <button class="btn btn-secondary btn-sm" data-spay="${sp.id}">Pay</button>
          </div>`).join('') : `<div class="empty-state">No suppliers yet.</div>`}
      </div>
    `;
    body.querySelector('#sp-add').addEventListener('click', () => {
      openModal(`
        <div class="modal-header"><h3>Add Supplier</h3><button class="icon-btn" data-close>✕</button></div>
        <div class="modal-body">
          <div class="field"><label>Name *</label><input id="sn-name" /></div>
          <div class="field"><label>Phone</label><input id="sn-phone" /></div>
          <div class="field"><label>Opening Balance</label><input id="sn-bal" type="number" step="0.01" value="0" /></div>
        </div>
        <div class="modal-footer"><button class="btn btn-secondary" data-close>Cancel</button><button class="btn btn-primary" id="sn-save">Save</button></div>
      `, (el, close) => {
        el.querySelector('#sn-save').addEventListener('click', () => {
          const name = el.querySelector('#sn-name').value.trim();
          if (!name) { ctx.toast('Enter name', true); return; }
          ctx.commit((prev) => {
            const id = prev.nextId;
            return {
              ...prev, nextId: id + 1,
              suppliers: [...prev.suppliers, { id, localId: id, name, phone: el.querySelector('#sn-phone').value.trim(), balance: Math.max(0, Number(el.querySelector('#sn-bal').value) || 0) }],
            };
          });
          close();
          ctx.toast('Supplier added');
        });
      });
    });
    body.querySelectorAll('[data-spay]').forEach((b) => b.addEventListener('click', () => {
      const sp = st.suppliers.find((x) => x.id === Number(b.dataset.spay));
      if (!sp) return;
      openModal(`
        <div class="modal-header"><h3>Pay ${esc(sp.name)}</h3><button class="icon-btn" data-close>✕</button></div>
        <div class="modal-body">
          <div class="field"><label>Amount</label><input id="spy-amt" type="number" step="0.01" value="${sp.balance}" /></div>
          <div class="field"><label>Method</label><select id="spy-m"><option value="CASH">Cash (from Till)</option><option value="TRANSFER">Transfer</option></select></div>
        </div>
        <div class="modal-footer"><button class="btn btn-secondary" data-close>Cancel</button><button class="btn btn-primary" id="spy-save">Record</button></div>
      `, (el, close) => {
        el.querySelector('#spy-save').addEventListener('click', () => {
          const amt = Math.max(0, Number(el.querySelector('#spy-amt').value) || 0);
          if (amt <= 0) return;
          const m = el.querySelector('#spy-m').value;
          ctx.commit((prev) => {
            const lid = prev.nextId;
            const ts = nowStr();
            return {
              ...prev, nextId: lid + 1,
              suppliers: prev.suppliers.map((x) => x.id === sp.id ? { ...x, balance: Math.max(0, x.balance - amt) } : x),
              ledger: [{ id: lid, localId: lid, movementType: 'SUPP_PAY', amount: amt, method: m, ref: sp.name, reason: 'Supplier payment', createdAt: ts, createdAtStr: ts }, ...prev.ledger],
            };
          });
          close();
          ctx.toast('Supplier payment saved');
        });
      });
    }));
  } else if (ui.cashSub === 'EXPENSES') {
    body.innerHTML = `
      <div class="card">
        <div class="card-title">Record Expense</div>
        <div class="field"><label>Description *</label><input id="ex-desc" placeholder="Fuel, nylon, dispatch..." /></div>
        <div class="field"><label>Amount (${esc(st.currency)})</label><input id="ex-amt" type="number" step="0.01" min="1" /></div>
        <label class="checkbox-row"><input type="checkbox" id="ex-till" checked /> Deduct from Till Cash</label>
        <button class="btn btn-primary btn-full" id="ex-save">Save Expense</button>
      </div>
      <div class="card" style="padding:4px 12px;">
        ${st.expenses.length ? st.expenses.slice(0, 30).map((e) => `
          <div class="list-row">
            <div><div class="fw-bold">${esc(e.desc)}</div><div class="text-muted" style="font-size:12px;">${esc(e.createdAt)} • ${e.fromTill ? 'From Till' : 'Bank/Other'}</div></div>
            <strong class="text-red">-${money(e.amount, st.currency)}</strong>
          </div>`).join('') : `<div class="empty-state">No expenses recorded.</div>`}
      </div>
    `;
    body.querySelector('#ex-save').addEventListener('click', () => {
      const desc = body.querySelector('#ex-desc').value.trim();
      const amount = Math.max(0, Number(body.querySelector('#ex-amt').value) || 0);
      if (!desc || amount <= 0) { ctx.toast('Enter description & amount', true); return; }
      ctx.commit((prev) => {
        const id = prev.nextId;
        const ts = nowStr();
        return {
          ...prev, nextId: id + 1,
          expenses: [{ id, localId: id, desc, amount, fromTill: body.querySelector('#ex-till').checked, createdAt: ts, createdAtStr: ts }, ...prev.expenses],
        };
      });
      ctx.toast('Expense saved');
    });
  } else {
    const totSales = st.sales.reduce((a, s) => a + (Number(s.total) || 0), 0);
    const totVat = st.sales.reduce((a, s) => a + (Number(s.vatTotal) || 0), 0);
    const totCost = st.sales.reduce((a, s) => a + (Number(s.costTotal) || 0), 0);
    body.innerHTML = `
      <div class="card">
        <div class="card-title">Sales & Tax Summary</div>
        <div class="list-row"><span class="text-muted">Total Sales (${st.sales.length})</span><strong>${money(totSales, st.currency)}</strong></div>
        <div class="list-row"><span class="text-muted">VAT Collected</span><strong class="text-mint">${money(totVat, st.currency)}</strong></div>
        <div class="list-row"><span class="text-muted">Gross Profit</span><strong class="text-mint">${secret(totSales - totVat - totCost, st.currency, st.sellerMode)}</strong></div>
        <div class="gap-6" style="margin-top:12px;">
          <button class="btn btn-primary btn-sm" id="tx-csv">Export Sales CSV</button>
          <a class="btn btn-wa btn-sm" style="text-decoration:none;" target="_blank" rel="noopener" href="${waUrl(st.ownerPhone, buildOgaSummary(st))}">9PM Oga WA</a>
          <a class="btn btn-secondary btn-sm" style="text-decoration:none;" target="_blank" rel="noopener" href="${waUrl('', buildCatalogMessage(st))}">Share Price List</a>
        </div>
      </div>
    `;
    body.querySelector('#tx-csv').addEventListener('click', () => {
      downloadTextFile(`stockpulse-sales-${todayStr()}.csv`, buildTaxCsv(st));
      ctx.toast('Exported Sales CSV');
    });
  }
}
