# DMXplay Cloudflare Setup Guide (`auth.dmxplay.site` + Live Media API)

## 1. Optional: Replace `gen-lang-client-0963903017.firebaseapp.com` with `auth.dmxplay.site`

> Optional. The web portal in `docs/` currently signs in through the project's default `gen-lang-client-0963903017.firebaseapp.com` auth handler, which works without this worker. Only follow these steps if you want the Google popup to display `auth.dmxplay.site`, and switch `authDomain` in `docs/firebase-web.js` after the worker and authorized domain are both live — otherwise Google sign-in fails with `auth/unauthorized-domain`.
>
> Local development uses `localhost`; add it to the authorized domains list as well (see the Web Sign-In section of the root [`README.md`](../README.md)).

1. In **Cloudflare Dashboard → Workers & Pages → Create Worker**, paste `cloudflare/auth-proxy-worker.js` and deploy it.
2. Open the deployed worker → **Settings → Domains & Routes → Add Custom Domain** → enter **`auth.dmxplay.site`**.
   (Cloudflare automatically creates the proxied DNS record and SSL certificate.)
3. In **Firebase Console → Authentication → Settings → Authorized domains**, add:
   - `dmxplay.site`
   - `www.dmxplay.site`
   - `auth.dmxplay.site`
4. In **Google Cloud Console → APIs & Services → OAuth consent screen**:
   - Set **App name** to **`DMXplay`**
   - Set **Application home page** to **`https://www.dmxplay.site`**
   - Upload your DMXplay logo (`docs/assets/logo.png`) and save.
5. In **Google Cloud Console → APIs & Services → Credentials → Web client OAuth 2.0 Client ID**:
   - Add **`https://auth.dmxplay.site/__/auth/handler`** to **Authorized redirect URIs**.
   - Add **`https://www.dmxplay.site`**, **`https://dmxplay.site`**, and **`https://auth.dmxplay.site`** to **Authorized JavaScript origins**.

Once active, the Google Sign-In pop-up displays **`auth.dmxplay.site`** and **`DMXplay`** instead of `gen-lang-client-0963903017.firebaseapp.com`.

## 2. Enable Live MovieBox / IMDb / AniFam / Music Proxy (`api.dmxplay.site`)

1. In **Cloudflare Dashboard → Workers & Pages → Create Worker**, paste `cloudflare/media-api-worker.js` and deploy it.
2. Add Custom Domain **`api.dmxplay.site`** (or copy the generated `*.workers.dev` URL).
3. On `https://www.dmxplay.site/`, open **Settings → Live Media API Worker URL** if using a custom `workers.dev` domain (defaults automatically to `https://api.dmxplay.site`).

Direct browser APIs (IMDb suggestions, Anime via AniList/Jikan, Live IPTV via `iptv-org`, and Music previews via iTunes Search) already work automatically even before deploying the Worker!
