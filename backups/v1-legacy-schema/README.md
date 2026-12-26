# StockPulse NG — v1 Legacy Schema Backup (Pre-Phase 1)

This folder preserves the exact working **single-owner `/users/{userId}`** schema, security rules, tests, and repository taken before adding Phase 1 multi-tenant Business & Branch support.

- **Firebase Project ID:** `gen-lang-client-0585721664`
- **Firestore Database ID:** `ai-studio-android-stockpul-ac8ade6e-fae0-4ada-990c-ee71bd247d1e`
- **Live Legacy Root Path:** `/users/{userId}`
- **Live Legacy Subcollections (9):**
  - `skus`, `sales`, `customers`, `suppliers`, `expenses`, `cashback`, `dayCloses`, `stockTakes`, `ledger`

## Files Backed Up
- `firestore.rules.v1` — exact v1 Firestore security rules
- `firebase-blueprint.json.v1` — exact v1 schema blueprint
- `firestore.test.js.v1` — exact v1 emulator test suite
- `FirestoreRepository.kt.v1` — exact v1 Android repository

## Zero-Data-Loss Guarantee
Phase 1 is **strictly additive**:
- `/users/{userId}` and all 9 subcollections remain active and readable/writable in `firestore.rules`.
- Both the live Android app and `web-pwa/` continue using `/users/{userId}` untouched until migration parity is verified in a future switch-over phase.

## Instant Rollback
To revert rules/schema back to v1:
1. Copy `firestore.rules.v1` → `/firestore.rules`
2. Copy `firebase-blueprint.json.v1` → `/firebase-blueprint.json`
3. Copy `firestore.test.js.v1` → `/firestore.test.js`
4. Re-deploy `firestore.rules`.
