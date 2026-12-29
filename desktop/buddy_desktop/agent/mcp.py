"""MCP server (stdio) with Buddy's tools. Run by the agent: python3 -m buddy_desktop.agent.mcp"""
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

from . import safety, screen

MAX_ACTIONS = 60
MAX_AGENTS = 4
STEP_TOOLS = ("open_app", "click", "type_text", "press", "scroll", "wait")
# the tools that look at or touch the screen: with several agents, one at a time, each in its own window
SCREEN_TOOLS = ("read_screen", "screenshot", "click", "type_text", "press", "scroll", "open_app", "do_steps")


def ask(question: str) -> bool:
    """A yes/no window on the user's screen; no window, no yes."""
    if not shutil.which("zenity"):
        return False
    before = screen.active_window()
    p = subprocess.run(["zenity", "--question", "--no-markup", "--title=Buddy", "--timeout=120",
                        "--default-cancel", "--width=420", "--text=" + question], capture_output=True)
    if p.returncode == 0:
        # the focus goes back to the app before acting; if it can't, nothing is done
        time.sleep(0.5)
        return screen.active_window()[2] == before[2]
    return False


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
        self.elements: list[screen.Element] = []
        self.actions = 0

    def _act(self) -> None:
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
        self.label = ""
        ok, text = False, ""
        try:
            with self._turn() if name in SCREEN_TOOLS else nullcontext():
                if name in SCREEN_TOOLS and name != "do_steps":  # it does it step by step
                    self._front(name)
                text = getattr(self, name)(**args)
            ok = not text.startswith(("DENIED", "Not typed", "Give element", "Stopped"))
            return text
        except Exception as e:
            text = str(e)
            raise
        finally:
            if name != "do_steps":  # its steps were written one by one
                self._log(name, args, ok, text)

    def _log(self, name: str, args: dict, ok: bool, text: str) -> None:
        if not self.log_file or name not in STEP_TOOLS:
            return
        line = {"tool": name, "args": args, "ok": ok, "label": self.label, "error": "" if ok else text[:160]}
        with open(self.log_file, "a", encoding="utf-8") as f:
            f.write(json.dumps(line, ensure_ascii=False) + "\n")

    def do_steps(self, steps: list) -> str:
        """Several steps in one go; click finds the element by its name. Stops at the first that can't be done."""
        done = []
        for number, step in enumerate(steps[:12], 1):
            args = dict(step)
            name = args.pop("tool", "")
            self.label = ""
            try:
                if name not in STEP_TOOLS:
                    raise screen.ScreenError(f"Unknown step {name!r}")
                if "{value}" in str(args.get("text", "")) and name == "type_text":
                    raise screen.ScreenError("Fill in {value} with the real text")
                if name == "click":
                    self.elements = screen.read_elements()
                    named = [e for e in self.elements if safety.plain(e.name) == safety.plain(args.get("name", ""))]
                    if len(named) != 1:
                        raise screen.ScreenError(f"{len(named)} elements called {args.get('name')!r}")
                    args = {"element": named[0].id, "double": bool(args.get("double"))}
                self._front(name)
                text = getattr(self, name)(**args)
                ok = not text.startswith(("DENIED", "Not typed", "Give element"))
            except (screen.ScreenError, TypeError, ValueError) as e:
                ok, text = False, str(e)
            self._log(name, args, ok, text)
            done.append(f"{number}. {name}: {text}")
            if not ok:
                done.append("Stopped here. Go on step by step from read_screen.")
                break
        return "\n".join(done)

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
        app, title, _ = screen.active_window()
        self.elements = screen.read_elements()
        lines = [f"Window in front: {app} — {title}"]
        lines += [e.line() for e in self.elements]
        if not self.elements:
            lines.append("(This app shows no elements to accessibility: use screenshot and click by x,y.)")
        return "\n".join(lines)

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
        if safety.risky_label(label) and not self.confirm(f"Buddy quiere pulsar «{label}».\n¿Lo permites?"):
            return "DENIED: the user did not allow that click. Do not try another way."
        if self.agents and not screen.inside(self.window, x, y):
            raise screen.ScreenError("That point is outside your window.")
        self.label = label
        screen.click(x, y, 3 if right else 1, double)
        time.sleep(0.4)
        return f"Clicked ({x},{y}) {label!r}."

    def type_text(self, text: str, element: int = 0, submit: bool = False) -> str:
        self._act()
        if element:
            e = self._element(element)
            if e.password:
                return "Not typed: that is a password field. Ask the user to type it."
            screen.click(e.x + e.w // 2, e.y + e.h // 2)
            time.sleep(0.2)
        if any(e.password and e.focused for e in screen.read_elements()):
            return "Not typed: a password field has the focus. Ask the user to type it."
        app = screen.active_window()[0]
        enter = submit or "\n" in text or "\r" in text
        if (safety.is_terminal(app) or enter and safety.enter_needs_yes(app)) and not self.confirm(
                f"Buddy quiere escribir en {app}:\n\n{text[:600]}\n\n{'y pulsar Intro. ' if enter else ''}¿Lo permites?"):
            return "DENIED: the user did not allow it. Do not try another way."
        screen.type_text(text)
        if submit:
            screen.press("enter")
        return "Typed." + (" Pressed Enter." if submit else "")

    def press(self, keys: str) -> str:
        self._act()
        app = screen.active_window()[0]
        if safety.key_needs_yes(keys, app) and not self.confirm(
                f"Buddy quiere pulsar {keys} en {app}.\n¿Lo permites?"):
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
        opened = screen.open_app(name)
        if self.agents:
            window = screen.wait_new_window(before)
            if not window:
                return f"Opened {opened}, but no new window came up: it may belong to another agent. Stop and say so."
            self.window = window
            screen.place(window, self.slot - 1, self.agents)
        return f"Opened {opened}. Call read_screen."

    def list_apps(self) -> str:
        return "\n".join(sorted(screen.apps()))

    def wait(self, seconds: float = 1) -> str:
        time.sleep(max(0, min(seconds, 15)))
        return "Waited."


def _tool(tool_name, description, required=(), /, **props):
    types = {int: {"type": "integer"}, str: {"type": "string"}, bool: {"type": "boolean"}, float: {"type": "number"}}
    return {"name": tool_name, "description": description, "inputSchema": {
        "type": "object", "properties": {k: v if isinstance(v, dict) else types[v] for k, v in props.items()},
        "required": list(required)}}


SPECS = [
    _tool("read_screen", "The window in front: its elements by number, with their centre (x,y)."),
    _tool("screenshot", "A picture of the whole screen; its pixels are the x,y of click."),
    _tool("click", "Click an element (its number from read_screen) or a point x,y. double, right: optional.",
          element=int, x=int, y=int, double=bool, right=bool),
    _tool("type_text", "Type into the focused field, or click element first. submit presses Enter.", ["text"],
          text=str, element=int, submit=bool),
    _tool("press", "Press a key or combination: enter, escape, tab, ctrl+l, alt+F4, super.", ["keys"], keys=str),
    _tool("scroll", "Scroll where the pointer is: up, down, left or right.", ["direction"], direction=str, amount=int),
    _tool("open_app", "Open an installed app by its name.", ["name"], name=str),
    _tool("list_apps", "The installed apps."),
    _tool("wait", "Wait some seconds (up to 15), for something to load.", seconds=float),
    _tool("do_steps", "Several steps at once: [{\"tool\": \"open_app\", \"name\": ...}, {\"tool\": \"click\", "
          "\"name\": element name}, {\"tool\": \"type_text\", \"text\": ...}, {\"tool\": \"press\", \"keys\": ...}].",
          ["steps"], steps={"type": "array", "items": {"type": "object"}}),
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
                result = {"content": [{"type": "text", "text": tools.call(name, args)}]}
        except (screen.ScreenError, TypeError, ValueError) as e:
            result = {"content": [{"type": "text", "text": f"Error: {e}"}], "isError": True}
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
