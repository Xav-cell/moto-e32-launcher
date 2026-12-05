# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 1 (MVP)
- HOME + DEFAULT launcher intent filter
- Static system wallpaper passthrough (no live wallpaper overhead)
- Home screen with pinned dock row and search/launch bar
- App drawer (`RecyclerView`) with lazy-loaded, aggressively evictable icon cache
- Long-press context menu: App info, Uninstall, Pin/Unpin to home screen
- Settings screen: icon size, grid columns (or list mode), sort order (alphabetical / most-used)

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
