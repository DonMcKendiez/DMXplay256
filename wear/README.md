# DMXplay for Smart Watches (Wear OS)

Two options are supported:

1. **Unified APK (`:app`)**: Install `DMXplay-latest.apk` on any Wear OS watch via ADB or sideloading. The app automatically detects `UI_MODE_TYPE_WATCH` / `FEATURE_WATCH` and opens `WatchCompanionScreen` with live music playback controls, Live TV shortcut, and trending picks.
2. **Standalone Wear OS App (`/wear`)**: Lightweight Wear Compose Material project using the same `com.dmxplay.app` package ID for dedicated Play Store Wear OS releases.

## Build Standalone Wear OS APK
```bash
cd wear
gradle assembleDebug
```
