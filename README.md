# Moto E32 Custom Launcher

Minimal, low-RAM, low-GPU Android home-screen launcher built with classic Android Views and `RecyclerView`. Designed first for the Motorola Moto E32 (`hawaiipl`), compatible with Android 8.0+ (API 26+).

## Current Status: Phase 7.1 (Settings Polish + Health-Rated System & Network Monitor)
- Phase 1–7 complete (MVP, Categories, Shizuku Game Boost + user-editable exemptions, Hidden Apps, JSON Backup/Restore, Offline-ready Web App Shortcuts)
- Phase 7.1 System Monitor: color-coded plain-language health badges (`GOOD`/`FAIR`/`WARM`/`HIGH`/`LOW`/`HOT`) beside every metric, per-core CPU % + `Idle/Mid/High/Max` labels, and live Network monitoring (connection type, metered status, link capacity, live ↓/↑ speed, and boot totals via `ConnectivityManager` + `TrafficStats`) — zero Shizuku required

## Building
Builds run on GitHub Actions on push to `main` or version tags (`v*`). Release APKs are uploaded as workflow artifacts and attached to GitHub Releases on tags.
