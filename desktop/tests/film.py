"""Writes the order in Vexa's window as a person would and waits for the answer, allowing what Vexa asks. Run by film.sh."""
import json
import os
import sqlite3
import subprocess
import sys
import time

from buddy_desktop.agent import screen
from buddy_desktop.core.config import HISTORY_DB


def said():
    if not HISTORY_DB.exists():
        return []
    with sqlite3.connect(HISTORY_DB) as c:
        return [{"k": {"user": "USER", "assistant": "BUDDY"}.get(r, "ERROR"), "t": t}
                for r, t in c.execute("SELECT role, content FROM messages ORDER BY created_at")]


def press(name, seconds=5):
    end = time.time() + seconds
    while True:
        try:
            e = screen.find(screen.read_elements(), name)
            if not e.off:
                return screen.click(e.x + e.w // 2, e.y + e.h // 2)
        except screen.ScreenError:
            pass
        if time.time() > end:
            sys.exit(f"{name} is not there")
        time.sleep(0.5)


time.sleep(2)  # the first screen, as a new user
press("Descargar OpenCode")
press("Empezar", 90)
time.sleep(1)
subprocess.run(["xdotool", "type", "--delay", "45", "--", os.environ["ORDER"]])
time.sleep(1)
subprocess.run(["xdotool", "key", "Return"])
end, got = time.time() + 480, []
while time.time() < end:
    time.sleep(1)
    got = said()
    if got and got[-1]["k"] != "USER":
        break
    if screen.active_window()[1] == "Vexa pregunta":
        time.sleep(2)  # (so it can be read)
        try:
            e = screen.find(screen.read_elements(), "Permitir")
            screen.click(e.x + e.w // 2, e.y + e.h // 2)
        except screen.ScreenError as problem:
            print(problem)
with open(os.environ["OUT"] + "/chat.json", "w", encoding="utf-8") as f:
    json.dump({"messages": got}, f, ensure_ascii=False)
sys.exit(not got or got[-1]["k"] != "BUDDY")
