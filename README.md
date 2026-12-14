# CellGuard — Smart Cellular Connectivity & Download Stability Manager

Rootless, offline-first Android utility for monitoring cellular radio telemetry, internet validation, hotspot stability, HTTPS latency/jitter/packet-loss probes, download throughput simulation, and automated root-cause diagnostics.

## Automated APK Builds (GitHub Actions)

Every push to `main` / `master` or manual trigger in **Actions → Build & Release CellGuard APK** automatically:
1. Installs Android SDK (`API 36.1`) & accepts licenses on `ubuntu-latest`.
2. Runs the `NetworkDiagnosisEngine` unit tests.
3. Builds a signed, directly installable **Debug APK** (zero secrets required).
4. If release signing secrets are configured, also builds a signed **Release APK**.
5. Verifies APK signatures (`apksigner verify`) and device compatibility metadata (`aapt2 dump badging`).
6. Uploads the `.apk` and `SHA256SUMS.txt` as downloadable Artifacts.

### Publishing a GitHub Release
Push a version tag to automatically create a GitHub Release with the installable APK attached:
```bash
git tag v1.0.0
git push origin v1.0.0
```

### Optional: Enabling Signed Release APKs
Add these 3 secrets under **Repository Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64`: Base64-encoded `.jks` keystore containing alias `upload` (`base64 -w 0 my-upload-key.jks`)
- `STORE_PASSWORD`: Keystore password
- `KEY_PASSWORD`: Key password for alias `upload`

## Android Device Compatibility
- **Minimum SDK:** Android 7.0 (API 24)
- **Target SDK:** Android 16 (API 36)
- **ABI:** Universal (all Android ARM64, ARMv7, and x86_64 devices)
- **Hardware:** All optional features (`telephony`, `location`, `gps`, `wifi`) are marked `required="false"` so the APK installs cleanly across phones, foldables, and tablets.
