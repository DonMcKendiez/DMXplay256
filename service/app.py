import hmac
import logging
import os
import tempfile
from pathlib import Path
from urllib.parse import urlparse

from fastapi import Depends, FastAPI, Header, HTTPException, Query
from fastapi.responses import FileResponse
from starlette.background import BackgroundTask
from pydantic import BaseModel, Field
from xvideos_api import Client, DownloadConfigHLS

logger = logging.getLogger("dmxplay.xvideos")
app = FastAPI(title="DMXplay Adult Video API", version="1.0.0")
API_TOKEN = os.environ.get("XVIDEOS_API_TOKEN", "").strip()

ALLOWED_HOSTS = {"xvideos.com", "www.xvideos.com", "xvideos.red", "www.xvideos.red"}
ALLOWED_QUALITIES = {"best", "half", "worst", "144p", "240p", "360p", "480p", "540p", "720p", "1080p", "1440p", "2160p"}


class DownloadRequest(BaseModel):
    url: str
    quality: str = Field(default="best", max_length=8)


def validate_video_url(raw_url: str) -> str:
    parsed = urlparse(raw_url)
    try:
        port = parsed.port
    except ValueError as exc:
        raise HTTPException(status_code=400, detail="Invalid XVideos video URL.") from exc
    if (
        parsed.scheme != "https"
        or parsed.hostname not in ALLOWED_HOSTS
        or port not in (None, 443)
        or parsed.username is not None
        or parsed.password is not None
        or not parsed.path.startswith("/video.")
    ):
        raise HTTPException(status_code=400, detail="Only valid XVideos video URLs are accepted.")
    return raw_url


async def require_api_token(token: str | None = Header(default=None, alias="X-DMXplay-API-Token")) -> None:
    if len(API_TOKEN) < 32:
        raise HTTPException(status_code=503, detail="Configure a 32-character XVIDEOS_API_TOKEN on the service.")
    if token is None or not hmac.compare_digest(token, API_TOKEN):
        raise HTTPException(status_code=401, detail="Invalid API token.")


@app.get("/health")
async def health() -> dict[str, str]:
    return {"status": "ok"}


@app.get("/api/search")
async def search_videos(
    q: str = Query(min_length=2, max_length=120),
    page: int = Query(default=1, ge=1, le=100),
    _: None = Depends(require_api_token),
) -> dict[str, list[dict[str, str]]]:
    try:
        client = Client()
        videos = []
        async for result in client.search(q, pages=1, start_page=page):
            video = result.unwrap()
            if not video.url or not video.title:
                continue
            videos.append(
                {
                    "id": video.video_id or video.url,
                    "title": video.title,
                    "url": video.url,
                    "thumbnail_url": video.thumbnail_url or "",
                    "length": video.length or "",
                    "views": video.views or "",
                }
            )
        return {"items": videos}
    except Exception as exc:
        logger.exception("XVideos search failed")
        raise HTTPException(status_code=502, detail="The upstream video search failed.") from exc


@app.get("/api/resolve")
async def resolve_video(
    url: str = Query(min_length=1, max_length=2048),
    _: None = Depends(require_api_token),
) -> dict[str, str]:
    safe_url = validate_video_url(url)
    try:
        video = await Client().get_video(safe_url)
        playback_url = video.m3u8_base_url or video.content_url
        if not playback_url:
            raise HTTPException(status_code=502, detail="No playable stream is available.")
        return {
            "title": video.title or "Adult video",
            "playback_url": playback_url,
            "referer": "https://www.xvideos.com/",
        }
    except HTTPException:
        raise
    except Exception as exc:
        logger.exception("XVideos video resolution failed")
        raise HTTPException(status_code=502, detail="The video could not be resolved.") from exc


@app.post("/api/download")
async def download_video(
    request: DownloadRequest,
    _: None = Depends(require_api_token),
) -> FileResponse:
    safe_url = validate_video_url(request.url)
    quality = request.quality.lower()
    if quality not in ALLOWED_QUALITIES:
        raise HTTPException(status_code=400, detail="Unsupported download quality.")

    temp_dir = tempfile.TemporaryDirectory(prefix="dmxplay-xvideos-")
    try:
        video = await Client().get_video(safe_url)
        report = await video.download(
            DownloadConfigHLS(quality=quality, path=temp_dir.name, remux=True, return_report=True)
        )
        downloaded_files = list(Path(temp_dir.name).glob("*.mp4"))
        if (
            getattr(report, "status", None) != "completed"
            or len(downloaded_files) != 1
            or not downloaded_files[0].is_file()
        ):
            raise HTTPException(status_code=502, detail="The video download did not complete.")
        return FileResponse(
            downloaded_files[0],
            media_type="video/mp4",
            filename=downloaded_files[0].name,
            background=BackgroundTask(temp_dir.cleanup),
        )
    except HTTPException:
        temp_dir.cleanup()
        raise
    except Exception as exc:
        temp_dir.cleanup()
        logger.exception("XVideos video download failed")
        raise HTTPException(status_code=502, detail="The video could not be downloaded.") from exc
