from __future__ import annotations

from typing import Any

from .base import Provider
from .ollama import OllamaProvider
from .openai_compat import OpenAICompatibleProvider


def build_provider(config: dict[str, Any]) -> Provider:
    ptype = str(config.get("type", "openai_compatible")).lower()
    if ptype == "ollama":
        return OllamaProvider(config)
    # "openai_compatible" also covers OpenRouter, LM Studio, local servers, Groq, etc.
    return OpenAICompatibleProvider(config)
