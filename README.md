# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 3 (Shizuku Game Boost)
- Phase 1 MVP complete (HOME + DEFAULT launcher, static wallpaper, dock, search bar, lazy-loaded 4 MB icon cache, long-press context menu, Settings + wallpaper picker)
- Phase 2 Categories complete (per-app category tags, `ApplicationInfo.category` auto-suggestions with manual override, custom categories, drawer filter chips)
- Phase 3 Shizuku Game Boost: in-process `dev.rikka.shizuku` (`13.1.5`) integration; tapping an app tagged `Games` force-stops other non-system apps (respecting `NEVER_TOUCH` and `KEEP_RUNNING`) and runs `pm trim-caches 2G` before launching, with graceful fallback if Shizuku is unavailable

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
