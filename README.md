# Modern TV Launcher

Lightweight, zero-dependency OLED Android TV launcher built in pure Android SDK Java.

## Features
- **Watch Now Hero Cards:** SmartTube (auto-detects stable/beta), YoDesi, and AsrafTV with dynamic focus aura.
- **More Apps Bar & All Apps Drawer:** Quick-launch pills with large icons plus a full 5-column D-pad All Apps grid.
- **Live Weather & Subtle Ambient Effects:** Current temperature & condition in the top bar (Open-Meteo, no API key required) with subtle rain, snow, cloud, sun, wind, and clear-night overlays.
- **Launcher Settings (`Customize`):** Rearrange Watch Now cards, reorder or hide More Apps pills, configure weather city/units/effects, clock format, ambient glow, VPN pill visibility, and hide uninstalled apps.
- **Live VPN Indicator:** Reactive `ConnectivityManager.NetworkCallback` VPN status pill.

## Build & Install
```bash
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```
