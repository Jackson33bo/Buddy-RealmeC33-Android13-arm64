"""python3 -m buddy_desktop.agent [-m provider/model] "abre Firefox y busca el tiempo" """
from __future__ import annotations

import argparse

from .memory import Memory
from .runner import run_order


def main() -> None:
    p = argparse.ArgumentParser(prog="buddy", description="Dale una orden a Buddy")
    p.add_argument("-m", "--model", default="", help="modelo de OpenCode (proveedor/modelo)")
    p.add_argument("--memory", action="store_true", help="ver lo que Buddy recuerda")
    p.add_argument("--forget-all", action="store_true", help="borrar toda la memoria")
    p.add_argument("order", nargs="*", help="lo que quieres que haga")
    a = p.parse_args()
    if a.forget_all:
        Memory().clear()
        print("Memoria borrada.")
        return
    if a.memory:
        print(Memory().show())
        return
    if not a.order:
        p.error("falta la orden")
    print(run_order(" ".join(a.order), a.model))


if __name__ == "__main__":
    main()
