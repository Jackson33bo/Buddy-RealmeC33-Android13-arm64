from __future__ import annotations

import json
import os
from copy import deepcopy
from pathlib import Path
from typing import Any

APP_ID = "io.github.jackson33bo.buddy-desktop"
CONFIG_DIR = Path(os.environ.get("XDG_CONFIG_HOME", Path.home() / ".config")) / "buddy-desktop"
DATA_DIR = Path(os.environ.get("XDG_DATA_HOME", Path.home() / ".local/share")) / "buddy-desktop"
CACHE_DIR = Path(os.environ.get("XDG_CACHE_HOME", Path.home() / ".cache")) / "buddy-desktop"
CONFIG_PATH = CONFIG_DIR / "config.json"
HISTORY_DB = DATA_DIR / "history.db"
VISION_DIR = DATA_DIR / "vision"
SCREENSHOT_DIR = CACHE_DIR / "screenshots"


def _default_config() -> dict[str, Any]:
    return {
        "version": 1,
        "ui": {
            "floating": False,
            "always_on_top": True,
            "start_minimized": False,
            "theme": "buddy",
        },
        "agent": {
            "engine": "opencode",  # opencode | claude | api (the active chat provider, through OpenCode)
            "models": {},  # engine → model, "" is its own
            "insistent": False,
        },
        "chat": {
            "system_prompt": (
                "You are Vexa, a helpful Linux desktop assistant. "
                "Be clear, concise, and practical. When you receive desktop or visual context, "
                "use it to answer accurately. If an action may affect the user's system, "
                "explain what will happen and ask for confirmation before acting."
            ),
            "temperature": 0.2,
            "max_history_messages": 40,
        },
        "providers": [
            {
                "id": "local-ollama",
                "name": "Ollama local",
                "type": "ollama",
                "base_url": "http://127.0.0.1:11434",
                "api_key": "",
                "model": "llama3.2",
                "role": "chat",
                "enabled": True,
            },
            {
                "id": "openai-compatible",
                "name": "OpenAI compatible",
                "type": "openai_compatible",
                "base_url": "https://api.openai.com/v1",
                "api_key": "",
                "model": "gpt-4o-mini",
                "role": "chat",
                "enabled": False,
            },
        ],
        "active_chat_provider": "local-ollama",
        "active_vision_provider": "local-ollama",
        "voice": {
            "stt_enabled": True,
            "tts_enabled": True,
            "stt_mode": "command",  # command | openai_compatible
            "stt_command": "arecord -f S16_LE -r 16000 -c 1 -d {seconds} {output}",
            "stt_seconds": 6,
            "stt_endpoint": "https://api.openai.com/v1/audio/transcriptions",
            "stt_api_key": "",
            "stt_model": "whisper-1",
            "tts_mode": "command",  # command | speak
            "tts_command": "",  # a program of the user's own; without it, natural.py
            "tts_voice": "",
            "auto_speak_replies": False,
        },
        "vision": {
            "enabled": True,
            "auto_describe_screenshots": True,
            "prompt": (
                "Describe what is visible on this Linux desktop screenshot. "
                "Focus on the active app/window, readable text, UI controls, and anything "
                "relevant to the user's request. Be factual."
            ),
            "max_memory_items": 20,
        },
        "desktop": {
            "confirm_actions": True,
            "allow_open_urls": True,
            "allow_open_apps": True,
            "allow_run_commands": False,
        },
    }


class Config:
    def __init__(self) -> None:
        self.data = _default_config()
        self.load()

    def load(self) -> None:
        CONFIG_DIR.mkdir(parents=True, exist_ok=True)
        DATA_DIR.mkdir(parents=True, exist_ok=True)
        CACHE_DIR.mkdir(parents=True, exist_ok=True)
        VISION_DIR.mkdir(parents=True, exist_ok=True)
        SCREENSHOT_DIR.mkdir(parents=True, exist_ok=True)
        if CONFIG_PATH.exists():
            try:
                loaded = json.loads(CONFIG_PATH.read_text(encoding="utf-8"))
                if isinstance(loaded, dict):
                    self.data = _merge(_default_config(), loaded)
            except Exception:
                # Keep defaults if config is broken; caller can show error.
                self.data = _default_config()

    def save(self) -> None:
        CONFIG_DIR.mkdir(parents=True, exist_ok=True)
        tmp = CONFIG_PATH.with_suffix(".tmp")
        tmp.write_text(json.dumps(self.data, indent=2, ensure_ascii=False), encoding="utf-8")
        tmp.replace(CONFIG_PATH)

    def get(self, *keys: str, default: Any = None) -> Any:
        cur: Any = self.data
        for k in keys:
            if not isinstance(cur, dict) or k not in cur:
                return default
            cur = cur[k]
        return cur

    def set(self, value: Any, *keys: str) -> None:
        cur = self.data
        for k in keys[:-1]:
            cur = cur.setdefault(k, {})
        cur[keys[-1]] = value

    def providers(self) -> list[dict[str, Any]]:
        return list(self.data.get("providers", []))

    def provider_by_id(self, provider_id: str) -> dict[str, Any] | None:
        for p in self.providers():
            if p.get("id") == provider_id:
                return p
        return None

    def active_chat_provider(self) -> dict[str, Any] | None:
        p = self.provider_by_id(str(self.data.get("active_chat_provider", "")))
        if p:
            return p
        providers = self.providers()
        return providers[0] if providers else None

    def active_vision_provider(self) -> dict[str, Any] | None:
        p = self.provider_by_id(str(self.data.get("active_vision_provider", "")))
        if p:
            return p
        return self.active_chat_provider()

    def upsert_provider(self, provider: dict[str, Any]) -> None:
        providers = self.providers()
        for i, p in enumerate(providers):
            if p.get("id") == provider.get("id"):
                providers[i] = provider
                self.data["providers"] = providers
                return
        providers.append(provider)
        self.data["providers"] = providers


def _merge(base: dict[str, Any], override: dict[str, Any]) -> dict[str, Any]:
    out = deepcopy(base)
    for k, v in override.items():
        if isinstance(v, dict) and isinstance(out.get(k), dict):
            out[k] = _merge(out[k], v)
        else:
            out[k] = v
    return out
