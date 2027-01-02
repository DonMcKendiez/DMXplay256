# DMXplay for iOS & Apple Watch (watchOS)

Two ways to run DMXplay on iPhone, iPad, and Apple Watch:

1. **Instant iOS Web App (No App Store needed)**: Open `https://dmxplay.site` in Safari, tap **Share**, then **Add to Home Screen**. Full-screen dark mode, inline video playback, and account sync work immediately.
2. **Native SwiftUI iOS + watchOS Project (`/ios`)**: Includes a `WKWebView` app wired to `https://dmxplay.site`, native AirPlay support, external checkout/WhatsApp handoff, built-in Cobalt v10 downloader sheet (`https://api.dmxplay.site/api/cobalt`), and a companion Apple Watch target (`DMXplayWatch`).

## Build with XcodeGen (macOS)
```bash
brew install xcodegen
cd ios
xcodegen generate
open DMXplay.xcodeproj
```
An automated unsigned simulator build workflow is included at `.github/workflows/ios-build.yml`.
