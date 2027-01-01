"""The windows, mouse and keyboard of a GNOME session on Wayland, through Vexa's GNOME extension (packaging/gnome-shell)."""
from __future__ import annotations

import json
import os
import subprocess
from pathlib import Path

UUID = "vexa@jackson33bo.github.io"
PLACES = [Path("/usr/share/gnome-shell/extensions") / UUID, Path.home() / ".local/share/gnome-shell/extensions" / UUID]


def wayland() -> bool:
    return os.environ.get("XDG_SESSION_TYPE") == "wayland" or bool(os.environ.get("WAYLAND_DISPLAY"))


def here() -> bool:
    """A Wayland session whose desktop is GNOME."""
    return wayland() and "GNOME" in os.environ.get("XDG_CURRENT_DESKTOP", "").upper()


def call(method: str, kind: str = "", *values):
    """One of the extension's methods. OSError when it is not there or fails."""
    from gi.repository import Gio, GLib
    try:
        got = Gio.bus_get_sync(Gio.BusType.SESSION, None).call_sync(
            "org.gnome.Shell", "/io/github/jackson33bo/vexa", "io.github.jackson33bo.Vexa", method,
            GLib.Variant(f"({kind})", values) if kind else None, None, Gio.DBusCallFlags.NONE, 60000, None)
    except GLib.Error as e:
        raise OSError(e.message) from e
    return got.unpack()[0] if got.n_children() else None


def state() -> dict:
    return json.loads(call("State"))


def working() -> bool:
    try:
        return bool(state())
    except (OSError, ValueError):
        return False


def _settings(*args: str) -> str:
    try:
        p = subprocess.run(["gsettings", *args], capture_output=True, text=True, timeout=10)
    except (OSError, subprocess.TimeoutExpired):
        return ""
    return p.stdout.strip() if p.returncode == 0 else ""


def _list(key: str) -> list[str]:
    import ast
    try:
        return list(ast.literal_eval(_settings("get", "org.gnome.shell", key).removeprefix("@as ") or "[]"))
    except (ValueError, SyntaxError):
        return []


def allowed() -> bool:
    return UUID in _list("enabled-extensions") and UUID not in _list("disabled-extensions")


def allow(on: bool) -> bool:
    """The user's yes (or no) to Vexa using the screen. GNOME finds a new extension at the next sign-in."""
    for key, there in (("enabled-extensions", on), ("disabled-extensions", False)):
        now = _list(key)
        want = [u for u in now if u != UUID] + ([UUID] if there else [])
        if want != now:
            _settings("set", "org.gnome.shell", key, str(want))
    if on and _settings("get", "org.gnome.shell", "disable-user-extensions") == "true":
        _settings("set", "org.gnome.shell", "disable-user-extensions", "false")
    return allowed() == on
