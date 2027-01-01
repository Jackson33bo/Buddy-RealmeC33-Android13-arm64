"""Finds the agent's program and installs OpenCode when it is missing: its official package from npm, only for Vexa."""
from __future__ import annotations

import base64
import hashlib
import io
import json
import os
import platform
import shutil
import tarfile
import threading
import urllib.request
from pathlib import Path
from typing import Callable

from ..core.config import DATA_DIR

OWN = DATA_DIR / "bin" / "opencode"
_lock = threading.Lock()


def find(name: str) -> str | None:
    """Where a program is. (A window started from the menu does not get the terminal's PATH.)"""
    home = Path.home()
    places = [home / ".local/bin" / name, home / f".{name}/bin" / name, home / ".npm-global/bin" / name, home / ".bun/bin" / name]
    places += sorted(home.glob(f".nvm/versions/node/*/bin/{name}"), reverse=True)
    if name == "opencode":
        places.append(OWN)
    return shutil.which(name) or next((str(p) for p in places if os.access(p, os.X_OK) and p.is_file()), None)


def package() -> str:
    machine = platform.machine()
    if machine in ("aarch64", "arm64"):
        return "opencode-linux-arm64"
    if machine not in ("x86_64", "amd64"):
        raise RuntimeError(f"OpenCode no existe para este procesador ({machine}).")
    try:
        new = " avx2 " in Path("/proc/cpuinfo").read_text().replace("\n", " ")
    except OSError:
        new = False
    return "opencode-linux-x64" + ("" if new else "-baseline")


def opencode(say: Callable[[str], None] = lambda text: None) -> str:
    """OpenCode's program, installed if it has to be."""
    with _lock:
        got = find("opencode")
        if got:
            return got
        say("Instalando OpenCode (solo la primera vez)…")
        try:
            with urllib.request.urlopen(f"https://registry.npmjs.org/{package()}/latest", timeout=30) as r:
                dist = json.load(r)["dist"]
            if not dist["tarball"].startswith("https://registry.npmjs.org/"):
                raise RuntimeError("la dirección no es la de npm")
            data = io.BytesIO()
            with urllib.request.urlopen(dist["tarball"], timeout=60) as r:
                total = int(r.headers.get("Content-Length") or 0)
                while part := r.read(1 << 20):
                    data.write(part)
                    if total:
                        say(f"Instalando OpenCode… {data.tell() * 100 // total} %")
            if "sha512-" + base64.b64encode(hashlib.sha512(data.getbuffer()).digest()).decode() != dist["integrity"]:
                raise RuntimeError("la descarga llegó mal")
            data.seek(0)
            OWN.parent.mkdir(parents=True, exist_ok=True)
            half = OWN.with_suffix(".part")
            with tarfile.open(fileobj=data) as tar, open(half, "wb") as out:
                shutil.copyfileobj(tar.extractfile("package/bin/opencode"), out)
            half.chmod(0o755)
            half.replace(OWN)
        except (OSError, KeyError, ValueError, RuntimeError, tarfile.TarError) as e:
            raise RuntimeError(f"No pude instalar OpenCode: {e}. Mira si hay internet y vuelve a pedírmelo.")
        return str(OWN)
