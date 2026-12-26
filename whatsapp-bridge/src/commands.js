import crypto from 'node:crypto';

export const ALLOWED_ROLES = new Set(['OWNER', 'MANAGER', 'CASHIER', 'AUDITOR']);
export const WRITE_ROLES = new Set(['OWNER', 'MANAGER', 'CASHIER']);
export const PAYMENT_WORDS = new Map([
  ['cash', 'CASH'],
  ['transfer', 'TRANSFER'],
  ['bank', 'TRANSFER'],
  ['pos', 'POS'],
  ['card', 'POS'],
  ['credit', 'CREDIT'],
  ['debt', 'CREDIT'],
]);

/**
 * Normalizes a phone number string to digits only (e.g. "+234 803 123 4567" -> "2348031234567").
 */
export function normalizePhoneDigits(raw) {
  return String(raw || '').replace(/\D+/g, '').slice(0, 20);
}

/**
 * Deterministic SHA-256 hash of a one-time pairing code.
 * Matches Android & Web PWA client hash format so plaintext pairing codes are never stored.
 */
export function hashPairingCode(code) {
  const clean = String(code || '').trim().toUpperCase().replace(/[^A-Z0-9_-]/g, '');
  return crypto.createHash('sha256').update(`PAIR:${clean}`, 'utf8').digest('hex');
}

/**
 * Server-peppered SHA-256 hash of a WhatsApp sender phone number.
 * Plaintext phone numbers are NEVER persisted to Firestore.
 */
export function hashSenderPhone(rawPhone, pepper) {
  const digits = normalizePhoneDigits(rawPhone);
  if (digits.length < 7) throw new Error('Invalid sender phone number');
  if (!pepper || pepper.length < 16) {
    throw new Error('PHONE_HASH_PEPPER must be configured (min 16 chars)');
  }
  return crypto.createHash('sha256').update(`${pepper}:${digits}`, 'utf8').digest('hex');
}

/**
 * Constant-time verification of Meta's X-Hub-Signature-256 header against raw request bytes.
 */
export function verifyMetaSignature(rawBodyBuffer, signatureHeader, appSecret) {
  if (!appSecret || !signatureHeader || !Buffer.isBuffer(rawBodyBuffer)) return false;
  if (!signatureHeader.startsWith('sha256=')) return false;
  const providedHex = signatureHeader.slice('sha256='.length).trim().toLowerCase();
  if (!/^[0-9a-f]{64}$/.test(providedHex)) return false;

  const expectedHex = crypto
    .createHmac('sha256', appSecret)
    .update(rawBodyBuffer)
    .digest('hex');

  const a = Buffer.from(providedHex, 'hex');
  const b = Buffer.from(expectedHex, 'hex');
  if (a.length !== b.length) return false;
  return crypto.timingSafeEqual(a, b);
}

/**
 * Constant-time string comparison for webhook verify token checks.
 */
export function safeEqualString(a, b) {
  const bufA = Buffer.from(String(a || ''), 'utf8');
  const bufB = Buffer.from(String(b || ''), 'utf8');
  if (bufA.length !== bufB.length || bufA.length === 0) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

/**
 * Strict deterministic parser for incoming WhatsApp commands.
 * Supported:
 *   PAIR <CODE>
 *   HELP | MENU
 *   STOCK <query>
 *   LOW | LOW STOCK
 *   TODAY | SUMMARY
 *   SELL <qty> <item query> [cash|transfer|pos|credit]
 *   EXPENSE <amount> <description>
 *   UNPAIR
 */
export function parseWhatsAppCommand(rawText) {
  const text = String(rawText || '').trim().replace(/\s+/g, ' ').slice(0, 500);
  if (!text) return { type: 'HELP' };

  const upper = text.toUpperCase();
  if (upper === 'HELP' || upper === 'MENU' || upper === 'HI' || upper === 'HELLO') {
    return { type: 'HELP' };
  }
  if (upper === 'LOW' || upper === 'LOW STOCK' || upper === 'RESTOCK') {
    return { type: 'LOW' };
  }
  if (upper === 'TODAY' || upper === 'SUMMARY' || upper === 'REPORT') {
    return { type: 'TODAY' };
  }
  if (upper === 'UNPAIR' || upper === 'STOP') {
    return { type: 'UNPAIR' };
  }

  const pairMatch = /^PAIR\s+([A-Z0-9_-]{8,32})$/i.exec(text);
  if (pairMatch) {
    return { type: 'PAIR', code: pairMatch[1].toUpperCase() };
  }

  const stockMatch = /^(?:STOCK|CHECK|QTY)\s+(.+)$/i.exec(text);
  if (stockMatch) {
    return { type: 'STOCK', query: stockMatch[1].trim().slice(0, 100) };
  }

  const expMatch = /^(?:EXPENSE|EXP)\s+([\d,]+(?:\.\d{1,2})?)\s+(.+)$/i.exec(text);
  if (expMatch) {
    const amount = Number(expMatch[1].replace(/,/g, ''));
    const desc = expMatch[2].trim().slice(0, 200);
    if (Number.isFinite(amount) && amount > 0 && amount <= 100_000_000 && desc.length > 0) {
      return { type: 'EXPENSE', amount, desc };
    }
    return { type: 'INVALID', reason: 'Usage: EXPENSE 5000 Fuel for generator' };
  }

  const sellMatch = /^SELL\s+(\d{1,5})\s+(.+)$/i.exec(text);
  if (sellMatch) {
    const qty = parseInt(sellMatch[1], 10);
    const restParts = sellMatch[2].trim().split(' ');
    let method = 'CASH';
    const lastWord = restParts[restParts.length - 1]?.toLowerCase();
    if (restParts.length > 1 && PAYMENT_WORDS.has(lastWord)) {
      method = PAYMENT_WORDS.get(lastWord);
      restParts.pop();
    }
    const query = restParts.join(' ').trim().slice(0, 100);
    if (qty >= 1 && qty <= 10_000 && query.length > 0) {
      return { type: 'SELL', qty, query, method };
    }
    return { type: 'INVALID', reason: 'Usage: SELL 2 peak milk transfer' };
  }

  return { type: 'UNKNOWN', text };
}

export function formatMoney(amount, currency = '₦') {
  const num = Number(amount) || 0;
  return `${currency}${num.toLocaleString('en-NG', { maximumFractionDigits: 2 })}`;
}

export function formatHelpMessage(role = 'CASHIER', branchLabel = 'Main Branch') {
  const canWrite = WRITE_ROLES.has(role);
  const lines = [
    `*StockPulse NG Assistant* (${branchLabel})`,
    `Role: ${role}`,
    '',
    'Commands:',
    '• *STOCK peak* — Check quantity & price',
    '• *LOW* — Low-stock restock list',
    '• *TODAY* — Today\'s sales & profit summary',
  ];
  if (canWrite) {
    lines.push('• *SELL 2 peak cash* — Record a sale (cash/transfer/pos/credit)');
    lines.push('• *EXPENSE 3000 fuel* — Log a till expense');
  } else {
    lines.push('• _(Read-only Auditor access)_');
  }
  lines.push('• *UNPAIR* — Disconnect this WhatsApp number');
  return lines.join('\n');
}

export function buildTodayDatePrefix(now = new Date()) {
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function formatNowStr(now = new Date()) {
  const date = buildTodayDatePrefix(now);
  const hh = String(now.getHours()).padStart(2, '0');
  const mm = String(now.getMinutes()).padStart(2, '0');
  return `${date} ${hh}:${mm}`;
}

/**
 * Simple bounded in-memory sliding-window rate limiter keyed by hashed sender phone.
 */
export class RateLimiter {
  constructor(maxRequests = 30, windowMs = 60_000) {
    this.maxRequests = maxRequests;
    this.windowMs = windowMs;
    this.buckets = new Map();
  }

  allow(key, now = Date.now()) {
    const cutoff = now - this.windowMs;
    const prev = (this.buckets.get(key) || []).filter((t) => t > cutoff);
    if (prev.length >= this.maxRequests) {
      this.buckets.set(key, prev);
      return false;
    }
    prev.push(now);
    this.buckets.set(key, prev);
    // Keep map bounded in memory
    if (this.buckets.size > 5000) {
      for (const [k, arr] of this.buckets) {
        const fresh = arr.filter((t) => t > cutoff);
        if (fresh.length === 0) this.buckets.delete(k);
        else this.buckets.set(k, fresh);
      }
    }
    return true;
  }
}
