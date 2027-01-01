# DMXplay Desktop (Windows)

A lightweight **Electron** desktop wrapper for **DMXplay** (`https://dmxplay.site`) with a VidMate-inspired quick downloader powered by the built-in **Cobalt v10** API (`https://api.dmxplay.site/api/cobalt`).

## Features
- Loads `https://dmxplay.site` with persistent session cookies and dark Windows title bar chrome.
- System tray integration & global shortcut **`Ctrl+D`** to open the Link Downloader queue.
- Auto-detects copied YouTube/media links (optional toggle) and streams MP3/MP4 directly to `Downloads/DMXplay` with **5-attempt auto-retry**.
- Opens JJuma hosted checkout (`app.jjuma.com`) and Google Pay links safely in your default browser.

## Run Locally on Windows
```bash
cd desktop
npm install
npm start
```

## Build Windows `.exe` Installer
```bash
cd desktop
npm install
npm run dist:win
```
Installers are written to `desktop/dist/` (NSIS installer + portable `.exe`).

## Automated Builds
Pushes affecting `desktop/**` (or manual runs of **Build Windows Desktop App** in GitHub Actions) automatically compile Windows `.exe` artifacts.
