# Changelog

All notable changes to CellGuard are documented here.

## 1.0.0 — Unreleased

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
