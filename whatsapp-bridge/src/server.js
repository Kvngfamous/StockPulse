import http from 'node:http';
import { initializeApp, cert, applicationDefault } from 'firebase-admin/app';
import { getFirestore, FieldValue } from 'firebase-admin/firestore';
import {
  WRITE_ROLES,
  RateLimiter,
  buildTodayDatePrefix,
  formatHelpMessage,
  formatMoney,
  formatNowStr,
  hashPairingCode,
  hashSenderPhone,
  parseWhatsAppCommand,
  safeEqualString,
  verifyMetaSignature,
} from './commands.js';

const PORT = Number(process.env.PORT || 8080);
const MAX_BODY_BYTES = 1_048_576; // 1 MB hard cap
const WHATSAPP_VERIFY_TOKEN = process.env.WHATSAPP_VERIFY_TOKEN || '';
const WHATSAPP_APP_SECRET = process.env.WHATSAPP_APP_SECRET || '';
const WHATSAPP_ACCESS_TOKEN = process.env.WHATSAPP_ACCESS_TOKEN || '';
const WHATSAPP_PHONE_NUMBER_ID = process.env.WHATSAPP_PHONE_NUMBER_ID || '';
const PHONE_HASH_PEPPER = process.env.PHONE_HASH_PEPPER || '';
const FIREBASE_PROJECT_ID = process.env.FIREBASE_PROJECT_ID || 'gen-lang-client-0585721664';
const FIRESTORE_DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || 'ai-studio-android-stockpul-ac8ade6e-fae0-4ada-990c-ee71bd247d1e';

function initFirebaseAdmin() {
  const rawJson = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
  const credential = rawJson ? cert(JSON.parse(rawJson)) : applicationDefault();
  const app = initializeApp({ credential, projectId: FIREBASE_PROJECT_ID });
  return getFirestore(app, FIRESTORE_DATABASE_ID);
}

const db = initFirebaseAdmin();
const rateLimiter = new RateLimiter(30, 60_000);
const seenMessageIds = new Set();

function markMessageSeen(msgId) {
  if (!msgId) return false;
  if (seenMessageIds.has(msgId)) return true;
  seenMessageIds.add(msgId);
  if (seenMessageIds.size > 5000) {
    const first = seenMessageIds.values().next().value;
    if (first) seenMessageIds.delete(first);
  }
  return false;
}

async function sendWhatsAppReply(toRawPhone, bodyText) {
  if (!WHATSAPP_ACCESS_TOKEN || !/^\d{5,30}$/.test(WHATSAPP_PHONE_NUMBER_ID)) {
    console.warn('[wa-bridge] Outbound reply skipped: missing WhatsApp Cloud API credentials.');
    return;
  }
  const url = `https://graph.facebook.com/v21.0/${WHATSAPP_PHONE_NUMBER_ID}/messages`;
  const payload = {
    messaging_product: 'whatsapp',
    to: String(toRawPhone).replace(/\D+/g, ''),
    type: 'text',
    text: { body: String(bodyText || '').slice(0, 4000) },
  };
  const res = await fetch(url, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${WHATSAPP_ACCESS_TOKEN}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(payload),
  });
  if (!res.ok) {
    console.error(`[wa-bridge] WhatsApp Graph API error: HTTP ${res.status}`);
  }
}

function skuMatchesQuery(sku, rawQuery) {
  const q = String(rawQuery || '').trim().toLowerCase();
  if (!q) return false;
  return (
    String(sku.barcode || '').toLowerCase() === q ||
    String(sku.skuCode || '').toLowerCase() === q ||
    String(sku.name || '').toLowerCase().includes(q)
  );
}

async function handlePairCommand(code, senderHash) {
  const codeHash = hashPairingCode(code);
  const qs = await db
    .collectionGroup('whatsappLinks')
    .where('phoneHash', '==', codeHash)
    .where('pairingStatus', '==', 'PENDING')
    .limit(1)
    .get();

  if (qs.empty) {
    return 'Pairing code not found, already used, or revoked. Generate a fresh code in StockPulse NG → Settings → WhatsApp Assistant.';
  }

  const linkRef = qs.docs[0].ref;
  const result = await db.runTransaction(async (tx) => {
    const snap = await tx.get(linkRef);
    if (!snap.exists) return null;
    const data = snap.data();
    if (data.pairingStatus !== 'PENDING' || data.phoneHash !== codeHash) return null;
    tx.update(linkRef, {
      phoneHash: senderHash,
      pairingStatus: 'ACTIVE',
      updatedAt: FieldValue.serverTimestamp(),
    });
    return data;
  });

  if (!result) {
    return 'This pairing code was already claimed or revoked.';
  }

  const branchSnap = await db
    .collection('businesses')
    .doc(result.businessId)
    .collection('branches')
    .doc(result.branchId)
    .get();
  const branchName = branchSnap.exists ? branchSnap.data().name : result.branchId;

  return [
    `✅ *Paired to ${branchName}!*`,
    `Label: ${result.displayLabel}`,
    `Role: ${result.role}`,
    '',
    formatHelpMessage(result.role, branchName),
  ].join('\n');
}

async function findActiveLink(senderHash) {
  const qs = await db
    .collectionGroup('whatsappLinks')
    .where('phoneHash', '==', senderHash)
    .where('pairingStatus', '==', 'ACTIVE')
    .limit(1)
    .get();
  if (qs.empty) return null;
  const d = qs.docs[0];
  return { id: d.id, ref: d.ref, ...d.data() };
}

async function handleStockCommand(branchRef, currency, query) {
  const snap = await branchRef.collection('skus').get();
  const matches = snap.docs
    .map((d) => d.data())
    .filter((s) => skuMatchesQuery(s, query))
    .slice(0, 8);

  if (matches.length === 0) {
    return `No product found matching "${query}".`;
  }
  const lines = matches.map(
    (s) => `• *${s.name}* (${s.skuCode}): *${s.currentQty} ${s.unit || 'pcs'}* — ${formatMoney(s.sellingPrice, currency)}`
  );
  return [`*Stock Search: "${query}"*`, ...lines].join('\n');
}

async function handleLowCommand(branchRef, branchName, currency) {
  const snap = await branchRef.collection('skus').get();
  const low = snap.docs
    .map((d) => d.data())
    .filter((s) => Number(s.currentQty || 0) <= Number(s.reorderLevel ?? 5))
    .sort((a, b) => Number(a.currentQty || 0) - Number(b.currentQty || 0))
    .slice(0, 15);

  if (low.length === 0) {
    return `✅ All products in *${branchName}* are above reorder level!`;
  }
  const lines = low.map(
    (s) => `• ${s.name}: *${s.currentQty}* left (min ${s.reorderLevel ?? 5}) — ${formatMoney(s.costPrice, currency)}`
  );
  return [`*Low Stock — ${branchName}* (${low.length})`, ...lines].join('\n');
}

async function handleTodayCommand(branchRef, branchName, currency) {
  const today = buildTodayDatePrefix();
  const [salesSnap, expSnap] = await Promise.all([
    branchRef.collection('sales').get(),
    branchRef.collection('expenses').get(),
  ]);
  const sales = salesSnap.docs
    .map((d) => d.data())
    .filter((s) => String(s.createdAtStr || '').startsWith(today));
  const exps = expSnap.docs
    .map((d) => d.data())
    .filter((e) => String(e.createdAtStr || '').startsWith(today));

  const revenue = sales.reduce((acc, s) => acc + Number(s.total || 0), 0);
  const cost = sales.reduce((acc, s) => acc + Number(s.costTotal || 0), 0);
  const expenseTotal = exps.reduce((acc, e) => acc + Number(e.amount || 0), 0);
  const profit = revenue - cost - expenseTotal;

  const cash = sales.reduce((acc, s) => acc + Number(s.paidCash || (s.method === 'CASH' ? s.total : 0)), 0);
  const bank = sales.reduce((acc, s) => acc + Number(s.paidBank || (s.method === 'TRANSFER' || s.method === 'POS' ? s.total : 0)), 0);
  const credit = sales.reduce((acc, s) => acc + Number(s.creditAmt || (s.method === 'CREDIT' ? s.total : 0)), 0);

  return [
    `*${branchName} — Today (${today})*`,
    `Sales count: *${sales.length}*`,
    `Revenue: *${formatMoney(revenue, currency)}*`,
    `  Cash: ${formatMoney(cash, currency)} | Transfer/POS: ${formatMoney(bank, currency)} | Credit: ${formatMoney(credit, currency)}`,
    `Expenses: ${formatMoney(expenseTotal, currency)}`,
    `Est. Profit: *${formatMoney(profit, currency)}*`,
  ].join('\n');
}

async function handleSellCommand(link, bizRef, branchRef, cmd) {
  if (!WRITE_ROLES.has(link.role)) {
    return '🔒 Read-only Auditor access cannot record sales.';
  }
  // Find candidate SKU outside transaction to keep query clean, then re-read inside transaction
  const skuSnap = await branchRef.collection('skus').get();
  const candidates = skuSnap.docs.filter((d) => skuMatchesQuery(d.data(), cmd.query));
  if (candidates.length === 0) {
    return `No product found matching "${cmd.query}". Try *STOCK ${cmd.query}* first.`;
  }
  if (candidates.length > 1) {
    const names = candidates.slice(0, 5).map((d) => `• ${d.data().name} (${d.data().skuCode})`).join('\n');
    return `Multiple products match "${cmd.query}". Reply with the exact SKU code:\n${names}`;
  }

  const skuRef = candidates[0].ref;
  const actorTag = `wa:${String(link.id).slice(0, 24)}`;
  const nowStr = formatNowStr();

  const out = await db.runTransaction(async (tx) => {
    const [bizDoc, brDoc, sDoc] = await Promise.all([
      tx.get(bizRef),
      tx.get(branchRef),
      tx.get(skuRef),
    ]);
    if (!bizDoc.exists || !brDoc.exists || !sDoc.exists) {
      throw new Error('Business, branch, or product no longer exists.');
    }
    const biz = bizDoc.data();
    const br = brDoc.data();
    const sku = sDoc.data();
    const currentQty = Number(sku.currentQty || 0);
    if (currentQty < cmd.qty) {
      return { error: `Only ${currentQty} ${sku.unit || 'pcs'} of *${sku.name}* in stock.` };
    }

    const baseId = Math.max(1, Number(biz.nextId || 1));
    const saleId = baseId;
    const ledgerId = baseId + 1;
    const unitPrice = Number(sku.sellingPrice || 0);
    const baseCost = Number(sku.costPrice || 0);
    const subtotal = unitPrice * cmd.qty;
    const vatTotal = biz.enableVat && sku.taxable ? subtotal * (Number(biz.vatRate || 0) / 100) : 0;
    const total = subtotal + vatTotal;
    const costTotal = baseCost * cmd.qty;
    const newQty = currentQty - cmd.qty;
    const refCode = `WA-${saleId}`;
    const memberUids = Array.isArray(br.memberUids) && br.memberUids.length ? br.memberUids.slice(0, 50) : (biz.memberUids || []).slice(0, 50);

    tx.update(bizRef, { nextId: baseId + 2, updatedAt: FieldValue.serverTimestamp() });
    tx.update(skuRef, { currentQty: newQty, updatedAt: FieldValue.serverTimestamp() });

    tx.set(branchRef.collection('sales').doc(String(saleId)), {
      businessId: link.businessId,
      branchId: link.branchId,
      memberUids,
      source: 'WHATSAPP',
      createdBy: actorTag,
      localId: saleId,
      ref: refCode,
      items: [{
        skuId: Number(sku.localId || sDoc.id),
        skuCode: String(sku.skuCode || ''),
        name: String(sku.name || ''),
        mode: 'UNIT',
        unitLabel: String(sku.unit || 'pcs'),
        multiplier: 1,
        qty: cmd.qty,
        unitPrice,
        basePrice: unitPrice,
        minPrice: Number(sku.minPrice || 0),
        baseCost,
        taxable: Boolean(sku.taxable),
        hasEmpty: Boolean(sku.hasEmpty),
        trackSerial: Boolean(sku.trackSerial),
        serial: '',
      }],
      subtotal,
      vatTotal,
      total,
      costTotal,
      method: cmd.method,
      paidCash: cmd.method === 'CASH' ? total : 0,
      paidBank: cmd.method === 'TRANSFER' || cmd.method === 'POS' ? total : 0,
      paidWallet: 0,
      creditAmt: cmd.method === 'CREDIT' ? total : 0,
      custId: 0,
      custName: 'Walk-in (WhatsApp)',
      custPhone: '',
      cashierName: String(link.displayLabel || 'WhatsApp').slice(0, 60),
      createdAtStr: nowStr,
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });

    tx.set(branchRef.collection('ledger').doc(String(ledgerId)), {
      businessId: link.businessId,
      branchId: link.branchId,
      memberUids,
      source: 'WHATSAPP',
      createdBy: actorTag,
      localId: ledgerId,
      skuId: Number(sku.localId || sDoc.id),
      skuCode: String(sku.skuCode || ''),
      skuName: String(sku.name || ''),
      movementType: 'SALE',
      qtyBefore: currentQty,
      qtyChange: -cmd.qty,
      qtyAfter: newQty,
      unitCost: baseCost,
      amount: total,
      method: cmd.method,
      ref: refCode,
      reason: `WhatsApp sale (${link.displayLabel})`,
      createdAtStr: nowStr,
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });

    return {
      refCode,
      skuName: sku.name,
      unit: sku.unit || 'pcs',
      total,
      newQty,
      currency: biz.currency || '₦',
    };
  });

  if (out.error) return `⚠️ ${out.error}`;
  return [
    `✅ *Sale Recorded (${out.refCode})*`,
    `${cmd.qty} × ${out.skuName}`,
    `Total: *${formatMoney(out.total, out.currency)}* (${cmd.method})`,
    `Remaining stock: *${out.newQty} ${out.unit}*`,
  ].join('\n');
}

async function handleExpenseCommand(link, bizRef, branchRef, cmd) {
  if (!WRITE_ROLES.has(link.role)) {
    return '🔒 Read-only Auditor access cannot log expenses.';
  }
  const actorTag = `wa:${String(link.id).slice(0, 24)}`;
  const nowStr = formatNowStr();

  const out = await db.runTransaction(async (tx) => {
    const [bizDoc, brDoc] = await Promise.all([tx.get(bizRef), tx.get(branchRef)]);
    if (!bizDoc.exists || !brDoc.exists) throw new Error('Business or branch not found.');
    const biz = bizDoc.data();
    const br = brDoc.data();
    const expId = Math.max(1, Number(biz.nextId || 1));
    const memberUids = Array.isArray(br.memberUids) && br.memberUids.length ? br.memberUids.slice(0, 50) : (biz.memberUids || []).slice(0, 50);

    tx.update(bizRef, { nextId: expId + 1, updatedAt: FieldValue.serverTimestamp() });
    tx.set(branchRef.collection('expenses').doc(String(expId)), {
      businessId: link.businessId,
      branchId: link.branchId,
      memberUids,
      createdBy: actorTag,
      localId: expId,
      desc: cmd.desc.slice(0, 240),
      amount: cmd.amount,
      fromTill: true,
      createdAtStr: nowStr,
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
    return { currency: biz.currency || '₦' };
  });

  return `💸 *Expense Logged*: ${formatMoney(cmd.amount, out.currency)} — ${cmd.desc}`;
}

async function processIncomingMessage(rawFrom, rawText, msgId) {
  if (markMessageSeen(msgId)) return;
  let senderHash;
  try {
    senderHash = hashSenderPhone(rawFrom, PHONE_HASH_PEPPER);
  } catch (err) {
    console.error('[wa-bridge] Phone hashing configuration error:', err.message);
    return;
  }
  if (!rateLimiter.allow(senderHash)) {
    await sendWhatsAppReply(rawFrom, 'Too many requests. Please wait a minute and try again.');
    return;
  }

  const cmd = parseWhatsAppCommand(rawText);

  try {
    if (cmd.type === 'PAIR') {
      const reply = await handlePairCommand(cmd.code, senderHash);
      await sendWhatsAppReply(rawFrom, reply);
      return;
    }

    const link = await findActiveLink(senderHash);
    if (!link) {
      await sendWhatsAppReply(
        rawFrom,
        'This WhatsApp number is not paired yet.\nOpen *StockPulse NG → Settings → WhatsApp Assistant* to generate a one-time pairing code, then send:\n*PAIR YOURCODE*'
      );
      return;
    }

    const bizRef = db.collection('businesses').doc(link.businessId);
    const branchRef = bizRef.collection('branches').doc(link.branchId);
    const [bizSnap, brSnap] = await Promise.all([bizRef.get(), branchRef.get()]);
    if (!bizSnap.exists || !brSnap.exists || bizSnap.data().active === false || brSnap.data().active === false) {
      await sendWhatsAppReply(rawFrom, 'This business or branch is currently inactive.');
      return;
    }
    const currency = bizSnap.data().currency || '₦';
    const branchName = brSnap.data().name || link.branchId;

    let reply;
    switch (cmd.type) {
      case 'HELP':
        reply = formatHelpMessage(link.role, branchName);
        break;
      case 'STOCK':
        reply = await handleStockCommand(branchRef, currency, cmd.query);
        break;
      case 'LOW':
        reply = await handleLowCommand(branchRef, branchName, currency);
        break;
      case 'TODAY':
        reply = await handleTodayCommand(branchRef, branchName, currency);
        break;
      case 'SELL':
        reply = await handleSellCommand(link, bizRef, branchRef, cmd);
        break;
      case 'EXPENSE':
        reply = await handleExpenseCommand(link, bizRef, branchRef, cmd);
        break;
      case 'UNPAIR':
        await link.ref.update({
          pairingStatus: 'REVOKED',
          updatedAt: FieldValue.serverTimestamp(),
        });
        reply = 'Disconnected from StockPulse NG. You can re-pair anytime with a new code from the app.';
        break;
      case 'INVALID':
        reply = cmd.reason;
        break;
      default:
        reply = `Sorry, I didn't understand that command.\n\n${formatHelpMessage(link.role, branchName)}`;
    }
    await sendWhatsAppReply(rawFrom, reply);
  } catch (err) {
    console.error('[wa-bridge] Message processing failed:', err.message);
    await sendWhatsAppReply(rawFrom, 'Sorry, something went wrong while updating StockPulse NG. Please try again.');
  }
}

function readRawBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > MAX_BODY_BYTES) {
        reject(Object.assign(new Error('Payload too large'), { statusCode: 413 }));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => resolve(Buffer.concat(chunks)));
    req.on('error', reject);
  });
}

function sendJson(res, status, obj) {
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify(obj));
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);

  if (req.method === 'GET' && url.pathname === '/health') {
    sendJson(res, 200, { ok: true, service: 'stockpulse-ng-whatsapp-bridge' });
    return;
  }

  if (req.method === 'GET' && url.pathname === '/webhook') {
    const mode = url.searchParams.get('hub.mode');
    const token = url.searchParams.get('hub.verify_token');
    const challenge = url.searchParams.get('hub.challenge') || '';
    if (mode === 'subscribe' && safeEqualString(token, WHATSAPP_VERIFY_TOKEN)) {
      res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' });
      res.end(challenge);
      return;
    }
    res.writeHead(403, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Forbidden');
    return;
  }

  if (req.method === 'POST' && url.pathname === '/webhook') {
    let rawBody;
    try {
      rawBody = await readRawBody(req);
    } catch (err) {
      sendJson(res, err.statusCode || 400, { error: 'Invalid request body' });
      return;
    }

    const sig = req.headers['x-hub-signature-256'];
    if (!verifyMetaSignature(rawBody, Array.isArray(sig) ? sig[0] : sig, WHATSAPP_APP_SECRET)) {
      sendJson(res, 401, { error: 'Invalid webhook signature' });
      return;
    }

    let payload;
    try {
      payload = JSON.parse(rawBody.toString('utf8'));
    } catch {
      sendJson(res, 400, { error: 'Invalid JSON' });
      return;
    }

    // Acknowledge immediately so Meta does not retry during Firestore transactions
    sendJson(res, 200, { status: 'accepted' });

    const entries = Array.isArray(payload?.entry) ? payload.entry : [];
    for (const entry of entries) {
      const changes = Array.isArray(entry?.changes) ? entry.changes : [];
      for (const change of changes) {
        const messages = Array.isArray(change?.value?.messages) ? change.value.messages : [];
        for (const msg of messages) {
          if (msg?.type === 'text' && msg?.from && msg?.text?.body) {
            processIncomingMessage(msg.from, msg.text.body, msg.id).catch((e) =>
              console.error('[wa-bridge] Unhandled message error:', e.message)
            );
          }
        }
      }
    }
    return;
  }

  sendJson(res, 404, { error: 'Not found' });
});

server.listen(PORT, () => {
  console.log(`[wa-bridge] StockPulse NG WhatsApp Bridge listening on port ${PORT}`);
});
