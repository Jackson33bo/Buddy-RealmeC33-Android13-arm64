from __future__ import annotations

import shlex
import shutil
import subprocess
from dataclasses import dataclass


class ActionError(RuntimeError):
    pass


@dataclass
class ActionResult:
    ok: bool
    message: str


def open_url(url: str) -> ActionResult:
    url = (url or "").strip()
    if not (url.startswith("http://") or url.startswith("https://")):
        raise ActionError("Only http:// and https:// URLs are allowed.")
    opener = shutil.which("xdg-open") or shutil.which("gio")
    if not opener:
        raise ActionError("No xdg-open/gio found to open URLs.")
    cmd = ["xdg-open", url] if opener.endswith("xdg-open") else ["gio", "open", url]
    proc = subprocess.run(cmd, capture_output=True, text=True)
    if proc.returncode != 0:
        raise ActionError((proc.stderr or proc.stdout or "Failed to open URL").strip()[:400])
    return ActionResult(ok=True, message=f"Opened URL: {url}")


def open_app(command: str) -> ActionResult:
    command = (command or "").strip()
    if not command:
        raise ActionError("Empty command.")
    # Run via shell to allow desktop commands like `firefox --new-tab ...` as configured by user.
    proc = subprocess.Popen(command, shell=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    return ActionResult(ok=True, message=f"Launched app/process (pid {proc.pid}): {command}")


def run_command(command: str, timeout: int = 30) -> ActionResult:
    command = (command or "").strip()
    if not command:
        raise ActionError("Empty command.")
    proc = subprocess.run(command, shell=True, capture_output=True, text=True, timeout=timeout)
    out = (proc.stdout or "") + (("\n" + proc.stderr) if proc.stderr else "")
    out = out.strip()
    if len(out) > 4000:
        out = out[:4000] + "\n... (truncated)"
    if proc.returncode != 0:
        raise ActionError(f"Command exited with {proc.returncode}. Output:\n{out}")
    return ActionResult(ok=True, message=out or "(command completed with no output)")
