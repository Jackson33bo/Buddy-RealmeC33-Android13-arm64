from __future__ import annotations

import shutil
import subprocess
from dataclasses import dataclass, asdict
from typing import Any


@dataclass
class WindowInfo:
    title: str
    app_name: str
    role: str = ""
    toolkit: str = ""
    is_active: bool = False


def _run(cmd: list[str], timeout: int = 5) -> str:
    try:
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
        if proc.returncode == 0:
            return proc.stdout.strip()
    except Exception:
        return ""
    return ""


def list_windows_wmctrl() -> list[WindowInfo]:
    if not shutil.which("wmctrl"):
        return []
    out = _run(["wmctrl", "-l", "-p", "-x"])
    windows: list[WindowInfo] = []
    active_id = _run(["xprop", "-root", "_NET_ACTIVE_WINDOW"]).split()[-1] if shutil.which("xprop") else ""
    for line in out.splitlines():
        # format: 0xID desktop pid wm_class host title...
        parts = line.split(None, 4)
        if len(parts) < 5:
            continue
        wid, _desk, _pid, wm_class, title = parts
        app = wm_class.split(".")[-1] if "." in wm_class else wm_class
        is_active = bool(active_id and active_id.lower() != "0x0" and wid.lower().endswith(active_id.lower().replace("0x", "")))
        windows.append(WindowInfo(title=title, app_name=app, role="window", toolkit="x11", is_active=is_active))
    return windows


def list_windows_atspi() -> list[WindowInfo]:
    try:
        import gi

        gi.require_version("Atspi", "2.0")
        from gi.repository import Atspi
    except Exception:
        return []

    windows: list[WindowInfo] = []
    try:
        # Atspi.init() may be needed; returns int in some bindings.
        try:
            Atspi.init()
        except Exception:
            pass
        desktop_count = Atspi.get_desktop_count()
        for d in range(desktop_count):
            desktop = Atspi.get_desktop(d)
            if desktop is None:
                continue
            for i in range(desktop.get_child_count()):
                app = desktop.get_child_at_index(i)
                if app is None:
                    continue
                app_name = app.get_name() or ""
                try:
                    toolkit = app.get_toolkit_name() or ""
                except Exception:
                    toolkit = ""
                for j in range(min(app.get_child_count(), 50)):
                    win = app.get_child_at_index(j)
                    if win is None:
                        continue
                    try:
                        role = win.get_role_name() or ""
                    except Exception:
                        role = ""
                    title = win.get_name() or ""
                    if not title and not app_name:
                        continue
                    # Active state
                    is_active = False
                    try:
                        state = win.get_state_set()
                        is_active = bool(state and state.contains(Atspi.StateType.ACTIVE))
                    except Exception:
                        is_active = False
                    windows.append(
                        WindowInfo(
                            title=title,
                            app_name=app_name,
                            role=role,
                            toolkit=toolkit,
                            is_active=is_active,
                        )
                    )
    except Exception:
        return windows
    return windows


def list_windows() -> list[WindowInfo]:
    windows = list_windows_atspi()
    if windows:
        return windows
    return list_windows_wmctrl()


def get_active_window() -> WindowInfo | None:
    for w in list_windows():
        if w.is_active:
            return w
    if shutil.which("xdotool"):
        title = _run(["xdotool", "getactivewindow", "getwindowname"])
        if title:
            return WindowInfo(title=title, app_name="", role="window", toolkit="xdotool", is_active=True)
    # Try xprop
    if shutil.which("xprop"):
        wid = _run(["xprop", "-root", "_NET_ACTIVE_WINDOW"]).split()[-1]
        if wid and wid != "0x0":
            name = _run(["xprop", "-id", wid, "WM_NAME"])
            if "=" in name:
                name = name.split("=", 1)[1].strip().strip('"')
            cls = _run(["xprop", "-id", wid, "WM_CLASS"])
            app = ""
            if "=" in cls:
                app = cls.split("=", 1)[1].split(",")[-1].strip().strip('" ')
            if name or app:
                return WindowInfo(title=name, app_name=app, role="window", toolkit="x11", is_active=True)
    return None


def desktop_context_summary(max_windows: int = 15) -> str:
    windows = list_windows()
    active = next((w for w in windows if w.is_active), None)
    lines: list[str] = []
    if active:
        lines.append(f"Active window: {active.app_name} — {active.title}".strip(" —"))
    else:
        lines.append("Active window: unknown (no accessibility/window info available)")
    lines.append("Open windows/apps:")
    shown = 0
    for w in windows:
        if not w.title and not w.app_name:
            continue
        marker = "*" if w.is_active else "-"
        lines.append(f"{marker} {w.app_name}: {w.title} ({w.role or 'window'})".strip())
        shown += 1
        if shown >= max_windows:
            break
    if shown == 0:
        lines.append("- (none detected)")
    return "\n".join(lines)


def windows_as_dicts(max_windows: int = 30) -> list[dict[str, Any]]:
    return [asdict(w) for w in list_windows()[:max_windows]]
