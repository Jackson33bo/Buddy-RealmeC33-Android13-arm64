"""Between Vexa's window and the tools, which run in the agent's own process: the cards (permission, questions), what is
being done, and where the mouse is about to go, over a socket only the user can open. Plain Python (tests/)."""
from __future__ import annotations

import json
import os
import socket
import threading
from pathlib import Path
from typing import Callable

WAIT = 300  # seconds a card waits for the user


class Bridge:
    """The window's side. handle(message) answers each message; it runs in a thread of its own."""

    def __init__(self, path: Path, handle: Callable[[dict], dict]):
        self.path, self.handle = path, handle
        path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
        path.unlink(missing_ok=True)
        self.server = socket.socket(socket.AF_UNIX)
        self.server.bind(str(path))
        os.chmod(path, 0o600)
        self.server.listen(8)
        threading.Thread(target=self._serve, daemon=True).start()

    def _serve(self) -> None:
        while True:
            try:
                conn, _ = self.server.accept()
            except OSError:
                return
            threading.Thread(target=self._one, args=(conn,), daemon=True).start()

    def _one(self, conn: socket.socket) -> None:
        with conn:
            try:
                reply = self.handle(json.loads(conn.makefile("r", encoding="utf-8").readline()))
                conn.sendall((json.dumps(reply or {}) + "\n").encode())
            except (OSError, ValueError):
                pass

    def close(self) -> None:
        self.server.close()
        self.path.unlink(missing_ok=True)


def tell(path: str, message: dict, wait: float = WAIT) -> dict | None:
    """The tools' side: the window's answer, or None when there is no window."""
    if not path:
        return None
    try:
        with socket.socket(socket.AF_UNIX) as s:
            s.settimeout(wait)
            s.connect(path)
            s.sendall((json.dumps(message, ensure_ascii=False) + "\n").encode())
            return json.loads(s.makefile("r", encoding="utf-8").readline())
    except (OSError, ValueError):
        return None
