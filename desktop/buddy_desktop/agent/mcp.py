"""MCP server (stdio) with Buddy's tools. Run by the agent: python3 -m buddy_desktop.agent.mcp"""
from __future__ import annotations

import json
import shutil
import subprocess
import sys
import time

from . import safety, screen

MAX_ACTIONS = 60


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
    def __init__(self, confirm=ask):
        self.confirm = confirm
        self.elements: list[screen.Element] = []
        self.actions = 0

    def _act(self) -> None:
        self.actions += 1
        if self.actions > MAX_ACTIONS:
            raise screen.ScreenError(f"Stopped: {MAX_ACTIONS} actions in one order. Tell the user what is left.")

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
        return f"Opened {screen.open_app(name)}. Call read_screen."

    def list_apps(self) -> str:
        return "\n".join(sorted(screen.apps()))

    def wait(self, seconds: float = 1) -> str:
        time.sleep(max(0, min(seconds, 15)))
        return "Waited."


def _tool(tool_name, description, required=(), /, **props):
    types = {int: "integer", str: "string", bool: "boolean", float: "number"}
    return {"name": tool_name, "description": description, "inputSchema": {
        "type": "object", "properties": {k: {"type": types[v]} for k, v in props.items()},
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
                result = {"content": [{"type": "image", "mimeType": "image/png", "data": screen.screenshot_png()}]}
            else:
                result = {"content": [{"type": "text", "text": getattr(tools, name)(**args)}]}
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
