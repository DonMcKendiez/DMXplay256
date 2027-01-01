# DMXplay

**Your Ultimate Entertainment Portal** — *DMXplay is an official brand of KendiesData Technologies Inc.*

DMXplay is an Android media streaming application built with Kotlin, Jetpack Compose, Material 3, Media3 (ExoPlayer), Firebase Firestore, and Firebase AI Logic. It brings movies, series, anime, live TV, and music together inside a dark sapphire obsidian-glass interface designed for both phones and tablets.

**Official Website:** [https://www.dmxplay.site](https://www.dmxplay.site)

## Key Features

- **Adaptive Phone & Tablet Layout**: Phones use a floating glassmorphic pill navigation bar that automatically hides during scroll; tablets and wide screens switch to a dark-sapphire sidebar rail with a **Continue Watching** mini-list.
- **Unified Catalog & Multi-Source Playback**: Browse and search across MovieBox (v4.x client metadata), AniFam, Castle, and Music providers from one place.
- **DMX AI Discovery (Gemini)**:
  - Conversational movie & series chat with smart recommendations
  - Natural language mood search
  - Spoiler-free plot guides directly from any title detail page
  - AI-curated music playlists and track suggestions
- **Adaptive Video Player**: Opens with sensor-driven auto-rotation (`SCREEN_ORIENTATION_FULL_SENSOR`), immersive landscape controls, subtitle switching, audio tracks, playback speed controls, Chromecast casting, and offline playback.
- **Offline Downloads**: Queue movies and episodes with selectable quality levels and manage downloaded files offline.
- **Private Adult Mode (18+)**: Once enabled, Adult Mode becomes the default launch destination and stays available in the main navigation. It requires an unlocked Incognito Vault and age confirmation; users can return to the existing movie, series, music, and live TV sections or turn Adult Mode off. Downloads are streamed directly into the vault's AES-256-GCM encrypted storage; Kid Mode blocks entry.
- **Private Accounts & Cloud Sync**: Watch history, favorites, playlists, reward passes, and payment records are isolated per user. Google Sign-In via Credential Manager unlocks encrypted Firestore cloud sync.
- **Encrypted Support Inbox & WhatsApp Business**:
  - Send support messages or title requests directly to WhatsApp Business (`+256 707 756 855`).
  - Receive individual **AES-256-GCM end-to-end encrypted** replies inside the app via `https://www.dmxplay.site/inbox#t=<threadId>&k=<key>`.
- **Automatic Update Alerts**: Checks `DonMcKendiez/DMXplay256` (`version.json`) and notifies users on their device when a newer version is published.
- **Flexible Access & Plans (UGX)**:
  - **Free**: Pre-roll ad before playback, video capped at 460p, and a 6-hour unlock pass for additional providers after watching 3 rewarded ads.
  - **Weekly Pass (3,000 UGX / 7 days)**: Ad-free streaming, HD/4K quality above 460p, and all providers unlocked.
  - **Monthly Plan (8,000 UGX / 30 days)**: Full month of ad-free HD/4K streaming across every provider.
  - **6-Month Bundle (35,000 UGX / 180 days)**: Six months of uninterrupted streaming with full resolution playback (Save 27%).
  - **Lifetime Access (50,000 UGX one-time)**: Permanent ad-free access and instant provider switching.

## Community & Support

- **Website:** https://www.dmxplay.site
- **WhatsApp Channel:** https://whatsapp.com/channel/0029VbBiSUsCnA7n30eNn51i
- **WhatsApp Business Support:** https://wa.me/256707756855

## GitHub Pages Site

Static hosting files for `www.dmxplay.site` live under [`docs/`](docs/):

- `docs/CNAME` — custom domain binding (`www.dmxplay.site`)
- `docs/index.html` — landing page with live release version lookup from `DonMcKendiez/DMXplay256`
- `docs/inbox.html` — client-side E2EE URL fragment helper (keys remain after `#` in the browser)
- `docs/styles.css` & `docs/app.js` — responsive theme styling and GitHub metadata loader
- `docs/assets/` — official DMXplay logo and favicon

Enable **Settings -> Pages -> Deploy from a branch (`main` / `/docs`)** in GitHub to publish.

### Web Sign-In (Firebase Auth)

The portal pages under `docs/` (such as `docs/account.html` and `docs/chats.html`) sign in against the same Firebase project as the Android app, through `docs/firebase-web.js`. Google Sign-In opens a popup on the project's default auth handler host, `gen-lang-client-0963903017.firebaseapp.com`, so **every hostname that serves the portal must be listed in Firebase Console → Authentication → Settings → Authorized domains**. Firebase matches the hostname only (ports are ignored).

- Production: `dmxplay.site` and `www.dmxplay.site` are already authorized.
- Local development: add `localhost` to the authorized domains list, then open the portal from `http://localhost:4173` (for example `python3 -m http.server 4173 --directory docs`). Without it, "Continue with Google" fails with `auth/unauthorized-domain`, shown on the page as "Looks like an authorized domain issue for http://localhost:4173". Email/password sign-in works without this entry.
- Other preview hosts (for example a `*.v0.build` preview) each need their own authorized-domains entry.
- The branded `auth.dmxplay.site` popup is optional and only works once the Cloudflare worker in `cloudflare/` is deployed on that custom domain, the domain is added to the authorized domains list, and `authDomain` in `docs/firebase-web.js` is switched back to it. See [`cloudflare/SETUP.md`](cloudflare/SETUP.md).

## Architecture

- **UI**: Jetpack Compose + Material 3 (`ObsidianDark`, `SapphireElevated`, `ElectricBlue`, `CyanAccent`), MVVM with `StateFlow`.
- **Cloud & Security**: Firebase Authentication (Google Sign-In via Credential Manager), Cloud Firestore with owner-scoped security rules (`firestore.rules`), Firebase App Check, and Android Keystore-wrapped `AES-256-GCM` keys for encrypted support threads.
- **Local Cache**: Room (`moviebox_database` v3) with migrations `1 -> 2` and `2 -> 3`, scoped by `ownerUserId`.
- **Networking**: OkHttp + Retrofit with optional DoH (`AppDohDns`) and centralized v4.x MovieBox headers (`MovieBoxClientConfig`).
- **Media**: AndroidX Media3 ExoPlayer with PiP, background playback, and subtitle support.
- **Adult Mode**: Optional self-hosted Python service in [`service/`](service/) wraps the AGPL-3.0-only XVideos client; configure its HTTPS URL as `XVIDEOS_API_URL` in the untracked `.env` before building.
- **Background Updates**: WorkManager (`RecommendationAndUpdateWorker`) checking `DonMcKendiez/DMXplay256/main/version.json` with semantic version comparison.

## Building

1. Open the project in Android Studio (JDK 17+).
2. Confirm `app/google-services.json` and `app/src/main/res/values/firebase_applet_config.xml` match your Firebase project.
3. Build and run:

```bash
./gradlew assembleDebug
```

The 1.0.0 release uses Android `versionCode` 15 to remain upgrade-compatible with the existing listing. To enable Adult Mode, deploy the service in [`service/README.md`](service/README.md), configure `XVIDEOS_API_URL` and the same `XVIDEOS_API_TOKEN` in `.env`, then rebuild. Adult Mode is unavailable when these values are not configured. Downloads are encrypted directly into the existing private vault and do not enter public Downloads or Gallery folders.

Debug APKs are built by the Android debug workflow and uploaded as workflow artifacts; the first release also includes its tested APK. To install a downloaded debug APK with Android Platform Tools and USB debugging enabled, run `adb install -r app-debug.apk`. Debug APKs are for testing, not Play Store distribution.

## License

Licensed under the GNU Affero General Public License v3.0 only. See [`LICENSE`](LICENSE) and [`service/THIRD_PARTY_NOTICES.md`](service/THIRD_PARTY_NOTICES.md) for details.
