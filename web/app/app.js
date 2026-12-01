import { read, useDecoder } from "./scan.js";

useDecoder({ locateFile: (file) => new URL(`vendor/zxing-wasm/dist/reader/${file}`, import.meta.url).href });

const HINT = "Point the camera at a QR code or barcode";
const NO_PERMISSION = "Camera access is off. Allow it in the browser's site settings to scan live, or scan a saved image.";
const NO_CAMERA = "The camera isn't available. You can still scan a saved image.";
const MAX_FRAME_SIDE = 1280;
const MAX_IMAGE_SIDE = 2048;

const $ = (id) => document.getElementById(id);
const video = $("preview");
const status = $("status");
const allowCamera = $("allow-camera");
const torch = $("torch");
const viewfinder = $("viewfinder");
const result = $("result");
const open = $("open");
const share = $("share");
const file = $("file");
const canvas = document.createElement("canvas");
const context = canvas.getContext("2d", { willReadFrequently: true });

let stream = null;
let wantCamera = true; // false once the camera is refused or missing, until "Allow camera"
let paused = false;
let shown = null;
let torchOn = false;
let toastTimer = 0;

// ---- Camera ----

async function startCamera() {
  if (stream || document.hidden) return;
  if (!navigator.mediaDevices?.getUserMedia) return cameraFailed(NO_CAMERA);
  let next;
  try {
    next = await navigator.mediaDevices.getUserMedia({
      video: { facingMode: "environment", width: { ideal: 1920 }, height: { ideal: 1080 } },
    });
  } catch (error) {
    return cameraFailed(error.name === "NotAllowedError" ? NO_PERMISSION : NO_CAMERA, error.name === "NotAllowedError");
  }
  if (stream || document.hidden) return next.getTracks().forEach((t) => t.stop());
  stream = next;
  video.srcObject = stream;
  video.play().catch(() => {});
  allowCamera.hidden = true;
  status.textContent = HINT;
  torch.hidden = !stream.getVideoTracks()[0].getCapabilities?.().torch;
  viewfinder.hidden = shown !== null;
  scanFrames(stream);
}

function cameraFailed(message, canAsk = false) {
  wantCamera = false;
  status.textContent = message;
  allowCamera.hidden = !canAsk;
  torch.hidden = true;
  viewfinder.hidden = true;
}

/** Turns the camera off (its light too) while the page is hidden, as the app does when paused. */
function stopCamera() {
  stream?.getTracks().forEach((t) => t.stop());
  stream = null;
  video.srcObject = null;
  viewfinder.hidden = true;
  setTorch(false);
}

/** Decodes one frame at a time, for as long as this stream is the live one. */
async function scanFrames(live) {
  while (stream === live) {
    if (!paused && video.readyState >= video.HAVE_CURRENT_DATA) {
      const code = await read(grab(video, video.videoWidth, video.videoHeight, MAX_FRAME_SIDE), false).catch(() => null);
      if (code && stream === live && !paused) show(code);
    }
    await new Promise((done) => setTimeout(done, 100));
  }
}

function setTorch(on) {
  torchOn = on;
  torch.setAttribute("aria-pressed", String(on));
  torch.setAttribute("aria-label", on ? "Turn the light off" : "Turn the light on");
  stream?.getVideoTracks()[0].applyConstraints({ advanced: [{ torch: on }] }).catch(() => {});
}

/** The picture as ImageData, scaled down to at most [maxSide] on the long side. */
function grab(source, width, height, maxSide) {
  const scale = Math.min(1, maxSide / Math.max(width, height));
  canvas.width = Math.round(width * scale);
  canvas.height = Math.round(height * scale);
  context.drawImage(source, 0, 0, canvas.width, canvas.height);
  return context.getImageData(0, 0, canvas.width, canvas.height);
}

// ---- Scanning a saved image (picker, drop or paste) ----

async function scanImage(image) {
  if (!image) return;
  paused = true;
  const before = status.textContent;
  status.textContent = "Reading the image…";
  let code = null;
  try {
    const bitmap = await createImageBitmap(image);
    code = await read(grab(bitmap, bitmap.width, bitmap.height, MAX_IMAGE_SIDE), true);
    bitmap.close();
  } catch {
    // not an image the browser can open
  }
  status.textContent = before;
  if (code) {
    show(code);
  } else {
    paused = shown !== null;
    toast("No code found in that image");
  }
}

// ---- The result ----

function show(scan) {
  shown = scan;
  paused = true;
  $("result-kind").textContent = `${scan.label} · ${scan.kind}`;
  $("result-text").textContent = scan.text;
  $("result-text").classList.toggle("link", Boolean(scan.link));
  // Links show the exact address and its site before anything can open them.
  $("result-host").hidden = !scan.host;
  $("result-site").textContent = scan.host ?? "";
  viewfinder.hidden = true;
  open.hidden = !scan.link;
  share.hidden = !navigator.share;
  status.hidden = true;
  $("actions").hidden = true;
  result.hidden = false;
  result.focus();
}

function hideResult() {
  shown = null;
  result.hidden = true;
  status.hidden = false;
  $("actions").hidden = false;
  viewfinder.hidden = !stream;
  paused = false;
}

function toast(message) {
  const element = $("toast");
  element.textContent = message;
  element.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (element.hidden = true), 2500);
}

// ---- Wiring ----

allowCamera.addEventListener("click", () => {
  wantCamera = true;
  startCamera();
});
$("pick-image").addEventListener("click", () => file.click());
file.addEventListener("change", () => {
  scanImage(file.files[0]);
  file.value = "";
});
torch.addEventListener("click", () => setTorch(!torchOn));
open.addEventListener("click", () => shown?.link && window.open(shown.link, "_blank", "noopener,noreferrer"));
$("copy").addEventListener("click", () => {
  if (!shown) return;
  // clipboard is missing on insecure (non-https) pages: that rejects too.
  Promise.resolve(shown.raw).then((text) => navigator.clipboard.writeText(text)).then(() => toast("Copied"), () => toast("Couldn't copy"));
});
share.addEventListener("click", () => shown && navigator.share({ text: shown.raw }).catch(() => {}));
$("scan-again").addEventListener("click", hideResult);
document.addEventListener("keydown", (event) => {
  if (event.key === "Escape" && shown) hideResult();
});

document.addEventListener("paste", (event) => {
  scanImage([...event.clipboardData.files].find((f) => f.type.startsWith("image/")));
});
document.addEventListener("dragover", (event) => event.preventDefault());
document.addEventListener("drop", (event) => {
  event.preventDefault();
  scanImage([...event.dataTransfer.files].find((f) => f.type.startsWith("image/")));
});

document.addEventListener("visibilitychange", () => {
  if (document.hidden) stopCamera();
  else if (wantCamera) startCamera();
});

if ("serviceWorker" in navigator) navigator.serviceWorker.register("sw.js").catch(() => {});
startCamera();
