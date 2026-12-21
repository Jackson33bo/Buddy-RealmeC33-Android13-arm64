from __future__ import annotations

import base64
import json
import urllib.error
import urllib.request
from typing import Any

from .base import Provider, ProviderError, ProviderResponse


class OllamaProvider(Provider):
    def _endpoint(self, path: str) -> str:
        base = str(self.config.get("base_url", "http://127.0.0.1:11434")).rstrip("/")
        return base + path

    def _post(self, path: str, payload: dict[str, Any], timeout: int = 120) -> dict[str, Any]:
        req = urllib.request.Request(
            self._endpoint(path),
            data=json.dumps(payload).encode("utf-8"),
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return json.loads(resp.read().decode("utf-8", errors="replace"))
        except urllib.error.HTTPError as e:
            body = e.read().decode("utf-8", errors="replace")
            raise ProviderError(f"HTTP {e.code} from Ollama: {body[:500]}") from e
        except Exception as e:
            raise ProviderError(f"Could not reach Ollama: {e}") from e

    def chat(self, messages: list[dict[str, Any]], *, temperature: float = 0.2) -> ProviderResponse:
        payload = {
            "model": self.model,
            "messages": messages,
            "stream": False,
            "options": {"temperature": temperature},
        }
        data = self._post("/api/chat", payload)
        try:
            text = data["message"]["content"] or ""
        except Exception as e:
            raise ProviderError(f"Unexpected Ollama response: {str(data)[:500]}") from e
        return ProviderResponse(text=text, raw=data, model=str(data.get("model", self.model)))

    def describe_image(
        self,
        image_bytes: bytes,
        prompt: str,
        *,
        mime_type: str = "image/png",
        temperature: float = 0.1,
    ) -> ProviderResponse:
        b64 = base64.b64encode(image_bytes).decode("ascii")
        payload = {
            "model": self.model,
            "messages": [{"role": "user", "content": prompt, "images": [b64]}],
            "stream": False,
            "options": {"temperature": temperature},
        }
        data = self._post("/api/chat", payload)
        try:
            text = data["message"]["content"] or ""
        except Exception as e:
            raise ProviderError(f"Unexpected Ollama vision response: {str(data)[:500]}") from e
        return ProviderResponse(text=text, raw=data, model=str(data.get("model", self.model)))
