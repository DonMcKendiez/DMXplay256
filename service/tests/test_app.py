import asyncio
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch

from fastapi import HTTPException

from service.app import (
    DownloadRequest,
    download_video,
    health,
    require_api_token,
    resolve_video,
    search_videos,
    validate_video_url,
)


class ValidateVideoUrlTests(unittest.TestCase):
    def test_accepts_supported_video_urls(self) -> None:
        self.assertEqual(
            validate_video_url("https://www.xvideos.com/video.abc/example"),
            "https://www.xvideos.com/video.abc/example",
        )

    def test_rejects_non_xvideos_hosts_and_paths(self) -> None:
        invalid_urls = (
            "https://evil.example/video.abc/example",
            "https://www.xvideos.com.evil.example/video.abc/example",
            "https://www.xvideos.com/search/example",
            "http://www.xvideos.com/video.abc/example",
            "https://www.xvideos.com:444/video.abc/example",
            "https://user@www.xvideos.com/video.abc/example",
        )
        for url in invalid_urls:
            with self.subTest(url=url), self.assertRaises(HTTPException):
                validate_video_url(url)


class ApiTokenTests(unittest.TestCase):
    def test_accepts_matching_configured_token(self) -> None:
        token = "a" * 32
        with patch("service.app.API_TOKEN", token):
            asyncio.run(require_api_token(token))

    def test_rejects_missing_or_invalid_token(self) -> None:
        with patch("service.app.API_TOKEN", "a" * 32):
            for token in (None, "incorrect"):
                with self.subTest(token=token), self.assertRaises(HTTPException) as err:
                    asyncio.run(require_api_token(token))
                self.assertEqual(err.exception.status_code, 401)


class FakeVideo:
    video_id = "video-1"
    title = "Test title"
    url = "https://www.xvideos.com/video.abc/example"
    thumbnail_url = "https://cdn.example/thumb.jpg"
    length = "10:00"
    views = "123"
    m3u8_base_url = "https://cdn.example/video.m3u8"
    content_url = "https://cdn.example/video.mp4"

    async def download(self, configuration):
        Path(configuration.path, "test.mp4").write_bytes(b"video-data")
        return SimpleNamespace(status="completed")


class FakeResult:
    def unwrap(self):
        return FakeVideo()


class FakeClient:
    def search(self, query, pages, start_page):
        async def results():
            yield FakeResult()

        return results()

    async def get_video(self, url):
        return FakeVideo()


class VideoApiTests(unittest.TestCase):
    def test_health_endpoint(self) -> None:
        self.assertEqual(asyncio.run(health()), {"status": "ok"})

    def test_search_returns_client_video_data(self) -> None:
        with patch("service.app.Client", FakeClient):
            result = asyncio.run(search_videos(q="test", page=1))
        self.assertEqual(result["items"][0]["title"], FakeVideo.title)
        self.assertEqual(result["items"][0]["url"], FakeVideo.url)

    def test_resolve_returns_stream_url_and_referer(self) -> None:
        with patch("service.app.Client", FakeClient):
            result = asyncio.run(resolve_video(url=FakeVideo.url))
        self.assertEqual(result["playback_url"], FakeVideo.m3u8_base_url)
        self.assertEqual(result["referer"], "https://www.xvideos.com/")

    def test_download_returns_completed_mp4(self) -> None:
        with patch("service.app.Client", FakeClient):
            response = asyncio.run(
                download_video(DownloadRequest(url=FakeVideo.url, quality="best"))
            )
        try:
            self.assertEqual(Path(response.path).read_bytes(), b"video-data")
            self.assertEqual(response.media_type, "video/mp4")
        finally:
            if response.background is not None:
                asyncio.run(response.background())


if __name__ == "__main__":
    unittest.main()
