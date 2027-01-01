"""Vexa's face: the same rings as on the phone. How they move and their colour say what it is doing."""
from __future__ import annotations

import math
import time
from typing import Callable

import cairo
import gi

gi.require_version("Gtk", "4.0")
from gi.repository import GLib, Graphene, Gtk

CYAN, AMBER, RED, GREEN = (0.33, 0.875, 1.0), (1.0, 0.77, 0.42), (1.0, 0.48, 0.45), (0.45, 0.95, 0.66)
# colour, degrees a second of the ring and of the marks, size of the light, how much and how fast it beats, seconds between waves
MOODS = {
    "idle": (CYAN, 5, -3, 1.0, 0.07, 1.5, 0),
    "sleep": (CYAN, 0, 0, 0.72, 0, 1, 0),
    "work": (CYAN, 95, -38, 1.0, 0.13, 4.2, 0),
    "listen": (CYAN, 16, 0, 1.0, 0.05, 2.4, 0),
    "speak": (CYAN, 24, -12, 1.0, 0.05, 2.4, 1.1),
    "ask": (AMBER, 12, -6, 1.05, 0.16, 5.0, 1.4),
    "done": (GREEN, 60, -30, 1.15, 0, 1, 0),
    "fail": (RED, 0, 0, 0.9, 0, 1, 0),
}
ARCS = ((-68, 44), (62, 136), (158, 262))
FLASH, NAP, SLOW = 1.5, 45, 80  # seconds of "done" and "fail"; seconds idle until it sleeps; ms between frames when nothing is quick
ROOM = 16  # what the waves take around it


class Core(Gtk.Widget):
    def __init__(self, size: int, mood: str = "idle", enter: bool = False, hear: Callable[[], float] = lambda: 0.0):
        super().__init__(width_request=size, height_request=size)
        self.size, self.hear, self.base = size, hear, mood
        now = time.monotonic()
        self.since, self.at, self.flash, self.until = now, now, "", 0.0
        self.ring = self.marks = self.phase = self.level = 0.0
        self.colour = list(MOODS[mood][0])
        self.light, self.beat, self.out, self.bars = MOODS[mood][3], MOODS[mood][4], 21.2, 0.0
        self.turn, self.back = float(MOODS[mood][1]), float(MOODS[mood][2])
        self.past, self.stepped = [0.0] * 21, now
        self.waves: list[float] = []
        self.hand = ""  # "over" it, "down" on it, or "drag"ging it
        self.entered = 0.0 if enter else now - 9
        self.tick = self.timer = 0
        self.connect("map", lambda *_: self._shown())
        self.connect("unmap", lambda *_: self._rest())

    # ---------- what it is told ----------
    def mood(self, name: str) -> bool:
        if name != self.base:
            self.base, self.since = name, time.monotonic()
            self._go()
        return False

    def moment(self, name: str) -> None:
        """"done" or "fail": for a moment, and then it goes on as it was."""
        self.flash, self.until = name, time.monotonic() + FLASH
        self.since = time.monotonic()
        if name == "done":
            self.wave()
        self._go()

    def wave(self) -> None:
        """It touches something."""
        if self._moves():
            self.waves = self.waves[-3:] + [time.monotonic()]
        self._go()

    def held(self, how: str) -> None:
        self.hand, self.since = how, time.monotonic()
        self._go()

    def now(self) -> str:
        t = time.monotonic()
        if t < self.until:
            return self.flash
        return "sleep" if self.base == "idle" and not self.hand and t - self.since > NAP else self.base

    # ---------- its frames ----------
    def _moves(self) -> bool:
        return self.get_settings().get_property("gtk-enable-animations")

    def _shown(self) -> None:
        if not self.entered:
            self.entered = time.monotonic()
        self._go()

    def _rest(self) -> None:
        if self.tick:
            self.remove_tick_callback(self.tick)
        if self.timer:
            GLib.source_remove(self.timer)
        self.tick = self.timer = 0

    def _go(self) -> None:
        """Every frame while something quick happens, a few a second while it only breathes, none asleep."""
        if not self.get_mapped():
            return
        self.queue_draw()
        self._rest()
        mood, t = self.now(), time.monotonic()
        if not self._moves():
            self._step(True)
            if t < self.until:
                self.timer = GLib.timeout_add(int((self.until - t) * 1000) + 20, self._later)
            return
        quick = mood not in ("idle", "sleep") or self.waves or self.hand or t - self.since < 1.5 or t - self.entered < 1.5
        if quick:
            self.at = max(self.at, t - 0.05)
            self.tick = self.add_tick_callback(self._frame)
        elif mood == "idle" or not self._settled():
            self.timer = GLib.timeout_add(SLOW, self._later)

    def _frame(self, *_) -> bool:
        self._step()
        self.queue_draw()
        t = time.monotonic()
        if self.now() in ("idle", "sleep") and not self.waves and t - self.since > 1.5 and t - self.entered > 1.5 and not (
                self.hand and t - self.since < 3):
            self.tick = 0
            self.timer = GLib.timeout_add(SLOW, self._later)
            return False
        return True

    def _later(self) -> bool:
        self._step(not self._moves())
        self.queue_draw()
        if not self._moves() or self.now() == "sleep" and self._settled():
            self.timer = 0
            return False
        return True

    def _settled(self) -> bool:
        return abs(self.turn) < 0.3 and abs(self.light - MOODS["sleep"][3]) < 0.01

    def _step(self, at_once: bool = False) -> None:
        t = time.monotonic()
        dt, self.at = min(0.12, max(0.0, t - self.at)), t
        colour, turn, back, light, beat, speed, every = MOODS[self.now()]
        k, slow = (1.0, 1.0) if at_once else (1 - math.exp(-dt * 8), 1 - math.exp(-dt * 3))
        self.colour = [c + (w - c) * k for c, w in zip(self.colour, colour)]
        self.light += (light * {"over": 1.1, "down": 0.8, "drag": 1.15}.get(self.hand, 1) - self.light) * k
        self.out += ({"over": 21.9, "down": 19.6, "drag": 22.3}.get(self.hand, 21.2) - self.out) * (1 if at_once else 1 - math.exp(-dt * 14))
        self.beat += (beat - self.beat) * k
        self.bars += ((self.now() == "listen") - self.bars) * k
        self.turn += (turn - self.turn) * slow
        self.back += (back - self.back) * slow
        self.ring = (self.ring + self.turn * dt) % 360
        self.marks = (self.marks + self.back * dt) % 360
        self.phase += speed * dt
        if every and t - self.entered > 0.8 and (not self.waves or t - self.waves[-1] > every) and not at_once:
            self.waves.append(t)
        self.waves = [w for w in self.waves if t - w < 0.9]
        # what the microphone hears comes in at the top and runs down both sides
        want = min(1.0, max(0.0, self.hear()) * 9) ** 0.6 if self.now() == "listen" else 0.0
        if self.now() == "speak":
            want = min(1.0, self.hear() * 6) or 0.5 * abs(math.sin(t * 8.7) * math.sin(t * 3.1))
        self.level += (want - self.level) * (1 - math.exp(-dt * (22 if want > self.level else 9)))
        while t - self.stepped > 0.04:
            self.stepped = max(self.stepped + 0.04, t - 0.2)
            self.past = [self.level] + self.past[:-1]

    # ---------- its drawing ----------
    def do_measure(self, _way, _for):
        return self.size, self.size, -1, -1

    def do_snapshot(self, snapshot) -> None:
        w, h = self.get_width(), self.get_height()
        box = Graphene.Rect().init(-ROOM, -ROOM, w + 2 * ROOM, h + 2 * ROOM)
        c = snapshot.append_cairo(box)
        c.translate(w / 2, h / 2)
        unit = min(w, h) / 48  # the phone's drawing is 48 wide
        c.scale(unit, unit)
        self._draw(c, ROOM / unit)

    def _draw(self, c: cairo.Context, room: float) -> None:
        t, mood, colour = time.monotonic(), self.now(), self.colour
        for w in self.waves:
            p = min(1.0, (t - w) / 0.9)
            c.set_line_width(1.6 * (1 - p) + 0.4)
            c.set_source_rgba(*colour, 0.75 * (1 - p) ** 1.5)
            c.new_sub_path()
            c.arc(0, 0, 22.5 + (room - 1) * (1 - (1 - p) ** 2), 0, 7)
            c.stroke()
        come = min(1.0, (t - self.entered) / 0.75) if self._moves() else 1.0
        if come < 1:  # it opens from a point, going a little past its size, while its ring winds up
            s = 1 + 2.2 * (come - 1) ** 3 + 1.2 * (come - 1) ** 2
            c.scale(max(0.01, s), max(0.01, s))
        if mood == "fail" and self._moves():
            left = max(0.0, self.until - t) / FLASH
            c.translate(2.6 * math.sin((1 - left) * 42) * left ** 3, 0)
        c.arc(0, 0, 23.5, 0, 7)
        c.set_source_rgba(0.02 + 0.05 * colour[0], 0.04 + 0.07 * colour[1], 0.06 + 0.08 * colour[2], 0.94)
        c.fill()
        dim = 0.55 + 0.45 * min(1.0, max(0.0, (self.light - 0.72) / 0.28))  # (asleep it shines less)
        glow = cairo.RadialGradient(0, 0, 0, 0, 0, 19.3)
        for at, a in ((0, 0.7), (0.5, 0.22 + 0.3 * self.level), (1, 0)):
            glow.add_color_stop_rgba(at, *colour, a * dim)
        c.set_source(glow)
        c.arc(0, 0, 19.3, 0, 7)
        c.fill()
        # the ring
        c.save()
        c.rotate(math.radians(self.ring) - (1 - come) ** 2 * 5)
        c.set_line_width(2.4)
        c.set_source_rgba(*colour, dim)
        for start, end in ARCS:
            c.new_sub_path()
            c.arc(0, 0, self.out, math.radians(start), math.radians(end))
        c.stroke()
        c.restore()
        # the marks, which are the voice while it listens
        if self.bars < 0.98:
            c.save()
            c.rotate(math.radians(self.marks))
            c.set_line_width(0.96)
            c.set_source_rgba(*colour, 0.55 * dim * (1 - self.bars))
            for i in range(36):
                a, inner = math.radians(i * 10), 15.2 if i % 9 == 0 else 16.6
                c.move_to(inner * math.cos(a), inner * math.sin(a))
                c.line_to(18 * math.cos(a), 18 * math.sin(a))
            c.stroke()
            c.restore()
        if self.bars > 0.02:
            c.set_line_width(1.3)
            c.set_line_cap(cairo.LINE_CAP_ROUND)
            run = t % 1.3 / 1.3 * 26  # (a faint beat runs down them: it is listening even if it hears nothing)
            for i in range(40):
                far = min(i, 40 - i)
                v = self.past[far] * (1 - far / 45) + 0.16 * max(0.0, 1 - abs(far - run) / 3)
                a = math.radians(i * 9 - 90)
                c.move_to(13.8 * math.cos(a), 13.8 * math.sin(a))
                c.line_to((14.3 + 4.6 * min(1, v)) * math.cos(a), (14.3 + 4.6 * min(1, v)) * math.sin(a))
                c.set_source_rgba(*(x + (1 - x) * min(1, v) * 0.6 for x in colour), self.bars * (0.45 + 0.55 * min(1, v)))
                c.stroke()
            c.set_line_cap(cairo.LINE_CAP_BUTT)
        c.set_line_width(1.29)
        c.set_source_rgba(*colour, 0.71 * dim)
        c.new_sub_path()
        c.arc(0, 0, 11.4 + 0.6 * self.light + 0.8 * self.level * (mood == "speak"), 0, 7)
        c.stroke()
        # the light in the middle
        size = self.light * (1 + self.beat * math.sin(self.phase)) + 0.28 * self.level
        heart = cairo.RadialGradient(0, 0, 0, 0, 0, 6.86)
        heart.add_color_stop_rgba(0, *(x + (1 - x) * dim for x in colour), 1)
        heart.add_color_stop_rgb(0.45, *(x + (1 - x) * 0.72 * dim for x in colour))
        heart.add_color_stop_rgb(1, *(x * (0.4 + 0.6 * dim) for x in colour))
        c.save()
        c.scale(size, size)
        c.set_source(heart)
        c.arc(0, 0, 6.86, 0, 7)
        c.fill()
        c.restore()
        if mood == "done":  # a tick writes itself
            p = min(1.0, max(0.0, (FLASH - (self.until - t) - 0.12) / 0.3)) if self._moves() else 1.0
            points = ((-3.4, 0.3), (-1.0, 2.8), (3.7, -2.6))
            c.set_source_rgb(0.02, 0.2, 0.13)
            c.set_line_width(1.9)
            c.set_line_cap(cairo.LINE_CAP_ROUND)
            c.set_line_join(cairo.LINE_JOIN_ROUND)
            if p > 0:
                first, second = min(1, p / 0.4), max(0, (p - 0.4) / 0.6)
                c.move_to(*points[0])
                c.line_to(*(a + (b - a) * first for a, b in zip(points[0], points[1])))
                if second:
                    c.line_to(*(a + (b - a) * second for a, b in zip(points[1], points[2])))
                c.stroke()
