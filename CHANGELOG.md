# Changelog

All notable changes to CellGuard are documented here.

## 1.0.0 — Unreleased

### Added
- Rootless cellular signal, network validation, hotspot-state, and stability monitoring.
- HTTPS latency, jitter, packet-loss, and download-throughput probes.
- Persistent monitoring sessions, reports, diagnostics, settings, and quality alerts.
- Reproducible Android CI artifacts for APK and Android App Bundle releases.

### Release hardening
- Stable application ID: `io.github.thepoo7an.cellguard`.
- R8 code optimization and obfuscation enabled for release builds.
- Android resource shrinking enabled for release builds.
- R8 mapping files retained as private workflow artifacts for crash deobfuscation.
