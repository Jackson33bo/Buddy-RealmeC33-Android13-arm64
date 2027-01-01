"""Where the seconds of an order go, with OpenCode's real free models: run on a desktop that has Vexa (tests/film.sh, WHAT=speed.py).
Usage: speed.py [model[@variant]…]. Without models it lists them."""
import json
import os
import subprocess
import sys
import time

from buddy_desktop.agent import install, runner, screen
from buddy_desktop.agent.warm import Warm

ORDERS = ["Abre la calculadora, calcula 1234 por 5 y escribe el resultado en el editor de texto",
          "Borra lo que hay escrito en el editor y pon: Hola Ana, llego a las 8",
          "¿Cuál es la capital de Francia?",
          "En la calculadora divide 144 entre 12 y dime el resultado"]
exe = install.install("opencode", lambda t: None)
if len(sys.argv) < 2:
    print(subprocess.run([exe, "models", "opencode", "--verbose"], capture_output=True, text=True).stdout[:30000])
    sys.exit()
hear = runner._hear
for which in sys.argv[1:]:
    session, warm = "", Warm()
    if not os.environ.get("COLD"):
        runner.get_ready(runner.Job(model=which, warm=warm))
        time.sleep(3)
    for order in ORDERS:
        start, seen = time.time(), []

        def timed(engine, event):
            part = event.get("part") or {}
            note = event.get("type", "")
            if note == "tool_use":
                state = part.get("state", {})
                t = state.get("time", {})
                note += f" {part.get('tool')} {(t.get('end', 0) - t.get('start', 0)) / 1000:.1f}s {json.dumps(state.get('input'), ensure_ascii=False)[:160]}"
            if note == "step_finish":
                note += " " + json.dumps(part.get("tokens"))
            if note == "text":
                note += " " + str(part.get("text"))[:120]
            seen.append(f"{time.time() - start:6.1f}  {note}")
            return hear(engine, event)
        runner._hear = timed
        job = runner.Job(model=which, session=session, timeout=120, warm=None if os.environ.get("COLD") else warm)
        try:
            said = runner.run_order(order, job)
        except Exception as e:
            said = repr(e)
        session = job.session
        took = time.time() - start
        try:  # what is really there, whatever it says
            left = [e.name for e in screen.read_elements() if e.editable]
        except screen.ScreenError as e:
            left = [str(e)]
        print(f"== {which} | {order} | {took:.1f}s | {said[:200]!r} | {str(left)[:200]}", *seen, sep="\n", flush=True)
    warm.close()
