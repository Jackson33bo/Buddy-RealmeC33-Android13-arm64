"""python3 -m buddy_desktop.agent [-m provider/model] "abre Firefox y busca el tiempo" """
from __future__ import annotations

import argparse

from .runner import run_order


def main() -> None:
    p = argparse.ArgumentParser(prog="buddy", description="Dale una orden a Buddy")
    p.add_argument("-m", "--model", default="", help="modelo de OpenCode (proveedor/modelo)")
    p.add_argument("order", nargs="+", help="lo que quieres que haga")
    a = p.parse_args()
    print(run_order(" ".join(a.order), a.model))


if __name__ == "__main__":
    main()
