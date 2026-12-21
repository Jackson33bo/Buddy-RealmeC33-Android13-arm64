from __future__ import annotations

import time
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from ..desktop_integration.accessibility import get_active_window
from ..desktop_integration.screenshot import ScreenshotResult, capture_screen, read_image_bytes
from .client import VisionClient
from .memory import VisionMemory, VisionObservation


@dataclass
class VisionResult:
    description: str
    image_path: str
    provider: str
    model: str
    window_title: str = ""
    app_name: str = ""


class VisionEngine:
    """Independent vision engine: captures/receives images, interprets them, stores context."""

    def __init__(self, provider_config: dict[str, Any], memory: VisionMemory) -> None:
        self.client = VisionClient(provider_config)
        self.memory = memory

    def describe_image_file(self, image_path: Path, prompt: str, source: str = "image") -> VisionResult:
        image_bytes = read_image_bytes(image_path)
        mime = "image/png"
        if image_path.suffix.lower() in {".jpg", ".jpeg"}:
            mime = "image/jpeg"
        elif image_path.suffix.lower() == ".webp":
            mime = "image/webp"
        active = get_active_window()
        resp = self.client.describe(image_bytes, prompt, mime_type=mime)
        obs = VisionObservation(
            timestamp=time.time(),
            description=resp.text.strip(),
            source=source,
            image_path=str(image_path),
            window_title=active.title if active else "",
            app_name=active.app_name if active else "",
            provider=self.client.name,
            model=resp.model or self.client.model,
        )
        self.memory.add(obs)
        return VisionResult(
            description=resp.text.strip(),
            image_path=str(image_path),
            provider=self.client.name,
            model=resp.model or self.client.model,
            window_title=obs.window_title,
            app_name=obs.app_name,
        )

    def capture_and_describe(self, prompt: str) -> VisionResult:
        shot = capture_screen()
        return self.describe_image_file(shot.path, prompt, source="screenshot")
