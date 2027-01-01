"""A key that calls Vexa from anywhere: one of the user's own shortcuts of GNOME, which are seen and changed in its settings too."""
from __future__ import annotations

import os

from ..core.words import tr

KEYS = ("<Control><Alt>v", "<Super>z", "<Control><Alt>space", "F9")
_LIST, _ONE = "org.gnome.settings-daemon.plugins.media-keys", "org.gnome.settings-daemon.plugins.media-keys.custom-keybinding"
_PATH = "/org/gnome/settings-daemon/plugins/media-keys/custom-keybindings/vexa/"


def spoken(key: str) -> str:
    """<Control><Alt>v as it is read on the keys."""
    names = {"Control": "Ctrl", "Super": "Super", "Alt": "Alt", "space": tr("Espacio", "Space")}
    parts = [p for p in key.replace("<", " ").replace(">", " ").split()]
    return " + ".join(names.get(p, p.upper() if len(p) == 1 else p) for p in parts)


def _settings():
    from gi.repository import Gio
    source = Gio.SettingsSchemaSource.get_default()
    if "GNOME" not in os.environ.get("XDG_CURRENT_DESKTOP", "").upper() or not source or not source.lookup(_LIST, True):
        return None, None
    return Gio.Settings.new(_LIST), Gio.Settings.new_with_path(_ONE, _PATH)


def possible() -> bool:
    return _settings()[0] is not None


def current() -> str:
    every, own = _settings()
    return own.get_string("binding") if every and _PATH in every.get_strv("custom-keybindings") else ""


def first() -> str:
    """Chooses one the first time, that no other shortcut of the user's has."""
    from gi.repository import Gio
    every, _own = _settings()
    if not every or current():
        return current()
    taken = {Gio.Settings.new_with_path(_ONE, p).get_string("binding").lower() for p in every.get_strv("custom-keybindings")}
    key = next((k for k in KEYS if k.lower() not in taken), "")
    return key if key and use(key) else ""


def use(key: str) -> bool:
    """Sets it, or takes it away with "". The user's other shortcuts stay as they are."""
    from gi.repository import Gio
    every, own = _settings()
    if not every:
        return False
    rest = [p for p in every.get_strv("custom-keybindings") if p != _PATH]
    if key:
        own.set_string("name", tr("Llamar a Vexa", "Call Vexa"))
        own.set_string("command", "vexa --call")
        own.set_string("binding", key)
    every.set_strv("custom-keybindings", rest + [_PATH] if key else rest)
    Gio.Settings.sync()
    return True
