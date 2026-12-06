# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 6 (System Monitor — Zero-Setup)
- Phase 1–5 complete (MVP, Categories, Shizuku Game Boost, Hidden Apps, JSON Backup/Restore, Offline-ready Web App Shortcuts)
- Phase 6 System Monitor: standalone, zero-permission device health screen (Battery + Battery temp, Thermal Throttling status, RAM, Storage, aggregate CPU busy %, and direct per-core CPU frequencies with graceful `N/A` fallback) — no Shizuku required

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
