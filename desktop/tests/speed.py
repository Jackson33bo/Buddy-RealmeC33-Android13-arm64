"""Where the seconds of an order go, with OpenCode's real free models: run on a desktop that has Vexa (tests/film.sh, WHAT=speed.py).
Usage: speed.py [model[@variant]…]. Without models it lists them."""
import json
import os
import subprocess
import sys
import time

from buddy_desktop.agent import install, runner

ORDERS = ["Abre la calculadora y calcula 1234 por 5", "¿Qué número sale en la calculadora?"]
exe = install.install("opencode", lambda t: None)
if len(sys.argv) < 2:
    print(subprocess.run([exe, "models", "opencode", "--verbose"], capture_output=True, text=True).stdout[:30000])
    sys.exit()
hear, command = runner._hear, runner._command
for which in sys.argv[1:]:
    model, _, variant = which.partition("@")
    session = ""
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

        def varied(*args):
            cmd, env = command(*args)
            return (cmd[:-2] + ["--variant", variant] + cmd[-2:] if variant else cmd), env
        runner._hear, runner._command = timed, varied
        job = runner.Job(model=model, session=session, timeout=150)
        try:
            said = runner.run_order(order, job)
        except Exception as e:
            said = repr(e)
        session = job.session
        print(f"== {which} | {order} | {time.time() - start:.1f}s | {said[:200]}", *seen, sep="\n", flush=True)
