"""What Vexa did in an order, in the chat: one line a step, folded once it ends."""
from __future__ import annotations

import gi

gi.require_version("Gtk", "4.0")
from gi.repository import Gtk, Pango

from .core.words import tr


class Steps(Gtk.Expander):
    def __init__(self, steps: list[list] = ()):
        super().__init__(expanded=False)
        self.add_css_class("vexa-steps")
        self.list = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=5, margin_top=8, margin_start=6)
        self.set_child(self.list)
        self.steps: list[list] = []  # [what, how it went: "" (now), "ok" or why not]
        self.rows: list[tuple[Gtk.Image, Gtk.Label]] = []
        for what, how in steps:
            self.add(what)
            self.went(how)
        self.end()

    def add(self, what: str) -> None:
        """The next one. One that only looks again is not told twice."""
        if self.steps and not self.steps[-1][1]:
            self.went("ok")
        if self.steps and self.steps[-1][0] == what and self.steps[-1][1] == "ok":
            self.steps[-1][1] = ""
            self._mark()
            return
        row = Gtk.Box(spacing=8)
        mark, words = Gtk.Image(valign=Gtk.Align.START, margin_top=2), Gtk.Label(xalign=0, wrap=True, wrap_mode=Pango.WrapMode.WORD_CHAR)
        row.append(mark)
        row.append(words)
        self.list.append(row)
        self.steps.append([what, ""])
        self.rows.append((mark, words))
        self._mark()
        self.set_label(what + "…")

    def went(self, how: str) -> None:
        if self.steps and not self.steps[-1][1]:
            self.steps[-1][1] = how or "ok"
            self._mark()

    def _mark(self) -> None:
        (what, how), (mark, words) = self.steps[-1], self.rows[-1]
        mark.set_from_icon_name({"": "content-loading-symbolic", "ok": "object-select-symbolic"}.get(how, "dialog-warning-symbolic"))
        words.set_label(what if how in ("", "ok") else f"{what}: {how}")
        (words.remove_css_class if how in ("", "ok") else words.add_css_class)("vexa-step-bad")

    def end(self) -> None:
        self.went("ok")
        n, bad = len(self.steps), sum(how != "ok" for _, how in self.steps)
        self.set_label((tr("1 paso", "1 step") if n == 1 else tr(f"{n} pasos", f"{n} steps"))
                       + (tr(f", {bad} no salió" if bad == 1 else f", {bad} no salieron", f", {bad} didn't work") if bad else ""))
        self.set_visible(n > 0)
