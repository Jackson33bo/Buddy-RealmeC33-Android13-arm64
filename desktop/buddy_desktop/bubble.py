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

try:
    gi.require_version("GdkX11", "4.0")
    from gi.repository import GdkX11
except (ImportError, ValueError):
    GdkX11 = None

CYAN = (0x54 / 255, 0xDF / 255, 1.0)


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


class Core(Gtk.DrawingArea):
    """Vexa's face: the same rings as on the phone. They turn while it works."""

    def __init__(self, size: int):
        super().__init__(content_width=size, content_height=size)
        self.angle, self.tick = 0.0, 0
        self.set_draw_func(self._draw)

    def work(self, on: bool) -> None:
        if on and not self.tick:
            self.tick = self.add_tick_callback(self._turn)
        elif not on and self.tick:
            self.remove_tick_callback(self.tick)
            self.tick = 0

    def _turn(self, _widget, clock) -> bool:
        self.angle = clock.get_frame_time() / 1_000_000 * 1.9 % (2 * math.pi)
        self.queue_draw()
        return True

    def _draw(self, _area, c, w, h, *_):
        r = min(w, h) / 2
        c.translate(w / 2, h / 2)
        c.scale(r / 24, r / 24)  # the phone's drawing is 48 wide
        c.arc(0, 0, 23.5, 0, 7)
        c.set_source_rgba(0.02, 0.1, 0.14, 0.92)
        c.fill()
        glow = cairo.RadialGradient(0, 0, 0, 0, 0, 19.3)
        for at, a in ((0, 0.7), (0.5, 0.22), (1, 0)):
            glow.add_color_stop_rgba(at, *CYAN, a)
        c.set_source(glow)
        c.arc(0, 0, 19.3, 0, 7)
        c.fill()
        c.save()
        c.rotate(self.angle)
        c.set_line_width(2.4)
        c.set_source_rgba(*CYAN, 1)
        for start, end in ((-68, 44), (62, 136), (158, 262)):
            c.new_sub_path()
            c.arc(0, 0, 21.2, math.radians(start), math.radians(end))
        c.stroke()
        c.restore()
        c.set_line_width(0.96)
        c.set_source_rgba(*CYAN, 0.55)
        for i in range(36):
            a = math.radians(i * 10)
            inner = 15.2 if i % 9 == 0 else 16.6
            c.move_to(inner * math.cos(a), inner * math.sin(a))
            c.line_to(18 * math.cos(a), 18 * math.sin(a))
        c.stroke()
        c.set_line_width(1.29)
        c.set_source_rgba(*CYAN, 0.71)
        c.new_sub_path()
        c.arc(0, 0, 12, 0, 7)
        c.stroke()
        heart = cairo.RadialGradient(0, 0, 0, 0, 0, 6.86)
        heart.add_color_stop_rgb(0, 1, 1, 1)
        heart.add_color_stop_rgb(0.45, 0.81, 0.965, 1)
        heart.add_color_stop_rgb(1, *CYAN)
        c.set_source(heart)
        c.arc(0, 0, 6.86, 0, 7)
        c.fill()


class Bubble(Gtk.Window):
    WIDTH, HEIGHT = 400, 112

    def __init__(self, app: Gtk.Application, on_open: Callable[[], None], on_stop: Callable[[], None]):
        super().__init__(application=app, title=tr("Burbuja de Vexa", "Vexa's bubble"), decorated=False, resizable=False)
        self.add_css_class("vexa-bubble")
        self.set_default_size(self.WIDTH, self.HEIGHT)
        self.through = 0
        self.fading = 0
        row = Gtk.Box(spacing=8, halign=Gtk.Align.END, valign=Gtk.Align.CENTER)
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
        self.core = Core(72)
        self.core.set_valign(Gtk.Align.CENTER)
        self.core.set_cursor(Gdk.Cursor.new_from_name("pointer"))
        for w in (self.said, self.stop, self.core):
            row.append(w)
        press = Gtk.GestureClick()
        press.connect("released", lambda _g, n, *_: on_open() if n == 1 else None)
        self.core.add_controller(press)
        drag = Gtk.GestureDrag()
        drag.connect("drag-update", self._drag)
        self.core.add_controller(drag)
        self.connect("map", lambda *_: self._mapped())

    def _mapped(self) -> None:
        surface = _x11(self)
        if surface:
            surface.set_user_time(0)  # it doesn't take the keyboard
        GLib.timeout_add(150, self.settle)

    def settle(self) -> bool:
        float_it(self, screen_size()[0] - self.WIDTH - 16, 84)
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
            surface.begin_move(device, 1, at.x, at.y, gesture.get_current_event_time())

    def _shape(self) -> bool:
        """Only what shows can be clicked: the rest of its window lets the mouse through."""
        surface = self.get_surface()
        if surface:
            region = cairo.Region()
            for w in (self.said, self.stop, self.core):
                ok, b = w.compute_bounds(self)
                if w.get_visible() and ok and not self.through:
                    region.union(cairo.RectangleInt(int(b.get_x()), int(b.get_y()), math.ceil(b.get_width()),
                                                    math.ceil(b.get_height())))
            surface.set_input_region(region)
        return False

    def say(self, text: str, working: bool, quiet: bool = False) -> None:
        """What it is doing, or its answer, which goes away by itself."""
        if self.fading:
            GLib.source_remove(self.fading)
            self.fading = 0
        self.said.set_label(text)
        self.said.set_width_chars(min(28, max(len(w) for w in (text + " ").split("\n"))))
        self.said.set_visible(bool(text) and not quiet)  # quiet: the chat is open and says it
        self.stop.set_visible(working)
        self.core.work(working)
        if text and not working:
            self.fading = GLib.timeout_add_seconds(12, self._quiet)
        GLib.timeout_add(60, self._shape)

    def _quiet(self) -> bool:
        self.fading = 0
        self.said.set_visible(False)
        GLib.timeout_add(60, self._shape)
        return False

    def let_through(self) -> None:
        """Vexa is about to click: for a moment the bubble isn't in the way."""
        self.through += 1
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
        head.append(Core(34))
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
