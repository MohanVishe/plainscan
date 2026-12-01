# PlainScan status

Updated 2026-12-01.

## Done

- Android app 1.0.0: live camera scanning, "Scan an image" through the system
  picker, result card with Open (http/https only), Copy and Share.
- minSdk 21 (Android 5.0), targetSdk 36 (Google Play's rule since 31 Aug 2026),
  compileSdk 37.
- Release APK about 140 KB, AAB about 255 KB. Only permission: CAMERA (checked with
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

## Waiting for Mohan

- Yes to create the public GitHub repo `mohanvishe/plainscan` and push. The
  privacy policy URL in the store listing works only after that.
- Google Play developer account, identity check, and the closed test (see the
  report in the session, and `store/listing.md`).
- Back up `~/.config/plainscan-android/` somewhere safe. Losing it means Play
  updates need an upload-key reset through Google support.

## Next

- Web version for Windows and Linux (any browser, installable as a PWA): ZXing
  in WebAssembly, since `BarcodeDetector` is missing from desktop Chrome on
  Windows and Linux.
- Open a scanned image shared from another app (ACTION_SEND image/*).
- Translations.
