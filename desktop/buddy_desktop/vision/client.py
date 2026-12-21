from __future__ import annotations

from typing import Any

from ..providers.base import Provider, ProviderError, ProviderResponse
from ..providers.registry import build_provider


class VisionClient:
    """Wraps a configured provider for image/vision requests."""

    def __init__(self, provider_config: dict[str, Any]) -> None:
        self.provider_config = provider_config
        self.provider: Provider = build_provider(provider_config)

    @property
    def name(self) -> str:
        return self.provider.name

    @property
    def model(self) -> str:
        return self.provider.model

    def describe(self, image_bytes: bytes, prompt: str, mime_type: str = "image/png") -> ProviderResponse:
        if not image_bytes:
            raise ProviderError("No image bytes provided.")
        return self.provider.describe_image(image_bytes, prompt, mime_type=mime_type)
