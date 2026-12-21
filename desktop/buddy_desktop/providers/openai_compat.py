from __future__ import annotations

import base64
import json
import urllib.error
import urllib.request
from typing import Any

from .base import Provider, ProviderError, ProviderResponse


class OpenAICompatibleProvider(Provider):
    def _endpoint(self, path: str) -> str:
        base = str(self.config.get("base_url", "")).rstrip("/")
        if not base:
            raise ProviderError("Missing base_url for OpenAI-compatible provider.")
        return base + path

    def _headers(self) -> dict[str, str]:
        headers = {"Content-Type": "application/json"}
        api_key = str(self.config.get("api_key", "")).strip()
        if api_key:
            headers["Authorization"] = f"Bearer {api_key}"
        return headers

    def _post(self, path: str, payload: dict[str, Any], timeout: int = 120) -> dict[str, Any]:
        req = urllib.request.Request(
            self._endpoint(path),
            data=json.dumps(payload).encode("utf-8"),
            headers=self._headers(),
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return json.loads(resp.read().decode("utf-8", errors="replace"))
        except urllib.error.HTTPError as e:
            body = e.read().decode("utf-8", errors="replace")
            raise ProviderError(f"HTTP {e.code} from provider: {body[:500]}") from e
        except Exception as e:
            raise ProviderError(f"Could not reach provider: {e}") from e

    def chat(self, messages: list[dict[str, Any]], *, temperature: float = 0.2) -> ProviderResponse:
        payload = {
            "model": self.model,
            "messages": messages,
            "temperature": temperature,
        }
        data = self._post("/chat/completions", payload)
        try:
            text = data["choices"][0]["message"]["content"] or ""
        except Exception as e:
            raise ProviderError(f"Unexpected response from provider: {str(data)[:500]}") from e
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
            "temperature": temperature,
            "messages": [
                {
                    "role": "user",
                    "content": [
                        {"type": "text", "text": prompt},
                        {"type": "image_url", "image_url": {"url": f"data:{mime_type};base64,{b64}"}},
                    ],
                }
            ],
        }
        data = self._post("/chat/completions", payload)
        try:
            text = data["choices"][0]["message"]["content"] or ""
        except Exception as e:
            raise ProviderError(f"Unexpected vision response: {str(data)[:500]}") from e
        return ProviderResponse(text=text, raw=data, model=str(data.get("model", self.model)))
