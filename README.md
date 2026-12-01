# PlainScan

A small, private QR code and barcode scanner for Android.

- One permission: the camera. No internet access, so nothing you scan leaves the phone.
- No ads, accounts, analytics, history or Google Play services.
- Scans live from the camera, or from a saved image through Android's own picker.
- Links are never opened on their own. You see the full address and its site
  first, then choose Open, Copy or Share. Only `http` and `https` links get an
  Open button.
- Android 5.0 and later. Phones, tablets, foldables, both orientations, notches.
- The APK is about 140 KB.

Reads QR, Data Matrix, Aztec, PDF417, EAN-13/8, UPC-A/E, Code 128/39/93,
Codabar, ITF and GS1 DataBar, with [ZXing](https://github.com/zxing/zxing).

Privacy policy: [PRIVACY.md](PRIVACY.md).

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
docker exec plainscan-emu adb install /apk/release/PlainScan-1.0.0-release.apk
```

The `old` AVD has no SD card, so the picker has nothing to show. Make one with
`mksdcard 64M sd.img` (it comes with the emulator) and start with `-sdcard sd.img`.
Its emulated camera service crashes on that old image, so the app correctly
reports the camera as unavailable there; test live scanning on Android 16.

## Licence

Apache 2.0, the same as ZXing. See [LICENSE](LICENSE).
