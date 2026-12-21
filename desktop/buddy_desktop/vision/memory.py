from __future__ import annotations

import json
import time
from dataclasses import dataclass, asdict
from pathlib import Path
from typing import Any

from ..core.config import VISION_DIR


@dataclass
class VisionObservation:
    timestamp: float
    description: str
    source: str  # screenshot | image | camera
    image_path: str = ""
    window_title: str = ""
    app_name: str = ""
    provider: str = ""
    model: str = ""


class VisionMemory:
    def __init__(self, path: Path | None = None, max_items: int = 20) -> None:
        self.path = path or (VISION_DIR / "memory.json")
        self.max_items = max_items
        self.items: list[VisionObservation] = []
        self.load()

    def load(self) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        if not self.path.exists():
            self.items = []
            return
        try:
            data = json.loads(self.path.read_text(encoding="utf-8"))
            items = []
            for raw in data if isinstance(data, list) else []:
                if isinstance(raw, dict):
                    items.append(VisionObservation(**{k: raw.get(k, "") for k in VisionObservation.__annotations__.keys()}))
            self.items = items[-self.max_items :]
        except Exception:
            self.items = []

    def save(self) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        data = [asdict(x) for x in self.items[-self.max_items :]]
        self.path.write_text(json.dumps(data, indent=2, ensure_ascii=False), encoding="utf-8")

    def add(self, obs: VisionObservation) -> None:
        self.items.append(obs)
        self.items = self.items[-self.max_items :]
        self.save()

    def clear(self) -> None:
        self.items = []
        self.save()

    def recent(self, n: int = 5) -> list[VisionObservation]:
        return list(self.items[-n:])

    def context_text(self, n: int = 3) -> str:
        rec = self.recent(n)
        if not rec:
            return "No visual observations stored."
        lines = ["Recent visual observations (VisionMemory):"]
        for obs in rec:
            ts = time.strftime("%Y-%m-%d %H:%M:%S", time.localtime(obs.timestamp))
            where = f"{obs.app_name} — {obs.window_title}".strip(" —")
            label = where or obs.source
            lines.append(f"- [{ts}] {label}: {obs.description}")
        return "\n".join(lines)
