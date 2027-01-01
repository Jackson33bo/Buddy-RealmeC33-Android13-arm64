"""Vexa on a real (virtual) desktop, with a stand-in model: what it writes, asks, stops and hears. Run by desktop.sh."""
import base64
import sqlite3
import subprocess
import sys
import time
from pathlib import Path

from buddy_desktop.agent import screen
from buddy_desktop.core.config import HISTORY_DB

OUT = Path(sys.argv[1])
failures = 0


def check(ok, what):
    global failures
    failures += not ok
    print(("ok   " if ok else "FAIL ") + what, flush=True)
    try:
        (OUT / f"{what[:40].replace(' ', '-').replace('/', '')}.png").write_bytes(base64.b64decode(screen.screenshot_png()))
    except (screen.ScreenError, OSError) as e:
        print(f"(no picture: {e})")


def said():
    with sqlite3.connect(HISTORY_DB) as c:
        return c.execute("SELECT role, content FROM messages ORDER BY created_at").fetchall()


def order(text):
    """Starts it; gives back how many messages there were."""
    n = len(said())
    subprocess.run([sys.executable, "-m", "buddy_desktop", text], capture_output=True, timeout=20)
    return n + 1


def reply(n, seconds=40):
    end = time.time() + seconds
    while time.time() < end:
        got = said()
        if len(got) > n and got[-1][0] != "user":
            return got[-1][1]
        time.sleep(0.3)
    return f"(nothing in {seconds} s)"


def shown(title, seconds=15):
    end = time.time() + seconds
    while time.time() < end:
        if title in screen.active_window()[1]:
            return True
        time.sleep(0.2)
    return False


def press(words, window="Vexa pregunta"):
    """On Vexa's card, or the window in front."""
    time.sleep(0.5)
    if window:
        if screen.gnome.wayland():
            for i in [i for i, _, t in screen.windows() if window in t][:1]:
                screen.gnome.call("Activate", "t", i)
        else:
            subprocess.run(["wmctrl", "-a", window])
    time.sleep(0.3)
    e = screen.find(screen.read_elements(), words)
    screen.click(e.x + e.w // 2, e.y + e.h // 2)


def editor_text():
    return " ".join(e.name for e in screen.read_elements() if e.editable)


time.sleep(1)
check(reply(order("haz la lista de la compra")) == "Listo.", "it opens the editor and writes")
check("pan y leche" in editor_text(), "the words are in the editor, in front")
check(reply(order("haz la lista de la compra")) == "Listo.", "again with the editor open")
check(reply(order("busca los botones")) == "Listo.", "it clicks by name in the right place")
check(reply(order("calcula algo")) == "Listo.", "it calculates")
check("isn't on the screen" in reply(order("falla por favor")), "it says what it didn't find")
n = order("pide permiso")
check(shown("Vexa pregunta") or shown("Vexa asks", 1), "the card shows")
press("Permitir")
check(reply(n) == "APPROVED", "allowed")
n = order("pide permiso")
shown("Vexa pregunta")
press("No")
check(reply(n).startswith("DENIED"), "denied")
n = order("pregunta algo")
shown("Vexa pregunta")
press("Azul")
check(reply(n).endswith("Azul"), "a question and its answer")
check("abiert" in reply(order("Vexa, abre la app Text Editor, por favor".replace(", por favor", " por favor")), 10), "opened without any AI")
n = order("pide permiso")
shown("Vexa pregunta")
subprocess.run([sys.executable, "-m", "buddy_desktop", "pregunta algo"], capture_output=True, timeout=20)
press("Permitir")
time.sleep(0.5)
check("VEXA_USER_UPDATE" in reply(n + 1, 20), "what is said while it works reaches it")
n = order("pide permiso")
shown("Vexa pregunta")
screen.press("Escape")
check(reply(n).startswith("DENIED"), "Escape is a no")
n = order("pide permiso")
shown("Vexa pregunta")
screen.click(1164, 140)  # the red button next to the bubble
check(reply(n, 15) == "Parado.", "the bubble's button stops it")
check(screen.active_window()[1] != "Vexa pregunta", "and its card goes")
subprocess.run([sys.executable, "-m", "buddy_desktop"], capture_output=True, timeout=20)
time.sleep(1)
press("Ajustes", "")
time.sleep(1)
for _ in range(6):  # down to what was out of sight
    names = [e.name for e in screen.read_elements()]
    if any("al encender" in n for n in names):
        break
    screen.scroll("down", 5)
    time.sleep(0.6)
press("Abrir Vexa al encender", "")
time.sleep(0.5)
check(_ > 0 and (Path.home() / ".config/autostart/vexa.desktop").exists(), "a setting further down the list")
if failures:
    print(said()[-9:])
print(f"failures={failures}")
sys.exit(bool(failures))
