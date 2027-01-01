"""MCP server (stdio) with Vexa's tools. Run by the agent: python3 -m buddy_desktop.agent.mcp"""
from __future__ import annotations

import fcntl
import json
import os
import shutil
import subprocess
import sys
import time
from contextlib import nullcontext
from pathlib import Path

from . import plan as plans, safety, screen
from ..core import tasks
from .bridge import tell

MAX_ACTIONS = 200
MAX_AGENTS = 4
STEP_TOOLS = ("open_app", "window", "click", "type_text", "press", "scroll", "wait", "wait_for")
MAX_STEPS = 25
# the tools that look at or touch the screen: with several agents, one at a time, each in its own window
SCREEN_TOOLS = ("read_screen", "screenshot", "click", "type_text", "press", "scroll", "open_app",
                "window", "wait_for", "do_steps")

UPDATE = "[VEXA_USER_UPDATE]"
SHOWS = ("click", "type_text", "press", "scroll", "open_app", "window", "do_steps")


def ask(question: str) -> bool:
    """A yes or no of the user: on Vexa's card, or a window of its own without it. No window, no yes."""
    before = screen.active_window_id()
    said = tell(os.environ.get("BUDDY_SOCKET", ""), {"do": "confirm", "text": question})
    if said is not None:
        yes = bool(said.get("ok"))
    elif shutil.which("zenity"):
        yes = subprocess.run(["zenity", "--question", "--no-markup", "--title=Vexa", "--timeout=120", "--default-cancel",
                              "--width=420", "--text=" + question], capture_output=True).returncode == 0
    else:
        return False
    if yes and before:  # the focus goes back to the app before acting; if it can't, nothing is done
        time.sleep(0.3)
        screen.bring_to_front(before)
    return yes


class Tools:
    def __init__(self, confirm=ask, env=None):
        env = os.environ if env is None else env
        self.confirm = confirm
        self.log_file = env.get("BUDDY_LOG", "")
        self.lock_file = env.get("BUDDY_LOCK", "")
        self.team_file = env.get("BUDDY_TEAM_FILE", "")
        # "2/3": agent 2 of 3, which works only in the window it opened
        slot = env.get("BUDDY_SLOT", "")
        self.slot, self.agents = (int(n) for n in slot.split("/")) if slot else (0, 0)
        self.window = 0
        self.label = ""
        self.wanted = ""  # the words a plan asked to click
        self.socket = env.get("BUDDY_SOCKET", "")
        self.own = int(env.get("BUDDY_PID", 0) or 0)  # Vexa's window: never read nor touched
        self.elements: list[screen.Element] = []
        self.actions = 0
        self.order = self._order()

    def _order(self) -> str:
        try:
            return (Path(self.log_file).parent / "order").read_text() if self.log_file else ""
        except OSError:
            return ""

    def _act(self) -> None:
        if (order := self._order()) != self.order:  # another one: nothing of the one before counts
            self.order, self.actions, self.window = order, 0, 0
        self.actions += 1
        if self.actions > MAX_ACTIONS:
            raise screen.ScreenError(f"Stopped: {MAX_ACTIONS} actions in one order. Tell the user what is left.")

    def _turn(self):
        """With several agents there is one mouse and one keyboard: whoever holds this acts."""
        if not self.lock_file:
            return nullcontext()
        f = open(self.lock_file, "w")
        fcntl.flock(f, fcntl.LOCK_EX)
        return f  # closing it lets the next one in

    def _front(self, name: str) -> None:
        if not self.agents or name == "open_app":
            return
        if not self.window:
            raise screen.ScreenError("Open your app with open_app first: you only work in your own window.")
        self.window = screen.bring_to_front(self.window)

    def call(self, name: str, args: dict) -> str:
        """One tool call: waits its turn, puts the agent's window in front and writes it down."""
        self.label = self.wanted = ""
        ok, text = False, ""
        try:
            with self._turn() if name in SCREEN_TOOLS else nullcontext():
                if name in SCREEN_TOOLS and name != "do_steps":  # it does it step by step
                    self._front(name)
                self._say(name, args)
                before = [e.same() for e in self.elements]
                text = getattr(self, name)(**args)
                if name in SHOWS and not text.startswith(("DENIED", "Not typed", "Give element")):
                    time.sleep(0.3)
                    after = self.read_screen()
                    if name in ("click", "press", "scroll") and before and before == [e.same() for e in self.elements]:
                        text += " NOTHING CHANGED: look again before trying another way."
                    text += "\n\nThe screen now (no need to call read_screen; these numbers are the current ones):\n" + after
            ok = not text.startswith(("DENIED", "Not typed", "Give element", "Stopped"))
            return text
        except Exception as e:
            text = str(e)
            raise
        finally:
            if name != "do_steps":  # its steps were written one by one
                self._log(name, args, ok, text)

    def _log(self, name: str, args: dict, ok: bool, text: str) -> None:
        if name in STEP_TOOLS:
            tell(self.socket, {"do": "stepped", "why": "" if ok else text[:120]}, 2)
        if not self.log_file or name not in STEP_TOOLS:
            return
        line = {"tool": name, "args": args, "ok": ok, "label": self.label, "error": "" if ok else text[:160]}
        with open(self.log_file, "a", encoding="utf-8") as f:
            f.write(json.dumps(line, ensure_ascii=False) + "\n")

    def _say(self, name: str, args: dict) -> None:
        """What is being done, for Vexa's bubble."""
        if name not in STEP_TOOLS + ("read_screen", "screenshot"):
            return
        what = {"tool": name, "words": str(self.label or args.get("name") or args.get("title") or args.get("field")
                                           or args.get("keys") or "")[:60]}
        tell(self.socket, {"do": "step", **what}, 2)

    def _there(self, words: str) -> bool:
        want = safety.plain(words)
        return any(want in safety.plain(e.name) for e in self._read())

    def _read(self) -> list[screen.Element]:
        if self.own and screen.active_window()[2] == self.own:
            self.elements = []  # (only Vexa's own window is in front)
        else:
            self.elements = screen.read_elements()
        return self.elements

    def _step(self, name: str, args: dict) -> tuple[str, dict]:
        """One step of a plan: what it says and the arguments it was done with."""
        if name not in STEP_TOOLS:
            raise screen.ScreenError(f"Unknown step {name!r}")
        if name == "type_text" and "{value}" in str(args.get("text", "")):
            raise screen.ScreenError("Fill in {value} with the real text")
        self._say(name, args)
        self._front(name)
        if name == "click":
            step_name = args.get("name", "")
            found = screen.find(self._read(), str(step_name))
            if found.off:
                raise screen.ScreenError(f"{found.name!r} is disabled: something else has to be done first")
            self.wanted = str(step_name)
            args = {"element": found.id, "double": bool(args.get("double")), "right": bool(args.get("right"))}
        elif name == "type_text" and args.get("field"):
            args = {"element": self._field(str(args["field"])).id, "text": args["text"], "submit": bool(args.get("submit"))}
        return getattr(self, name)(**args), args

    def _field(self, words: str) -> screen.Element:
        """The field of that name, or the one next to a label that says it."""
        every = self._read()
        try:
            return screen.find(every, words, editable=True)
        except screen.ScreenError:
            label = screen.find(every, words)
        fields = [e for e in every if (e.editable or e.password) and e.x + e.w > label.x and e.y + e.h > label.y]
        if not fields:
            raise screen.ScreenError(f"No field at {words!r}")
        return min(fields, key=lambda e: abs(e.y + e.h / 2 - label.y - label.h / 2) * 2 + abs(e.x - label.x))

    def do_steps(self, plan: str = "", steps: list | None = None) -> str:
        """Several steps in one go, by the names on the screen. Stops at the first that can't be done."""
        todo = plans.read(plan) if plan else [dict(st) for st in steps or []]
        if not todo:
            raise screen.ScreenError("The plan is empty")
        if len(todo) > MAX_STEPS:
            raise screen.ScreenError(f"At most {MAX_STEPS} steps in a plan")
        said, done = [], 0
        for number, step in enumerate(todo, 1):
            args = dict(step)
            name, optional = args.pop("tool", ""), args.pop("optional", False)
            only, unless = args.pop("if", ""), args.pop("unless", "")
            self.label = ""
            try:
                if only and not self._there(only) or unless and self._there(unless):
                    said.append(f"{number}. skipped")
                    done += 1
                    continue
                if not only and not unless and not optional:
                    self._settle(name, args)
                text, args = self._step(name, args)
                ok = not text.startswith(("DENIED", "Not typed", "Give element"))
            except (screen.ScreenError, TypeError, ValueError) as e:
                ok, text = False, str(e)
                if optional:
                    said.append(f"{number}. skipped (not there)")
                    done += 1
                    continue
            self._log(name, args, ok, text)
            said.append(f"{number}. {name}: {text}")
            if not ok:
                break
            done += 1
        said.append(f"Done {done} of {len(todo)} steps.")
        return "\n".join(said)

    def _settle(self, name: str, args: dict) -> None:
        """Gives a slow app a moment to show what a step needs."""
        words = str(args.get("name") if name == "click" else args.get("field") or "")
        end = time.time() + 4
        while words and name in ("click", "type_text") and not self._there(words) and time.time() < end:
            time.sleep(0.3)

    def split_task(self, tasks: list) -> str:
        """Asks the user whether several agents share the order; the runner starts them when this one ends."""
        if not self.team_file or self.agents:
            return "Not available: do it yourself."
        tasks = [" ".join(str(t).split()) for t in tasks if str(t).strip()]
        if not 2 <= len(tasks) <= MAX_AGENTS:
            return f"Give 2 to {MAX_AGENTS} independent tasks, or do it yourself."
        listed = "\n".join(f"{i}. {t[:200]}" for i, t in enumerate(tasks, 1))
        with self._turn():
            yes = self.confirm(f"¿Divido la tarea en {len(tasks)} agentes?\n\n{listed}")
        if not yes:
            return "The user said no: do the whole order yourself."
        Path(self.team_file).write_text(json.dumps(tasks, ensure_ascii=False), encoding="utf-8")
        return "The user said yes. The agents start when you finish: do nothing else, end now."

    def _element(self, number: int) -> screen.Element:
        for e in self.elements:
            if e.id == number:
                return e
        raise screen.ScreenError(f"No element {number}: call read_screen again.")

    def read_screen(self) -> str:
        app, title, pid = screen.active_window()
        if self.own and pid == self.own:
            app = title = ""
        every = self._read()
        lines = [f"Window in front: {app} — {title}" if app or title else "No app is in front."]
        others = [t for _, p, t in screen.windows() if t != title and p != self.own]
        if others:
            lines.append("Other windows: " + " | ".join(others[:8]))
        lines += [e.line() for e in every]
        if screen.out_of_sight:
            lines.append("Further up or down (scroll to them): " + " | ".join(screen.out_of_sight[:12]))
        if title and any(e.role == "text in the picture" for e in every) and any(n in app.lower() for n in screen.CHROMIUM):
            lines.append("(Read from the picture: this browser was opened without letting itself be read. open_app with its name asks "
                         "the user to open it again, and then everything in its pages can be used.)")
        if not every and title:
            lines.append("(This app shows no elements to accessibility: use screenshot and click by x,y.)")
        return "\n".join(lines)

    def ask_user(self, question: str, options: list | None = None) -> str:
        """A question only the user can answer, on a card."""
        before = screen.active_window_id()
        said = tell(self.socket, {"do": "ask", "text": question, "options": [str(o)[:80] for o in options or []][:4]})
        if before:
            try:
                screen.bring_to_front(before)
            except screen.ScreenError:
                pass
        answer = str((said or {}).get("answer") or "").strip()
        return f"The user answered: {answer}" if answer else "NOT ANSWERED: end here and say what you need."

    def confirm_action(self, what: str) -> str:
        """Asks before something that leaves the computer or can't be undone."""
        return "APPROVED" if self.confirm(what) else "DENIED: the user did not allow it. Stop there and say so."

    def click(self, element: int = 0, x: int = -1, y: int = -1, double: bool = False, right: bool = False) -> str:
        self._act()
        if element:
            e = self._element(element)
            x, y, label = e.x + e.w // 2, e.y + e.h // 2, e.name
        else:
            if x < 0 or y < 0:
                return "Give element, or x and y."
            under = [e for e in self.elements if e.x <= x < e.x + e.w and e.y <= y < e.y + e.h]
            label = min(under, key=lambda e: e.w * e.h).name if under else ""
        if (safety.risky_label(label) or safety.risky_label(self.wanted)) and not self.confirm(f"Vexa quiere pulsar «{label}».\n¿Lo permites?"):
            return "DENIED: the user did not allow that click. Do not try another way."
        if self.agents and not screen.inside(self.window, x, y):
            raise screen.ScreenError("That point is outside your window.")
        self.label = label
        tell(self.socket, {"do": "pointer", "x": x, "y": y}, 2)
        screen.click(x, y, 3 if right else 1, double)
        time.sleep(0.4)
        return f"Clicked ({x},{y}) {label!r}."

    def type_text(self, text: str, element: int = 0, submit: bool = False) -> str:
        self._act()
        if element:
            e = self._element(element)
            if e.password:
                return "Not typed: that is a password field. Ask the user to type it."
            self.label = e.name
            tell(self.socket, {"do": "pointer", "x": e.x + e.w // 2, "y": e.y + e.h // 2}, 2)
            screen.click(e.x + e.w // 2, e.y + e.h // 2)
            time.sleep(0.2)
            if e.single:  # a line to fill in: what it had goes
                screen.press("ctrl+a")
        if any(e.password and e.focused for e in screen.read_elements()):
            return "Not typed: a password field has the focus. Ask the user to type it."
        app = screen.active_window()[0]
        enter = submit or "\n" in text or "\r" in text
        if (safety.is_terminal(app) or enter and safety.enter_needs_yes(app)) and not self.confirm(
                f"Vexa quiere escribir en {app}:\n\n{text[:600]}\n\n{'y pulsar Intro. ' if enter else ''}¿Lo permites?"):
            return "DENIED: the user did not allow it. Do not try another way."
        screen.type_text(text)
        if submit:
            screen.press("enter")
        return "Typed." + (" Pressed Enter." if submit else "")

    def press(self, keys: str) -> str:
        self._act()
        app = screen.active_window()[0]
        if safety.key_needs_yes(keys, app) and not self.confirm(
                f"Vexa quiere pulsar {keys} en {app}.\n¿Lo permites?"):
            return "DENIED: the user did not allow it."
        screen.press(keys)
        return f"Pressed {keys}."

    def scroll(self, direction: str, amount: int = 5) -> str:
        self._act()
        screen.scroll(direction, amount)
        return f"Scrolled {direction}."

    def open_app(self, name: str) -> str:
        self._act()
        before = screen.active_window_id()
        opened, window = screen.open_app(name, again=bool(self.agents))
        if window and screen.blind() and self.confirm(
                f"{opened} está abierto de una forma en la que no puedo leer sus páginas.\n\n¿Lo cierro y lo abro otra vez con tus pestañas? "
                "Lo que estés escribiendo en una página se pierde."):
            screen.reopen(opened)
            return f"{opened} was opened again with its tabs: now it can be read."
        if window:
            return f"{opened} was open: now in front."
        if self.agents:
            window = screen.wait_new_window(before)
            if not window:
                return f"Opened {opened}, but no new window came up: it may belong to another agent. Stop and say so."
            self.window = window
            screen.place(window, self.slot - 1, self.agents)
        elif not screen.wait_new_window(before):
            return f"Opened {opened}; no new window yet."
        return f"Opened {opened}."

    def window(self, title: str) -> str:
        """Brings an open window to the front."""
        want = safety.plain(title)
        got = [(i, t) for i, p, t in screen.windows() if want in safety.plain(t) and p != self.own]
        if not got:
            raise screen.ScreenError(f"No open window called {title!r}")
        screen.bring_to_front(got[0][0])
        return f"In front: {got[0][1]}."

    def wait_for(self, text: str, seconds: float = 12) -> str:
        end = time.time() + max(1, min(seconds, 60))
        while not self._there(text):
            if time.time() > end:
                raise screen.ScreenError(f"{text!r} didn't show")
            time.sleep(0.4)
        return f"{text!r} is there."

    def list_apps(self) -> str:
        return "\n".join(sorted(screen.apps()))

    def schedule_task(self, order: str, when: str, repeat: str = "once") -> str:
        # it will run with nobody watching: only the user can want it, not a text on the screen
        if not self.confirm(f"Programar «{order}»: {when}, {tasks.REPEATS.get(repeat, (repeat,))[0]}"):
            return "DENIED: the user did not allow it. Stop there and say so."
        t = tasks.add(order, when, repeat)
        return f"Scheduled {t['id']}: {tasks.line(t)}. Don't do it now."

    def list_tasks(self) -> str:
        return "\n".join(f"{t['id']}: {t['order']} ({tasks.line(t)})" for t in tasks.every()) or "No tasks."

    def cancel_task(self, id: str) -> str:
        return "Cancelled." if tasks.remove(id) else "No task has that id; see list_tasks."

    def wait(self, seconds: float = 1) -> str:
        time.sleep(max(0, min(seconds, 15)))
        return "Waited."


def _tool(tool_name, description, required=(), /, **props):
    types = {int: {"type": "integer"}, str: {"type": "string"}, bool: {"type": "boolean"}, float: {"type": "number"}}
    return {"name": tool_name, "description": description, "inputSchema": {
        "type": "object", "properties": {k: v if isinstance(v, dict) else types[v] for k, v in props.items()},
        "required": list(required)}}


SPECS = [
    _tool("do_steps", "Several steps in one go, by the words on the screen; it gives back the screen. Prefer it: send the whole "
          "way you can foresee, in plan. " + plans.HOW, ["plan"], plan=str),
    _tool("read_screen", "The window in front: its elements by number, with their centre."),
    _tool("screenshot", "A picture of the whole screen; its pixels are the x,y of click."),
    _tool("click", "Click an element (its number) or a point x,y. double, right: optional.",
          element=int, x=int, y=int, double=bool, right=bool),
    _tool("type_text", "Type where the cursor is, or in element. submit presses Enter.", ["text"],
          text=str, element=int, submit=bool),
    _tool("press", "Press a key or combination: enter, escape, tab, ctrl+l, alt+F4, super.", ["keys"], keys=str),
    _tool("scroll", "Scroll where the pointer is: up, down, left or right.", ["direction"], direction=str, amount=int),
    _tool("open_app", "Open an installed app by its name.", ["name"], name=str),
    _tool("window", "Bring an open window to the front.", ["title"], title=str),
    _tool("list_apps", "The installed apps."),
    _tool("wait_for", "Wait until some words show on the screen.", ["text"], text=str, seconds=float),
    _tool("ask_user", "Ask the user to choose or to do something only they can (a password, a decision); up to 4 short options.",
          ["question"], question=str, options={"type": "array", "items": {"type": "string"}}),
    _tool("confirm_action", "Ask the user before sending, publishing, buying, deleting or anything hard to undo, with the exact "
          "text or action. Go on only if it returns APPROVED.", ["what"], what=str),
    _tool("schedule_task", "Leave an order for later, when the user says a time or that it is every day, week… when is this "
          "computer's time. Write the order complete, as the user would say it then, without the time.", ["order", "when"],
          order=str, when={"type": "string", "description": "YYYY-MM-DD HH:MM, or HH:MM for the next one"},
          repeat={"type": "string", "enum": list(tasks.REPEATS)}),
    _tool("list_tasks", "The orders left for later."),
    _tool("cancel_task", "Cancel one of them, by its id.", ["id"], id=str),
    _tool("split_task", "For an order with 2 to 4 parts that don't depend on each other, each in a different app: asks "
          "the user to give each part to its own agent. Each task must be complete on its own.", ["tasks"],
          tasks={"type": "array", "items": {"type": "string"}}),
]


def handle(tools: Tools, msg: dict) -> dict | None:
    method, mid = msg.get("method"), msg.get("id")
    if mid is None:
        return None
    if method == "initialize":
        result = {"protocolVersion": msg.get("params", {}).get("protocolVersion", "2025-06-18"),
                  "capabilities": {"tools": {}}, "serverInfo": {"name": "buddy", "version": "0.1.0"}}
    elif method == "tools/list":
        result = {"tools": SPECS}
    elif method == "tools/call":
        params = msg.get("params", {})
        name, args = params.get("name"), params.get("arguments") or {}
        try:
            if name not in {s["name"] for s in SPECS}:
                raise screen.ScreenError(f"Unknown tool {name}")
            if name == "screenshot":
                with tools._turn():
                    tools._front(name)
                    result = {"content": [{"type": "image", "mimeType": "image/png", "data": screen.screenshot_png()}]}
            else:
                text = tools.call(name, args)
                new = (tell(tools.socket, {"do": "updates"}, 3) or {}).get("said") or []
                if new:
                    text += f"\n\n{UPDATE}\n" + "\n".join(new)
                result = {"content": [{"type": "text", "text": text}]}
        except Exception as e:  # (whatever it is: if this ended, the agent would be left without tools)
            said = str(e) if isinstance(e, (screen.ScreenError, TypeError, ValueError)) else f"{type(e).__name__}: {e}"
            result = {"content": [{"type": "text", "text": f"Error: {said}"}], "isError": True}
    elif method == "ping":
        result = {}
    else:
        return {"jsonrpc": "2.0", "id": mid, "error": {"code": -32601, "message": "Method not found"}}
    return {"jsonrpc": "2.0", "id": mid, "result": result}


def main() -> None:
    tools = Tools()
    for line in sys.stdin:
        try:
            reply = handle(tools, json.loads(line))
        except json.JSONDecodeError:
            continue
        if reply:
            print(json.dumps(reply), flush=True)


if __name__ == "__main__":
    main()
