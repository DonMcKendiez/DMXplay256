# DMXplay XVideos service

This self-hosted Python service adapts the AGPL-3.0-only `unofficial-api-for-xvideos` client for DMXplay's Android adult mode. It provides search, playback URL resolution, and HLS downloads.

## Run locally

Python 3.12 is required.
Install `ffmpeg` on the host for HLS-to-MP4 remuxing when running outside the included container.

```sh
python -m venv .venv
. .venv/bin/activate
pip install -r requirements.txt
export XVIDEOS_API_TOKEN="$(python -c 'import secrets; print(secrets.token_urlsafe(32))')"
uvicorn app:app --host 0.0.0.0 --port 8000
```

Set a random token of at least 32 characters as the service environment variable `XVIDEOS_API_TOKEN`. Put the service behind HTTPS before making it reachable outside a trusted local network. Configure the same `XVIDEOS_API_URL` and `XVIDEOS_API_TOKEN` values in DMXplay's untracked `.env` file, then rebuild the Android app. The URL must end in `/` or name a host serving this API.

Or build and run the included container:

```sh
docker build -t dmxplay-xvideos service
docker run --rm -p 8000:8000 -e XVIDEOS_API_TOKEN="$XVIDEOS_API_TOKEN" dmxplay-xvideos
```

The shared app token is defense-in-depth, not strong user identity; use a trusted, rate-limited ingress if other users can reach the service.

The service temporarily writes downloaded MP4 files to a system temporary directory while returning them to the app. The Android app streams the response directly into its encrypted Incognito Vault and does not save an unencrypted copy to Downloads or Gallery.

This service and the application are distributed under AGPL-3.0-only. The upstream client remains separately attributed in the repository license notice. Use the target website only in compliance with its terms, copyright requirements, and applicable laws.
