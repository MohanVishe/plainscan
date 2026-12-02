# PlainScan

A small, private QR code and barcode scanner for Android, with a
[web version](#web-version) for Windows and Linux.

- One permission: the camera. No internet access, so nothing you scan leaves the phone.
- No ads, accounts, analytics, history or Google Play services.
- Scans live from the camera, or from a saved image through Android's own picker.
- Links are never opened on their own. You see the full address and its site
  first, then choose Open, Copy or Share. Only `http` and `https` links get an
  Open button.
- Android 5.0 and later. Phones, tablets, foldables, both orientations, notches.
- The APK is about 150 KB.

**Download:** [mohanvishe.github.io/plainscan](https://mohanvishe.github.io/plainscan/)
has the signed APK, install steps and checksums, and the web version at
[/app/](https://mohanvishe.github.io/plainscan/app/). Every APK is also on the
[releases page](https://github.com/MohanVishe/plainscan/releases).

Reads QR, Data Matrix, Aztec, PDF417, EAN-13/8, UPC-A/E, Code 128/39/93,
Codabar, ITF and GS1 DataBar, with [ZXing](https://github.com/zxing/zxing).

Privacy policy: [PRIVACY.md](PRIVACY.md).

**Project page:** [mohanvishe.vercel.app/projects/plainscan](https://mohanvishe.vercel.app/projects/plainscan) · more projects at [mohanvishe.vercel.app](https://mohanvishe.vercel.app)

## How it works

| File | Does |
|---|---|
| `MainActivity.kt` | The one screen: camera permission, the image picker, the result card, edge-to-edge insets |
| `CameraScanner.kt` | Camera preview and decoding on a background thread |
| `Decoder.kt` | ZXing decoding, and what a result shows: its type, and whether it is a link that may be opened |
| `NarrowLayout.kt` | Keeps the controls at most 560dp wide on tablets and sideways phones |

The app is built from Android's own views, with no AndroidX or Jetpack
libraries. ZXing core is the only dependency. That is what keeps it small and
lets one APK run on Android 5.0 through 16.

The camera uses `android.hardware.Camera`. It is deprecated, but it behaves the
same on every version, while Camera2 is unreliable on older phones that only
emulate it. Frames are decoded one at a time, with every other frame turned 90°,
so barcodes read whichever way the phone is held. Images from the picker are
scaled to at most 2048 pixels on the long side and tried harder: both
binarizers, inverted colours, and turned 90°.

### Why Android 5.0 is the floor

`minSdk` is 21. Android 4.4 and older are a very small share of phones still in
use, and they lack framework features the app is built on: ripple buttons and
vector icons arrived in Android 5.0, and window insets listeners in 4.4W. Going
lower would mean bundling compatibility libraries, which is what the app avoids
to stay small. Tested on Android 5.0 and 16 emulators.

## Run locally

Everything builds in Docker: JDK 21 and the Android SDK in the image, Gradle
from the checksum-pinned wrapper. Nothing is installed on the host.

1. Open the folder from Ubuntu: `cd ~/workspace/personal/projects/plainscan && code .`
2. VS Code → **Reopen in Container**
3. Run the tests and build: `./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease`
4. The APK is in `app/build/outputs/apk/release/`.

Without VS Code, from this folder in Ubuntu:

```bash
docker build -t plainscan-android-dev .devcontainer
docker run --rm -u ubuntu -v "$PWD":/workspace -w /workspace \
  -v plainscan-gradle:/home/ubuntu/.gradle plainscan-android-dev \
  ./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
```

### Signing

Release builds are unsigned unless `PS_SIGNING` points at a properties file
kept outside the repository:

```properties
storeFile=/keys/release.jks
storePassword=…
keyAlias=plainscan
keyPassword=…
```

```bash
docker run --rm -u ubuntu -e PS_SIGNING=/keys/keystore.properties \
  -v ~/.config/plainscan-android:/keys:ro \
  -v "$PWD":/workspace -w /workspace \
  -v plainscan-gradle:/home/ubuntu/.gradle plainscan-android-dev \
  ./gradlew :app:assembleRelease :app:bundleRelease
```

`bundleRelease` makes the `.aab` for Google Play. Every update must be signed
with the same key. Keep a copy of the key and its passwords somewhere safe.

### Test on an emulator

`.devcontainer/emulator.Dockerfile` adds headless emulators with plain AOSP
images (no Google apps): `phone` and `tablet` on Android 16, and `old` on
Android 5.0. They need KVM:

```bash
docker build -t plainscan-android-emu -f .devcontainer/emulator.Dockerfile .devcontainer
docker run -d --name plainscan-emu --device /dev/kvm --group-add "$(getent group kvm | cut -d: -f3)" \
  -v "$PWD/app/build/outputs/apk":/apk:ro plainscan-android-emu \
  emulator -avd phone -no-window -no-audio -camera-back virtualscene
docker exec plainscan-emu adb install /apk/release/PlainScan-1.0.1-release.apk
```

The `old` AVD has no SD card, so the picker has nothing to show. Make one with
`mksdcard 64M sd.img` (it comes with the emulator) and start with `-sdcard sd.img`.
Its emulated camera service crashes on that old image, so the app correctly
reports the camera as unavailable there; test live scanning on Android 16.

## Web version

`web/app/` is the same scanner as a web page that installs as an app (a PWA).
It is written for current Chrome, Edge and Firefox on Windows and Linux, and
tested in Chromium.

- Scans live from the camera, from an image file ("Scan an image"), or from an
  image dropped or pasted onto the page.
- The same result card: the full address and its host in punycode before
  anything opens, Open only for `http` and `https`, Copy, and Share where the
  browser supports it. Escape closes the result.
- Decoding uses [zxing-wasm](https://github.com/Sec-ant/zxing-wasm) 3.1.7, which
  is ZXing-C++ compiled to WebAssembly. It is pinned in `package-lock.json` and
  served from `web/app/vendor/`, never from a CDN. Desktop Chrome on Windows and
  Linux has no `BarcodeDetector`, so the page brings its own decoder.
- No network requests after loading, and no analytics. The Content Security
  Policy in `index.html` allows scripts, styles, images and `fetch` from the
  page's own site only. `fetch` is allowed so the decoder can load its own
  `.wasm` file. After the first visit a service worker keeps every file, so the
  app also works offline.
- The camera needs a secure page: `https://`, or `http://localhost`. The camera
  turns off while the tab is hidden.

| File | Does |
|---|---|
| `app/index.html` | The one screen and its Content Security Policy |
| `app/app.js` | Camera, the image picker, drop and paste, the result card |
| `app/scan.js` | Decoding, and what a result shows: its type, and whether it is a link that may be opened |
| `app/sw.js` | The offline copy of every file. Its `VERSION` ends in a hash of them; `npm test` prints the new value after any change |
| `tools/vendor.mjs` | Copies the pinned decoder from `node_modules` into `app/vendor/` |
| `tools/serve.mjs` | A small static server for testing |

A bare `example.com` counts as a link to `http://example.com`, as ZXing does on
Android. The card shows the address as the browser parsed it, which is exactly
where Open goes: `https:\\host` is shown as `https://host/`, for example.

### Run and test

From `web/` in Ubuntu, in Docker:

```bash
docker run --rm -u "$(id -u):$(id -g)" -e npm_config_cache=/tmp/.npm \
  -v "$PWD":/web -w /web node:22.23.5-bookworm-slim \
  bash -c "npm ci && npm test"
docker run --rm -u "$(id -u):$(id -g)" -p 3100:8080 \
  -v "$PWD":/web -w /web node:22.23.5-bookworm-slim node tools/serve.mjs 8080
```

Then open `http://localhost:3100`. The tests draw codes with zxing-wasm's
writer and read them back through `scan.js` with the vendored decoder. They also
check that the vendored files match the pinned package, and that `sw.js` lists
every file with a matching `VERSION`.

To update the decoder: change the version in `package.json`, run
`npm install && npm run vendor && npm test` in the container, and set `VERSION`
in `sw.js` to the value the failing test prints.

`.github/workflows/pages.yml` publishes the download page (`site/`) and the web
version (at `/app/`) to GitHub Pages on every push to `main` that touches them.
All paths are relative, so any static HTTPS host works too.

### Releasing an APK

1. Raise `appVersion` and `versionCode` in `app/build.gradle.kts`, build the
   signed APK (Signing, above).
2. Put its `sha256sum` and the version in `site/index.html`, commit and push.
3. Copy the APK to `PlainScan.apk` and run
   `gh release create v<version> PlainScan.apk`. The file name matters: the
   download button links to `releases/latest/download/PlainScan.apk`.

## Licence

Apache 2.0, the same as ZXing. See [LICENSE](LICENSE). The web version includes
zxing-wasm (MIT, licence in `web/app/vendor/zxing-wasm/`), which contains
ZXing-C++ (Apache 2.0).
