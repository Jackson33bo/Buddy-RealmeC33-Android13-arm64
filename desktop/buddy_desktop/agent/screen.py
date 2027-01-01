"""The screen, mouse and keyboard: AT-SPI to read; to act, xdotool on X11 and Vexa's GNOME extension on Wayland (gnome.py)."""
from __future__ import annotations

import base64
import configparser
import gettext
import json
import os
import re
import shlex
import shutil
import subprocess
import tempfile
import time
from dataclasses import dataclass
from difflib import SequenceMatcher
from pathlib import Path

from . import gnome

MAX_ELEMENTS = 150
# what can be used even without a name (a panel or a pane without one says nothing)
USABLE = {"push button", "button", "toggle button", "check box", "radio button", "combo box", "entry", "spin button", "slider", "link",
          "menu item", "check menu item", "radio menu item", "menu", "page tab", "list item", "icon", "switch", "table cell",
          "tree item", "password text", "push button menu"}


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
    usable: bool = False
    single: bool = False  # a field of one line
    off: bool = False
    on: str = ""  # checked or selected

    def line(self) -> str:
        extra = "".join(f" {{{t}}}" for t, on in (("editable", self.editable), ("password", self.password),
                                                  ("focused", self.focused), ("disabled", self.off), (self.on, self.on)) if on)
        return f"[{self.id}] {self.role} \"{self.name}\" @{self.x + self.w // 2},{self.y + self.h // 2}{extra}"

    def same(self) -> tuple:
        return self.role, self.name, self.x, self.y, self.focused, self.on


def run(cmd: list[str], timeout: int = 20, **env: str) -> str:
    try:
        p = subprocess.run(cmd, stdin=subprocess.DEVNULL, env=dict(os.environ, **env), capture_output=True, text=True, timeout=timeout)
    except FileNotFoundError:
        raise ScreenError(f"{cmd[0]} is not installed")
    except subprocess.TimeoutExpired:
        raise ScreenError(f"{cmd[0]} took too long")
    if p.returncode != 0:
        raise ScreenError((p.stderr or p.stdout).strip()[:300] or f"{cmd[0]} failed")
    return p.stdout.strip()


def ready() -> None:
    """Fails, saying why, when the screen can't be used in this session."""
    if not gnome.wayland():
        if not os.environ.get("DISPLAY"):
            raise ScreenError("There is no screen here.")
    elif not gnome.here():
        raise ScreenError("On Wayland Vexa can only use GNOME's desktop. At the login screen the user can pick a session with "
                          "'Xorg' or 'X11' in its name. Stop and tell the user.")
    elif not gnome.working():
        raise ScreenError("Vexa may not use the screen yet: the user has to allow it in Vexa's Settings, 'Agente y modelo', 'Usar la pantalla', and then "
                          "sign out and in again. Stop and tell the user.")


def _shell(method: str, kind: str = "", *values):
    try:
        return gnome.call(method, kind, *values)
    except OSError as e:
        ready()
        raise ScreenError(f"GNOME: {e}") from e


def _state() -> dict:
    return json.loads(_shell("State"))


def _open(state: dict | None = None) -> list[dict]:
    """The windows on a Wayland desktop, without the menus."""
    return [w for w in (state or _state())["windows"] if not w["popup"]]


def _front(state: dict | None = None) -> dict:
    return next((w for w in _open(state) if w["front"]), {})


def active_window() -> tuple[str, str, int]:
    """(app, title, pid) of the window in front."""
    if gnome.wayland():
        try:
            w = _front()
        except ScreenError:
            w = {}
        return w.get("app", ""), w.get("title", ""), max(0, w.get("pid", 0))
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


def active_window_id() -> int:
    try:
        if gnome.wayland():
            return int(_front().get("id", 0))
        return int(run(["xdotool", "getactivewindow"]))
    except (ScreenError, ValueError):
        return 0


def _pid(window: int) -> int:
    try:
        if gnome.wayland():
            return next((max(0, w["pid"]) for w in _open() if w["id"] == window), 0)
        return int(run(["xdotool", "getwindowpid", str(window)]))
    except (ScreenError, ValueError):
        return 0


def bring_to_front(window: int) -> int:
    """Puts the window (or a dialog its app has in front) in front, or fails: never type into someone else's."""
    front = active_window_id()
    if front == window or front and _pid(front) and _pid(front) == _pid(window):
        return front
    if gnome.wayland():
        _shell("Activate", "t", window)
    else:
        run(["xdotool", "windowactivate", "--sync", str(window)])
    time.sleep(0.2)
    if active_window_id() != window:
        raise ScreenError("Your window can't be brought to the front. Stop and say so.")
    return window


def windows() -> list[tuple[int, int, str]]:
    """(id, pid, title) of the windows on the desktop."""
    try:
        if gnome.wayland():
            return [(w["id"], w["pid"], w["title"]) for w in _open()]
        out = run(["wmctrl", "-lp"])
    except ScreenError:
        return []
    found = []
    for line in out.splitlines():
        part = line.split(None, 4)
        if len(part) == 5 and part[1] != "-1":
            found.append((int(part[0], 16), int(part[2]), part[4]))
    return found


def find(elements: list[Element], words: str, editable: bool = False) -> Element:
    """The one element of that name: its whole name first, then part of it. More than one: the model says which."""
    from .safety import plain
    want = " ".join(plain(words).split())
    pool = [e for e in elements if e.editable or e.password] if editable else elements
    named = [(" ".join(plain(e.name).split()), e) for e in pool]
    for fits in (lambda n: n == want, lambda n: n.startswith(want), lambda n: want in n):
        got = [e for n, e in named if want and fits(n)]
        got = [e for e in got if e.usable] or got
        places = {(e.x + e.w // 2, e.y + e.h // 2) for e in got}
        if got and all(got[0].x <= x < got[0].x + got[0].w and got[0].y <= y < got[0].y + got[0].h for x, y in places):
            return got[0]
        if got:
            raise ScreenError(f"{len(places)} elements are called {words!r}: " + "; ".join(e.line() for e in got[:6]))
    # (words read from a picture can have a letter wrong)
    near = [(SequenceMatcher(None, want, n).ratio(), e) for n, e in named if len(want) > 3 and len(n) > 3]
    near = sorted((t for t in near if t[0] >= 0.82), key=lambda t: -t[0])
    if near and (len(near) == 1 or near[0][0] - near[1][0] > 0.05):
        return near[0][1]
    further = next((n for n in out_of_sight if want in plain(n)), "")
    raise ScreenError(f"{words!r} isn't on the screen" + (f", but {further!r} is further up or down: scroll to it" if further else ""))


def wait_new_window(before: int, seconds: float = 8) -> int:
    end = time.time() + seconds
    while time.time() < end:
        front = active_window_id()
        if front and front != before:
            return front
        time.sleep(0.25)
    return 0


def _geometry(window: int) -> dict[str, int]:
    if gnome.wayland():
        frame = next((w["frame"] for w in _open() if w["id"] == window), None)
        if not frame:
            raise ScreenError("That window is not open any more")
        return dict(zip(("X", "Y", "WIDTH", "HEIGHT"), frame))
    out = run(["xdotool", "getwindowgeometry", "--shell", str(window)])
    return {k: int(v) for k, v in (line.split("=", 1) for line in out.splitlines()) if v.lstrip("-").isdigit()}


def inside(window: int, x: int, y: int) -> bool:
    g = _geometry(window)
    return g["X"] <= x < g["X"] + g["WIDTH"] and g["Y"] <= y < g["Y"] + g["HEIGHT"]


def cell(number: int, total: int, width: int, height: int) -> tuple[int, int, int, int]:
    """The piece of the screen of agent `number` (from 0): side by side, or a 2×2 grid for more than two."""
    columns, rows = 2, 1 if total <= 2 else 2
    w, h = width // columns, height // rows
    return number % columns * w, number // columns * h, w, h


def place(window: int, number: int, total: int) -> None:
    try:
        if gnome.wayland():
            state = _state()
            x, y, w, h = cell(number, total, int(state["width"]), int(state["height"]) - 32)
            _shell("Place", "tiiii", window, x, y + 32, w, h)
            return
        width, height = (int(v) for v in run(["xdotool", "getdisplaygeometry"]).split())
        x, y, w, h = cell(number, total, width, height)
        run(["xdotool", "windowsize", str(window), str(w), str(h - 40)])
        run(["xdotool", "windowmove", str(window), str(x), str(y)])
    except (ScreenError, ValueError):
        pass  # a window manager that refuses: the windows just overlap


class _Places:
    """Where the things of an app are on the screen. GTK 4 only tells places inside each window, and its open menus are
    windows of their own: those are found by their size."""

    def __init__(self, app, frame):
        from gi.repository import Atspi
        self.kind, self.off, self.box, self.popups = Atspi.CoordType.SCREEN, (0, 0), None, []
        if gnome.wayland():
            self._wayland(app, frame, Atspi.CoordType.WINDOW)
            return
        try:
            if app.get_toolkit_name() != "GTK" or not (app.get_toolkit_version() or "").startswith("4"):
                return
        except Exception:
            return
        self.kind = Atspi.CoordType.WINDOW
        win = active_window_id()
        try:
            g = _geometry(win)
            sides = re.findall(r"\d+", run(["xprop", "-id", str(win), "_GTK_FRAME_EXTENTS"]).partition("=")[2])
            if len(sides) == 4:  # its shadow
                self.off = g["X"] + int(sides[0]), g["Y"] + int(sides[2])
            else:
                self.off = g["X"], g["Y"]
            tree = run(["xwininfo", "-root", "-tree"])
            for name, w, h, x, y in re.findall(r'0x\w+ .*?: \("([^"]*)".*?\)\s+(\d+)x(\d+)\+-?\d+\+-?\d+\s+\+(-?\d+)\+(-?\d+)', tree):
                if name and (int(w), int(h)) != (g["WIDTH"], g["HEIGHT"]) and int(w) > 20:
                    self.popups.append((int(w), int(h), int(x), int(y)))
        except (ScreenError, KeyError, AttributeError):
            pass

    def _wayland(self, app, frame, kind) -> None:
        """There no app knows where it is: GNOME does."""
        try:
            state = _state()
        except ScreenError:
            return
        win = _front(state)
        try:
            gtk4 = app.get_toolkit_name() == "GTK" and (app.get_toolkit_version() or "").startswith("4")
        except Exception:
            gtk4 = False
        if not win or win["x11"] and not gtk4:  # (an X11 app there does know)
            return
        self.kind = kind
        fx, fy, fw, fh = win["frame"]
        bx, by, bw, bh = win["buffer"]
        self.off = fx, fy
        r = frame.get_component_iface().get_extents(kind)
        if (r.width, r.height) == (bw, bh) != (fw, fh):  # it counts its shadow too
            self.off = bx - r.x, by - r.y
        self.popups = [(w["frame"][2], w["frame"][3], w["frame"][0], w["frame"][1]) for w in state["windows"]
                       if w["popup"] and w["pid"] == win["pid"]]

    def of(self, node, here: tuple) -> tuple:
        """(x, y, width, height, the same for what is inside): here is (what to add, the menu it is in)."""
        r = node.get_component_iface().get_extents(self.kind)
        off, box = here
        for w, h, x, y in self.popups:
            if (w, h) == (r.width, r.height):
                off, box = (x - r.x, y - r.y), (x, y, w, h)
        return r.x + off[0], r.y + off[1], r.width, r.height, (off, box)


out_of_sight: list[str] = []  # the usable things of the last reading that are further up or down
scrolls: list[tuple[int, int, int, int]] = []  # where its lists and pages are


def read_elements() -> list[Element]:
    """The visible, named or usable things of the window in front. Where the app tells nothing, or a menu without its
    words, they are read from the picture (with tesseract, when it is installed)."""
    try:
        import gi
        gi.require_version("Atspi", "2.0")
        from gi.repository import Atspi
    except (ImportError, ValueError):
        raise ScreenError("AT-SPI is missing: install python3-gi and gir1.2-atspi-2.0")
    Atspi.init()
    _app, title, pid = active_window()
    found: list[Element] = []
    out_of_sight.clear()
    scrolls.clear()
    budget = [3000]
    S = Atspi.StateType

    def walk(node, places: _Places, here: tuple, depth: int = 0, above: str = "", web: bool = False) -> None:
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
                    name = Atspi.Text.get_text(text, 0, min(200, Atspi.Text.get_character_count(text)))
            usable = editable or password or role in USABLE
            web = web or role.startswith("document")
            own = ""
            if web and not usable:  # (in Firefox the plain words of a page are not a name)
                text = node.get_text_iface()
                if text is not None:
                    own = " ".join(Atspi.Text.get_text(text, 0, min(500, Atspi.Text.get_character_count(text))).replace("\ufffc", " ").split())
                name, own = name or own, own if name and own and own not in name and name not in own else ""
            box_ = role in ("check box", "radio button", "switch", "toggle button", "check menu item", "radio menu item")
            on = "checked" if box_ and (states.contains(S.CHECKED) or states.contains(S.PRESSED)) else (
                "selected" if role in ("page tab", "list item") and states.contains(S.SELECTED) else "")
            showing = states.contains(S.SHOWING)
            if showing and node.get_component_iface() is not None:
                x, y, w, h, here = places.of(node, here)
                if w > 0 and h > 0 and (depth == 0 or role in ("scroll pane", "viewport")):  # what is inside shows only within it
                    a = here[1] or (x, y, w, h)
                    left, top = max(a[0], x), max(a[1], y)
                    here = (here[0], (left, top, max(0, min(a[0] + a[2], x + w) - left), max(0, min(a[1] + a[3], y + h) - top)))
                    if depth:
                        scrolls.append(here[1])
                box = here[1]
                inside = not box or box[0] <= x + w // 2 < box[0] + box[2] and box[1] <= y + h // 2 < box[1] + box[3]
                # (the words of a button are its own: its label is not told again)
                if (name or usable) and (editable or not name or name != above or box_) and w > 0 and h > 0 and x + w > 0 and y + h > 0 and inside:
                    found.append(Element(len(found) + 1, role, name[:400 if web and not usable else 160], x, y, w, h, editable, password,
                                         states.contains(S.FOCUSED), usable, states.contains(S.SINGLE_LINE),
                                         not states.contains(S.SENSITIVE), on))
                    if own:  # words beside what it holds
                        found.append(Element(len(found) + 1, "text", own, x, y, w, h))
                elif name and usable and w > 0 and h > 0 and not inside and name not in out_of_sight:
                    out_of_sight.append(name[:60])
            for i in range(min(node.get_child_count(), 200)):
                walk(node.get_child_at_index(i), places, here, depth + 1, name or above, web)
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
                if (pid and win.get_name() == title) or win.get_state_set().contains(S.ACTIVE):
                    places = _Places(app, win)
                    walk(win, places, (places.off, None))
        except Exception:
            continue
    nameless = [e for e in found if not e.name and e.role.endswith("menu item")]
    if title and shutil.which("tesseract") and (nameless or len(found) < 4):
        if nameless:
            x, y = min(e.x for e in nameless), min(e.y for e in nameless)
            words = read_picture((x, y, max(e.x + e.w for e in nameless) - x, max(e.y + e.h for e in nameless) - y))
        else:
            words = read_picture()
        for e in nameless:
            e.name = " ".join(w.name for w in sorted(words, key=lambda w: w.x) if e.x <= w.x + w.w // 2 < e.x + e.w and e.y <= w.y + w.h // 2 < e.y + e.h)
        if len(found) < 4:
            found += words
            for n, e in enumerate(found, 1):
                e.id = n
    return found


def read_picture(menu: tuple[int, int, int, int] | None = None) -> list[Element]:
    """The lines of text in the picture of the window in front, or of a menu (x, y, width, height)."""
    import csv
    import io
    try:
        g = _geometry(active_window_id())
        x0, y0, wide, high = menu or (g["X"], g["Y"], g["WIDTH"], g["HEIGHT"])
    except (ScreenError, KeyError):
        return []
    x0, y0, times = max(0, x0), max(0, y0), 3 if menu else 2
    have = subprocess.run(["tesseract", "--list-langs"], capture_output=True, text=True).stdout.split()
    langs = "+".join(x for x in ("spa", "eng") if x in have) or "eng"
    with tempfile.TemporaryDirectory() as d:
        shot, big = str(Path(d) / "s.png"), str(Path(d) / "b.png")
        try:
            Path(shot).write_bytes(base64.b64decode(screenshot_png()))
            run(["convert", shot, "-crop", f"{wide}x{high}+{x0}+{y0}", "+repage", "-colorspace", "Gray", "-resize", f"{times}00%", big])
            out = run(["tesseract", big, "-", "-l", langs, "--psm", "6" if menu else "11", "tsv"], 40,
                      OMP_THREAD_LIMIT="1")  # (with more it is slower, far slower on a busy computer)
        except ScreenError:
            return []
    lines: dict = {}
    for r in csv.DictReader(io.StringIO(out), delimiter="\t", quoting=csv.QUOTE_NONE):
        try:
            if float(r["conf"]) < 45 or not r["text"].strip():
                continue
            x, y, w, h = (int(r[k]) // times for k in ("left", "top", "width", "height"))
        except (ValueError, KeyError, AttributeError):
            continue
        lines.setdefault((r["block_num"], r["par_num"], r["line_num"]), []).append((x, y, w, h, r["text"].strip()))
    found = []
    for part in lines.values():
        x, y = min(p[0] for p in part), min(p[1] for p in part)
        w, h = max(p[0] + p[2] for p in part) - x, max(p[1] + p[3] for p in part) - y
        found.append(Element(len(found) + 1, "text in the picture", " ".join(p[4] for p in part)[:160], x + x0, y + y0, w, h))
    return found


def screenshot_png() -> str:
    """The whole screen as base64 PNG (its pixels are the click coordinates)."""
    ready()
    with tempfile.TemporaryDirectory() as d:
        out = str(Path(d) / "s.png")
        if gnome.wayland():
            state = _state()
            _shell("Screenshot", "s", out)
            size = f"{int(state['width'])}x{int(state['height'])}"
            if run(["identify", "-format", "%wx%h", out]) != size:  # a screen with its things made bigger
                run(["convert", out, "-resize", size + "!", out])
            return base64.b64encode(Path(out).read_bytes()).decode()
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
    if gnome.wayland():
        _shell("Move", "ii", x, y)
        _shell("Click", "uu", button, 2 if double else 1)
        return
    ready()
    run(["xdotool", "mousemove", "--sync", str(x), str(y)])
    run(["xdotool", "click", "--repeat", "2" if double else "1", "--delay", "80", str(button)])


def type_text(text: str) -> None:
    if gnome.wayland():
        _shell("Type", "s", text)
        return
    ready()
    run(["xdotool", "type", "--clearmodifiers", "--delay", "12", "--", text], timeout=60)


def press(keys: str) -> None:
    names = {"enter": "Return", "esc": "Escape", "escape": "Escape", "tab": "Tab", "backspace": "BackSpace",
             "delete": "Delete", "up": "Up", "down": "Down", "left": "Left", "right": "Right", "space": "space",
             "pageup": "Page_Up", "pagedown": "Page_Down", "home": "Home", "end": "End"}
    parts = [names.get(k.lower(), k) for k in keys.replace(" ", "").split("+")]
    if gnome.wayland():
        _shell("Keys", "au", [_symbol(k) for k in parts])
        return
    ready()
    combo = "+".join(parts)
    run(["xdotool", "key", "--clearmodifiers", "--", combo])


def _symbol(key: str) -> int:
    """The number X and Wayland give to a key, by its name or its letter."""
    import gi
    gi.require_version("Gdk", "4.0")
    from gi.repository import Gdk
    name = {"ctrl": "Control_L", "control": "Control_L", "alt": "Alt_L", "shift": "Shift_L", "super": "Super_L", "win": "Super_L",
            "meta": "Super_L", "altgr": "ISO_Level3_Shift"}.get(key.lower(), key)
    for n in (name, name.capitalize(), name.upper()):
        number = Gdk.keyval_from_name(n)
        if number not in (0, Gdk.KEY_VoidSymbol):
            return number
    if len(key) == 1:
        return Gdk.unicode_to_keyval(ord(key))
    raise ScreenError(f"Unknown key {key!r}")


def scroll(direction: str, amount: int = 5) -> None:
    button = {"up": 4, "down": 5, "left": 6, "right": 7}.get(direction)
    if not button:
        raise ScreenError("direction is up, down, left or right")
    amount = max(1, min(amount, 20))
    if gnome.wayland():
        px, py = _state()["pointer"]
        if scrolls and not any(x <= px < x + w and y <= py < y + h for x, y, w, h in scrolls):
            x, y, w, h = max(scrolls, key=lambda b: b[2] * b[3])
            _shell("Move", "ii", x + w // 2, y + h // 2)
        _shell("Scroll", "su", direction, amount)
        return
    ready()
    if scrolls:  # the pointer has to be over what scrolls: where it is, or the biggest
        at = dict(p.split("=") for p in run(["xdotool", "getmouselocation", "--shell"]).split() if "=" in p)
        px, py = int(at.get("X", 0)), int(at.get("Y", 0))
        if not any(x <= px < x + w and y <= py < y + h for x, y, w, h in scrolls):
            x, y, w, h = max(scrolls, key=lambda b: b[2] * b[3])
            run(["xdotool", "mousemove", "--sync", str(x + w // 2), str(y + h // 2)])
    run(["xdotool", "click", "--repeat", str(amount), "--delay", "30", str(button)])


def apps(both: bool = False) -> dict[str, list[str]]:
    """Installed apps (name → command), from their .desktop entries: the only things open_app starts."""
    dirs = [Path(os.environ.get("XDG_DATA_HOME", str(Path.home() / ".local/share")))]
    dirs += [Path(p) for p in os.environ.get("XDG_DATA_DIRS", "/usr/local/share:/usr/share").split(":") if p]
    dirs += [Path("/var/lib/flatpak/exports/share"), Path("/var/lib/snapd/desktop")]
    found: dict[str, list[str]] = {}
    english: dict[str, list[str]] = {}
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
                found.setdefault(e.get(f"Name[{lang}]") or _translated(e) or e["Name"], cmd)
                english.setdefault(e["Name"], cmd)
            except (KeyError, ValueError, configparser.Error, OSError, UnicodeDecodeError):
                continue
    return {**english, **found} if both else found


def _translated(entry) -> str:
    """Ubuntu takes the names out of the .desktop files and keeps them with its language packs."""
    domain = entry.get("X-Ubuntu-Gettext-Domain") or entry.get("X-GNOME-Gettext-Domain")
    for where in ("/usr/share/locale-langpack", "/usr/share/locale") if domain else ():
        try:
            return gettext.translation(domain, where).gettext(entry["Name"])
        except OSError:
            continue
    return ""


CHROMIUM = ("chrome", "chromium", "brave", "msedge", "microsoft-edge", "vivaldi", "opera")
SEE = "--force-renderer-accessibility"  # without it what is made with Chromium (and Electron) tells nothing of its pages


def _command(cmd: list[str]) -> list[str]:
    """The command without the variables a snap puts before it: env A=b /snap/bin/firefox."""
    rest = list(cmd)
    if rest and Path(rest[0]).name == "env":
        rest = rest[1:]
        while rest and "=" in rest[0]:
            rest = rest[1:]
    return rest or list(cmd)


def is_chromium(cmd: list[str]) -> bool:
    """A browser of Chrome's family, or an app made with it, by what comes with its program."""
    program = _command(cmd)[0]
    if any(n in Path(program).name.lower() for n in CHROMIUM) or any(n in a.lower() for a in cmd[1:] for n in CHROMIUM):
        return True
    path, mark = Path(shutil.which(program) or program), "chrome_100_percent.pak"
    if path.parent == Path("/snap/bin"):
        here = Path("/snap") / path.name / "current"
        return any(next(here.glob(g + mark), None) for g in ("", "*/", "usr/share/*/", "usr/lib/*/", "opt/*/"))
    real = path.resolve()
    return any((d / mark).exists() for d in (real.parent, real.parent.parent) if d != Path("/"))


def blind() -> bool:
    """The window in front is a browser of that family which was opened without letting itself be read."""
    app = active_window()[0].lower()
    return any(n in app for n in CHROMIUM) and not any(e.role != "text in the picture" and e.role != "frame" for e in read_elements())


def reopen(name: str) -> None:
    """Closes a browser as the user would and opens it again, with its tabs, so that it can be read."""
    cmd, pid, before = apps()[name], active_window()[2], active_window_id()
    if not pid:
        raise ScreenError(f"{name} can't be closed")
    os.kill(pid, 15)  # (it takes it as being told to quit: it keeps its tabs)
    end = time.time() + 10
    while Path(f"/proc/{pid}").exists() and "\nState:\tZ" not in Path(f"/proc/{pid}/status").read_text() and time.time() < end:
        time.sleep(0.2)
    _launch(cmd + ["--restore-last-session"])
    wait_new_window(before)


def open_app(name: str, again: bool = False) -> tuple[str, int]:
    """Opens it: its name, and its window when it was open already and it only came to the front (not with again)."""
    want = name.strip().lower()
    every = apps(both=True)
    match = next((n for n in every if n.lower() == want), None)
    if not match:
        near = sorted((n for n in every if want and (want in n.lower() or want in Path(every[n][0]).name.lower())),
                      key=len)
        match = near[0] if near else None
    if not match:
        raise ScreenError(f"No installed app called {name!r}. Use list_apps.")
    window = 0 if again else _window_of(every[match])
    if window:
        bring_to_front(window)
        return match, window
    _launch(every[match])
    return match, 0


def _launch(cmd: list[str]) -> None:
    if is_chromium(cmd):
        cmd = cmd + [SEE]
    had = {w["id"] for w in _open()} if gnome.wayland() else set()
    # (not as a child of the tools: some agents close all their children when they finish)
    subprocess.Popen((["setsid", "-f"] if shutil.which("setsid") else []) + cmd,
                     stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True,
                     env={k: v for k, v in os.environ.items() if k != "GDK_BACKEND"} if gnome.wayland() else None)  # (Vexa's own)
    if gnome.wayland():  # (there a new window stays behind when nobody clicked to open it)
        end = time.time() + 8
        while time.time() < end:
            time.sleep(0.3)
            new = [w["id"] for w in _open() if w["id"] not in had]
            if new:
                _shell("Activate", "t", new[-1])
                time.sleep(0.5)
                break
    else:
        time.sleep(1.5)


def _window_of(cmd: list[str]) -> int:
    """The newest window of the program a command starts, or 0."""
    program = re.sub(r"-(stable|beta|dev|browser)$", "", Path(_command(cmd)[0]).name.lower())
    if program in ("flatpak", "snap", "env", "sh", "bash", "python3", "gjs"):  # (they start many programs)
        return 0
    try:
        if gnome.wayland():
            # (the window of gnome-text-editor is called org.gnome.TextEditor)
            flat = re.sub(r"[^a-z0-9]", "", program)
            got = [w["id"] for w in _open() if flat and any(re.sub(r"[^a-z0-9]", "", w[k].lower()).endswith(flat) for k in ("app", "name"))]
            return got[-1] if got else 0
        lines = run(["wmctrl", "-lx"]).splitlines()
    except ScreenError:
        return 0
    got = [int(f[0], 16) for f in (line.split(None, 3) for line in lines) if len(f) > 2 and any(p == program or p.startswith(program + "_") for p in f[2].lower().split("."))]
    return got[-1] if got else 0


def show_desktop() -> None:
    _shell("ShowDesktop") if gnome.wayland() else run(["wmctrl", "-k", "on"])
