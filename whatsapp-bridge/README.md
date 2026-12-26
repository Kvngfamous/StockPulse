# StockPulse NG — WhatsApp Business Platform Bridge (Phase 4)

A lightweight, secure Node.js webhook service connecting **Meta WhatsApp Business Cloud API** directly to your **StockPulse NG** named Firestore database (`ai-studio-android-stockpul-ac8ade6e-fae0-4ada-990c-ee71bd247d1e`).

## Security Design
- **Signed webhooks only:** Every `POST /webhook` request is verified using `X-Hub-Signature-256` (HMAC-SHA256) and constant-time comparison against `WHATSAPP_APP_SECRET`.
- **Zero plaintext phone numbers in Firestore:** Sender numbers are hashed with `SHA-256(PHONE_HASH_PEPPER + ":" + digits)`. Pairing codes are stored only as `SHA-256("PAIR:" + code)`.
- **Atomic single-use pairing & sales transactions:** Pairing claims and `SELL` stock decrements execute inside Firestore transactions so Android, iPhone/iPad PWA, and WhatsApp stay in sync with zero double-counting or overselling.
- **Role-based commands:** `AUDITOR` numbers are read-only (`STOCK`, `LOW`, `TODAY`); `CASHIER`, `MANAGER`, and `OWNER` can also log `SELL` and `EXPENSE`.
- **Revoke anytime:** Tap **Revoke** in StockPulse NG → **Settings → WhatsApp Assistant** (or reply `UNPAIR` on WhatsApp) to disconnect immediately.

## Local Tests
```bash
node --test test/commands.test.js
```

## Deploy (Cloud Run or Render)
1. Copy values from `.env.example` into your server's **Secret / Environment Variables** panel (generate `PHONE_HASH_PEPPER` with `openssl rand -hex 32`).
2. Run `npm install && npm start`.
3. In the **Meta for Developers** dashboard for your WhatsApp Business App:
   - Set **Callback URL** to `https://<your-service-url>/webhook`
   - Set **Verify Token** to match `WHATSAPP_VERIFY_TOKEN`
   - Subscribe to the `messages` webhook field.
4. In **StockPulse NG → Settings → WhatsApp Assistant**, generate a pairing code for any branch & role and send `PAIR <CODE>` to your WhatsApp Business number.
