# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 8 Complete (`0.8.1-phase8`)
- Phase 1–7.4: MVP, Categories, Shizuku Game Boost + user-editable exemptions, Hidden Apps, JSON Backup/Restore, Offline-ready Ad-Blocked Web Shortcuts, Zero-Shizuku Health-Rated System & Network Monitor, Custom Adaptive Icon, and Browser Pinned Shortcuts (`CONFIRM_PIN_SHORTCUT`)
- Phase 8 Part A (`0.8.0-phase8a`): 3-thread `IconCache`, cached `ShortcutInfo`, non-blank fallback chain, debounced `ACTION_PACKAGE_CHANGED`, `trimHalf()`, and 2.5 s `FaviconFetcher` timeout
- Phase 8 Parts B–E (`0.8.1-phase8`): Shizuku Pause/Resume apps, Zero-Shizuku Permissions viewer, Shizuku Per-App RAM usage (`RamUsageActivity`), zero-polling Home Clock + Date (`ACTION_TIME_TICK`), `REQUEST_DELETE_PACKAGES` uninstall fix, and `onNewIntent()` home-state stability fix

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
