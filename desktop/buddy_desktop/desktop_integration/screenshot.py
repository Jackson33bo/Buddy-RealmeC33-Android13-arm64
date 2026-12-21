from __future__ import annotations

import os
import shutil
import subprocess
import time
import uuid
from dataclasses import dataclass
from pathlib import Path

from ..core.config import SCREENSHOT_DIR


class ScreenshotError(RuntimeError):
    pass


@dataclass
class ScreenshotResult:
    path: Path
    width: int | None = None
    height: int | None = None
    backend: str = ""


def _run(cmd: list[str], timeout: int = 15) -> subprocess.CompletedProcess:
    return subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)


def capture_screen(output: Path | None = None) -> ScreenshotResult:
    SCREENSHOT_DIR.mkdir(parents=True, exist_ok=True)
    out = output or (SCREENSHOT_DIR / f"screenshot-{int(time.time())}-{uuid.uuid4().hex[:8]}.png")
    out.parent.mkdir(parents=True, exist_ok=True)

    errors: list[str] = []
    # Try portal via gnome-screenshot (non-interactive) / scrot / grim / spectacle / import.
    candidates: list[tuple[str, list[str]]] = []

    # X11-friendly / generic
    if shutil.which("scrot"):
        candidates.append(("scrot", ["scrot", "--overwrite", str(out)]))
    if shutil.which("gnome-screenshot"):
        candidates.append(("gnome-screenshot", ["gnome-screenshot", "-f", str(out)]))
    if shutil.which("spectacle"):
        candidates.append(("spectacle", ["spectacle", "-b", "-n", "-o", str(out)]))
    if shutil.which("grim"):
        candidates.append(("grim", ["grim", str(out)]))
    if shutil.which("import"):
        # ImageMagick: captures root window on X11
        candidates.append(("import", ["import", "-window", "root", str(out)]))
    # Wayland portal fallback via busctl/gdbus is possible but async/complex; skip if tools above exist.

    for name, cmd in candidates:
        try:
            proc = _run(cmd)
            if proc.returncode == 0 and out.exists() and out.stat().st_size > 0:
                return ScreenshotResult(path=out, backend=name)
            # Some tools save but return non-zero in odd cases
            if out.exists() and out.stat().st_size > 0:
                return ScreenshotResult(path=out, backend=name)
            err = (proc.stderr or proc.stdout or "").strip()
            if err:
                errors.append(f"{name}: {err[:200]}")
        except Exception as e:
            errors.append(f"{name}: {e}")

    # Last resort: xdg-desktop-portal Screenshot via gdbus (sync-ish with timeout)
    if shutil.which("gdbus"):
        try:
            # This may show portal UI depending on environment; still real.
            # We use --reply-timeout; portal returns object path; not all portals write to requested file.
            # So prefer simpler tools above.
            pass
        except Exception:
            pass

    detail = "; ".join(errors[-4:]) if errors else "no screenshot tool found"
    raise ScreenshotError(
        "Could not capture the screen. Install/configure one of: scrot, gnome-screenshot, grim, spectacle, ImageMagick import. "
        f"Details: {detail}"
    )


def read_image_bytes(path: Path) -> bytes:
    return path.read_bytes()
