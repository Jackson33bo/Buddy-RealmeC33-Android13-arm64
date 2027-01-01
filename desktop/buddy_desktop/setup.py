"""The first screen: who carries out the orders. It downloads OpenCode or Claude Code and lets the user choose the model."""
from __future__ import annotations

import subprocess
import threading
from typing import Callable

from gi.repository import Adw, GLib, Gtk

from .agent import gnome, install
from .core_face import Core
from .desktop_integration import shortcut
from .core.words import tr

ABOUT = {"opencode": (tr("Gratis y sin cuenta", "Free, without an account")),
         "claude": (tr("Con tu cuenta de Claude", "With your Claude account"))}


class Setup(Gtk.ScrolledWindow):
    def __init__(self, config, done: Callable[[], None]):
        super().__init__(hscrollbar_policy=Gtk.PolicyType.NEVER, vexpand=True)
        self.config, self.done, self.busy, self.login = config, done, set(), None
        self.signed = False
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12, margin_bottom=14, margin_start=20, margin_end=20)
        self.set_child(box)
        core = Core(64)
        core.set_halign(Gtk.Align.CENTER)
        box.append(core)
        title = Gtk.Label(label=tr("¿Quién hará tus órdenes?", "Who will do your orders?"), wrap=True, justify=Gtk.Justification.CENTER)
        title.add_css_class("title-2")
        box.append(title)
        now = str(config.get("agent", "engine", default="opencode"))
        self.pick, self.act, self.state, self.card = {}, {}, {}, {}
        group = None
        for name in ("opencode", "claude"):
            card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8)
            card.add_css_class("vexa-agent")
            row = Gtk.Box(spacing=10)
            card.append(row)
            pick = Gtk.CheckButton(label=install.NAMES[name], group=group, active=name == now or name == "opencode" and now == "api", hexpand=True)
            group = group or pick
            pick.connect("toggled", lambda b: b.get_active() and self._refresh())
            row.append(pick)
            act = Gtk.Button(valign=Gtk.Align.CENTER)
            act.add_css_class("vexa-try")
            act.connect("clicked", lambda _b, n=name: self._act(n))
            row.append(act)
            state = Gtk.Label(xalign=0, wrap=True, margin_start=30, selectable=True, focusable=False)
            state.add_css_class("dim-label")
            card.append(state)
            box.append(card)
            self.pick[name], self.act[name], self.state[name], self.card[name] = pick, act, state, card
        self.code = Gtk.Entry(placeholder_text=tr("¿La página te dio un código? Pégalo aquí", "Did the page give you a code? Paste it here"), visible=False)
        self.code.connect("activate", self._code)
        box.append(self.code)
        line = Gtk.Box(spacing=10)
        line.append(Gtk.Label(label=tr("Modelo", "Model")))
        self.model = Gtk.DropDown(hexpand=True)
        self.model.add_css_class("vexa-model")
        self.model.update_property([Gtk.AccessibleProperty.LABEL], [tr("Modelo", "Model")])
        self.model.set_enable_search(True)
        self.model.set_expression(Gtk.PropertyExpression.new(Gtk.StringObject, None, "string"))
        line.append(self.model)
        box.append(line)
        self.note = Gtk.Label(xalign=0, wrap=True)
        self.note.add_css_class("dim-label")
        box.append(self.note)
        self.screen = None
        if gnome.here():
            card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8)
            card.add_css_class("vexa-agent")
            row = Gtk.Box(spacing=10)
            row.append(Gtk.Label(label=tr("Usar la pantalla", "Use the screen"), xalign=0, hexpand=True, css_classes=["vexa-agent-title"]))
            self.screen = Gtk.Switch(active=gnome.allowed(), valign=Gtk.Align.CENTER)
            self.screen.update_property([Gtk.AccessibleProperty.LABEL], [tr("Usar la pantalla", "Use the screen")])
            self.screen.connect("state-set", self._screen)
            row.append(self.screen)
            card.append(row)
            self.seen = Gtk.Label(xalign=0, wrap=True)
            self.seen.add_css_class("dim-label")
            card.append(self.seen)
            box.append(card)
            self._tell_screen()
        self.go = Gtk.Button(label=tr("Empezar", "Start"), halign=Gtk.Align.CENTER)
        self.go.add_css_class("vexa-go")
        self.go.connect("clicked", lambda *_: self._finish())
        box.append(self.go)
        self.listed: dict[str, list[str]] = {}
        self.shown: list[str] = []
        self._refresh()
        self._check()

    def _screen(self, _switch, on: bool) -> bool:
        gnome.allow(on)
        GLib.timeout_add(700, lambda: self._tell_screen() and False)
        return False

    def _tell_screen(self) -> None:
        about = tr("Permite a Vexa ver tus ventanas y usar el ratón y el teclado, solo mientras está abierta.",
                   "Lets Vexa see your windows and use the mouse and the keyboard, only while it is open.")
        if gnome.working():
            about += " " + tr("Listo.", "Ready.")
        elif gnome.allowed():
            about += " " + tr("Falta un paso: cierra la sesión de Ubuntu y vuelve a entrar.", "One step left: sign out and in again.")
        self.seen.set_label(about)

    def chosen(self) -> str:
        return next(n for n, b in self.pick.items() if b.get_active())

    def _background(self, work: Callable[[], Callable[[], None]]) -> None:
        def run() -> None:
            then = work()
            GLib.idle_add(lambda: then() and False)
        threading.Thread(target=run, daemon=True).start()

    def _check(self) -> None:
        """What only the programs know: the account and the models."""
        def work():
            for n in install.NAMES:  # (one that is there and does not start counts as missing)
                while (exe := install.find(n)) and install.fault(exe):
                    pass
            signed, listed = install.signed_in(), {n: install.models(n) for n in install.NAMES if install.find(n)}

            def then() -> None:
                self.signed, self.listed = signed, listed
                self._refresh()
            return then
        self._background(work)

    def _ready(self, name: str) -> bool:
        return bool(install.find(name)) and (name != "claude" or self.signed)

    def _refresh(self, said: dict | None = None) -> None:
        for name in install.NAMES:
            there, busy = bool(install.find(name)), name in self.busy
            self.act[name].set_label(tr("Descargar", "Download") if not there else tr("Entrar", "Sign in"))
            self.act[name].reset_relation(Gtk.AccessibleRelation.LABELLED_BY)  # (two buttons say the same: their names tell them apart)
            self.act[name].set_tooltip_text(f"{self.act[name].get_label()} {install.NAMES[name]}")
            self.act[name].update_property([Gtk.AccessibleProperty.LABEL], [f"{self.act[name].get_label()} {install.NAMES[name]}"])
            self.act[name].set_visible(not busy and not self._ready(name))
            if said and name in said:
                self.state[name].set_label(said[name])
            elif not busy:
                self.state[name].set_label(ABOUT[name] + ". " + (tr("Listo.", "Ready.") if self._ready(name) else
                                           tr("Falta entrar con tu cuenta.", "You have to sign in.") if there else
                                           tr("Aún no está en este ordenador.", "Not on this computer yet.")))
        name = self.chosen()
        for n, card in self.card.items():
            (card.add_css_class if n == name else card.remove_css_class)("chosen")
        models = ["", *self.listed.get(name, [])]
        if [name, *models] != self.shown:
            self.shown = [name, *models]
            auto = tr("Automático (recomendado)", "Automatic (recommended)")
            self.model.set_model(Gtk.StringList.new([m.removeprefix("opencode/") or auto for m in models]))
            kept = str(self.config.get("agent", "models", default={}).get(name, ""))
            self.model.set_selected(models.index(kept) if kept in models else 0)
        self.go.set_sensitive(self._ready(name) and name not in self.busy)
        self.note.set_visible(not self._ready(name))
        self.note.set_label("" if self._ready(name) else tr(f"Para empezar, pulsa el botón de {install.NAMES[name]}.",
                                                          f"To start, press {install.NAMES[name]}'s button."))

    def _act(self, name: str) -> None:
        self.pick[name].set_active(True)
        self.busy.add(name)
        self._refresh({name: tr("Empezando…", "Starting…")})
        (self._sign_in if install.find(name) else self._install)(*(() if install.find(name) else (name,)))

    def _install(self, name: str) -> None:
        def work():
            error = ""
            try:
                install.install(name, lambda t: GLib.idle_add(lambda: self.state[name].set_label(t) and False))
            except Exception as e:  # (it must never stay waiting)
                error = str(e) or type(e).__name__

            def then() -> None:
                self.busy.discard(name)
                self._refresh({name: error} if error else None)
                if not error:
                    self._check()
            return then
        self._background(work)

    def _sign_in(self) -> None:
        """Claude Code opens its own page in the browser; Vexa never sees the password."""
        self._refresh({"claude": tr("Entra con tu cuenta en la página que se abre en el navegador…", "Sign in on the page that opens in the browser…")})
        self.code.set_visible(True)

        def work():
            try:
                self.login = subprocess.Popen([install.find("claude"), "auth", "login"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL,
                                              stderr=subprocess.DEVNULL, text=True)
                self.login.wait(600)
            except (OSError, subprocess.TimeoutExpired):
                if self.login:
                    self.login.kill()
            self.login = None
            signed = install.signed_in()

            def then() -> None:
                self.signed = signed
                self.busy.discard("claude")
                self.code.set_visible(False)
                self._refresh(None if signed else {"claude": tr("No se pudo entrar. Prueba otra vez.", "It could not sign in. Try again.")})
            return then
        self._background(work)

    def _code(self, entry: Gtk.Entry) -> None:
        if self.login and entry.get_text().strip():
            try:
                self.login.stdin.write(entry.get_text().strip() + "\n")
                self.login.stdin.flush()
            except OSError:
                pass
            entry.set_text("")

    def _finish(self) -> None:
        name = self.chosen()
        self.config.set(name, "agent", "engine")
        self.config.set(self.shown[1:][self.model.get_selected()], "agent", "models", name)
        if not self.config.get("shortcut", default=False):
            self.config.set(bool(shortcut.first()), "shortcut")
        self.config.set(True, "agent", "ready")
        self.config.save()
        self.done()
