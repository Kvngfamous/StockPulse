// StockPulse NG — In-App Camera Barcode Scanner & Photo Capture (iPhone/iPad Safari compatible)
import { compressDrawableToRawBase64, esc } from './utils.js';

export function openBarcodeScanner({ title = 'Scan Barcode', continuous = false, onScan }) {
  const modalRoot = document.getElementById('modal-root');
  const backdrop = document.createElement('div');
  backdrop.className = 'modal-backdrop';
  backdrop.innerHTML = `
    <div class="modal-sheet">
      <div class="modal-header">
        <h3>📷 ${esc(title)}</h3>
        <button class="icon-btn" id="scan-close" aria-label="Close">✕</button>
      </div>
      <div class="modal-body">
        <div class="scanner-box" id="scanner-stage">
          <div id="html5-reader"></div>
        </div>
        <p id="scan-status" class="text-muted" style="font-size:12.5px;margin:0 0 10px;text-align:center;">
          Point camera at the barcode or enter it below.
        </p>
        <div class="search-bar" style="margin-bottom:0;">
          <input type="text" id="scan-manual-input" placeholder="Type barcode / SKU manually..." autocomplete="off" />
          <button class="btn btn-primary btn-sm" id="scan-manual-go">OK</button>
        </div>
      </div>
    </div>
  `;
  modalRoot.appendChild(backdrop);

  let html5Qr = null;
  let lastCode = '';
  let lastAt = 0;
  let closed = false;

  const stopCamera = async () => {
    if (html5Qr) {
      try {
        if (html5Qr.isScanning) await html5Qr.stop();
        html5Qr.clear();
      } catch (_) {}
      html5Qr = null;
    }
  };

  const close = async () => {
    if (closed) return;
    closed = true;
    await stopCamera();
    backdrop.remove();
  };

  const handleDecoded = (text) => {
    const cleaned = String(text || '').trim();
    if (!cleaned) return;
    const now = Date.now();
    if (cleaned === lastCode && now - lastAt < 1400) return;
    lastCode = cleaned;
    lastAt = now;
    try { navigator.vibrate?.(40); } catch (_) {}
    onScan(cleaned);
    if (continuous) {
      const st = backdrop.querySelector('#scan-status');
      if (st) st.textContent = `Scanned: ${cleaned} — ready for next item`;
    } else {
      close();
    }
  };

  backdrop.querySelector('#scan-close').addEventListener('click', close);
  backdrop.addEventListener('click', (e) => {
    if (e.target === backdrop) close();
  });
  backdrop.querySelector('#scan-manual-go').addEventListener('click', () => {
    const val = backdrop.querySelector('#scan-manual-input').value.trim();
    if (val) {
      handleDecoded(val);
      backdrop.querySelector('#scan-manual-input').value = '';
    }
  });
  backdrop.querySelector('#scan-manual-input').addEventListener('keydown', (e) => {
    if (e.key === 'Enter') {
      e.preventDefault();
      backdrop.querySelector('#scan-manual-go').click();
    }
  });

  // Start camera via html5-qrcode (supports EAN-13, EAN-8, UPC-A, Code128, QR on iOS Safari)
  (async () => {
    const statusEl = backdrop.querySelector('#scan-status');
    try {
      if (typeof window.Html5Qrcode === 'undefined') {
        statusEl.textContent = 'Camera scanner library still loading — type barcode below or retry.';
        return;
      }
      html5Qr = new window.Html5Qrcode('html5-reader');
      await html5Qr.start(
        { facingMode: 'environment' },
        {
          fps: 10,
          qrbox: { width: 250, height: 140 },
          aspectRatio: 1.33,
        },
        (decodedText) => handleDecoded(decodedText),
        () => {}
      );
      statusEl.textContent = continuous
        ? 'Live scanning ON — each scan adds +1'
        : 'Align barcode inside the box';
    } catch (err) {
      statusEl.textContent = 'Camera unavailable or permission denied. Enter barcode manually below.';
    }
  })();

  return { close };
}

export function openCameraPhotoCapture({ onCaptured }) {
  const modalRoot = document.getElementById('modal-root');
  const backdrop = document.createElement('div');
  backdrop.className = 'modal-backdrop';
  backdrop.innerHTML = `
    <div class="modal-sheet">
      <div class="modal-header">
        <h3>📸 Take Product Photo</h3>
        <button class="icon-btn" id="cam-close" aria-label="Close">✕</button>
      </div>
      <div class="modal-body">
        <div class="scanner-box">
          <video id="cam-video" playsinline autoplay muted></video>
        </div>
        <p id="cam-status" class="text-muted" style="font-size:12.5px;text-align:center;margin:0;">
          Frame the product clearly in good light.
        </p>
      </div>
      <div class="modal-footer">
        <button class="btn btn-secondary" id="cam-cancel">Cancel</button>
        <button class="btn btn-primary" id="cam-snap">📸 Capture</button>
      </div>
    </div>
  `;
  modalRoot.appendChild(backdrop);

  let stream = null;
  const video = backdrop.querySelector('#cam-video');
  const statusEl = backdrop.querySelector('#cam-status');
  const snapBtn = backdrop.querySelector('#cam-snap');

  const stop = () => {
    if (stream) {
      stream.getTracks().forEach((t) => t.stop());
      stream = null;
    }
    backdrop.remove();
  };

  backdrop.querySelector('#cam-close').addEventListener('click', stop);
  backdrop.querySelector('#cam-cancel').addEventListener('click', stop);

  (async () => {
    try {
      stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: { ideal: 'environment' }, width: { ideal: 640 }, height: { ideal: 480 } },
        audio: false,
      });
      video.srcObject = stream;
    } catch (_) {
      statusEl.textContent = 'Camera access denied. Use the Gallery button instead.';
      snapBtn.disabled = true;
    }
  })();

  snapBtn.addEventListener('click', () => {
    if (!video.videoWidth || !video.videoHeight) return;
    const raw = compressDrawableToRawBase64(video, video.videoWidth, video.videoHeight);
    stop();
    if (raw) onCaptured(raw);
  });
}
