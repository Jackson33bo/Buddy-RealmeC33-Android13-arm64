"""Finds the agents' programs and installs them: their official packages from npm, only for Vexa."""
from __future__ import annotations

import base64
import hashlib
import json
import os
import platform
import shutil
import subprocess
import tarfile
import tempfile
import threading
import urllib.request
from pathlib import Path
from typing import Callable

from ..core.config import DATA_DIR

BIN = DATA_DIR / "bin"
NAMES = {"opencode": "OpenCode", "claude": "Claude Code"}
_lock = threading.Lock()


def find(name: str) -> str | None:
    """Where a program is. (A window started from the menu does not get the terminal's PATH.)"""
    home = Path.home()
    places = [home / ".local/bin" / name, home / f".{name}/bin" / name, home / ".npm-global/bin" / name, home / ".bun/bin" / name]
    places += sorted(home.glob(f".nvm/versions/node/*/bin/{name}"), reverse=True)
    places.append(BIN / name)
    return shutil.which(name) or next((str(p) for p in places if os.access(p, os.X_OK) and p.is_file()), None)


def package(name: str) -> tuple[str, str]:
    """Its package for this computer, and where the program is in it."""
    arm = platform.machine() in ("aarch64", "arm64")
    if not arm and platform.machine() not in ("x86_64", "amd64"):
        raise RuntimeError(f"{NAMES[name]} no existe para este procesador ({platform.machine()}).")
    if name == "claude":
        return "@anthropic-ai/claude-code-linux-" + ("arm64" if arm else "x64"), "package/claude"
    try:
        new = arm or " avx2 " in Path("/proc/cpuinfo").read_text().replace("\n", " ")
    except OSError:
        new = False
    return "opencode-linux-" + ("arm64" if arm else "x64" if new else "x64-baseline"), "package/bin/opencode"


def install(name: str, say: Callable[[str], None] = lambda text: None) -> str:
    """The agent's program, downloaded if it has to be."""
    with _lock:
        got = find(name)
        if got:
            return got
        say(f"Descargando {NAMES[name]}…")
        BIN.mkdir(parents=True, exist_ok=True)
        half = BIN / f"{name}.part"
        try:
            what, inside = package(name)
            with urllib.request.urlopen(f"https://registry.npmjs.org/{what}/latest", timeout=30) as r:
                dist = json.load(r)["dist"]
            if not dist["tarball"].startswith("https://registry.npmjs.org/"):
                raise RuntimeError("la dirección no es la de npm")
            with tempfile.TemporaryFile(dir=BIN) as data, urllib.request.urlopen(dist["tarball"], timeout=60) as r:
                total, sha = int(r.headers.get("Content-Length") or 0), hashlib.sha512()
                while part := r.read(1 << 20):
                    data.write(part)
                    sha.update(part)
                    if total:
                        say(f"Descargando {NAMES[name]}… {data.tell() * 100 // total} %")
                if "sha512-" + base64.b64encode(sha.digest()).decode() != dist["integrity"]:
                    raise RuntimeError("la descarga llegó mal")
                data.seek(0)
                with tarfile.open(fileobj=data) as tar, open(half, "wb") as out:
                    shutil.copyfileobj(tar.extractfile(inside), out)
            half.chmod(0o755)
            half.replace(BIN / name)
        except (OSError, KeyError, ValueError, RuntimeError, tarfile.TarError) as e:
            half.unlink(missing_ok=True)
            raise RuntimeError(f"No pude descargar {NAMES[name]}: {e}. Mira si hay internet y vuelve a intentarlo.")
        return str(BIN / name)


def signed_in() -> bool:
    """Whether Claude Code has the user's account."""
    exe = find("claude")
    if not exe:
        return False
    try:
        return subprocess.run([exe, "auth", "status"], capture_output=True, stdin=subprocess.DEVNULL, timeout=30).returncode == 0
    except (OSError, subprocess.TimeoutExpired):
        return False


QUICK = "opencode/big-pickle"  # the free model that answers soonest, the phone's choice too


def models(name: str) -> list[str]:
    """The models to choose from. ("" is the automatic one.)"""
    if name == "claude":
        return ["opus", "sonnet", "haiku"]
    exe = find("opencode")
    if not exe:
        return []
    try:
        said = subprocess.run([exe, "models"], capture_output=True, text=True, stdin=subprocess.DEVNULL, timeout=60,
                              env=dict(os.environ, npm_config_offline="true")).stdout
    except (OSError, subprocess.TimeoutExpired):
        return []
    return [line.strip() for line in said.splitlines() if "/" in line and " " not in line.strip()]
