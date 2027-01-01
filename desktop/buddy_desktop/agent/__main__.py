"""python3 -m buddy_desktop.agent [-m provider/model] "abre Firefox y busca el tiempo" """
from __future__ import annotations

import argparse
import sys
import threading

from . import install
from .memory import Memory
from .runner import ENGINES, Job, Stopped, run_order


def main() -> None:
    if sys.argv[1:2] == ["instalar"]:
        sys.exit(install.main())
    p = argparse.ArgumentParser(prog="vexa", description="Dale una orden a Vexa")
    p.add_argument("-e", "--engine", choices=[e for e in ENGINES if e != "api"], default="opencode", help="qué agente la hace")
    p.add_argument("-m", "--model", default="", help="modelo del agente")
    p.add_argument("-i", "--insist", action="store_true", help="sigue hasta terminarla")
    p.add_argument("--memory", action="store_true", help="ver lo que Vexa recuerda")
    p.add_argument("--forget-all", action="store_true", help="borrar toda la memoria")
    p.add_argument("order", nargs="*", help="lo que quieres que haga")
    a = p.parse_args()
    if a.memory:
        print(Memory().show())
    elif a.forget_all:
        Memory().clear()
        print("Memoria borrada.")
    elif not a.order:
        p.error("di qué quieres que haga")
    else:
        job, said = Job(engine=a.engine, model=a.model, insistent=a.insist), []

        def work() -> None:
            try:
                said.append(run_order(" ".join(a.order), job))
            except Stopped:
                said.append("Parado.")

        t = threading.Thread(target=work, daemon=True)
        t.start()
        try:
            while t.is_alive():
                t.join(0.5)
        except KeyboardInterrupt:
            job.stop()
            t.join(5)
        print(said[0] if said else "Parado.")


if __name__ == "__main__":
    main()
