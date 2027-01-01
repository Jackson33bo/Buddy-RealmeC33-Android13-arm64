"""OpenCode kept running while Vexa is in use: starting it for every order takes some three seconds. It is its own server, on this
computer only and with a password of its own; it goes after a while without orders, as it takes half a gigabyte."""
from __future__ import annotations

import base64
import json
import os
import queue
import secrets
import shutil
import signal
import subprocess
import tempfile
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path
from typing import Callable, Iterator

REST = 600  # seconds without orders until it is let go
NEEDS = 1500  # MB free, or else it is started for each order as before


class Gone(RuntimeError):
    """It could not be used: the order can still be done the other way, as nothing of it was done."""


def room() -> bool:
    try:
        with open("/proc/meminfo", encoding="ascii") as f:
            return next(int(line.split()[1]) for line in f if line.startswith("MemAvailable")) > NEEDS * 1024
    except (OSError, StopIteration, ValueError):
        return False


class Warm:
    def __init__(self) -> None:
        self.dir = Path(tempfile.mkdtemp(prefix="vexa-"))
        self.key = ""
        self.url = ""
        self.password = ""
        self.used = time.monotonic()
        self._p: subprocess.Popen | None = None
        self._one = threading.Lock()
        self._direct = urllib.request.build_opener(urllib.request.ProxyHandler({}))  # (never through the user's proxy)

    def alive(self) -> bool:
        return bool(self._p and self._p.poll() is None and self.url)

    def start(self, exe: str, env: dict, where: Path) -> None:
        """Ready for an order with these settings. Raises Gone."""
        key = json.dumps([exe, env.get("OPENCODE_CONFIG_CONTENT"), str(where)])
        with self._one:
            self.used = time.monotonic()
            if self.alive() and key == self.key and self._linked():
                return
            self._end()
            if not room():
                raise Gone("memory")
            self.password = secrets.token_urlsafe(24)
            # (the shell ends it if Vexa disappears without saying so: what it reads from closes)
            self._p = p = subprocess.Popen(["/bin/sh", "-c", '"$@" </dev/null & p=$!; read _; kill $p', "vexa", exe, "serve", "--hostname",
                                            "127.0.0.1", "--port", "0"], cwd=where, env={**env, "OPENCODE_SERVER_PASSWORD": self.password},
                                           stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                                           encoding="utf-8", errors="replace", start_new_session=True)
            said: queue.Queue = queue.Queue()

            def listen() -> None:
                for line in p.stdout:
                    if "listening on http://127.0.0.1:" in line:
                        said.put(line.split()[-1])
                said.put("")
            threading.Thread(target=listen, daemon=True).start()
            try:
                self.url = said.get(timeout=25)
            except queue.Empty:
                self.url = ""
            if not self.url:
                self._end()
                raise Gone("start")
            if not self._linked():  # (this also starts Vexa's tools now, not with the first order)
                self._end()
                raise Gone("tools")
            self.key = key
            try:
                self.ask("/config/providers")  # (the same for the models)
            except (OSError, ValueError):
                pass

    def _linked(self) -> bool:
        """Whether it has Vexa's tools. Once it loses them it never looks for them again."""
        try:
            return self.ask("/mcp")["buddy"]["status"] == "connected"
        except (OSError, ValueError, KeyError, TypeError):
            return False

    def _end(self) -> None:
        p, self._p, self.url, self.key = self._p, None, "", ""
        if p:
            try:
                os.killpg(p.pid, signal.SIGTERM)
                p.wait(3)
            except (ProcessLookupError, PermissionError):
                pass
            except subprocess.TimeoutExpired:
                os.killpg(p.pid, signal.SIGKILL)
                p.wait()

    def stop(self) -> None:
        with self._one:
            self._end()

    def close(self) -> None:
        self.stop()
        shutil.rmtree(self.dir, ignore_errors=True)

    def rest(self) -> None:
        if self._p and time.monotonic() - self.used > REST:
            self.stop()

    def _open(self, path: str, body: dict | None = None, timeout: float = 30):
        key = base64.b64encode(f"opencode:{self.password}".encode()).decode()
        return self._direct.open(urllib.request.Request(self.url + path, data=None if body is None else json.dumps(body).encode(),
                                                        headers={"Content-Type": "application/json", "Authorization": "Basic " + key}), timeout=timeout)

    def ask(self, path: str, body: dict | None = None):
        with self._open(path, body) as r:
            data = r.read()
            return json.loads(data) if data else None

    def turn(self, order: str, model: str, variant: str, session: str, stopped: threading.Event, seconds: float, mute: float = 120) -> Iterator[dict]:
        """One turn: what happens, as `opencode run --format json` tells it. Raises Gone only before the order is given."""
        events: queue.Queue = queue.Queue()
        try:
            stream = self._open("/event", timeout=60)  # (it beats every ten seconds)
            provider, _, name = model.partition("/")
            order_ = {"model": {"providerID": provider, "modelID": name}, "parts": [{"type": "text", "text": order}]}
            if variant:
                order_["variant"] = variant
            if session:
                try:
                    self.ask(f"/session/{session}")
                except urllib.error.HTTPError:
                    session = ""
            session = session or self.ask("/session", {"title": "Vexa"})["id"]
        except (OSError, ValueError, KeyError, TypeError) as e:
            raise Gone(str(e)) from e

        def listen() -> None:
            try:
                for line in stream:
                    if done.is_set():
                        break
                    if line.startswith(b"data:"):
                        events.put(json.loads(line[5:]))
            except (OSError, ValueError, AttributeError):
                pass
            events.put(None)
            stream.close()  # (here: from the other thread it would wait for the next beat)
        done = threading.Event()
        threading.Thread(target=listen, daemon=True).start()
        began, busy, heard, trouble, over = time.monotonic(), False, False, "", False
        try:
            try:
                self.ask(f"/session/{session}/prompt_async", order_)
            except urllib.error.HTTPError as e:
                yield {"type": "error", "sessionID": session, "error": {"data": {"message": e.read().decode(errors="replace")[:300]}}}
                return
            while True:
                self.used = now = time.monotonic()
                if stopped.is_set():
                    return
                if now - began > seconds or not heard and now - began > mute:
                    yield {"type": "error", "sessionID": session, "error": {"data": {"message": trouble}}, "late": "time" if heard else "mute"}
                    return
                try:
                    e = events.get(timeout=0.2)
                except queue.Empty:
                    continue
                if e is None:
                    over = True
                    yield {"type": "error", "sessionID": session, "error": {"data": {"message": "OpenCode se ha cerrado"}}}
                    return
                p = e.get("properties") or {}
                if e.get("type") in ("permission.asked", "permission.v2.asked") and p.get("id"):  # only Vexa's tools are allowed
                    self.ask(f"/permission/{p['id']}/reply", {"reply": "reject"})
                if p.get("sessionID") != session:
                    continue
                part = p.get("part") or {}
                kind, state = part.get("type"), part.get("state") or {}
                if e["type"] == "session.status":
                    status = p.get("status") or {}
                    if status.get("type") == "busy":
                        busy = True
                    elif status.get("type") == "retry":
                        trouble = str(status.get("message") or trouble)
                    elif status.get("type") == "idle" and busy:
                        over = True
                        return
                elif e["type"] == "session.error":
                    yield {"type": "error", "sessionID": session, "error": p.get("error") or {}}
                elif e["type"] == "message.part.updated":
                    told = {"step-start": "step_start", "step-finish": "step_finish"}.get(kind, "")
                    if kind == "tool" and state.get("status") in ("completed", "error"):
                        told = "tool_use"
                    if kind == "text" and (part.get("time") or {}).get("end"):
                        told = "text"
                    if told:
                        heard = True
                        yield {"type": told, "sessionID": session, "part": part}
        finally:
            if not over:  # stopped or late: it doesn't go on by itself
                try:
                    self.ask(f"/session/{session}/abort", {})
                except OSError:
                    self.stop()
            done.set()


def soon(work: Callable[[], None]) -> None:
    threading.Thread(target=work, daemon=True).start()
