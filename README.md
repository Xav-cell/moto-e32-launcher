# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 8 Part A (Drawer Loading & Icon Performance Fix)
- Phase 1–7.4 complete: MVP, Categories, Shizuku Game Boost + user-editable exemptions, Hidden Apps, JSON Backup/Restore, Offline-ready Ad-Blocked Web App Shortcuts, Zero-Shizuku Health-Rated System & Network Monitor, Custom Adaptive Launcher Icon, and Browser Pinned Shortcuts (`CONFIRM_PIN_SHORTCUT`)
- Phase 8 Part A (`0.8.0-phase8a`): 3-thread `IconCache` with early stale-view cancellation, cached `ShortcutInfo` lookups, non-blank fallback chain, debounced `ACTION_PACKAGE_CHANGED` handling, `trimHalf()` on `TRIM_MEMORY_UI_HIDDEN`, and 2.5 s hard timeout on `FaviconFetcher`

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
