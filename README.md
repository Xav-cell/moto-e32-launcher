# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 4 (Hidden Apps + Backup/Restore)
- Phase 1 MVP complete (HOME + DEFAULT launcher, static wallpaper, dock, search bar, lazy-loaded 4 MB icon cache, long-press context menu, Settings + wallpaper picker)
- Phase 2 Categories complete (per-app category tags, `ApplicationInfo.category` auto-suggestions with manual override, custom categories, drawer filter chips)
- Phase 3 Shizuku Game Boost complete (in-process `dev.rikka.shizuku` `13.1.5` force-stop + `pm trim-caches 2G` on `Games` launch, explicit Settings permission toggle, graceful fallback)
- Phase 4 Polish: hide/unhide apps from drawer (with Settings unhide list) and versioned JSON backup/restore via Android's document picker

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
