# PlainScan status

Updated 2026-12-01 (1.0.1).

## Done

- Android app 1.0.1 (new graphite and amber look, corner marks while the
  camera is live, monospace links, Open ignores taps through overlays): live camera scanning, "Scan an image" through the system
  picker, result card with Open (http/https only), Copy and Share.
- minSdk 21 (Android 5.0), targetSdk 36 (Google Play's rule since 31 Aug 2026),
  compileSdk 37.
- Release APK about 150 KB, AAB about 255 KB. Only permission: CAMERA (checked with
  `aapt2 dump permissions`). No AndroidX, no Play services, one dependency
  (ZXing core 3.5.4).
- 14 JVM unit tests (codes drawn by ZXing's writers, no image files) and
  `lintRelease` with no errors, all run in Docker.
- Tested on emulators (signed release APK):
  - Android 16 phone: permission prompt, live preview edge to edge, image
    picker reading a link, Wi-Fi, `javascript:` (shown as text, no Open) and
    EAN-13; Open hands the link to the browser; Back closes the result.
  - Landscape at 200% text size (result kept across the rotation).
  - Tablet size (2560x1600): card capped at 560dp.
  - Android 5.0: launch, file chooser, EAN-13 read, Copy, Back. The emulator's
    own camera service crashes on this old image, so the app shows "camera
    isn't available" there; live scanning on 5.0 is untested.
  - Not tested: live decoding of a real code through a camera. The emulator's
    virtual camera can't be aimed at a code without its window. Frame decoding
    is covered by unit tests; a real phone is the next check.
- `store/` assets: phone screenshots cropped to 1080x2160 (Play allows at most
  2:1), all without alpha; icon 512x512 32-bit PNG; feature graphic 1024x500.
  The screenshots show the emulator's virtual room; shots from a real phone
  would look better.
- Release key made: `~/.config/plainscan-android/` in Ubuntu (chmod 600,
  outside the repo). Certificate SHA-256:
  `5b:b6:e3:3a:95:a0:24:6b:f9:d6:e2:e2:b4:65:36:12:20:a3:62:8b:9b:7a:16:38:5a:43:26:9b:99:c1:fa:ed`.
- Store texts: `store/listing.md`, `store/play-console.md`; privacy policy
  `PRIVACY.md`; icon and feature graphic in `store/`.

- Web version 1.0.0 in `web/` (README, "Web version"): live camera, image
  file, drop and paste, the same result card. zxing-wasm 3.1.7 vendored, CSP
  with `connect-src 'self'`, service worker for offline use.
  - 17 Node tests in Docker (`node:22.23.5-bookworm-slim`): codes drawn by
    zxing-wasm's writer are read back through `scan.js` (QR link, punycode host,
    `javascript:`, Wi-Fi, EAN-13 upright and turned, Data Matrix, Code 128,
    inverted QR), link-safety cases, the vendored files against the pinned
    package, and the service worker's file list and `VERSION` hash.
  - The headless browser check below was a one-off run and is not in the repo.
  - Headless Chromium 156 in Docker, with a fake camera showing a QR code:
    read the code live, no requests outside the page's own site, no console
    errors or CSP reports, installable (no installability errors), reloads
    and scans offline through the service worker, Escape closes the result.
  - Built-in browser (Chromium): drop an image, QR link with punycode host,
    EAN-13 as a product number.
  - Not tested: a real webcam, Firefox, Edge, and installing it from a
    browser's menu.

- Download page `site/` and `.github/workflows/pages.yml` (actions pinned to
  commit SHAs): publishes the page and the web version (`/app/`) to GitHub
  Pages. Checked in the built-in browser at desktop and phone width.
- `PRIVACY.md` covers the website and the web version.

## Waiting for Mohan

- Push the 1.0.1 commit; then the release (`PlainScan.apk`) and turning on
  Pages (source: GitHub Actions) can go ahead.
- Google Play developer account, identity check, and the closed test (see the
  report in the session, and `store/listing.md`).
- Back up `~/.config/plainscan-android/` somewhere safe. Losing it means Play
  updates need an upload-key reset through Google support.

## Next

- Web version: try it with a real webcam in Chrome, Edge and Firefox.
- Retake `phone-3-wifi` and the tablet screenshots in the new look.
- Open a scanned image shared from another app (ACTION_SEND image/*).
- Translations.
