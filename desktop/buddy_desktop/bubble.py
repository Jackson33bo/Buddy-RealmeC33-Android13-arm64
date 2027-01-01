"""Vexa's floating bubble and its cards. On X11 they stay above the other windows and never take the keyboard from the app
Vexa is using; where the mouse of Vexa is about to click, the bubble lets it through."""
from __future__ import annotations

import math
import subprocess
from typing import Callable

import cairo
import gi

gi.require_version("Gtk", "4.0")
from gi.repository import Gdk, GLib, Gtk, Pango

from .agent import gnome
from .core.words import tr
from .core_face import ROOM, Core

try:
    gi.require_version("GdkX11", "4.0")
    from gi.repository import GdkX11
except (ImportError, ValueError):
    GdkX11 = None


def _x11(window: Gtk.Window):
    surface = window.get_surface()
    return surface if GdkX11 and isinstance(surface, GdkX11.X11Surface) else None


def float_it(window: Gtk.Window, x: int, y: int) -> None:
    """Above the others, on every desktop, at x,y. Elsewhere than X11 the desktop decides."""
    surface = _x11(window)
    if not surface:
        return _gnome(window, x, y, True)
    surface.set_skip_taskbar_hint(True)
    surface.set_skip_pager_hint(True)
    xid = hex(surface.get_xid())
    for cmd in (["wmctrl", "-i", "-r", xid, "-b", "add,above,sticky"], ["xdotool", "windowmove", xid, str(x), str(y)]):
        try:
            subprocess.run(cmd, capture_output=True, timeout=5)
        except (OSError, subprocess.TimeoutExpired):
            pass


def _gnome(window: Gtk.Window, x: int, y: int, above: bool, tries: int = 15, still: int = 0) -> None:
    """GNOME lets it once it has seen Vexa open, and may place a new window itself after that: so until it stays there."""
    if not gnome.here() or not window.get_visible() or not gnome.allowed():
        return  # (not allowed yet: the desktop decides)
    try:
        still = still + 1 if gnome.call("Float", "siib", window.get_title() or "", x, y, above) else 0
    except OSError:
        still = 0
    if tries and still < 3:
        GLib.timeout_add(300, lambda: _gnome(window, x, y, above, tries - 1, still) and False)


def place(window: Gtk.Window, x: int, y: int) -> None:
    surface = _x11(window)
    if surface:
        try:
            subprocess.run(["xdotool", "windowmove", hex(surface.get_xid()), str(x), str(y)], capture_output=True, timeout=5)
        except (OSError, subprocess.TimeoutExpired):
            pass
    else:
        _gnome(window, x, y, False)


def screen_size() -> tuple[int, int]:
    monitors = Gdk.Display.get_default().get_monitors()
    area = monitors.get_item(0).get_geometry() if monitors.get_n_items() else None
    return (area.width, area.height) if area else (1280, 800)


class Bubble(Gtk.Window):
    WIDTH, HEIGHT = 400 + ROOM, 112

    def __init__(self, app: Gtk.Application, on_open: Callable[[], None], on_stop: Callable[[], None],
                 hear: Callable[[], float] = lambda: 0.0):
        super().__init__(application=app, title=tr("Burbuja de Vexa", "Vexa's bubble"), decorated=False, resizable=False)
        self.add_css_class("vexa-bubble")
        self.set_default_size(self.WIDTH, self.HEIGHT)
        self.through = 0
        self.fading = 0
        row = Gtk.Box(spacing=8, halign=Gtk.Align.END, valign=Gtk.Align.CENTER, margin_end=ROOM)
        row.set_size_request(-1, self.HEIGHT)
        self.set_child(row)
        self.said = Gtk.Label(wrap=True, wrap_mode=Pango.WrapMode.WORD_CHAR, max_width_chars=28, lines=3, xalign=0,
                              ellipsize=Pango.EllipsizeMode.END, visible=False, valign=Gtk.Align.CENTER)
        self.said.add_css_class("vexa-said")
        self.stop = Gtk.Button(icon_name="media-playback-stop-symbolic", visible=False, valign=Gtk.Align.CENTER,
                               tooltip_text=tr("Parar", "Stop"))
        self.stop.update_property([Gtk.AccessibleProperty.LABEL], [tr("Parar", "Stop")])
        self.stop.add_css_class("vexa-stop")
        self.stop.connect("clicked", lambda *_: on_stop())
        self.core = Core(72, enter=True, hear=hear)
        self.core.set_valign(Gtk.Align.CENTER)
        self.core.set_cursor(Gdk.Cursor.new_from_name("pointer"))
        for w in (self.said, self.stop, self.core):
            row.append(w)
        press = Gtk.GestureClick()
        press.connect("pressed", lambda *_: self.core.held("down"))
        press.connect("released", lambda _g, n, *_: (self.core.held("over"), on_open() if n == 1 else None))
        self.core.add_controller(press)
        drag = Gtk.GestureDrag()
        drag.connect("drag-update", self._drag)
        self.core.add_controller(drag)
        over = Gtk.EventControllerMotion()
        over.connect("enter", lambda *_: self.core.held("over"))
        over.connect("leave", lambda *_: self.core.held(""))
        self.core.add_controller(over)
        self.connect("map", lambda *_: self._mapped())

    def _mapped(self) -> None:
        surface = _x11(self)
        if surface:
            surface.set_user_time(0)  # it doesn't take the keyboard
        GLib.timeout_add(150, self.settle)

    def settle(self) -> bool:
        float_it(self, screen_size()[0] - self.WIDTH, 84)
        return self._shape()

    def _drag(self, gesture, dx: float, dy: float) -> None:
        if abs(dx) + abs(dy) < 8:
            return
        gesture.set_state(Gtk.EventSequenceState.CLAIMED)
        ok, x, y = gesture.get_start_point()
        device = gesture.get_device()
        surface = self.get_surface()
        if ok and device and surface:
            at = self.core.compute_point(self, _point(x, y))[1]
            self.core.held("drag")
            surface.begin_move(device, 1, at.x, at.y, gesture.get_current_event_time())

    def _shape(self) -> bool:
        """Only what shows can be clicked: the rest of its window lets the mouse through."""
        surface = self.get_surface()
        if surface and not self.core.get_width():  # not laid out yet: nothing of it could be clicked
            GLib.timeout_add(100, self._shape)
        elif surface:
            region = cairo.Region()
            for w in (self.said, self.stop, self.core):
                ok, b = w.compute_bounds(self)
                if w.get_visible() and ok and not self.through:
                    region.union(cairo.RectangleInt(int(b.get_x()), int(b.get_y()), math.ceil(b.get_width()),
                                                    math.ceil(b.get_height())))
            surface.set_input_region(region)
            self.core.queue_draw()  # (Wayland hears of it with the next drawing, and a still bubble draws nothing)
        return False

    def say(self, text: str, working: bool, quiet: bool = False, mood: str = "") -> None:
        """What it is doing, or its answer, which goes away by itself. mood: how its face shows it, see core_face."""
        if self.fading:
            GLib.source_remove(self.fading)
            self.fading = 0
        self.said.remove_css_class("vexa-going")
        self.said.set_label(text)
        self.said.set_width_chars(min(28, max(len(w) for w in (text + " ").split("\n"))))
        self.said.set_visible(bool(text) and not quiet)  # quiet: the chat is open and says it
        self.stop.set_visible(working)
        if mood in ("done", "fail"):
            self.core.moment(mood)
        self.core.mood("work" if working else "idle" if mood in ("", "done", "fail") else mood)
        if text and not working:
            self.fading = GLib.timeout_add_seconds(12, self._quiet)
        GLib.timeout_add(60, self._shape)

    def _quiet(self) -> bool:
        """Fades away, and then goes."""
        self.said.add_css_class("vexa-going")

        def gone() -> bool:
            self.fading = 0
            self.said.set_visible(False)
            return self._shape()
        self.fading = GLib.timeout_add(260, gone)
        return False

    def let_through(self) -> None:
        """Vexa is about to click: for a moment the bubble isn't in the way."""
        self.through += 1
        self.core.wave()
        self._shape()

        def back() -> bool:
            self.through -= 1
            return self._shape()
        GLib.timeout_add(1200, back)


def _point(x: float, y: float):
    from gi.repository import Graphene
    p = Graphene.Point()
    p.init(x, y)
    return p


class Card(Gtk.Window):
    """Permission or a question, above everything. done(answer) is called once: None when it is closed or left."""

    def __init__(self, app: Gtk.Application, text: str, options: list[str], done: Callable[[str | None], None],
                 permission: bool, seconds: int = 180):
        super().__init__(application=app, title=tr("Vexa pregunta", "Vexa asks"), decorated=False, resizable=False)
        self.add_css_class("vexa-card")
        self.done = done
        # (margins, not the window's padding: GTK doesn't count that one when it tells where a button is)
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=14, margin_top=21, margin_bottom=21, margin_start=21, margin_end=21)
        box.set_size_request(380, -1)
        self.set_child(box)
        head = Gtk.Box(spacing=10)
        head.append(Core(34, "ask" if permission else "idle"))
        title = Gtk.Label(label=tr("¿Me das permiso?", "May I?") if permission else tr("Una pregunta", "A question"), xalign=0)
        title.add_css_class("vexa-card-title")
        head.append(title)
        box.append(head)
        words = Gtk.Label(label=text[:900], wrap=True, wrap_mode=Pango.WrapMode.WORD_CHAR, max_width_chars=44, xalign=0,
                          selectable=False)
        box.append(words)
        first = None
        if permission:
            row = Gtk.Box(spacing=10, homogeneous=True)
            first = self._button(tr("No", "No"), None)
            yes = self._button(tr("Permitir", "Allow"), "yes")
            yes.add_css_class("vexa-yes")
            row.append(first)
            row.append(yes)
            box.append(row)
        else:
            for o in options:
                box.append(self._button(o, o))
            own = Gtk.Entry(placeholder_text=tr("O escribe tu respuesta", "Or type your answer"))
            own.connect("activate", lambda e: self._end(e.get_text().strip() or None))
            box.append(own)
            first = own
        self.connect("close-request", lambda *_: self._end(None) or True)
        keys = Gtk.EventControllerKey()
        keys.connect("key-pressed", lambda _c, k, *_: k == Gdk.KEY_Escape and (self._end(None) or True))
        self.add_controller(keys)
        self.connect("map", lambda *_: GLib.timeout_add(120, self._place))
        self.set_focus(first)
        GLib.timeout_add_seconds(seconds, lambda: self._end(None))

    def _button(self, label: str, answer: str | None) -> Gtk.Button:
        b = Gtk.Button(label=label)
        b.connect("clicked", lambda *_: self._end(answer))
        return b

    def _place(self) -> bool:
        width, _ = screen_size()
        float_it(self, width - max(self.get_width(), 424) - 24, 204)
        return False

    def _end(self, answer: str | None) -> bool:
        if self.done:
            done, self.done = self.done, None
            self.destroy()
            done(answer)
        return False
