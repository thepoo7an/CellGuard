# CellGuard

CellGuard is a rootless, offline-first Android utility centered on **Modem Mode**: one primary action prepares the phone's cellular path, opens Android Hotspot controls, and then monitors signal, route, temperature, and tethering state. Detailed telemetry, sequential HTTPS probes, throughput tests, and conservative diagnostics remain available as advanced tools.

## Modem Mode

- **Standard mode** works without special access. On Android 8 it can disable Wi-Fi client mode after the user presses Prepare, then opens the system Hotspot page for one final manual switch tap.
- **Optional one-tap mode** uses an Accessibility service the user must explicitly enable. A short-lived request allows CellGuard to interact only with English Hotspot controls inside `com.android.settings`; the request expires after 20 seconds and screen content is neither collected nor stored.
- Direct tethering APIs require privileged Android permissions unavailable to a normal app. The manual system-control fallback therefore remains the reliable path when an OEM changes its Settings UI.
- The initial automation target is the English ZenUI/Android 8 interface on the ASUS Zenfone 3 ZE520KL. Other devices always retain the standard fallback.

## Measurement and capability boundaries

- A stability check is an application-layer HTTPS request. CellGuard reports response time, adjacent-response variation, and the percentage of those probes that fail; it does **not** claim ICMP round-trip time or transport packet loss.
- Probes follow Android's active default route. If Wi-Fi is the default, the result is not a cellular-only measurement.
- CellGuard can help compare placement, LTE/5G mode, endpoint, temperature, congestion, and time-of-day conditions. It can open relevant Android settings, but cannot select a tower, lock bands, increase RF power, bypass carrier tethering policy, or replace firmware/baseband modem functions.
- Session conclusions require at least three network samples. Short or empty sessions are marked as insufficient data rather than healthy, and report duration excludes explicit paused intervals.
- Custom probe and download endpoints must use HTTPS. Telemetry stays local, is excluded from backup/device transfer, and is pruned according to the configured retention period.

## Android package

- **Application ID / namespace:** `io.github.thepoo7an.cellguard`
- **Minimum SDK:** Android 7.0 (API 24)
- **Target SDK:** Android 16 (API 36)
- **Version source:** [`version.properties`](version.properties)

The hardware declarations for telephony, location, GPS, and Wi-Fi are optional, so the APK remains installable on phones, foldables, and tablets that do not expose every feature.

## Release hardening

Release builds use the optimized default Android rules plus [`app/proguard-rules.pro`](app/proguard-rules.pro):

- R8 code shrinking, optimization, and obfuscation (`isMinifyEnabled = true`)
- Android resource shrinking (`isShrinkResources = true`)
- keep rules limited to CellGuard's Room/reflection/persisted-enum contracts
- generated `mapping.txt`, effective R8 configuration, seeds, and usage reports retained in the CI artifact
- APK signature and manifest metadata verification before publishing
- production signing secrets exposed only to a guarded tag build or an explicitly requested manual release build
- Gradle 9.9.4 wrapper distribution pinned with its SHA-256 checksum

## Build locally

### Prerequisites

- JDK 21
- Android SDK platform 36.1 and Build Tools 36.0.0

### Debug APK

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

### Unsigned release validation

This executes R8 and resource shrinking without requiring access to the production signing key:

```bash
./gradlew :app:lintRelease :app:assembleRelease :app:bundleRelease
```

An unsigned release is a validation artifact and cannot be installed or published.

### Signed release

Set all three required environment variables together. `KEY_ALIAS` is optional and defaults to `upload`.

```bash
export KEYSTORE_PATH=/absolute/path/to/cellguard-upload.jks
export STORE_PASSWORD='your-keystore-password'
export KEY_PASSWORD='your-key-password'
export KEY_ALIAS='upload'
./gradlew :app:assembleRelease :app:bundleRelease
```

Never commit a keystore or signing password. Losing the release key prevents publishing compatible updates to the same application ID.

## GitHub Actions

[`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) runs on pull requests and pushes to `main`:

1. installs JDK 21 and Android SDK 36.1;
2. runs all unit tests and release lint;
3. builds a signed debug APK;
4. builds an R8 release APK/AAB, using an ephemeral CI-only key when production secrets are unavailable;
5. verifies R8 reports, APK/AAB signatures, and APK manifest metadata;
6. uploads APK/AAB files, SHA-256 checksums, and an R8 mapping archive.

The `release-ci` artifacts are installable so R8 behavior can be tested on a device, but their temporary signature is not suitable for distribution and cannot update a production-signed install.

A `v*` tag is stricter: the tag must match `VERSION_NAME`, point to a commit on `main`, and have complete production release-signing secrets. Only then does the workflow publish a signed GitHub Release. It will never silently publish a CI-key, unsigned, or debug build as a production release.

See [`RELEASING.md`](RELEASING.md) for the first-release checklist and signing-secret setup.
