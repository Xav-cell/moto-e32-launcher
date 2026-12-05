# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 2 (Categories)
- Phase 1 MVP complete (HOME + DEFAULT launcher, static wallpaper, dock, search bar, lazy-loaded 4 MB icon cache, long-press context menu, Settings)
- Phase 2 Categories: per-app category tags (`Games`, `Social`, `Productivity`, plus custom categories), `ApplicationInfo.category` auto-suggestions with manual override, and filter chips in the app drawer
- Settings: includes system wallpaper picker handoff (`ACTION_SET_WALLPAPER`)

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
