"""Finds the agents' programs and installs them: their official packages from npm, only for Vexa."""
from __future__ import annotations

import base64
import errno
import hashlib
import http.client
import json
import os
import platform
import shutil
import subprocess
import tarfile
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path
from typing import Callable

from ..core.config import DATA_DIR

BIN = DATA_DIR / "bin"
NAMES = {"opencode": "OpenCode", "claude": "Claude Code"}
_lock = threading.Lock()
_broken: set[str] = set()  # programs that are there and do not start
TRIES = 8


def find(name: str) -> str | None:
    """Where a program is. (A window started from the menu does not get the terminal's PATH.)"""
    home = Path.home()
    places = [home / ".local/bin" / name, home / f".{name}/bin" / name, home / ".npm-global/bin" / name, home / ".bun/bin" / name]
    places += sorted(home.glob(f".nvm/versions/node/*/bin/{name}"), reverse=True)
    places = [Path(shutil.which(name) or BIN / name), *places, BIN / name]
    return next((str(p) for p in places if str(p) not in _broken and os.access(p, os.X_OK) and p.is_file()), None)


def fault(exe: str) -> str:
    """Why a program does not start, "" when it does. One that doesn't is not used again."""
    try:
        p = subprocess.run([exe, "--version"], capture_output=True, text=True, errors="replace", stdin=subprocess.DEVNULL, timeout=60)
        why = "" if p.returncode == 0 else (p.stderr.strip() or p.stdout.strip())[-300:] or f"código {p.returncode}"
    except subprocess.TimeoutExpired:
        why = "no responde"
    except OSError as e:
        why = str(e)
    if why:
        _broken.add(exe)
    return why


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


def _fetch(url: str, to: Path, say: Callable[[int], None]) -> None:
    """Downloads it, going on from where it was when the connection is cut."""
    idle = 0
    while True:
        had = to.stat().st_size if to.exists() else 0
        try:
            ask = urllib.request.Request(url, headers={"Range": f"bytes={had}-"} if had else {})
            with urllib.request.urlopen(ask, timeout=30) as r:
                if had and r.status != 206:  # it sends it whole again
                    had = 0
                total = had + int(r.headers.get("Content-Length") or 0)
                with open(to, "ab" if had else "wb") as out:
                    while part := r.read(1 << 16):
                        out.write(part)
                        idle = 0
                        if total:
                            say(out.tell() * 100 // total)
            if to.stat().st_size >= total:
                return
            problem: Exception = OSError("la conexión se corta")
        except urllib.error.HTTPError as e:
            if e.code == 416:  # (there is nothing left to ask for)
                return
            problem = e
        except (OSError, http.client.HTTPException) as e:
            if isinstance(e, OSError) and e.errno == errno.ENOSPC:
                raise
            problem = e
        idle += 1
        if idle >= TRIES:
            raise problem
        time.sleep(min(idle, 5))


def install(name: str, say: Callable[[str], None] = lambda text: None) -> str:
    """The agent's program, downloaded if it has to be."""
    with _lock:
        got = find(name)
        if got:
            return got
        say(f"Descargando {NAMES[name]}…")
        half, done = BIN / f"{name}.part", BIN / name
        try:
            BIN.mkdir(parents=True, exist_ok=True)
            what, inside = package(name)
            with urllib.request.urlopen(f"https://registry.npmjs.org/{what}/latest", timeout=30) as r:
                about = json.load(r)
            dist = about["dist"]
            if not dist["tarball"].startswith("https://registry.npmjs.org/"):
                raise RuntimeError("la dirección no es la de npm")
            data = BIN / f"{what.split('/')[-1]}-{about['version']}.tgz"  # (kept when it is cut, to go on another day)
            for old in BIN.glob("*.tgz"):
                if old != data:
                    old.unlink()
            last = [-1]

            def show(percent: int) -> None:
                if percent != last[0]:
                    last[0] = percent
                    say(f"Descargando {NAMES[name]}… {percent} %")
            _fetch(dist["tarball"], data, show)
            say(f"Instalando {NAMES[name]}…")
            with open(data, "rb") as f:
                good = "sha512-" + base64.b64encode(hashlib.file_digest(f, "sha512").digest()).decode() == dist["integrity"]
            if not good:
                data.unlink()
                raise RuntimeError("la descarga llegó mal")
            with tarfile.open(data) as tar, open(half, "wb") as out:
                shutil.copyfileobj(tar.extractfile(inside), out, 1 << 20)
            half.chmod(0o755)
            half.replace(done)
            data.unlink()
            _broken.discard(str(done))
            why = fault(str(done))
            if why:
                done.unlink()
                raise RuntimeError(f"se descargó, pero no arranca en este ordenador: {why}")
        except Exception as e:  # (whatever it is, the user has to be told)
            half.unlink(missing_ok=True)
            if isinstance(e, OSError) and e.errno == errno.ENOSPC:
                raise RuntimeError(f"No hay sitio en el disco para {NAMES[name]}: hacen falta unos 400 MB libres.") from e
            tip = "Mira si hay internet y vuelve a pulsar: sigue por donde iba." if isinstance(e, (OSError, http.client.HTTPException)) else ""
            raise RuntimeError(f"No pude instalar {NAMES[name]}: {e or type(e).__name__}. {tip}".strip()) from e
        return str(done)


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


def main() -> int:
    """vexa-cli instalar: the same as the first screen's button, telling everything."""
    import sys
    name = sys.argv[2] if len(sys.argv) > 2 and sys.argv[2] in NAMES else "opencode"
    print(platform.platform(), platform.machine(), "Python", platform.python_version(), "sesión", os.environ.get("XDG_SESSION_TYPE", "?"))
    print("Sitio libre:", shutil.disk_usage(Path.home()).free // 1_000_000, "MB")
    while got := find(name):
        why = fault(got)
        if not why:
            print(f"{NAMES[name]} está listo: {got}")
            return 0
        print(f"{got} no arranca: {why}")
    try:
        print(install(name, lambda t: print("\r" + t, end="   ", flush=True)), "listo")
        return 0
    except RuntimeError as e:
        print(f"\n{e}")
        return 1
