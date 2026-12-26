import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import {
  RateLimiter,
  hashPairingCode,
  hashSenderPhone,
  normalizePhoneDigits,
  parseWhatsAppCommand,
  safeEqualString,
  verifyMetaSignature,
} from '../src/commands.js';

test('normalizePhoneDigits strips formatting safely', () => {
  assert.equal(normalizePhoneDigits('+234 803-123-4567'), '2348031234567');
});

test('hashPairingCode matches deterministic SHA-256 PAIR:<code> contract', () => {
  const expected = crypto.createHash('sha256').update('PAIR:WA8K4M9Q2X', 'utf8').digest('hex');
  assert.equal(hashPairingCode('wa8k4m9q2x'), expected);
  assert.equal(hashPairingCode('  WA8K4M9Q2X  '), expected);
});

test('hashSenderPhone requires strong pepper and never outputs plaintext phone', () => {
  assert.throws(() => hashSenderPhone('2348031234567', 'short'));
  const h = hashSenderPhone('+2348031234567', 'a-very-strong-server-pepper-1234');
  assert.equal(h.length, 64);
  assert.ok(!h.includes('234803'));
});

test('verifyMetaSignature accepts valid HMAC-SHA256 and rejects tampered payloads', () => {
  const secret = 'meta_app_secret_test_12345';
  const body = Buffer.from('{"entry":[]}', 'utf8');
  const validHex = crypto.createHmac('sha256', secret).update(body).digest('hex');

  assert.equal(verifyMetaSignature(body, `sha256=${validHex}`, secret), true);
  assert.equal(verifyMetaSignature(Buffer.from('{"entry":[1]}', 'utf8'), `sha256=${validHex}`, secret), false);
  assert.equal(verifyMetaSignature(body, 'sha256=deadbeef', secret), false);
  assert.equal(verifyMetaSignature(body, undefined, secret), false);
  assert.equal(verifyMetaSignature(body, `sha256=${validHex}`, ''), false);
});

test('safeEqualString performs exact match check', () => {
  assert.equal(safeEqualString('my-token', 'my-token'), true);
  assert.equal(safeEqualString('my-token', 'my-tokeN'), false);
  assert.equal(safeEqualString('', ''), false);
});

test('parseWhatsAppCommand parses all StockPulse NG commands cleanly', () => {
  assert.deepEqual(parseWhatsAppCommand('PAIR WA8K4M9Q2X'), { type: 'PAIR', code: 'WA8K4M9Q2X' });
  assert.deepEqual(parseWhatsAppCommand('stock peak milk'), { type: 'STOCK', query: 'peak milk' });
  assert.deepEqual(parseWhatsAppCommand('LOW'), { type: 'LOW' });
  assert.deepEqual(parseWhatsAppCommand('today'), { type: 'TODAY' });
  assert.deepEqual(parseWhatsAppCommand('SELL 3 peak milk transfer'), {
    type: 'SELL',
    qty: 3,
    query: 'peak milk',
    method: 'TRANSFER',
  });
  assert.deepEqual(parseWhatsAppCommand('SELL 2 indomie'), {
    type: 'SELL',
    qty: 2,
    query: 'indomie',
    method: 'CASH',
  });
  assert.deepEqual(parseWhatsAppCommand('EXPENSE 5,500 generator fuel'), {
    type: 'EXPENSE',
    amount: 5500,
    desc: 'generator fuel',
  });
  assert.deepEqual(parseWhatsAppCommand('UNPAIR'), { type: 'UNPAIR' });
  assert.equal(parseWhatsAppCommand('SELL 0 milk').type, 'INVALID');
  assert.equal(parseWhatsAppCommand('random chat').type, 'UNKNOWN');
});

test('RateLimiter blocks bursts above threshold', () => {
  const rl = new RateLimiter(2, 1000);
  assert.equal(rl.allow('hashA', 100), true);
  assert.equal(rl.allow('hashA', 200), true);
  assert.equal(rl.allow('hashA', 300), false);
  assert.equal(rl.allow('hashB', 300), true);
  assert.equal(rl.allow('hashA', 1200), true);
});
