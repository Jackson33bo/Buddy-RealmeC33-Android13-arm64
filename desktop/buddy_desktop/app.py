from __future__ import annotations

import threading
import time
from pathlib import Path
from typing import Any

import gi

gi.require_version("Gtk", "4.0")
gi.require_version("Adw", "1")
from gi.repository import Adw, Gdk, Gio, GLib, Gtk, Pango

from .agent.runner import run_order
from .agent.memory import Memory
from .core.chat import chat_once
from .core.config import APP_ID, CONFIG_PATH, Config
from .core.history import HistoryStore
from .desktop_integration.accessibility import desktop_context_summary, windows_as_dicts
from .desktop_integration.actions import ActionError, open_app, open_url, run_command
from .desktop_integration.screenshot import capture_screen
from .providers.registry import build_provider
from .vision.engine import VisionEngine
from .vision.memory import VisionMemory
from .voice.stt import STTError, record_and_transcribe
from .voice.tts import TTSError, speak


def _load_css() -> None:
    css_path = Path(__file__).parent / "assets" / "style.css"
    if not css_path.exists():
        return
    provider = Gtk.CssProvider()
    provider.load_from_path(str(css_path))
    display = Gdk.Display.get_default()
    if display:
        Gtk.StyleContext.add_provider_for_display(
            display, provider, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION
        )


class BuddyWindow(Adw.ApplicationWindow):
    def __init__(self, app: Adw.Application, config: Config):
        super().__init__(application=app)
        self.config = config
        self.history = HistoryStore()
        self.vision_memory = VisionMemory(max_items=int(self.config.get("vision", "max_memory_items", default=20)))
        self.current_conversation_id: str | None = None
        self.pending_visual_description: str | None = None
        self.busy = False

        self.set_title("Buddy")
        self.set_default_size(980, 700)
        self.add_css_class("buddy-root")

        self._build_ui()
        self._load_initial_conversation()
        self._apply_floating_mode()

    # ---------- UI ----------
    def _build_ui(self) -> None:
        root = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0)
        self.set_content(root)

        header = Adw.HeaderBar()
        header.add_css_class("buddy-header")
        root.append(header)

        title_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0)
        title = Gtk.Label(label="Buddy")
        title.add_css_class("buddy-title")
        title.set_halign(Gtk.Align.START)
        subtitle = Gtk.Label(label="Linux desktop assistant")
        subtitle.add_css_class("buddy-subtitle")
        subtitle.set_halign(Gtk.Align.START)
        title_box.append(title)
        title_box.append(subtitle)
        header.set_title_widget(title_box)

        self.new_chat_btn = Gtk.Button(icon_name="tab-new-symbolic")
        self.new_chat_btn.set_tooltip_text("New chat")
        self.new_chat_btn.connect("clicked", lambda *_: self.new_conversation())
        header.pack_start(self.new_chat_btn)

        self.history_btn = Gtk.Button(icon_name="document-open-recent-symbolic")
        self.history_btn.set_tooltip_text("Conversation history")
        self.history_btn.connect("clicked", lambda *_: self.show_history_dialog())
        header.pack_start(self.history_btn)

        self.floating_btn = Gtk.ToggleButton(icon_name="view-pin-symbolic")
        self.floating_btn.set_tooltip_text("Floating window mode")
        self.floating_btn.connect("toggled", self.on_floating_toggled)
        header.pack_end(self.floating_btn)

        self.settings_btn = Gtk.Button(icon_name="emblem-system-symbolic")
        self.settings_btn.set_tooltip_text("Settings")
        self.settings_btn.connect("clicked", lambda *_: self.show_settings_dialog())
        header.pack_end(self.settings_btn)

        self.screenshot_btn = Gtk.Button(icon_name="camera-photo-symbolic")
        self.screenshot_btn.set_tooltip_text("Capture screen (asks for confirmation)")
        self.screenshot_btn.connect("clicked", lambda *_: self.on_screenshot_clicked())
        header.pack_end(self.screenshot_btn)

        self.context_btn = Gtk.Button(icon_name="dialog-information-symbolic")
        self.context_btn.set_tooltip_text("Show desktop context (accessibility/windows)")
        self.context_btn.connect("clicked", lambda *_: self.show_desktop_context())
        header.pack_end(self.context_btn)

        body = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0)
        body.set_vexpand(True)
        root.append(body)

        self.status_label = Gtk.Label(label="Ready.")
        self.status_label.add_css_class("buddy-status")
        self.status_label.set_halign(Gtk.Align.START)
        body.append(self.status_label)

        scroller = Gtk.ScrolledWindow()
        scroller.set_vexpand(True)
        scroller.set_hexpand(True)
        scroller.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        body.append(scroller)

        self.chat_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
        self.chat_box.set_margin_top(12)
        self.chat_box.set_margin_bottom(12)
        self.chat_box.set_margin_start(12)
        self.chat_box.set_margin_end(12)
        scroller.set_child(self.chat_box)
        self.chat_scroller = scroller

        # Input area
        input_wrap = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
        input_wrap.add_css_class("buddy-input")
        root.append(input_wrap)

        self.pending_label = Gtk.Label(label="")
        self.pending_label.set_halign(Gtk.Align.START)
        self.pending_label.add_css_class("buddy-meta")
        self.pending_label.set_visible(False)
        input_wrap.append(self.pending_label)

        input_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        input_wrap.append(input_row)

        self.entry = Gtk.TextView()
        self.entry.set_wrap_mode(Gtk.WrapMode.WORD_CHAR)
        self.entry.set_top_margin(8)
        self.entry.set_bottom_margin(8)
        self.entry.set_left_margin(8)
        self.entry.set_right_margin(8)
        self.entry.set_size_request(-1, 56)
        frame = Gtk.Frame()
        frame.set_hexpand(True)
        frame.set_child(self.entry)
        input_row.append(frame)

        self.mic_btn = Gtk.Button(icon_name="audio-input-microphone-symbolic")
        self.mic_btn.set_tooltip_text("Record voice and transcribe")
        self.mic_btn.connect("clicked", lambda *_: self.on_mic_clicked())
        input_row.append(self.mic_btn)

        self.send_btn = Gtk.Button(label="Send")
        self.send_btn.add_css_class("suggested-action")
        self.send_btn.connect("clicked", lambda *_: self.on_send_clicked())
        input_row.append(self.send_btn)

        # Action row
        action_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        input_wrap.append(action_row)

        self.open_url_entry = Gtk.Entry()
        self.open_url_entry.set_placeholder_text("Open URL or app command (with confirmation)")
        self.open_url_entry.set_hexpand(True)
        action_row.append(self.open_url_entry)

        open_url_btn = Gtk.Button(label="Open URL")
        open_url_btn.connect("clicked", lambda *_: self.on_open_url())
        action_row.append(open_url_btn)

        open_app_btn = Gtk.Button(label="Open app")
        open_app_btn.connect("clicked", lambda *_: self.on_open_app())
        action_row.append(open_app_btn)

        # Keyboard shortcut: Ctrl+Enter to send
        key_controller = Gtk.EventControllerKey()
        key_controller.connect("key-pressed", self.on_key_pressed)
        self.entry.add_controller(key_controller)

    def on_key_pressed(self, _ctrl, keyval, _keycode, state):
        if keyval in (Gdk.KEY_Return, Gdk.KEY_KP_Enter) and (state & Gdk.ModifierType.CONTROL_MASK):
            self.on_send_clicked()
            return True
        return False

    # ---------- Conversation ----------
    def _load_initial_conversation(self) -> None:
        convs = self.history.list_conversations(limit=1)
        if convs:
            self.open_conversation(convs[0]["id"])
        else:
            self.new_conversation()

    def new_conversation(self) -> None:
        self.current_conversation_id = self.history.create_conversation("New chat")
        self.pending_visual_description = None
        self._refresh_pending_label()
        self._render_messages()
        self.set_status("New conversation.")

    def open_conversation(self, conversation_id: str) -> None:
        self.current_conversation_id = conversation_id
        self.pending_visual_description = None
        self._refresh_pending_label()
        self._render_messages()
        self.set_status("Conversation loaded.")

    def _render_messages(self) -> None:
        child = self.chat_box.get_first_child()
        while child:
            next_child = child.get_next_sibling()
            self.chat_box.remove(child)
            child = next_child
        if not self.current_conversation_id:
            return
        msgs = self.history.get_messages(self.current_conversation_id)
        if not msgs:
            self._add_info_row("Hi, I'm Buddy. Ask me something, capture the screen, or use voice input.")
            return
        for msg in msgs:
            self._append_bubble(msg["role"], msg["content"], msg.get("meta") or {})
        GLib.idle_add(self._scroll_to_bottom)

    def _scroll_to_bottom(self) -> bool:
        adj = self.chat_scroller.get_vadjustment()
        adj.set_value(adj.get_upper() - adj.get_page_size())
        return False

    def _append_bubble(self, role: str, content: str, meta: dict[str, Any] | None = None) -> None:
        meta = meta or {}
        align = Gtk.Align.END if role == "user" else Gtk.Align.START
        bubble = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=4)
        bubble.add_css_class("buddy-bubble")
        if role == "user":
            bubble.add_css_class("buddy-bubble-user")
        elif role == "assistant":
            bubble.add_css_class("buddy-bubble-assistant")
        else:
            bubble.add_css_class("buddy-bubble-system")
        bubble.set_halign(align)
        bubble.set_margin_start(8 if role != "user" else 60)
        bubble.set_margin_end(60 if role != "user" else 8)

        label = Gtk.Label(label=content)
        label.set_wrap(True)
        label.set_wrap_mode(Pango.WrapMode.WORD_CHAR)
        label.set_selectable(True)
        label.set_xalign(0.0)
        bubble.append(label)

        ts = meta.get("timestamp")
        if ts:
            tlabel = Gtk.Label(label=time.strftime("%H:%M", time.localtime(ts)))
            tlabel.add_css_class("buddy-meta")
            tlabel.set_halign(Gtk.Align.END)
            bubble.append(tlabel)

        self.chat_box.append(bubble)

    def _add_info_row(self, text: str) -> None:
        self._append_bubble("system", text, {"timestamp": time.time()})

    def set_status(self, text: str) -> None:
        self.status_label.set_label(text)

    def _refresh_pending_label(self) -> None:
        if self.pending_visual_description:
            preview = self.pending_visual_description.strip().replace("\n", " ")
            if len(preview) > 140:
                preview = preview[:137] + "..."
            self.pending_label.set_label("Pending visual context: " + preview)
            self.pending_label.set_visible(True)
        else:
            self.pending_label.set_label("")
            self.pending_label.set_visible(False)

    # ---------- Actions ----------
    def _confirm(self, title: str, body: str, on_decision) -> None:
        dialog = Adw.MessageDialog(transient_for=self, heading=title, body=body)
        dialog.add_response("cancel", "Cancel")
        dialog.add_response("ok", "Authorize")
        dialog.set_default_response("cancel")
        dialog.set_close_response("cancel")
        dialog.set_response_appearance("ok", Adw.ResponseAppearance.SUGGESTED)

        def on_response(_d, response):
            on_decision(response == "ok")

        dialog.connect("response", on_response)
        dialog.present()

    def on_screenshot_clicked(self) -> None:
        if self.busy:
            return

        def after(ok: bool):
            if not ok:
                self.set_status("Screenshot cancelled.")
                return
            self.busy = True
            self.set_status("Capturing screen...")
            threading.Thread(target=self._do_screenshot, daemon=True).start()

        self._confirm(
            "Capture screen?",
            "Buddy will capture the current desktop screen so it can analyze it. "
            "The screenshot is stored locally and only sent to the configured vision provider if you use vision analysis.",
            after,
        )

    def _do_screenshot(self) -> None:
        try:
            shot = capture_screen()
            visual_desc = None
            if bool(self.config.get("vision", "auto_describe_screenshots", default=True)):
                provider = self.config.active_vision_provider()
                if provider and provider.get("enabled", True):
                    engine = VisionEngine(provider, self.vision_memory)
                    prompt = str(self.config.get("vision", "prompt", default="Describe this screenshot."))
                    result = engine.capture_and_describe(prompt)
                    visual_desc = result.description
                else:
                    # store screenshot path in memory-like message only
                    visual_desc = f"Screenshot captured at {shot.path} (vision provider disabled)."
            else:
                visual_desc = f"Screenshot captured at {shot.path} (auto description disabled)."

            def ui_update():
                self.pending_visual_description = visual_desc
                self._refresh_pending_label()
                self._add_info_row("Screenshot captured and analyzed by VisionEngine.\n\n" + (visual_desc or ""))
                if self.current_conversation_id:
                    self.history.add_message(
                        self.current_conversation_id,
                        "system",
                        "Screenshot/vision context: " + (visual_desc or ""),
                        {"timestamp": time.time(), "type": "vision"},
                    )
                self.set_status(f"Screenshot saved: {shot.path}")
                self.busy = False

            GLib.idle_add(ui_update)
        except Exception as e:
            msg = str(e)
            GLib.idle_add(self._on_error, f"Screenshot failed: {msg}")

    def on_mic_clicked(self) -> None:
        if self.busy:
            return
        if not bool(self.config.get("voice", "stt_enabled", default=True)):
            self.set_status("Voice input is disabled in settings.")
            return
        self.busy = True
        self.set_status("Recording voice... speak now.")
        threading.Thread(target=self._do_stt, daemon=True).start()

    def _do_stt(self) -> None:
        try:
            text = record_and_transcribe(self.config.data.get("voice", {}))

            def ui_update():
                buf = self.entry.get_buffer()
                start, end = buf.get_bounds()
                existing = buf.get_text(start, end, True).strip()
                new_text = (existing + "\n" + text).strip() if existing else text
                buf.set_text(new_text)
                self.set_status("Voice transcribed.")
                self.busy = False

            GLib.idle_add(ui_update)
        except Exception as e:
            GLib.idle_add(self._on_error, f"Voice input failed: {e}")

    def on_send_clicked(self) -> None:
        if self.busy:
            return
        buf = self.entry.get_buffer()
        start, end = buf.get_bounds()
        text = buf.get_text(start, end, True).strip()
        if not text:
            return
        if not self.current_conversation_id:
            self.new_conversation()

        # User command shortcuts for desktop actions (explicit, safe)
        if text.lower().startswith("/open "):
            target = text[6:].strip()
            buf.set_text("")
            self._handle_open_command(target)
            return
        if text.lower().startswith("/do "):
            buf.set_text("")
            self._handle_do_command(text[4:].strip())
            return
        if text.lower() in ("/memoria", "/memoria borrar"):
            buf.set_text("")
            memory = Memory()
            if text.lower().endswith("borrar"):
                memory.clear()
                self._append_bubble("system", "Memoria borrada.", {"timestamp": time.time()})
            else:
                self._append_bubble("system", memory.show(), {"timestamp": time.time()})
            self._scroll_to_bottom()
            return
        remembered = Memory().command(text)
        if remembered:
            buf.set_text("")
            for role, said in (("user", text), ("assistant", remembered)):
                self.history.add_message(self.current_conversation_id, role, said, {"timestamp": time.time()})
                self._append_bubble(role, said, {"timestamp": time.time()})
            self._scroll_to_bottom()
            return
        if text.lower().startswith("/run "):
            cmd = text[5:].strip()
            buf.set_text("")
            self._handle_run_command(cmd)
            return

        buf.set_text("")
        self.history.add_message(self.current_conversation_id, "user", text, {"timestamp": time.time()})
        self._append_bubble("user", text, {"timestamp": time.time()})
        self._scroll_to_bottom()

        visual_desc = self.pending_visual_description
        self.pending_visual_description = None
        self._refresh_pending_label()

        self.busy = True
        self.set_status("Thinking...")
        threading.Thread(target=self._do_chat, args=(text, visual_desc), daemon=True).start()

    def _do_chat(self, text: str, visual_desc: str | None) -> None:
        try:
            provider = self.config.active_chat_provider()
            if not provider:
                raise RuntimeError("No chat provider configured.")
            history = self.history.get_messages(self.current_conversation_id) if self.current_conversation_id else []
            # Exclude the just-added last user message duplication in history by leaving it; build_messages handles it.
            # But we pass user_text separately; remove last user msg if same.
            hist_for_model = history[:-1] if history and history[-1].get("role") == "user" and history[-1].get("content") == text else history
            reply = chat_once(
                provider_config=provider,
                system_prompt=str(self.config.get("chat", "system_prompt", default="You are Buddy."))
                + "\n\n" + Memory().facts(),
                history=hist_for_model,
                user_text=text,
                vision_memory=self.vision_memory,
                include_desktop_context=True,
                visual_description=visual_desc,
                temperature=float(self.config.get("chat", "temperature", default=0.2)),
                max_history=int(self.config.get("chat", "max_history_messages", default=40)),
            )

            def ui_update():
                if self.current_conversation_id:
                    self.history.add_message(self.current_conversation_id, "assistant", reply, {"timestamp": time.time()})
                self._append_bubble("assistant", reply, {"timestamp": time.time()})
                self._scroll_to_bottom()
                self.set_status("Ready.")
                self.busy = False
                if bool(self.config.get("voice", "auto_speak_replies", default=False)) and bool(self.config.get("voice", "tts_enabled", default=True)):
                    threading.Thread(target=self._speak, args=(reply,), daemon=True).start()

            GLib.idle_add(ui_update)
        except Exception as e:
            GLib.idle_add(self._on_error, f"Chat error: {e}")

    def _speak(self, text: str) -> None:
        try:
            speak(text, self.config.data.get("voice", {}))
        except Exception as e:
            GLib.idle_add(self.set_status, f"TTS error: {e}")

    def _on_error(self, message: str) -> bool:
        self.busy = False
        self.set_status(message)
        self._add_info_row(message)
        return False

    # ---------- Desktop actions ----------
    def _handle_open_command(self, target: str) -> None:
        target = target.strip()
        if target.startswith("http://") or target.startswith("https://"):
            self._do_confirmed_action(
                "Open URL?",
                f"Buddy will open this URL:\n{target}",
                lambda: open_url(target),
            )
        else:
            self._do_confirmed_action(
                "Open application/command?",
                f"Buddy will run this desktop command:\n{target}",
                lambda: open_app(target),
            )

    def on_open_url(self) -> None:
        url = self.open_url_entry.get_text().strip()
        if not url:
            return
        if not (url.startswith("http://") or url.startswith("https://")):
            self.set_status("Enter an http(s) URL, or use Open app for commands.")
            return
        self._do_confirmed_action("Open URL?", f"Buddy will open this URL:\n{url}", lambda: open_url(url))

    def on_open_app(self) -> None:
        cmd = self.open_url_entry.get_text().strip()
        if not cmd:
            return
        self._do_confirmed_action("Open app/command?", f"Buddy will launch:\n{cmd}", lambda: open_app(cmd))

    def _handle_do_command(self, order: str) -> None:
        """An order Buddy carries out itself with the mouse and keyboard (see agent/)."""
        meta = {"timestamp": time.time()}
        self.history.add_message(self.current_conversation_id, "user", "/do " + order, meta)
        self._append_bubble("user", "/do " + order, meta)
        self.busy = True
        self.set_status("Buddy is working…")
        conversation = self.current_conversation_id

        def work():
            try:
                reply = run_order(order)
            except Exception as e:
                GLib.idle_add(self._on_error, f"Agent error: {e}")
                return

            def done():
                self.history.add_message(conversation, "assistant", reply, {"timestamp": time.time()})
                if conversation == self.current_conversation_id:
                    self._append_bubble("assistant", reply, {"timestamp": time.time()})
                    self._scroll_to_bottom()
                self.set_status("Ready.")
                self.busy = False
                return False

            GLib.idle_add(done)

        threading.Thread(target=work, daemon=True).start()

    def _handle_run_command(self, cmd: str) -> None:
        if not bool(self.config.get("desktop", "allow_run_commands", default=False)):
            self.set_status("Command execution is disabled in settings.")
            return
        self._do_confirmed_action(
            "Run command?",
            f"Buddy will run this command on your system:\n\n{cmd}\n\nOnly allow commands you trust.",
            lambda: run_command(cmd),
        )

    def _do_confirmed_action(self, title: str, body: str, action) -> None:
        def run_action():
            try:
                result = action()
                self._add_info_row(result.message)
                self.set_status("Action completed.")
            except Exception as e:
                self._add_info_row(f"Action failed: {e}")
                self.set_status(f"Action failed: {e}")

        if bool(self.config.get("desktop", "confirm_actions", default=True)):
            def after(ok: bool):
                if not ok:
                    self.set_status("Action cancelled.")
                    return
                run_action()

            self._confirm(title, body, after)
            return
        run_action()

    # ---------- Context / history / settings ----------
    def show_desktop_context(self) -> None:
        try:
            summary = desktop_context_summary()
            windows = windows_as_dicts()
            detail = summary + f"\n\nWindows detected: {len(windows)}\n(Using Linux accessibility/window APIs: AT-SPI / wmctrl / xprop when available.)"
        except Exception as e:
            detail = f"Could not read desktop context: {e}"
        dialog = Adw.MessageDialog(transient_for=self, heading="Desktop context", body=detail)
        dialog.add_response("ok", "Close")
        dialog.set_default_response("ok")
        dialog.present()

    def show_history_dialog(self) -> None:
        dialog = Adw.Dialog()
        dialog.set_title("Conversation history")
        dialog.set_content_width(520)
        dialog.set_content_height(420)
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8)
        box.set_margin_top(12)
        box.set_margin_bottom(12)
        box.set_margin_start(12)
        box.set_margin_end(12)
        dialog.set_child(box)

        box.append(Gtk.Label(label="Recent conversations", xalign=0))
        scroller = Gtk.ScrolledWindow(vexpand=True)
        box.append(scroller)
        listbox = Gtk.ListBox()
        listbox.set_selection_mode(Gtk.SelectionMode.SINGLE)
        scroller.set_child(listbox)

        rows = []
        for conv in self.history.list_conversations(limit=100):
            row = Gtk.ListBoxRow()
            lbl = Gtk.Label(label=f"{conv['title']}", xalign=0)
            lbl.set_margin_top(8)
            lbl.set_margin_bottom(8)
            lbl.set_margin_start(8)
            lbl.set_margin_end(8)
            row.set_child(lbl)
            row.conv_id = conv["id"]
            listbox.append(row)
            rows.append(row)

        btn_row = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
        box.append(btn_row)
        open_btn = Gtk.Button(label="Open")
        delete_btn = Gtk.Button(label="Delete")
        close_btn = Gtk.Button(label="Close")
        btn_row.append(open_btn)
        btn_row.append(delete_btn)
        btn_row.append(close_btn)

        def do_open(*_):
            row = listbox.get_selected_row()
            if row:
                self.open_conversation(row.conv_id)
                dialog.close()

        def do_delete(*_):
            row = listbox.get_selected_row()
            if row:
                self.history.delete_conversation(row.conv_id)
                if self.current_conversation_id == row.conv_id:
                    self.new_conversation()
                dialog.close()

        open_btn.connect("clicked", do_open)
        delete_btn.connect("clicked", do_delete)
        close_btn.connect("clicked", lambda *_: dialog.close())
        dialog.present(self)

    def show_settings_dialog(self) -> None:
        dialog = Adw.PreferencesWindow(transient_for=self)
        dialog.set_title("Buddy Settings")
        dialog.set_default_size(760, 680)

        page = Adw.PreferencesPage()
        dialog.add(page)

        # Providers
        group = Adw.PreferencesGroup(title="Chat provider", description="Configure the main text model provider.")
        page.add(group)

        provider = self.config.active_chat_provider() or {}
        self._prov_name = Gtk.Entry(text=str(provider.get("name", "")))
        self._prov_type = Gtk.Entry(text=str(provider.get("type", "openai_compatible")))
        self._prov_base = Gtk.Entry(text=str(provider.get("base_url", "")))
        self._prov_key = Gtk.PasswordEntry()
        self._prov_key.set_text(str(provider.get("api_key", "")))
        self._prov_model = Gtk.Entry(text=str(provider.get("model", "")))

        for label, widget in [
            ("Name", self._prov_name),
            ("Type (openai_compatible / ollama)", self._prov_type),
            ("Base URL", self._prov_base),
            ("API key", self._prov_key),
            ("Model", self._prov_model),
        ]:
            row = Adw.ActionRow(title=label)
            widget.set_valign(Gtk.Align.CENTER)
            widget.set_hexpand(True)
            widget.set_size_request(320, -1)
            row.add_suffix(widget)
            group.add(row)

        # Vision
        vgroup = Adw.PreferencesGroup(title="Vision", description="VisionEngine uses the selected provider to describe screenshots/images.")
        page.add(vgroup)
        vprov = self.config.active_vision_provider() or {}
        self._vision_provider_id = Gtk.Entry(text=str(self.config.data.get("active_vision_provider", "")))
        self._vision_prompt = Gtk.Entry(text=str(self.config.get("vision", "prompt", default="")))
        self._vision_auto = Gtk.Switch()
        self._vision_auto.set_active(bool(self.config.get("vision", "auto_describe_screenshots", default=True)))
        self._vision_auto.set_valign(Gtk.Align.CENTER)
        for label, widget in [
            ("Vision provider id", self._vision_provider_id),
            ("Vision prompt", self._vision_prompt),
        ]:
            row = Adw.ActionRow(title=label)
            widget.set_valign(Gtk.Align.CENTER)
            widget.set_hexpand(True)
            widget.set_size_request(320, -1)
            row.add_suffix(widget)
            vgroup.add(row)
        row = Adw.ActionRow(title="Auto-describe screenshots")
        row.add_suffix(self._vision_auto)
        vgroup.add(row)

        # Voice
        voice = Adw.PreferencesGroup(title="Voice", description="Speech-to-text and text-to-speech.")
        page.add(voice)
        self._stt_cmd = Gtk.Entry(text=str(self.config.get("voice", "stt_command", default="")))
        self._stt_mode = Gtk.Entry(text=str(self.config.get("voice", "stt_mode", default="command")))
        self._stt_transcribe = Gtk.Entry(text=str(self.config.get("voice", "stt_transcribe_command", default="")))
        self._tts_cmd = Gtk.Entry(text=str(self.config.get("voice", "tts_command", default="spd-say -- {text}")))
        self._auto_speak = Gtk.Switch()
        self._auto_speak.set_active(bool(self.config.get("voice", "auto_speak_replies", default=False)))
        self._auto_speak.set_valign(Gtk.Align.CENTER)
        for label, widget in [
            ("STT mode (command/openai_compatible)", self._stt_mode),
            ("STT record command ({seconds},{output})", self._stt_cmd),
            ("STT transcribe command ({input})", self._stt_transcribe),
            ("TTS command ({text})", self._tts_cmd),
        ]:
            row = Adw.ActionRow(title=label)
            widget.set_valign(Gtk.Align.CENTER)
            widget.set_hexpand(True)
            widget.set_size_request(320, -1)
            row.add_suffix(widget)
            voice.add(row)
        row = Adw.ActionRow(title="Auto-speak replies")
        row.add_suffix(self._auto_speak)
        voice.add(row)

        # Desktop actions
        da = Adw.PreferencesGroup(title="Desktop actions", description="Actions that affect the system require confirmation by default.")
        page.add(da)
        self._confirm_actions = Gtk.Switch()
        self._confirm_actions.set_active(bool(self.config.get("desktop", "confirm_actions", default=True)))
        self._confirm_actions.set_valign(Gtk.Align.CENTER)
        self._allow_run = Gtk.Switch()
        self._allow_run.set_active(bool(self.config.get("desktop", "allow_run_commands", default=False)))
        self._allow_run.set_valign(Gtk.Align.CENTER)
        row = Adw.ActionRow(title="Confirm actions before running")
        row.add_suffix(self._confirm_actions)
        da.add(row)
        row = Adw.ActionRow(title="Allow /run shell commands")
        row.add_suffix(self._allow_run)
        da.add(row)

        # Save button
        actions = Adw.PreferencesGroup()
        page.add(actions)
        save_row = Adw.ActionRow(title="Save settings")
        save_btn = Gtk.Button(label="Save")
        save_btn.add_css_class("suggested-action")
        save_btn.set_valign(Gtk.Align.CENTER)
        save_btn.connect("clicked", lambda *_: self._save_settings(dialog))
        save_row.add_suffix(save_btn)
        actions.add(save_row)

        dialog.present()

    def _save_settings(self, dialog) -> None:
        provider = self.config.active_chat_provider() or {
            "id": "provider-1",
            "enabled": True,
            "role": "chat",
        }
        provider["name"] = self._prov_name.get_text().strip() or "Provider"
        provider["type"] = self._prov_type.get_text().strip() or "openai_compatible"
        provider["base_url"] = self._prov_base.get_text().strip()
        provider["api_key"] = self._prov_key.get_text().strip()
        provider["model"] = self._prov_model.get_text().strip()
        provider.setdefault("id", "provider-1")
        provider["enabled"] = True
        self.config.upsert_provider(provider)
        self.config.data["active_chat_provider"] = provider["id"]

        vision_provider_id = self._vision_provider_id.get_text().strip() or provider["id"]
        # if vision provider id doesn't exist, keep chat provider
        if self.config.provider_by_id(vision_provider_id):
            self.config.data["active_vision_provider"] = vision_provider_id
        else:
            self.config.data["active_vision_provider"] = provider["id"]

        self.config.set(self._vision_prompt.get_text().strip(), "vision", "prompt")
        self.config.set(bool(self._vision_auto.get_active()), "vision", "auto_describe_screenshots")

        self.config.set(self._stt_mode.get_text().strip() or "command", "voice", "stt_mode")
        self.config.set(self._stt_cmd.get_text().strip(), "voice", "stt_command")
        self.config.set(self._stt_transcribe.get_text().strip(), "voice", "stt_transcribe_command")
        self.config.set(self._tts_cmd.get_text().strip(), "voice", "tts_command")
        self.config.set(bool(self._auto_speak.get_active()), "voice", "auto_speak_replies")

        self.config.set(bool(self._confirm_actions.get_active()), "desktop", "confirm_actions")
        self.config.set(bool(self._allow_run.get_active()), "desktop", "allow_run_commands")

        self.config.save()
        self.set_status(f"Settings saved to {CONFIG_PATH}")
        dialog.close()

    # ---------- Floating mode ----------
    def on_floating_toggled(self, btn: Gtk.ToggleButton) -> None:
        self.config.set(bool(btn.get_active()), "ui", "floating")
        self.config.save()
        self._apply_floating_mode()

    def _apply_floating_mode(self) -> None:
        floating = bool(self.config.get("ui", "floating", default=False))
        self.floating_btn.set_active(floating)
        # Always-on-top is best-effort (depends on window manager / backend)
        try:
            self.set_keep_above(floating and bool(self.config.get("ui", "always_on_top", default=True)))
        except Exception:
            pass
        if floating:
            self.set_default_size(420, 560)
            self.set_decorated(True)
        else:
            self.set_default_size(980, 700)


class BuddyApp(Adw.Application):
    def __init__(self) -> None:
        super().__init__(application_id=APP_ID, flags=Gio.ApplicationFlags.FLAGS_NONE)
        self.config = Config()

    def do_activate(self, *args):
        _load_css()
        win = self.props.active_window
        if not win:
            win = BuddyWindow(self, self.config)
        win.present()


def main() -> None:
    app = BuddyApp()
    app.run(None)


if __name__ == "__main__":
    main()
