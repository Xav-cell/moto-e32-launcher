# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 7.4 (Browser Pinned Shortcuts & WebAPK Discovery)
- Phase 1–7.3 complete: MVP, Categories, Shizuku Game Boost + user-editable exemptions, Hidden Apps, JSON Backup/Restore, Offline-ready Ad-Blocked Web App Shortcuts, Zero-Shizuku Health-Rated System & Network Monitor, and Custom Adaptive Launcher Icon
- Phase 7.4 (`0.7.4-phase7`): Native Android `CONFIRM_PIN_SHORTCUT` (`PinShortcutActivity`) and `LauncherApps` discovery (`getActivityList` + `FLAG_MATCH_PINNED`) so Brave & Chrome "Add to Home screen" shortcuts and WebAPKs appear, launch, and unpin natively in the drawer

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
