"""Orders for later: once, or again and again. Vexa's window does them while it is open."""
from __future__ import annotations

import fcntl
import json
import os
import time
import uuid
from contextlib import contextmanager
from datetime import datetime, timedelta

from .config import DATA_DIR
from .words import tr

FILE = DATA_DIR / "tasks.json"
REPEATS = {"once": ("una vez", "once"), "hour": ("cada hora", "every hour"), "day": ("cada día", "every day"),
           "weekdays": ("de lunes a viernes", "Monday to Friday"), "week": ("cada semana", "every week")}
LATE = 3600  # a task missed by more than this (the computer was off) is not done: it waits for the next time
MOST = 50


@contextmanager
def _open():
    """The tasks, kept again when they are changed. The window and the tools are two programs."""
    FILE.parent.mkdir(parents=True, exist_ok=True)
    with open(FILE.with_suffix(".lock"), "w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        try:
            tasks = json.loads(FILE.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            tasks = []
        before = json.dumps(tasks)
        yield tasks
        if json.dumps(tasks) != before:
            part = FILE.with_suffix(".part")
            part.write_text(json.dumps(tasks, ensure_ascii=False, indent=1), encoding="utf-8")
            os.chmod(part, 0o600)
            part.replace(FILE)


def every() -> list[dict]:
    with _open() as tasks:
        return sorted(tasks, key=lambda t: t["at"])


def add(order: str, when: str, repeat: str = "once", now: float | None = None) -> dict:
    """when: "2027-01-31 08:00" or "08:00" (the next time it is that hour), in this computer's time."""
    now = time.time() if now is None else now
    order, when = order.strip(), when.strip().replace("T", " ")[:16]
    if not order:
        raise ValueError("The task has no order")
    if repeat not in REPEATS:
        raise ValueError("repeat is one of: " + ", ".join(REPEATS))
    try:
        if len(when) <= 5:
            hour = datetime.strptime(when, "%H:%M")
            at = datetime.fromtimestamp(now).replace(hour=hour.hour, minute=hour.minute, second=0, microsecond=0)
            if at.timestamp() <= now:
                at += timedelta(days=1)
        else:
            at = datetime.strptime(when, "%Y-%m-%d %H:%M")
    except ValueError:
        raise ValueError('when is "YYYY-MM-DD HH:MM" or "HH:MM"')
    if repeat == "weekdays" and at.weekday() > 4:
        at = _next(at, repeat)
    if at.timestamp() <= now:
        if repeat == "once":
            raise ValueError(f"{when} is already past; now it is {datetime.fromtimestamp(now):%Y-%m-%d %H:%M}")
        while at.timestamp() <= now:
            at = _next(at, repeat)
    task = {"id": uuid.uuid4().hex[:6], "order": order, "at": at.timestamp(), "repeat": repeat}
    with _open() as tasks:
        if len(tasks) >= MOST:
            raise ValueError("Too many tasks: delete some first")
        tasks.append(task)
    return task


def _next(at: datetime, repeat: str) -> datetime:
    if repeat == "hour":
        return at + timedelta(hours=1)
    at += timedelta(days=7 if repeat == "week" else 1)
    while repeat == "weekdays" and at.weekday() > 4:
        at += timedelta(days=1)
    return at


def remove(task_id: str) -> bool:
    with _open() as tasks:
        kept = [t for t in tasks if t["id"] != task_id]
        gone = len(kept) < len(tasks)
        tasks[:] = kept
    return gone


def due(now: float | None = None) -> tuple[list[dict], list[dict]]:
    """Those whose time has come, and those missed while Vexa was closed; each is moved to its next time, or goes."""
    now = time.time() if now is None else now
    do, missed = [], []
    with _open() as tasks:
        for t in list(tasks):
            if t["at"] > now:
                continue
            (do if now - t["at"] <= LATE else missed).append(dict(t))
            if t["repeat"] == "once":
                tasks.remove(t)
                continue
            at = datetime.fromtimestamp(t["at"])
            while at.timestamp() <= now:
                at = _next(at, t["repeat"])
            t["at"] = at.timestamp()
    return do, missed


def line(t: dict) -> str:
    at = datetime.fromtimestamp(t["at"])
    return f"{at:%d/%m/%Y %H:%M}" + ("" if t["repeat"] == "once" else ", " + tr(*REPEATS[t["repeat"]]))
