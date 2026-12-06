# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 5 (Web App Shortcuts)
- Phase 1–4 complete (MVP, Categories, Shizuku Game Boost, Hidden Apps, JSON Backup/Restore)
- Phase 5 Web App Shortcuts: `+ Web` action in drawer header, local favicon caching, full drawer/dock/category integration, and minimal chrome-free `WebShortcutActivity` (per-site JavaScript toggle)

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
