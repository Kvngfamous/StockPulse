# StockPulse NG — iPhone & iPad Progressive Web App (PWA)

This folder contains a **zero-build, standalone PWA** version of **StockPulse NG** matching the dark emerald theme (`#042F24` header, `#0D3326` surfaces, `#6EE7B7` mint accents, high-contrast emerald `+1 unit` buttons, and crisp blue carton buttons) and connected to the **exact same Firebase project and Firestore database** as your Android app:

- **Firebase Project ID:** `gen-lang-client-0585721664`
- **Firestore Database ID:** `ai-studio-android-stockpul-ac8ade6e-fae0-4ada-990c-ee71bd247d1e`
- **Collections:** `/users/{userId}` + `skus`, `sales`, `customers`, `suppliers`, `expenses`, `cashback`, `dayCloses`, `stockTakes`, `ledger` (doc ID = `localId.toString()`)

## 1. One-time Firebase Console Setup
1. Open [Firebase Console](https://console.firebase.google.com/project/gen-lang-client-0585721664/settings/general).
2. Under **Your apps**, click **Add app → Web (`</>`)**, name it `StockPulse NG Web PWA`.
3. Copy the generated `apiKey` and `appId` (either paste them directly inside the app's **Connect Firebase Web App** screen on iPhone/iPad, or set them in `firebase-config.js`).
4. Go to **Authentication → Settings → Authorized domains** and add the HTTPS domain where you host this folder (e.g. `your-site.web.app`, `your-site.netlify.app`, or `your-site.vercel.app`).

## 2. Host Over HTTPS (2 minutes)
Deploy the `web-pwa/` folder to any static HTTPS host:
- **Firebase Hosting:** `firebase init hosting` (set public dir to `web-pwa`) → `firebase deploy --only hosting`
- **Netlify Drop:** Drag and drop the `web-pwa/` folder onto [app.netlify.com/drop](https://app.netlify.com/drop)
- **Vercel / Cloudflare Pages:** Point the static output directory to `web-pwa`

*(HTTPS is required for iPhone/iPad Safari camera barcode scanning, photo capture, and service worker installation.)*

## 3. Install on iPhone & iPad ("Add to Home Screen")
1. Open your hosted URL in **Safari** on iPhone or iPad.
2. Tap the **Share** button → **Add to Home Screen** → **Add**.
3. Launch **StockPulse NG** from the Home Screen — it opens full-screen like a native app.
4. Sign in with the **same Google account** used on your Android device — all products, photos, sales, debts, wallets, stock counts, and audit ledger entries stay in real-time sync!
