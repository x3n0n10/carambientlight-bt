# carambientlight-bt

An unofficial, modern replacement for the official Android/iOS apps ("AmbientLight+",
"AmbientLight" by LIZHAO) used to control cheap BLE-connected car ambient-light kits - the
ones whose Bluetooth module usually shows up with a name starting with **"ATW"**. Native
Kotlin + Jetpack Compose, plain Material 3 controls (sliders, switches, chips - no
drag-image widgets or custom canvas pickers), and a UI that's a single scrollable screen
instead of five separate tabs for what amounts to five sliders and a colour picker.

## Why this exists

The official apps work, but they're dated, cluttered, and (per the Play Store reviews)
increasingly broken on recent Android versions. Neither publishes its Bluetooth protocol, so
this project reverse-engineered it by decompiling the official Android app's bytecode. See
[PROTOCOL.md](PROTOCOL.md) for the full writeup, including which parts are verified vs.
still assumptions - **this has not yet been tested against real hardware**, only built and
statically verified (see the build-status note below).

## Screenshots

Real renders of the actual Compose UI (via [Paparazzi](https://github.com/cashapp/paparazzi),
not mockups) — see [Regenerating screenshots](#regenerating-screenshots) below for how to
reproduce/update these.

| Connect (devices found) | Control (light) | Control (dark) |
|---|---|---|
| ![](app/src/test/snapshots/images/dev.x3n0n10.carambientlight_ScreenshotTest_connectScreen_withDiscoveredDevices.png) | ![](app/src/test/snapshots/images/dev.x3n0n10.carambientlight_ScreenshotTest_controlScreen_lightTheme.png) | ![](app/src/test/snapshots/images/dev.x3n0n10.carambientlight_ScreenshotTest_controlScreen_darkTheme.png) |

## Project layout

- **`:protocol`** — pure Kotlin/JVM module with no Android dependency. Contains
  `LedProtocol.kt`, the command/response framing and byte-format logic reverse-engineered
  from the official app, plus unit tests. Buildable and testable with plain Gradle + Maven
  Central; no Android SDK required.
- **`:app`** — the Android application: Compose UI, a BLE (GATT) transport, and a small
  ViewModel wiring the two together. Also has
  [Paparazzi](https://github.com/cashapp/paparazzi) screenshot tests
  (`app/src/test/kotlin/.../ScreenshotTest.kt`) that render key screens headlessly (no
  emulator needed) and compare against the golden images above on every CI run.

## Building

```
./gradlew :protocol:test              # pure-JVM protocol logic + tests, no Android SDK needed
./gradlew :app:assembleDebug          # needs the Android SDK + Google's Maven repo
./gradlew :app:verifyPaparazziDebug   # screenshot regression tests, needs the Android SDK
```

Every push and PR also runs in [GitHub Actions](.github/workflows/build.yml), which builds a
debug APK you can download from the run's Artifacts tab without building locally at all.

### Regenerating screenshots

After a UI change, update the golden images with:

```
./gradlew :app:recordPaparazziDebug
```

and commit the changed PNGs under `app/src/test/snapshots/images/`.

### Building a release APK

Debug builds (above) are unminified and signed with the shared, checked-in
`debug.keystore` - fine for day-to-day sideloading, but noticeably larger than necessary and
not signed with a key you actually control.

```
./gradlew :app:assembleRelease
```

turns on R8 minification and resource shrinking (confirmed against a clean build: no
missing-rule warnings, nothing in this app relies on reflection). It shrinks the APK from
~24MB down to under 2MB.

To get a *signed*, directly installable APK out of that instead of
`app-release-unsigned.apk`, generate your own release keystore once - **do not** reuse
`debug.keystore` for this:

```
keytool -genkeypair -v -keystore carambientlight-bt-release.keystore -alias carambientlight-bt \
  -keyalg RSA -keysize 2048 -validity 10000
```

then add these four keys to your own `local.properties` (already gitignored):

```
release.storeFile=/absolute/path/to/carambientlight-bt-release.keystore
release.storePassword=...
release.keyAlias=carambientlight-bt
release.keyPassword=...
```

`./gradlew :app:assembleRelease` then produces a signed
`app/build/outputs/apk/release/app-release.apk`. Without those four keys set, the same
command still succeeds but leaves the output unsigned instead of failing.

**Back up that keystore and its passwords somewhere safe.** Android refuses to install an
update signed with a different key over an existing install, so losing it means every
future release is a fresh reinstall rather than an in-place update.

Open the project root in Android Studio (Koala or newer) and it will pick up both modules
automatically. `:app` needs `compileSdk 34` / a recent Android SDK installed via Android
Studio's SDK Manager.

> **Build status:** `./gradlew :protocol:test`, `./gradlew :app:assembleDebug`,
> `./gradlew :app:assembleRelease`, and `./gradlew :app:verifyPaparazziDebug` have all been
> run end-to-end against a real Android SDK (platform 34 / build-tools 34.0.0) and pass, and
> the resulting APKs were inspected with `aapt dump badging` to confirm the package name,
> permissions, and min/target SDK. It has **not** been installed on a device or connected to
> real hardware yet, so functional behaviour (scanning, connecting, the actual over-the-air
> command/status round trip, and the flagged protocol assumptions above) is still unverified.

## Using the app

1. Power on your car's LED controller and open the app.
2. Grant the Bluetooth permission when asked, then tap **Scan**.
3. Tap your device in the list (it usually shows up with a name starting with "ATW") to
   connect.

From then on, opening the app auto-connects to that same device. The GATT connection is
torn down the moment the app leaves the foreground and re-established when you come back -
it doesn't sit connected to the light in the background.

Zones (labelled "Zone 1/2/3" in the color section) map to whatever the device calls "disk 1/2/3"
internally - single-strip kits only respond to Zone 1; try the others if you have a
multi-zone kit and nothing in Zone 1 seems to affect a given strip.

Settings (gear icon) also has an **Installer Setup** screen - the same strip-wiring/DIP-switch/
key-learning/factory-reset settings the official app hides behind a fake PIN screen (see
[PROTOCOL.md](PROTOCOL.md#installersetup-commands)), here behind an honest warning dialog
instead. Not needed for day-to-day use - it's there for the initial install, or if you
suspect a strip's pixel count or wiring direction is misconfigured.

## Contributing back

This covers what the official app exposes for day-to-day use (power, per-zone RGB colour,
brightness, effect speed, the 21 built-in animated effects) and for initial setup (strip
counts/directions, DIP switches, key learning, self-test, factory reset). Not covered: the
custom 8-colour palette command, the music-reactive "symphony" mode, and firmware OTA
updates (that one depends entirely on the official app's own cloud API for firmware files,
which this project has no access to, and writes raw bytes to flash with no safety net - not
worth the risk for a feature nobody could actually use without it). If you want one of those
and can help pin down its exact byte format (either from further static analysis or a live
capture), please open an issue/PR.

If you capture a Bluetooth HCI snoop log (Android Developer Options → "Enable Bluetooth HCI
snoop log") while operating the official app, or otherwise find a place this gets the
protocol wrong, that's exactly the kind of ground-truth this project is missing - please
share it.

## License

[MIT](LICENSE). This is an independent, unofficial project, not affiliated with, endorsed
by, or supported by the makers of AmbientLight+/AmbientLight or LIZHAO - those names belong
to their respective owners. Everything in this repository (code and documentation) is this
project's own original work; the protocol it implements was learned by decompiling the
official app for interoperability, not by copying its code, and no code or assets from
either official app are included here.
