# How to Get Your StockPulse NG APK File

## Option 1: Download from GitHub (No Laptop Needed!)
1. In AI Studio, click **Export → Push to GitHub** (or the GitHub icon) so the new `.github/workflows/build-apk.yml` file syncs to your repository.
2. Open your repository on **github.com** and tap the **Actions** tab.
3. Tap **Build StockPulse NG APK** (it starts automatically when you push, or tap **Run workflow**).
4. Wait ~2–4 minutes until it turns green, scroll down to **Artifacts**, and tap **StockPulse-NG-APK** to download the ZIP containing **`app-debug.apk`**.
5. Unzip it and send **`app-debug.apk`** via WhatsApp or Google Drive to the 5–10 businesses.
   - On each Android phone: tap **`app-debug.apk`**, choose **Settings → Allow from this source** if prompted, then tap **Install**.

> **Important for Google Sign-In on GitHub-built APKs:**
> On the same green **Build StockPulse NG APK** summary page, copy the **SHA-1** shown under *StockPulse NG APK Signing Fingerprints* and add it once in **Firebase Console → Project Settings → Your Android app (`com.aistudio.stockpulseng.krtvqp`) → Add fingerprint**.

## Option 2: Build from the Downloaded `.zip` File (On a Computer)
1. Unzip the downloaded project folder on a Windows or Mac computer.
2. Install **Android Studio** (free from developer.android.com/studio).
3. Open Android Studio → **Open** → select the unzipped **StockPulse NG** folder.
4. Wait for the bottom loading bar ("Gradle sync") to finish.
5. Click **Build → Generate App Bundles or APKs → Build APK(s)**.
6. When it finishes, click **locate** to open the folder containing **`app-debug.apk`**.
