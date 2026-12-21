from __future__ import annotations

from dataclasses import dataclass
from typing import Any


class ProviderError(RuntimeError):
    pass


@dataclass
class ProviderResponse:
    text: str
    raw: dict[str, Any] | None = None
    model: str = ""


class Provider:
    def __init__(self, config: dict[str, Any]) -> None:
        self.config = config

    @property
    def name(self) -> str:
        return str(self.config.get("name", self.config.get("type", "provider")))

    @property
    def model(self) -> str:
        return str(self.config.get("model", ""))

    def chat(self, messages: list[dict[str, Any]], *, temperature: float = 0.2) -> ProviderResponse:
        raise NotImplementedError

    def describe_image(
        self,
        image_bytes: bytes,
        prompt: str,
        *,
        mime_type: str = "image/png",
        temperature: float = 0.1,
    ) -> ProviderResponse:
        raise ProviderError(f"Provider '{self.name}' does not support image input.")
