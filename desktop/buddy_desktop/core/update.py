"""New versions of Vexa for Linux, from its page on GitHub: asks once a day, and installs one when the user says so."""
from __future__ import annotations

import hashlib
import json
import re
import shutil
import subprocess
import urllib.request
from pathlib import Path
from typing import Callable

from .. import __version__
from .config import CACHE_DIR
from .words import tr

REPO = "Jackson33bo/vexa"
TAG = "linux-v"  # (the phone's versions are "v2.13…", and they are the page's "latest")


class UpdateError(RuntimeError):
    pass


def _number(version: str) -> tuple[int, ...]:
    return tuple(int(n) for n in re.findall(r"\d+", version))


def installed_here() -> bool:
    """Put there by its package: only then it can replace itself."""
    return Path(__file__).is_relative_to("/usr/share/vexa") and bool(shutil.which("pkexec"))


def newest(releases: list[dict], now: str = __version__) -> dict | None:
    """The newest one after this: {version, url, sha256, size, news}. Only what the repository itself serves, with its sum."""
    found = []
    for r in releases:
        tag = str(r.get("tag_name", ""))
        if not re.fullmatch(re.escape(TAG) + r"\d+(\.\d+)*", tag) or r.get("draft") or r.get("prerelease"):
            continue
        version = tag[len(TAG):]
        for a in r.get("assets") or []:
            url, digest = str(a.get("browser_download_url", "")), str(a.get("digest") or "")
            if (a.get("name") == f"vexa_{version}_all.deb" and url.startswith(f"https://github.com/{REPO}/releases/download/{tag}/")
                    and re.fullmatch(r"sha256:[0-9a-f]{64}", digest)):
                found.append({"version": version, "url": url, "sha256": digest[7:], "size": int(a.get("size") or 0),
                              "news": str(r.get("body") or "")})
    found = [f for f in found if _number(f["version"]) > _number(now)]
    return max(found, key=lambda f: _number(f["version"]), default=None)


def look() -> dict | None:
    try:
        ask = urllib.request.Request(f"https://api.github.com/repos/{REPO}/releases?per_page=40",
                                     headers={"Accept": "application/vnd.github+json", "User-Agent": "Vexa"})
        with urllib.request.urlopen(ask, timeout=20) as r:
            return newest(json.load(r))
    except (OSError, ValueError) as e:
        raise UpdateError(tr("No he podido mirar si hay una versión nueva: ", "I couldn't look for a new version: ") + str(e)[:120]) from e


def install(new: dict, say: Callable[[str], None]) -> None:
    """Downloads it, checks it and installs it: the system asks for the password itself."""
    CACHE_DIR.mkdir(parents=True, exist_ok=True, mode=0o700)
    to = CACHE_DIR / f"vexa_{new['version']}_all.deb"
    try:
        h = hashlib.sha256()
        with urllib.request.urlopen(new["url"], timeout=60) as r, open(to, "wb") as f:
            while part := r.read(1 << 18):
                f.write(part)
                h.update(part)
                if new["size"]:
                    say(tr("Descargando", "Downloading") + f" {f.tell() * 100 // new['size']} %")
        if h.hexdigest() != new["sha256"]:
            raise UpdateError(tr("La descarga llegó mal. Prueba otra vez.", "The download arrived damaged. Try again."))
        say(tr("Instalando: pon tu contraseña…", "Installing: type your password…"))
        p = subprocess.run(["pkexec", "/usr/bin/apt-get", "install", "-y", "--", str(to)], capture_output=True, text=True,
                           stdin=subprocess.DEVNULL, timeout=1200)
        if p.returncode in (126, 127):
            raise UpdateError(tr("No se ha instalado: hacía falta tu contraseña.", "Not installed: it needed your password."))
        if p.returncode:
            raise UpdateError(tr("No se pudo instalar: ", "It could not be installed: ") + (p.stderr or p.stdout).strip()[-200:])
    except (OSError, subprocess.TimeoutExpired) as e:
        raise UpdateError(tr("No se pudo actualizar: ", "It could not be updated: ") + str(e)[:160]) from e
    finally:
        to.unlink(missing_ok=True)


def start_again() -> None:
    """The new one opens once this one has closed."""
    subprocess.Popen(["setsid", "-f", "sh", "-c", "sleep 2; exec /usr/bin/vexa"], stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                     stderr=subprocess.DEVNULL, start_new_session=True)
