// On Wayland only the desktop itself can tell where the windows are and use the mouse and the keyboard. This does it for
// Vexa, and only while Vexa is open: without it nothing is offered to anyone.
import Clutter from 'gi://Clutter';
import Gio from 'gi://Gio';
import GLib from 'gi://GLib';
import Meta from 'gi://Meta';
import Shell from 'gi://Shell';
import St from 'gi://St';
import {Extension} from 'resource:///org/gnome/shell/extensions/extension.js';
import * as Main from 'resource:///org/gnome/shell/ui/main.js';

const VEXA = 'io.github.jackson33bo.buddy-desktop';
const PATH = '/io/github/jackson33bo/vexa';
const FACE = `<node><interface name="io.github.jackson33bo.Vexa">
  <method name="State"><arg type="s" direction="out"/></method>
  <method name="Activate"><arg type="t" direction="in"/><arg type="b" direction="out"/></method>
  <method name="Place"><arg type="t" direction="in"/><arg type="i" direction="in"/><arg type="i" direction="in"/>
    <arg type="i" direction="in"/><arg type="i" direction="in"/></method>
  <method name="Float"><arg type="s" direction="in"/><arg type="i" direction="in"/><arg type="i" direction="in"/>
    <arg type="b" direction="in"/><arg type="b" direction="out"/></method>
  <method name="ShowDesktop"/>
  <method name="Move"><arg type="i" direction="in"/><arg type="i" direction="in"/></method>
  <method name="Click"><arg type="u" direction="in"/><arg type="u" direction="in"/></method>
  <method name="Scroll"><arg type="s" direction="in"/><arg type="u" direction="in"/></method>
  <method name="Keys"><arg type="au" direction="in"/></method>
  <method name="Type"><arg type="s" direction="in"/></method>
  <method name="Screenshot"><arg type="s" direction="in"/></method>
</interface></node>`;
const TURN = {up: Clutter.ScrollDirection.UP, down: Clutter.ScrollDirection.DOWN,
    left: Clutter.ScrollDirection.LEFT, right: Clutter.ScrollDirection.RIGHT};

const pause = ms => new Promise(done => GLib.timeout_add(GLib.PRIORITY_DEFAULT, ms, () => {
    done();
    return GLib.SOURCE_REMOVE;
}));
const now = () => GLib.get_monotonic_time();
const rect = r => [r.x, r.y, r.width, r.height];

export default class Vexa extends Extension {
    enable() {
        this._watch = Gio.bus_watch_name(Gio.BusType.SESSION, VEXA, Gio.BusNameWatcherFlags.NONE,
            () => this._offer(), () => this._withdraw());
    }

    disable() {
        Gio.bus_unwatch_name(this._watch);
        this._withdraw();
    }

    _offer() {
        if (this._face)
            return;
        const seat = this._seat = (global.stage.get_context?.().get_backend() ?? Clutter.get_default_backend()).get_default_seat();
        this._mouse = seat.create_virtual_device(Clutter.InputDeviceType.POINTER_DEVICE);
        this._keys = seat.create_virtual_device(Clutter.InputDeviceType.KEYBOARD_DEVICE);
        this._face = Gio.DBusExportedObject.wrapJSObject(FACE, this);
        this._face.export(Gio.DBus.session, PATH);
    }

    _withdraw() {
        this._face?.unexport();
        this._face = this._mouse = this._keys = this._seat = null;
    }

    _windows() {
        return global.get_window_actors().map(a => a.meta_window).filter(w => w);
    }

    _window(id) {
        return this._windows().find(w => w.get_id() === Number(id));
    }

    State() {
        const normal = [Meta.WindowType.NORMAL, Meta.WindowType.DIALOG, Meta.WindowType.MODAL_DIALOG, Meta.WindowType.UTILITY];
        const [x, y] = global.get_pointer();
        return JSON.stringify({
            width: global.stage.width, height: global.stage.height, pointer: [x, y],
            overview: Main.overview.visible, locked: Main.sessionMode.isLocked,
            windows: this._windows().map(w => ({
                id: w.get_id(), pid: w.get_pid(), title: w.get_title() ?? '', app: w.get_wm_class() ?? '',
                name: w.get_gtk_application_id() ?? w.get_sandboxed_app_id() ?? '', popup: !normal.includes(w.get_window_type()),
                front: w.has_focus() && !Main.overview.visible, minimized: w.minimized, x11: w.get_client_type() === Meta.WindowClientType.X11,
                frame: rect(w.get_frame_rect()), buffer: rect(w.get_buffer_rect()),
            })),
        });
    }

    async ActivateAsync([id], call) {
        const w = this._window(id);
        if (w) {
            if (Main.overview.visible)
                Main.overview.hide();
            Main.activateWindow(w);
            for (let i = 0; i < 40 && (!w.has_focus() || Main.overview.visible); i++) // (until then it takes the clicks)
                await pause(50);
        }
        call.return_value(new GLib.Variant('(b)', [!!w?.has_focus()]));
    }

    Place(id, x, y, width, height) {
        const w = this._window(id);
        if (!w)
            return;
        if (w.is_maximized?.() ?? w.get_maximized?.()) {
            try {
                w.unmaximize();
            } catch {
                w.unmaximize(Meta.MaximizeFlags.BOTH);
            }
        }
        w.move_resize_frame(true, x, y, width, height);
    }

    /** One of Vexa's own windows, by its title: to x,y and, when it has to, above the others on every desktop. */
    Float(title, x, y, above) {
        const w = this._windows().find(v => v.get_title() === title && v.get_gtk_application_id() === VEXA);
        if (!w)
            return false;
        const at = w.get_frame_rect();
        if (at.x === x && at.y === y) // (GNOME may still place a new window after this: only then it is done)
            return true;
        if (above) {
            w.make_above();
            w.stick();
            w.hide_from_window_list?.();
        }
        w.move_frame(true, x, y);
        return false;
    }

    ShowDesktop() {
        for (const w of this._windows()) {
            if (w.get_gtk_application_id() !== VEXA && w.can_minimize() && !w.is_skip_taskbar())
                w.minimize();
        }
    }

    async MoveAsync([x, y], call) {
        // (GNOME holds the pointer at the edges of the screen, and opens its overview when it leaves the corner: so it is put
        // there without going across, and has to be seen to arrive, or the click would land elsewhere)
        const there = () => {
            const [px, py] = global.get_pointer();
            return Math.abs(px - x) < 2 && Math.abs(py - y) < 2;
        };
        const overview = Main.overview.visible;
        for (let i = 0; i < 10 && (i === 0 || !there()); i++) {
            this._seat?.warp_pointer(x + 3, y + 3);
            await pause(20);
            this._mouse?.notify_absolute_motion(now(), x, y);
            await pause(30);
        }
        for (let i = 0; i < 40 && !overview && Main.overview.visible; i++) { // (the corner opened it all the same)
            Main.overview.hide();
            await pause(50);
        }
        if (there())
            call.return_value(null);
        else
            call.return_dbus_error('io.github.jackson33bo.Vexa.Error', 'the pointer did not get there');
    }

    async ClickAsync([button, times], call) {
        await pause(40); // (the window under the pointer hears first that it is there)
        const which = {1: Clutter.BUTTON_PRIMARY, 2: Clutter.BUTTON_MIDDLE, 3: Clutter.BUTTON_SECONDARY}[button];
        for (let i = 0; i < times; i++) {
            this._mouse?.notify_button(now(), which, Clutter.ButtonState.PRESSED);
            await pause(30);
            this._mouse?.notify_button(now(), which, Clutter.ButtonState.RELEASED);
            await pause(50);
        }
        call.return_value(null);
    }

    async ScrollAsync([direction, steps], call) {
        await pause(40);
        for (let i = 0; i < steps; i++) {
            this._mouse?.notify_discrete_scroll(now(), TURN[direction], Clutter.ScrollSource.WHEEL);
            await pause(30);
        }
        call.return_value(null);
    }

    async KeysAsync([symbols], call) {
        for (const k of symbols) {
            this._keys?.notify_keyval(now(), k, Clutter.KeyState.PRESSED);
            await pause(15);
        }
        for (const k of [...symbols].reverse())
            this._keys?.notify_keyval(now(), k, Clutter.KeyState.RELEASED);
        await pause(30);
        call.return_value(null);
    }

    async _key(k) {
        this._keys?.notify_keyval(now(), k, Clutter.KeyState.PRESSED);
        this._keys?.notify_keyval(now(), k, Clutter.KeyState.RELEASED);
        await pause(12);
    }

    async TypeAsync([text], call) {
        for (const part of text.split(/([\n\t])/)) {
            if (part === '\n' || part === '\t') {
                await pause(40);
                await this._key(part === '\n' ? Clutter.KEY_Return : Clutter.KEY_Tab);
                await pause(40);
            } else if (part && Main.inputMethod.currentFocus) { // (as GNOME's own on-screen keyboard: any letter, whatever the layout)
                Main.inputMethod.commit(part);
                await pause(40);
            } else if (/^[A-Za-z0-9 .,]*$/.test(part)) {
                for (const c of part)
                    await this._key(Clutter.unicode_to_keysym(c.codePointAt(0)));
            } else {
                await this._paste(part);
            }
        }
        call.return_value(null);
    }

    /** For an app that takes only keys: a keyboard may not have these letters. What was copied stays copied. */
    async _paste(text) {
        const board = St.Clipboard.get_default();
        const had = await new Promise(done => board.get_text(St.ClipboardType.CLIPBOARD, (_b, t) => done(t)));
        board.set_text(St.ClipboardType.CLIPBOARD, text);
        await pause(80);
        this._keys?.notify_keyval(now(), Clutter.KEY_Control_L, Clutter.KeyState.PRESSED);
        await this._key(Clutter.KEY_v);
        this._keys?.notify_keyval(now(), Clutter.KEY_Control_L, Clutter.KeyState.RELEASED);
        await pause(300);
        if (had)
            board.set_text(St.ClipboardType.CLIPBOARD, had);
    }

    async ScreenshotAsync([path], call) {
        try {
            const out = Gio.File.new_for_path(path).replace(null, false, Gio.FileCreateFlags.PRIVATE, null);
            await new Promise((done, failed) => {
                const shot = new Shell.Screenshot();
                shot.screenshot(false, out, (_s, result) => {
                    try {
                        shot.screenshot_finish(result);
                        out.close(null);
                        done();
                    } catch (e) {
                        failed(e);
                    }
                });
            });
            call.return_value(null);
        } catch (e) {
            call.return_dbus_error('io.github.jackson33bo.Vexa.Error', String(e));
        }
    }
}
