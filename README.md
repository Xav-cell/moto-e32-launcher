# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 7 (Settings Polish & Tech Debt Cleanup)
- Phase 1–6.1 complete (MVP, Categories, Shizuku Game Boost, Hidden Apps, JSON Backup/Restore, Offline-ready Web App Shortcuts, Zero-Shizuku System Monitor)
- Phase 7 Polish: user-editable Game Boost exemptions stored in `LauncherPrefs` (single source of truth + JSON backup/restore support), dead-package filtering in Settings Hidden apps, and targeted single-key `IconCache.evict()`

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
