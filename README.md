# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 7.3 (Pre-Daily-Driver Complete)
- Phase 1–7.2 complete: MVP, Categories, Shizuku Game Boost + user-editable exemptions, Hidden Apps, JSON Backup/Restore, Offline-ready Web App Shortcuts, Zero-Shizuku Health-Rated System & Network Monitor, and Custom Adaptive Launcher Icon
- Phase 5 Hardening #2 (`0.7.3-phase7`): Request-level WebView ad/tracker domain blocking in `WebShortcutActivity` using the MIT-licensed StevenBlack/hosts base list (`res/raw/ad_block_hosts.txt`), lazily loaded once per process

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
