from __future__ import annotations

import shlex
import shutil
import subprocess
from typing import Any


class TTSError(RuntimeError):
    pass


def speak(text: str, voice_config: dict[str, Any]) -> None:
    text = (text or "").strip()
    if not text:
        return
    mode = str(voice_config.get("tts_mode", "command"))
    if mode == "command":
        template = str(voice_config.get("tts_command", "spd-say -- {text}")).strip()
        if not template:
            raise TTSError("No TTS command configured.")
        cmd = template.format(text=shlex.quote(text))
        proc = subprocess.run(cmd, shell=True, capture_output=True, text=True)
        if proc.returncode != 0:
            # fallback
            if shutil.which("spd-say"):
                p2 = subprocess.run(["spd-say", "--", text], capture_output=True, text=True)
                if p2.returncode == 0:
                    return
            if shutil.which("espeak-ng"):
                p3 = subprocess.run(["espeak-ng", text], capture_output=True, text=True)
                if p3.returncode == 0:
                    return
            raise TTSError(f"TTS failed: {(proc.stderr or proc.stdout).strip()[:400]}")
        return

    # Fallback: try common commands
    for cmd in (["spd-say", "--", text], ["espeak-ng", text], ["espeak", text]):
        if shutil.which(cmd[0]):
            proc = subprocess.run(cmd, capture_output=True, text=True)
            if proc.returncode == 0:
                return
    raise TTSError("No working TTS engine found (tried configured command, spd-say, espeak-ng).")
