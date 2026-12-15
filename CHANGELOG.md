# Changelog

All notable changes to CellGuard are documented here.

## Unreleased

## 1.1.0-rc.1 — 2026-12-14

### Added
- A Modem Mode-first dashboard for preparing the phone's cellular path and opening Hotspot controls with one primary action.
- Optional, explicitly enabled Accessibility automation for English Android/ZenUI settings. It acts only after a user request, only inside Android Settings, and expires after 20 seconds.
- Standard no-Accessibility fallback that opens the system Hotspot control for one manual confirmation.
- Cellular-route, VPN, temperature, Hotspot, and automation readiness checks before tethering.

### Changed
- Advanced monitoring and diagnostics remain available but are collapsed behind the primary Modem Mode workflow.
- On Android 8, a user-initiated preparation can disable Wi-Fi client mode before opening Hotspot so cellular can become the upstream route.

## 1.0.0 — 2026-12-14

### Added
- Rootless cellular signal, network validation, hotspot-state, and stability monitoring.
- Sequential HTTPS response-time, response-variation, probe-failure, and download-throughput tests with explicit methodology.
- Persistent monitoring sessions, insufficient-data-aware reports, diagnostics, settings, actionable connection guidance, and rate-limited quality alerts.
- Reproducible Android CI artifacts for APK and Android App Bundle releases.

### Release hardening
- Stable application ID: `io.github.thepoo7an.cellguard`.
- R8 code optimization and obfuscation enabled for release builds.
- Android resource shrinking enabled for release builds.
- R8 mapping files retained as private workflow artifacts for crash deobfuscation.
- HTTPS-only custom endpoints and cleartext traffic disabled.
- Local telemetry excluded from cloud backup/device transfer with automatic retention pruning.
- Serialized session transitions, cancellation-aware network calls, and incomplete-download detection.
