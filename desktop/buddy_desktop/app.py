"""Vexa on Linux: a floating bubble and its chat. What is written there is an order the agent carries out with the mouse and
the keyboard (agent/), or a question it just answers."""
from __future__ import annotations

import os
import threading
import time
from typing import Callable
from pathlib import Path

from .agent import gnome, screen

# (the bubble can only stay above the others, and be placed, on X11, or on GNOME with Vexa's extension; elsewhere, through XWayland)
if os.environ.get("DISPLAY") and not gnome.here():
    os.environ.setdefault("GDK_BACKEND", "x11")

import gi

gi.require_version("Gtk", "4.0")
gi.require_version("Adw", "1")
from gi.repository import Adw, Gdk, Gio, GLib, Gtk, Pango

from .agent.bridge import Bridge
from .agent.memory import Memory
from .agent.runner import ENGINES, Job, Stopped, get_ready, run_order
from .agent.warm import Warm, soon
from .bubble import Bubble, Card, place, screen_size
from .core.config import APP_ID, Config
from .core.history import HistoryStore
from .core.words import doing, tr, why
from .core import tasks
from .core_face import Core
from .core import update
from .desktop_integration import shortcut
from .setup import Setup
from .steps import Steps
from .voice.natural import Mouth
from .voice.offline import Ear, install as install_voice
from .voice.stt import record_and_transcribe
from .voice.tts import speak

NEW = "New chat"  # as the history keeps it until the first message


def _load_css() -> None:
    provider = Gtk.CssProvider()
    provider.load_from_path(str(Path(__file__).parent / "assets" / "style.css"))
    Gtk.StyleContext.add_provider_for_display(Gdk.Display.get_default(), provider, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION)


def _button(icon: str, tip: str, act) -> Gtk.Button:
    b = Gtk.Button(icon_name=icon, tooltip_text=tip)
    b.update_property([Gtk.AccessibleProperty.LABEL], [tip])
    b.connect("clicked", lambda *_: act())
    return b


AUTOSTART = Path(GLib.get_user_config_dir()) / "autostart" / "vexa.desktop"


def _autostart(on: bool) -> None:
    if on:
        AUTOSTART.parent.mkdir(parents=True, exist_ok=True)
        AUTOSTART.write_text("[Desktop Entry]\nType=Application\nName=Vexa\nExec=vexa --hidden\nIcon=vexa\n", encoding="utf-8")
    else:
        AUTOSTART.unlink(missing_ok=True)


class VexaWindow(Adw.ApplicationWindow):
    def __init__(self, app: "VexaApp"):
        super().__init__(application=app, title="Vexa")
        self.app, self.config, self.history = app, app.config, HistoryStore()
        self.chat: str | None = None
        self.job: Job | None = None
        self.late: list[str] = []  # said while it works, not heard yet
        self.due: list[dict] = []  # tasks whose time has come
        self.ear, self.mouth, self.hearing, self.waking = Ear(), Mouth(), False, False
        self.warm = Warm()
        self.steps: Steps | None = None  # those of the order it is doing
        self.new: dict | None = None  # a newer Vexa
        self.set_default_size(440, min(680, screen_size()[1] - 110))
        self.add_css_class("vexa")
        self._build()
        last = self.history.list_conversations(limit=1)
        self.open_chat(last[0]["id"]) if last else self.new_chat()
        if not self.config.get("agent", "ready", default=False):
            self.set_up()
        elif not self.config.get("shortcut", default=False) and (key := shortcut.first()):  # (whoever had Vexa before it came)
            self.config.set(True, "shortcut")
            self.config.save()
            self.open_chat(self.chat)  # (an empty one tells of it)
            if self.history.get_messages(self.chat):
                self._show("system", tr(f"Novedad: pulsa {shortcut.spoken(key)} para llamarme desde cualquier sitio. Se cambia en Ajustes.",
                                        f"New: press {shortcut.spoken(key)} to call me from anywhere. It is changed in Settings."))
        self.connect("close-request", lambda *_: self.set_visible(False) or True)  # the bubble stays
        self.connect("map", lambda *_: (GLib.timeout_add(80, self._beside), self.get_ready()))
        GLib.timeout_add_seconds(60, lambda: soon(self.warm.rest) or True)
        GLib.timeout_add_seconds(10, self._tasks)
        GLib.timeout_add_seconds(20, lambda: self.look_for_news() and False)
        GLib.timeout_add_seconds(24 * 3600, self.look_for_news)
        self.wake()

    def _beside(self) -> bool:
        """Next to the bubble, not under it."""
        place(self, max(0, screen_size()[0] - max(self.get_width(), 440) - 152), 64)
        return False

    # ---------- what it looks like ----------
    def _build(self) -> None:
        view = self.chats = Adw.ToolbarView()
        self.set_content(view)
        header = Adw.HeaderBar()
        self.title = Adw.WindowTitle(title="Vexa")
        header.set_title_widget(self.title)
        header.pack_start(_button("list-add-symbolic", tr("Chat nuevo", "New chat"), self.new_chat))
        header.pack_end(_button("emblem-system-symbolic", tr("Ajustes", "Settings"), self.show_settings))
        header.pack_end(_button("document-open-recent-symbolic", tr("Chats anteriores", "Earlier chats"), self.show_chats))
        view.add_top_bar(header)
        self.banner = Adw.Banner(button_label=tr("Actualizar", "Update"))
        self.banner.connect("button-clicked", lambda *_: self.update())
        view.add_top_bar(self.banner)

        self.scroller = Gtk.ScrolledWindow(vexpand=True, hscrollbar_policy=Gtk.PolicyType.NEVER)
        self.messages = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8, margin_top=12, margin_bottom=12,
                                margin_start=14, margin_end=14)
        self.scroller.set_child(self.messages)
        view.set_content(self.scroller)

        foot = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8, margin_top=8, margin_bottom=12, margin_start=12,
                       margin_end=12)
        view.add_bottom_bar(foot)
        write = Gtk.Box(spacing=4)
        write.add_css_class("vexa-write")
        foot.append(write)
        self.entry = Gtk.TextView(wrap_mode=Gtk.WrapMode.WORD_CHAR, hexpand=True, top_margin=11, bottom_margin=11, left_margin=14,
                                  right_margin=6, accepts_tab=False)
        self.entry.update_property([Gtk.AccessibleProperty.LABEL], [tr("Escribe una orden", "Write an order")])
        self.hint = Gtk.Label(label=tr("Pídeme algo", "Ask me something"), halign=Gtk.Align.START, valign=Gtk.Align.START,
                              margin_start=14, margin_top=11, can_target=False)
        self.hint.add_css_class("dim-label")
        over = Gtk.Overlay(child=Gtk.ScrolledWindow(child=self.entry, propagate_natural_height=True, min_content_height=40, max_content_height=140,
                                                    hscrollbar_policy=Gtk.PolicyType.NEVER, hexpand=True, css_classes=["vexa-text"]))
        over.add_overlay(self.hint)
        write.append(over)
        self.mic = _button("audio-input-microphone-symbolic", tr("Hablar", "Speak"), self.listen)
        self.send = _button("go-up-symbolic", tr("Enviar", "Send"), self.on_send)
        self.send.add_css_class("vexa-send")
        for b in (self.mic, self.send):
            b.set_valign(Gtk.Align.END)
            write.append(b)
        self.entry.get_buffer().connect("changed", lambda b: self.hint.set_visible(b.get_char_count() == 0))
        keys = Gtk.EventControllerKey()
        keys.connect("key-pressed", self._key)
        self.entry.add_controller(keys)

        below = Gtk.Box(spacing=8)
        below.add_css_class("vexa-below")
        foot.append(below)
        self.engines = list(ENGINES)
        self.engine = Gtk.DropDown.new_from_strings([ENGINES[e] for e in self.engines])
        self.engine.set_tooltip_text(tr("Quién hace la orden", "Who carries it out"))
        now = str(self.config.get("agent", "engine", default="opencode"))
        self.engine.set_selected(self.engines.index(now) if now in self.engines else 0)
        self.engine.connect("notify::selected", lambda *_: self._keep("engine", self.engines[self.engine.get_selected()]))
        below.append(self.engine)
        self.insist = Gtk.ToggleButton(label=tr("Insistir", "Insist"), active=bool(self.config.get("agent", "insistent", default=False)),
                                       tooltip_text=tr("Sigue hasta terminar la orden", "Works on until the order is done"))
        self.insist.connect("toggled", lambda b: self._keep("insistent", b.get_active()))
        below.append(self.insist)
        self.status = Gtk.Label(hexpand=True, xalign=1, ellipsize=Pango.EllipsizeMode.END)
        self.status.add_css_class("dim-label")
        below.append(self.status)

    def set_up(self) -> None:
        """Who does the orders: the first time, and from Settings."""
        view = Adw.ToolbarView()
        header = Adw.HeaderBar(title_widget=Adw.WindowTitle(title="Vexa"))
        if self.config.get("agent", "ready", default=False):
            header.pack_start(_button("go-previous-symbolic", tr("Volver", "Back"), lambda: self.set_content(self.chats)))
        view.add_top_bar(header)

        def done() -> None:
            self.engine.set_selected(self.engines.index(self.config.get("agent", "engine")))
            self.set_content(self.chats)
            self.entry.grab_focus()
        view.set_content(Setup(self.config, done))
        self.set_content(view)

    def _keep(self, name: str, value) -> None:
        self.config.set(value, "agent", name)
        self.config.save()

    def _key(self, _c, key, _code, state) -> bool:
        if key in (Gdk.KEY_Return, Gdk.KEY_KP_Enter) and not state & Gdk.ModifierType.SHIFT_MASK:
            self.on_send()
            return True
        return False

    # ---------- chats ----------
    def new_chat(self) -> None:
        if not self.job:
            self.open_chat(self.history.create_conversation(NEW))

    def open_chat(self, chat: str) -> None:
        if self.job:
            return
        self.chat = chat
        while child := self.messages.get_first_child():
            self.messages.remove(child)
        said = self.history.get_messages(chat)
        for m in said:
            if m["meta"].get("steps"):
                self._add(Steps(m["meta"]["steps"]))
            self._show(m["role"], m["content"])
        if not said:
            self._welcome()
        name = next((c["title"] for c in self.history.list_conversations() if c["id"] == chat), NEW)
        self.title.set_subtitle("" if name == NEW else name)
        self.entry.grab_focus()

    def _welcome(self) -> None:
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10, vexpand=True, valign=Gtk.Align.CENTER)
        core = Core(120)
        core.set_halign(Gtk.Align.CENTER)
        box.append(core)
        title = Gtk.Label(label=tr("¿Qué hago por ti?", "What shall I do?"), margin_top=8)
        title.add_css_class("title-1")
        box.append(title)
        for order in (tr("Abre el editor de texto y escribe una lista de la compra", "Open the text editor and write a shopping list"),
                      tr("¿Qué hay en mi pantalla?", "What is on my screen?"), tr("Sube el volumen", "Turn up the volume")):
            b = Gtk.Button(label=order, halign=Gtk.Align.CENTER)
            b.add_css_class("vexa-try")
            b.connect("clicked", lambda _b, o=order: self.order(o))
            box.append(b)
        if key := shortcut.current():
            box.append(Gtk.Label(label=tr(f"{shortcut.spoken(key)} me llama desde cualquier sitio", f"{shortcut.spoken(key)} calls me from anywhere"),
                                 css_classes=["dim-label"], margin_top=6))
        self.messages.append(box)
        self.welcome = box

    def _show(self, role: str, text: str, new: bool = False) -> None:
        if getattr(self, "welcome", None) and self.welcome.get_parent():
            self.messages.remove(self.welcome)
        mine = role == "user"
        label = Gtk.Label(label=text, wrap=True, wrap_mode=Pango.WrapMode.WORD_CHAR, selectable=True, xalign=0,
                          halign=Gtk.Align.END if mine else Gtk.Align.START, margin_start=48 if mine else 0,
                          margin_end=0 if mine else 32)
        label.add_css_class("vexa-user" if mine else "vexa-reply" if role == "assistant" else "vexa-note")
        if new:
            label.add_css_class("vexa-new")
        self._add(label)

    def _add(self, widget: Gtk.Widget) -> None:
        self.messages.append(widget)
        GLib.timeout_add(60, self._down)

    def _down(self) -> bool:
        a = self.scroller.get_vadjustment()
        a.set_value(a.get_upper())
        return False

    def _write(self, role: str, text: str, chat: str, **meta) -> None:
        self.history.add_message(chat, role, text, {"timestamp": time.time(), **meta})
        if chat == self.chat:
            self._show(role, text, new=True)

    # ---------- orders ----------
    def on_send(self) -> None:
        buf = self.entry.get_buffer()
        text = buf.get_text(*buf.get_bounds(), True).strip()
        if self.job and not text:
            self.stop()
            return
        if text:
            buf.set_text("")
            self.order(text)

    def order(self, text: str) -> None:
        if not self.config.get("agent", "ready", default=False):
            self.entry.get_buffer().set_text(text)  # (it waits there until there is someone to do it)
            return
        if self.job:  # said while it works: it hears it with its next step
            self._write("user", text, self.chat)
            self.late.append(text)
            return
        if text.lower() in ("/memoria", "/memoria borrar"):
            if text.lower().endswith("borrar"):
                Memory().clear()
            self._show("system", Memory().show())
            return
        self.mouth.hush()
        self._write("user", text, self.chat)
        self._start(text)

    def _tasks(self) -> bool:
        """Does what was left for now, in a chat of its own."""
        do, missed = tasks.due()
        self.due += do
        if missed:
            self.app.bubble.say(tr("Vexa estaba cerrada y no hizo: ", "Vexa was closed and did not do: ")
                                + "; ".join(t["order"] for t in missed), False, self.is_visible())
        if self.due and not self.job and not self.hearing:
            task = self.due.pop(0)
            self.new_chat()
            self.order(task["order"])
        return True

    def get_ready(self) -> None:
        """OpenCode starts while the user thinks of the order."""
        if not self.job and self.config.get("agent", "ready", default=False):
            job = self._job(self.engines[self.engine.get_selected()])
            soon(lambda: get_ready(job))

    def _job(self, engine: str) -> Job:
        api, model = {}, str(self.config.get("agent", "models", default={}).get(engine, ""))
        if engine == "api":
            p = self.config.active_chat_provider() or {}
            base = str(p.get("base_url", "")).rstrip("/")
            api = {"base_url": base + "/v1" if p.get("type") == "ollama" and not base.endswith("/v1") else base,
                   "api_key": p.get("api_key", "")}
            model = str(p.get("model", ""))
        return Job(engine=engine, model=model, api=api, socket=str(self.app.bridge.path), warm=self.warm)

    def _start(self, text: str) -> None:
        chat, engine = self.chat, self.engines[self.engine.get_selected()]
        self.title.set_subtitle(next((c["title"] for c in self.history.list_conversations() if c["id"] == chat), ""))
        # the agent's own conversation goes on while the chat stays with the same one
        session = next((m["meta"].get("session", "") for m in reversed(self.history.get_messages(chat))
                        if m["meta"].get("engine") == engine), "")
        self.job = job = self._job(engine)
        job.insistent, job.session = self.insist.get_active(), session
        job.heard = lambda said: GLib.idle_add(self._doing, said.splitlines()[0][:90] if said else "")
        self.steps = Steps()
        self._add(self.steps)
        self.ear.quiet.set()  # (no listening while it works)
        self.send.set_icon_name("media-playback-stop-symbolic")
        self.send.set_tooltip_text(tr("Parar", "Stop"))
        self._doing(tr("Pensando…", "Thinking…"))

        def work() -> None:
            try:
                reply, role = run_order(text, job), "assistant"
            except Stopped:
                reply, role = tr("Parado.", "Stopped."), "system"
            except Exception as e:
                reply, role = f"Error: {e}", "system"
            GLib.idle_add(self._finish, chat, reply, role, job)

        threading.Thread(target=work, daemon=True).start()

    def _doing(self, text: str) -> bool:
        if self.job:
            self.status.set_label(text)
            self.app.bubble.say(text, True, self.is_visible())
        return False

    def step(self, what: str) -> None:
        if self.job and self.steps:
            self.steps.add(what)
            self.steps.set_visible(True)
            GLib.timeout_add(60, self._down)
        self._doing(what)

    def _finish(self, chat: str, reply: str, role: str, job: Job) -> bool:
        self.job = None
        self.send.set_icon_name("go-up-symbolic")
        self.send.set_tooltip_text(tr("Enviar", "Send"))
        self.status.set_label("")
        self.steps.end()
        self._write(role, reply, chat, engine=job.engine, session=job.session, steps=self.steps.steps)
        left, self.late = self.late, []
        if left and role == "assistant":  # it ended before hearing it: it is the next order
            self._start("\n".join(left))
            return False
        self.app.bubble.say(reply, False, self.is_visible(), "done" if role == "assistant" else "fail" if reply.startswith("Error") else "")
        if self.config.get("voice", "auto_speak_replies", default=False):
            threading.Thread(target=self._speak, args=(reply,), daemon=True).start()
        return False

    def stop(self) -> None:
        if self.job:
            self.status.set_label(tr("Parando…", "Stopping…"))
            threading.Thread(target=self.job.stop, daemon=True).start()
            self.app.close_cards()

    # ---------- voice ----------
    def listen(self) -> None:
        if self.job or self.hearing:
            return
        self.mouth.hush()
        self.get_ready()
        self.hearing = True
        self.mic.set_sensitive(False)
        self._hearing(tr("Te escucho…", "Listening…"))
        voice = self.config.data.get("voice", {})
        # the user's own service or program when there is one; otherwise, here, without internet
        own = voice.get("stt_transcribe_command") or voice.get("stt_mode") == "openai_compatible" and voice.get("stt_endpoint")

        def work() -> None:
            try:
                text = record_and_transcribe(voice) if own else self.ear.once(lambda t: GLib.idle_add(self._hearing, t))
                error = ""
            except Exception as e:
                text, error = "", str(e)
            GLib.idle_add(heard, text, error)

        def heard(text: str, error: str) -> bool:
            self.hearing = False
            self.mic.set_sensitive(True)
            self.status.set_label("")
            if error:
                self._show("system", tr("No te he podido escuchar. ", "I couldn't hear you. ") + error[:200])
                self.app.bubble.say(tr("No te he podido escuchar", "I couldn't hear you"), False, self.is_visible(), "fail")
            elif text:
                self.order(text)
            else:
                self.app.bubble.say(tr("No he oído nada", "I heard nothing"), False, self.is_visible())
            return False

        threading.Thread(target=work, daemon=True).start()

    def _hearing(self, text: str) -> bool:
        self.status.set_label(text)
        self.app.bubble.say(text, False, self.is_visible(), "work" if "%" in text else "listen")  # (% of its download)
        return False

    def wake(self) -> None:
        """Waits for someone to say "Vexa", while the setting is on."""
        if self.waking or not self.config.get("voice", "wake", default=False):
            return
        self.waking = True

        def work() -> None:
            try:
                install_voice(lambda t: GLib.idle_add(self._hearing, t))
                while self.config.get("voice", "wake", default=False):
                    if self.job or self.hearing or self.speaking:
                        time.sleep(0.3)
                        continue
                    self.ear.quiet.clear()
                    said = self.ear.wait_for_name(lambda: GLib.idle_add(self._hearing, tr("Te escucho…", "Listening…")))
                    if said:
                        GLib.idle_add(lambda s=said: self.order(s) and False)
                        time.sleep(1)
                    elif said == "":  # only its name: it asks
                        GLib.idle_add(self.listen)
                        time.sleep(1)
            except Exception as e:
                GLib.idle_add(self._show, "system", tr("No puedo esperar a que me llames: ", "I can't wait for you to call me: ") + str(e)[:200])
            self.waking = False

        threading.Thread(target=work, daemon=True).start()

    speaking = False

    def _speak(self, text: str) -> None:
        self.speaking = True  # (so as not to hear itself)
        self.ear.quiet.set()
        GLib.idle_add(self.app.bubble.core.mood, "speak")
        try:
            voice = self.config.data.get("voice", {})
            own = str(voice.get("tts_command", "")).strip()
            if own and own != "spd-say -- {text}":  # the user's own program (that one was the old default)
                speak(text, voice)
            else:
                self.mouth.say(text, str(voice.get("tts_voice") or "woman"), lambda t: GLib.idle_add(self._tell_voice, t))
        except Exception as e:
            GLib.idle_add(self.status.set_label, str(e)[:80])
        GLib.idle_add(self.status.set_label, "")
        self.speaking = False
        GLib.idle_add(lambda: self.job or self.hearing or self.app.bubble.core.mood("idle"))

    def _tell_voice(self, text: str) -> bool:
        if not self.job:
            self.status.set_label(text)
        return False

    def try_voice(self) -> None:
        if not self.job and not self.hearing:
            self.mouth.hush()
            threading.Thread(target=self._speak, args=(tr("Hola, soy Vexa. Dime qué hago por ti.", "Hello, I'm Vexa. Tell me what to do."),), daemon=True).start()

    # ---------- called from anywhere ----------
    def called(self) -> None:
        """Its shortcut: the chat comes with the cursor where the order is written, or goes if it was in front."""
        self.mouth.hush()
        if self.is_active() and self.get_visible():
            self.set_visible(False)
            return
        self.present()
        GLib.timeout_add(160, self._in_front)
        if self.config.get("voice", "on_call", default=False) and self.config.get("agent", "ready", default=False):
            self.listen()

    def _in_front(self, tries: int = 6) -> bool:
        """(a desktop doesn't give the keyboard to a window which opens without a click: it is asked for it)"""
        if not self.is_active() and tries:
            try:
                mine = next((i for i, p, t in screen.windows() if p == os.getpid() and t == "Vexa"), 0)
                if mine and (gnome.working() if gnome.wayland() else True):
                    screen.bring_to_front(mine) if not gnome.wayland() else gnome.call("Activate", "t", mine)
            except (screen.ScreenError, OSError):
                pass
            GLib.timeout_add(200, lambda: self._in_front(tries - 1) and False)
        self.entry.grab_focus()
        return False

    # ---------- new versions ----------
    def look_for_news(self, told: Callable[[str], None] | None = None) -> bool:
        if not told and not (self.config.get("updates", default=True) and update.installed_here()):
            return True

        def work() -> None:
            try:
                new, text = update.look(), ""
            except update.UpdateError as e:
                new, text = None, str(e)

            def then() -> bool:
                if new and not self.updating:
                    self.new = new
                    self.banner.set_title(tr(f"Hay una Vexa nueva: la {new['version']}", f"There is a new Vexa: {new['version']}"))
                    self.banner.set_revealed(True)
                if told:
                    told(text or (tr(f"Hay una nueva: la {new['version']}", f"There is a new one: {new['version']}") if new
                                  else tr("Tienes la última.", "You have the latest.")))
                return False
            GLib.idle_add(then)
        threading.Thread(target=work, daemon=True).start()
        return True

    updating = False

    def update(self) -> None:
        if not self.new or self.updating or self.job:
            return
        if not update.installed_here():
            Gtk.UriLauncher.new(f"https://github.com/{update.REPO}/releases/tag/{update.TAG}{self.new['version']}").launch(self, None, None)
            return
        self.updating = True
        self.banner.set_button_label(None)

        def work() -> None:
            error = ""
            try:
                update.install(self.new, lambda t: GLib.idle_add(self.banner.set_title, t))
            except Exception as e:
                error = str(e)

            def then() -> bool:
                self.updating = False
                if error:
                    self.banner.set_title(error)
                    self.banner.set_button_label(tr("Otra vez", "Again"))
                else:
                    update.start_again()
                    self.app.quit()
                return False
            GLib.idle_add(then)
        threading.Thread(target=work, daemon=True).start()

    # ---------- earlier chats ----------
    def show_chats(self) -> None:
        dialog = Adw.Dialog(title=tr("Chats anteriores", "Earlier chats"), content_width=400, content_height=520)
        view = Adw.ToolbarView()
        view.add_top_bar(Adw.HeaderBar())
        rows = Gtk.ListBox(selection_mode=Gtk.SelectionMode.NONE, margin_top=8, margin_bottom=12, margin_start=12, margin_end=12,
                           valign=Gtk.Align.START)
        rows.add_css_class("boxed-list")

        def empty() -> None:
            if not rows.get_row_at_index(0):  # (only then: it would count as the last row of the list)
                rows.set_placeholder(Gtk.Label(label=tr("Aún no hay chats", "No chats yet"), margin_top=24, margin_bottom=24))
        for c in self.history.list_conversations():
            if c["title"] == NEW:
                continue
            row = Adw.ActionRow(title=GLib.markup_escape_text(c["title"]), title_lines=2, activatable=True,
                                subtitle=time.strftime("%d/%m/%Y %H:%M", time.localtime(c["updated_at"])))
            row.connect("activated", lambda _r, i=c["id"]: (self.open_chat(i), dialog.close()))

            def delete(row=row, i=c["id"]) -> None:
                if self.job:
                    return
                self.history.delete_conversation(i)
                rows.remove(row)
                empty()
                if i == self.chat:
                    self.new_chat()
            bin_ = _button("user-trash-symbolic", tr("Borrar", "Delete"), delete)
            bin_.add_css_class("flat")
            bin_.set_valign(Gtk.Align.CENTER)
            row.add_suffix(bin_)
            rows.append(row)
        empty()
        view.set_content(Gtk.ScrolledWindow(child=rows, vexpand=True))
        dialog.set_child(view)
        dialog.present(self)

    # ---------- settings ----------
    def show_settings(self) -> None:
        dialog = Adw.PreferencesDialog(title=tr("Ajustes", "Settings"), content_width=520, content_height=640)
        page = Adw.PreferencesPage()
        dialog.add(page)
        config = self.config

        def group(title: str, text: str = "") -> Adw.PreferencesGroup:
            g = Adw.PreferencesGroup(title=title, description=text)
            page.add(g)
            return g

        def line(g, title: str, value: str, keep, secret: bool = False) -> None:
            row = (Adw.PasswordEntryRow if secret else Adw.EntryRow)(title=title, text=value, show_apply_button=True)
            row.connect("apply", lambda r: (keep(r.get_text().strip()), config.save()))
            g.add(row)

        def switch(g, title: str, *path: str, then=lambda: None) -> None:
            row = Adw.SwitchRow(title=title, active=bool(config.get(*path, default=False)))
            row.connect("notify::active", lambda r, _: (config.set(r.get_active(), *path), config.save(), then()))
            g.add(row)

        g = group(tr("Quién hace las órdenes", "Who carries out the orders"),
                  tr("OpenCode es gratis. Claude Code usa tu cuenta.", "OpenCode is free. Claude Code uses your account."))
        who = Adw.ActionRow(title=tr("Agente y modelo", "Agent and model"), activatable=True)
        who.add_suffix(Gtk.Image.new_from_icon_name("go-next-symbolic"))
        who.connect("activated", lambda *_: (dialog.close(), self.set_up()))
        g.add(who)
        g = group(tr("API propia", "Your own API"), tr("Cualquier servicio compatible con OpenAI, o un Ollama en tu ordenador.",
                                                      "Any service compatible with OpenAI, or an Ollama on your computer."))
        p = dict(config.active_chat_provider() or {"id": "provider-1", "enabled": True, "role": "chat"})

        def provider(name: str):
            def keep(value: str) -> None:
                p[name] = value
                if name == "base_url":
                    p["type"] = "ollama" if ":11434" in value else "openai_compatible"
                config.upsert_provider(p)
                config.data["active_chat_provider"] = p["id"]
            return keep
        line(g, tr("Dirección", "Address"), str(p.get("base_url", "")), provider("base_url"))
        line(g, tr("Modelo", "Model"), str(p.get("model", "")), provider("model"))
        line(g, tr("Clave", "Key"), str(p.get("api_key", "")), provider("api_key"), secret=True)

        g = group(tr("Voz", "Voice"), tr("Te entiende sin internet. La primera vez descarga unos 130 MB. Si prefieres otro servicio, ponlo aquí.",
                                         "It understands you without internet. The first time it downloads about 130 MB. For another service, put it here."))
        switch(g, tr("Di «Vexa» para llamarla", "Say \"Vexa\" to call it"), "voice", "wake", then=self.wake)
        switch(g, tr("Leer las respuestas en voz alta", "Read answers aloud"), "voice", "auto_speak_replies")
        voices = ["woman", "man"]
        which = Adw.ComboRow(title=tr("Su voz", "Its voice"), model=Gtk.StringList.new([tr("Mujer", "Woman"), tr("Hombre", "Man")]))
        kept = str(config.get("voice", "tts_voice", default="") or "woman")
        which.set_selected(voices.index(kept) if kept in voices else 0)
        hear = _button("media-playback-start-symbolic", tr("Oír la voz", "Hear the voice"), lambda: self.try_voice())
        hear.add_css_class("flat")
        hear.set_valign(Gtk.Align.CENTER)
        which.add_suffix(hear)
        which.connect("notify::selected", lambda r, _: (config.set(voices[r.get_selected()], "voice", "tts_voice"), config.save()))
        g.add(which)

        def service(value: str) -> None:
            config.set(value, "voice", "stt_endpoint")
            config.set("openai_compatible" if value else "command", "voice", "stt_mode")
        line(g, tr("Servicio de voz a texto", "Speech to text service"), str(config.get("voice", "stt_endpoint", default="")), service)
        line(g, tr("Su clave", "Its key"), str(config.get("voice", "stt_api_key", default="")),
             lambda v: (config.set(v, "voice", "stt_api_key"), config.set("openai_compatible", "voice", "stt_mode")), secret=True)

        def program(value: str) -> None:
            config.set(value, "voice", "stt_transcribe_command")
            config.set("command" if value else config.get("voice", "stt_mode"), "voice", "stt_mode")
        line(g, tr("O un programa: {input} es la grabación", "Or a program: {input} is the recording"),
             str(config.get("voice", "stt_transcribe_command", default="")), program)
        line(g, tr("Programa que lee en voz alta: {text}", "Program that reads aloud: {text}"),
             str(config.get("voice", "tts_command", default="")), lambda v: config.set(v, "voice", "tts_command"))

        if shortcut.possible():
            g = group(tr("Llamarla desde cualquier sitio", "Call it from anywhere"),
                      tr("Una tecla que abre el chat, y lo esconde si ya estaba delante. También la abre si estaba cerrada.",
                         "A key that opens the chat, and hides it if it was in front. It opens Vexa too if it was closed."))
            now, keys = shortcut.current(), list(shortcut.KEYS)
            keys += [now] if now and now not in keys else []
            key = Adw.ComboRow(title=tr("Atajo", "Shortcut"), model=Gtk.StringList.new([*map(shortcut.spoken, keys), tr("Ninguno", "None")]))
            key.set_selected(keys.index(now) if now else len(keys))
            key.connect("notify::selected", lambda r, _: shortcut.use([*keys, ""][r.get_selected()]))
            g.add(key)
            switch(g, tr("Escucharme al usarlo", "Listen to me when I use it"), "voice", "on_call")

        left = tasks.every()
        g = group(tr("Tareas programadas", "Scheduled tasks"), "" if left else tr(
            "Pídelas hablando: «cada día a las 8 abre el correo». Vexa tiene que estar abierta.",
            "Ask for them: \"every day at 8 open my mail\". Vexa has to be open."))
        for t in left:
            row = Adw.ActionRow(title=GLib.markup_escape_text(t["order"]), subtitle=GLib.markup_escape_text(tasks.line(t)))
            bin_ = _button("user-trash-symbolic", tr("Borrar", "Delete"), lambda t=t, r=row, g=g: (tasks.remove(t["id"]), g.remove(r)))
            bin_.add_css_class("flat")
            bin_.set_valign(Gtk.Align.CENTER)
            row.add_suffix(bin_)
            g.add(row)
        start = Adw.SwitchRow(title=tr("Abrir Vexa al encender el ordenador", "Open Vexa when the computer starts"), active=AUTOSTART.exists())
        start.connect("notify::active", lambda r, _: _autostart(r.get_active()))
        g.add(start)

        g = group(tr("Memoria", "Memory"), GLib.markup_escape_text(Memory().show()))
        forget = Adw.ActionRow(title=tr("Borrar lo que recuerda", "Forget everything"), activatable=True)
        forget.connect("activated", lambda r: (Memory().clear(), g.set_description(GLib.markup_escape_text(Memory().show()))))
        g.add(forget)
        g = group("")
        about = Adw.ActionRow(title=f"Vexa {update.__version__}", subtitle=tr("Pulsa para buscar una versión nueva", "Press to look for a new version"),
                              activatable=True)
        about.connect("activated", lambda r: self.look_for_news(r.set_subtitle))
        g.add(about)
        news = Adw.SwitchRow(title=tr("Avisarme de las versiones nuevas", "Tell me of new versions"), active=bool(config.get("updates", default=True)))
        news.connect("notify::active", lambda r, _: (config.set(r.get_active(), "updates"), config.save()))
        g.add(news)
        leave = Adw.ActionRow(title=tr("Cerrar Vexa del todo", "Quit Vexa"), activatable=True)
        leave.connect("activated", lambda *_: self.app.quit())
        g.add(leave)
        dialog.present(self)


class VexaApp(Adw.Application):
    def __init__(self) -> None:
        super().__init__(application_id=APP_ID, flags=Gio.ApplicationFlags.HANDLES_COMMAND_LINE)
        self.config = Config()
        self.window: VexaWindow | None = None
        self.cards: set[Card] = set()

    def do_command_line(self, line: Gio.ApplicationCommandLine) -> int:
        """vexa [an order]: the order goes to the open window. --hidden: only the bubble."""
        words = line.get_arguments()[1:]
        if words == ["--call"]:
            if self.window:
                self.window.called()
            else:
                self.activate()
                GLib.timeout_add(700, self.window._in_front)
            return 0
        hidden = words[:1] == ["--hidden"]
        self.activate()
        if hidden:
            self.window.set_visible(False)
        said = " ".join(words[hidden:]).strip()
        if said and self.window:
            self.window.order(said)
        return 0

    def do_activate(self) -> None:
        if not self.window:
            Adw.StyleManager.get_default().set_color_scheme(Adw.ColorScheme.FORCE_DARK)
            _load_css()
            run = Path(os.environ.get("XDG_RUNTIME_DIR") or GLib.get_user_cache_dir())
            self.bridge = Bridge(run / f"vexa-{os.getpid()}.sock", self._asked)
            self.bubble = Bubble(self, self.toggle, lambda: self.window.stop(),
                                 lambda: self.window.ear.level or self.window.mouth.level)
            self.window = VexaWindow(self)
            self.bubble.present()
            if gnome.wayland() and not gnome.here():
                self.window._show("system", tr(
                    "Estás en Wayland sin GNOME. Puedo hablar contigo, pero para usar el ratón y el teclado entra en una sesión «Xorg» o «X11».",
                    "You are on Wayland without GNOME. I can talk, but to use the mouse and keyboard sign in to an \"Xorg\" or \"X11\" session."))
            elif gnome.here():
                GLib.timeout_add_seconds(2, self._may_i)
        self.window.present()

    def _may_i(self) -> bool:
        """(GNOME offers it a moment after Vexa opens.)"""
        if self.window and not gnome.working() and self.window.config.get("agent", "ready", default=False):
            self.window._show("system", tr(
                "Aún no puedo usar tu pantalla. " + ("Cierra la sesión de Ubuntu y vuelve a entrar para terminar de activarlo."
                                                     if gnome.allowed() else "Actívalo en Ajustes → Agente y modelo → Usar la pantalla."),
                "I can't use your screen yet. " + ("Sign out and in again to finish turning it on."
                                                   if gnome.allowed() else "Turn it on in Settings → Agent and model → Use the screen.")))
        return False

    def do_shutdown(self) -> None:
        if self.window:
            self.window.mouth.hush()
            self.window.warm.close()
        if self.window and self.window.job:
            self.window.job.stop()
        if self.window:
            self.bridge.close()
        Adw.Application.do_shutdown(self)

    def toggle(self) -> None:
        if self.window.is_active() and self.window.get_visible():
            self.window.set_visible(False)
        else:
            self.window.present()

    def close_cards(self) -> None:
        for card in list(self.cards):
            card._end(None)

    # ---------- what the tools ask of the window (in their own thread) ----------
    def _asked(self, message: dict) -> dict:
        kind, answer, ready = message.get("do"), [None], threading.Event()
        if kind in ("confirm", "ask"):
            def show() -> bool:
                def done(said: str | None) -> None:
                    self.cards.discard(card)
                    self.bubble.core.mood("work" if self.window.job else "idle")
                    answer[0] = said
                    ready.set()
                if not self.window.job or self.window.job.stopped.is_set():
                    ready.set()
                    return False
                card = Card(self, str(message.get("text", "")), message.get("options") or [], done, kind == "confirm")
                self.cards.add(card)
                card.present()
                self.bubble.core.mood("ask")
                return False
            GLib.idle_add(show)
            ready.wait(200)
            return {"ok": answer[0] == "yes"} if kind == "confirm" else {"answer": answer[0] or ""}

        def act() -> bool:
            if kind == "updates":
                answer[0], self.window.late = self.window.late, []
                ready.set()
            elif kind == "step":
                if self.window.is_visible():
                    self.window.set_visible(False)  # out of the way: the app it works in comes to the front
                    GLib.timeout_add(250, lambda: ready.set())
                else:
                    ready.set()
                self.window.step(doing(str(message.get("tool")), str(message.get("words") or "")))
            else:
                if kind == "pointer":
                    self.bubble.let_through()
                GLib.timeout_add(40, lambda: ready.set())
            return False
        if kind == "stepped":
            GLib.idle_add(lambda: self.window.steps and self.window.steps.went(why(str(message.get("why") or "ok"))) and False)
            return {"ok": True}
        GLib.idle_add(act)
        ready.wait(2)
        return {"said": answer[0] or []} if kind == "updates" else {"ok": True}


def main() -> None:
    import sys
    VexaApp().run(sys.argv)


if __name__ == "__main__":
    main()
