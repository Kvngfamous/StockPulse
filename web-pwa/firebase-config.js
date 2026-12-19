// StockPulse NG — Shared Firebase Project & Named Database Config
// Project ID & Firestore Database ID MUST match the Android app exactly.
export const DEFAULT_FIREBASE_CONFIG = {
  projectId: 'gen-lang-client-0585721664',
  authDomain: 'gen-lang-client-0585721664.firebaseapp.com',
  storageBucket: 'gen-lang-client-0585721664.firebasestorage.app',
  messagingSenderId: '517633466184',
  apiKey: 'AIzaSyDuUSGYIGmPGZgOrpIVFt1DlHInvk5C5Zo',
  appId: '1:517633466184:web:5c0e4835d9c2377edbdd7d',
  databaseId: 'ai-studio-android-stockpul-ac8ade6e-fae0-4ada-990c-ee71bd247d1e',
};

const STORAGE_KEY = 'stockpulse_ng_firebase_web_cfg';

export function getFirebaseConfig() {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) || 'null');
    if (saved && saved.apiKey && saved.appId) {
      return {
        ...DEFAULT_FIREBASE_CONFIG,
        ...saved,
        projectId: saved.projectId || DEFAULT_FIREBASE_CONFIG.projectId,
        databaseId: saved.databaseId || DEFAULT_FIREBASE_CONFIG.databaseId,
      };
    }
  } catch (_) {}
  return { ...DEFAULT_FIREBASE_CONFIG };
}

export function saveFirebaseConfig(cfg) {
  const merged = {
    ...DEFAULT_FIREBASE_CONFIG,
    apiKey: String(cfg.apiKey || '').trim(),
    appId: String(cfg.appId || '').trim(),
    authDomain: String(cfg.authDomain || DEFAULT_FIREBASE_CONFIG.authDomain).trim(),
    projectId: String(cfg.projectId || DEFAULT_FIREBASE_CONFIG.projectId).trim(),
    storageBucket: String(cfg.storageBucket || DEFAULT_FIREBASE_CONFIG.storageBucket).trim(),
    messagingSenderId: String(cfg.messagingSenderId || DEFAULT_FIREBASE_CONFIG.messagingSenderId).trim(),
    databaseId: String(cfg.databaseId || DEFAULT_FIREBASE_CONFIG.databaseId).trim(),
  };
  localStorage.setItem(STORAGE_KEY, JSON.stringify(merged));
  return merged;
}

export function isFirebaseConfigured(cfg = getFirebaseConfig()) {
  return Boolean(cfg.apiKey && cfg.appId && cfg.projectId && cfg.databaseId);
}
