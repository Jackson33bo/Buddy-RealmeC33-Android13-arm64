"""The screen, mouse and keyboard of an X11 session: AT-SPI to read, xdotool to act."""
from __future__ import annotations

import base64
import configparser
import os
import shlex
import shutil
import subprocess
import tempfile
import time
from dataclasses import dataclass
from pathlib import Path

MAX_ELEMENTS = 150


class ScreenError(Exception):
    pass


@dataclass
class Element:
    id: int
    role: str
    name: str
    x: int
    y: int
    w: int
    h: int
    editable: bool = False
    password: bool = False
    focused: bool = False

    def line(self) -> str:
        extra = "".join(f" [{t}]" for t, on in (("editable", self.editable), ("password", self.password),
                                                ("focused", self.focused)) if on)
        return f"{self.id}. {self.role} \"{self.name}\" ({self.x + self.w // 2},{self.y + self.h // 2}){extra}"


def run(cmd: list[str], timeout: int = 20) -> str:
    try:
        p = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
    except FileNotFoundError:
        raise ScreenError(f"{cmd[0]} is not installed")
    except subprocess.TimeoutExpired:
        raise ScreenError(f"{cmd[0]} took too long")
    if p.returncode != 0:
        raise ScreenError((p.stderr or p.stdout).strip()[:300] or f"{cmd[0]} failed")
    return p.stdout.strip()


def require_x11() -> None:
    if os.environ.get("XDG_SESSION_TYPE") == "wayland" or not os.environ.get("DISPLAY"):
        raise ScreenError("This phase works in an X11 session only (Wayland comes later). "
                          "At the login screen pick the session ending in 'on Xorg' or 'X11'.")


def active_window() -> tuple[str, str, int]:
    """(app, title, pid) of the window in front."""
    try:
        win = run(["xdotool", "getactivewindow"])
        title = run(["xdotool", "getwindowname", win])
        pid = int(run(["xdotool", "getwindowpid", win]) or 0)
    except (ScreenError, ValueError):
        return "", "", 0
    app = ""
    try:
        app = run(["xprop", "-id", win, "WM_CLASS"]).split("=", 1)[1].replace('"', "").strip()
    except (ScreenError, IndexError):
        pass
    return app, title, pid


def read_elements() -> list[Element]:
    """The visible, named or usable things of the window in front (empty when the app has no accessibility)."""
    try:
        import gi
        gi.require_version("Atspi", "2.0")
        from gi.repository import Atspi
    except (ImportError, ValueError):
        raise ScreenError("AT-SPI is missing: install python3-gi and gir1.2-atspi-2.0")
    Atspi.init()
    _app, title, pid = active_window()
    found: list[Element] = []
    budget = [3000]
    S = Atspi.StateType

    def walk(node, depth: int) -> None:
        if node is None or len(found) >= MAX_ELEMENTS or budget[0] <= 0 or depth > 40:
            return
        budget[0] -= 1
        try:
            states = node.get_state_set()
            role = node.get_role_name() or ""
            name = (node.get_name() or "").strip()
            editable = states.contains(S.EDITABLE)
            password = node.get_role() == Atspi.Role.PASSWORD_TEXT
            if editable and not password and not name:
                text = node.get_text_iface()
                if text is not None:
                    name = Atspi.Text.get_text(text, 0, min(80, Atspi.Text.get_character_count(text)))
            usable = editable or password or node.get_action_iface() is not None
            if (name or usable) and states.contains(S.SHOWING):
                r = node.get_component_iface().get_extents(Atspi.CoordType.SCREEN)
                if r.width > 0 and r.height > 0 and r.x >= 0 and r.y >= 0:
                    found.append(Element(len(found) + 1, role, name[:120], r.x, r.y, r.width, r.height,
                                         editable, password, states.contains(S.FOCUSED)))
            for i in range(min(node.get_child_count(), 200)):
                walk(node.get_child_at_index(i), depth + 1)
        except Exception:  # an app that closes or misbehaves mid-read
            return

    desktop = Atspi.get_desktop(0)
    for i in range(desktop.get_child_count()):
        app = desktop.get_child_at_index(i)
        try:
            if app is None or (pid and app.get_process_id() != pid):
                continue
            for j in range(app.get_child_count()):
                win = app.get_child_at_index(j)
                states = win.get_state_set()
                if (pid and win.get_name() == title) or states.contains(S.ACTIVE):
                    walk(win, 0)
        except Exception:
            continue
    return found


def screenshot_png() -> str:
    """The whole screen as base64 PNG (its pixels are the click coordinates)."""
    require_x11()
    with tempfile.TemporaryDirectory() as d:
        out = str(Path(d) / "s.png")
        if shutil.which("import"):
            run(["import", "-window", "root", out])
        elif shutil.which("maim"):
            run(["maim", out])
        elif shutil.which("scrot"):
            run(["scrot", out])
        else:
            raise ScreenError("No screenshot tool: install imagemagick")
        return base64.b64encode(Path(out).read_bytes()).decode()


def click(x: int, y: int, button: int = 1, double: bool = False) -> None:
    require_x11()
    run(["xdotool", "mousemove", "--sync", str(x), str(y)])
    run(["xdotool", "click", "--repeat", "2" if double else "1", "--delay", "80", str(button)])


def type_text(text: str) -> None:
    require_x11()
    run(["xdotool", "type", "--clearmodifiers", "--delay", "12", "--", text], timeout=60)


def press(keys: str) -> None:
    require_x11()
    names = {"enter": "Return", "esc": "Escape", "escape": "Escape", "tab": "Tab", "backspace": "BackSpace",
             "delete": "Delete", "up": "Up", "down": "Down", "left": "Left", "right": "Right", "space": "space",
             "pageup": "Page_Up", "pagedown": "Page_Down", "home": "Home", "end": "End"}
    combo = "+".join(names.get(k.lower(), k) for k in keys.replace(" ", "").split("+"))
    run(["xdotool", "key", "--clearmodifiers", "--", combo])


def scroll(direction: str, amount: int = 5) -> None:
    require_x11()
    button = {"up": 4, "down": 5, "left": 6, "right": 7}.get(direction)
    if not button:
        raise ScreenError("direction is up, down, left or right")
    run(["xdotool", "click", "--repeat", str(max(1, min(amount, 20))), "--delay", "30", str(button)])


def apps() -> dict[str, list[str]]:
    """Installed apps (name → command), from their .desktop entries: the only things open_app starts."""
    dirs = [Path(os.environ.get("XDG_DATA_HOME", str(Path.home() / ".local/share")))]
    dirs += [Path(p) for p in os.environ.get("XDG_DATA_DIRS", "/usr/local/share:/usr/share").split(":") if p]
    dirs += [Path("/var/lib/flatpak/exports/share"), Path("/var/lib/snapd/desktop")]
    found: dict[str, list[str]] = {}
    lang = os.environ.get("LANG", "")[:2]
    for d in dirs:
        for f in sorted((d / "applications").glob("*.desktop")):
            c = configparser.ConfigParser(interpolation=None, strict=False)
            try:
                c.read(f, encoding="utf-8")
                e = c["Desktop Entry"]
                if e.get("Type") != "Application" or e.get("NoDisplay") == "true" or e.get("Hidden") == "true":
                    continue
                cmd = [a for a in shlex.split(e["Exec"]) if not a.startswith("%")]
                if e.get("Terminal") == "true" or not cmd:
                    continue
                found.setdefault(e.get(f"Name[{lang}]") or e["Name"], cmd)
            except (KeyError, ValueError, configparser.Error, OSError, UnicodeDecodeError):
                continue
    return found


def open_app(name: str) -> str:
    want = name.strip().lower()
    every = apps()
    match = next((n for n in every if n.lower() == want), None)
    if not match:
        near = sorted((n for n in every if want and (want in n.lower() or want in Path(every[n][0]).name.lower())),
                      key=len)
        match = near[0] if near else None
    if not match:
        raise ScreenError(f"No installed app called {name!r}. Use list_apps.")
    subprocess.Popen(every[match], stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                     stderr=subprocess.DEVNULL, start_new_session=True)
    time.sleep(1.5)
    return match
