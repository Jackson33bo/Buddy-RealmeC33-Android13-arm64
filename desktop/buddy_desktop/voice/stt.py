from __future__ import annotations

import json
import os
import shlex
import subprocess
import tempfile
import urllib.request
import uuid
from pathlib import Path
from typing import Any

from ..core.config import CACHE_DIR


class STTError(RuntimeError):
    pass


def record_audio(seconds: int = 6, command_template: str | None = None) -> Path:
    CACHE_DIR.mkdir(parents=True, exist_ok=True)
    out = CACHE_DIR / f"buddy-recording-{uuid.uuid4().hex}.wav"
    seconds = max(1, min(int(seconds), 30))
    template = command_template or "arecord -f S16_LE -r 16000 -c 1 -d {seconds} {output}"
    cmd = template.format(seconds=seconds, output=shlex.quote(str(out)))
    # Use shell because template may include args; user-configured.
    proc = subprocess.run(cmd, shell=True, capture_output=True, text=True)
    if proc.returncode != 0:
        # Fallbacks
        for fallback in [
            ["arecord", "-f", "S16_LE", "-r", "16000", "-c", "1", "-d", str(seconds), str(out)],
            ["pw-record", "--rate", "16000", "--channels", "1", str(out)],
            ["ffmpeg", "-y", "-f", "pulse", "-i", "default", "-t", str(seconds), "-ac", "1", "-ar", "16000", str(out)],
        ]:
            try:
                p = subprocess.run(fallback, capture_output=True, text=True, timeout=seconds + 10)
                if p.returncode == 0 and out.exists() and out.stat().st_size > 44:
                    return out
            except Exception:
                continue
        raise STTError(
            "Audio recording failed. Check microphone access and recording command. "
            f"stderr: {(proc.stderr or proc.stdout).strip()[:400]}"
        )
    if not out.exists() or out.stat().st_size <= 44:
        raise STTError("Recording command finished but no audio file was produced.")
    return out


def transcribe_openai_compatible(audio_path: Path, config: dict[str, Any]) -> str:
    endpoint = str(config.get("stt_endpoint", "https://api.openai.com/v1/audio/transcriptions")).strip()
    api_key = str(config.get("stt_api_key", "")).strip()
    model = str(config.get("stt_model", "whisper-1")).strip() or "whisper-1"
    if not endpoint:
        raise STTError("Missing STT endpoint.")

    boundary = "----BuddyBoundary" + uuid.uuid4().hex
    body = bytearray()

    def add_field(name: str, value: str) -> None:
        body.extend(f"--{boundary}\r\n".encode())
        body.extend(f'Content-Disposition: form-data; name="{name}"\r\n\r\n'.encode())
        body.extend(value.encode("utf-8"))
        body.extend(b"\r\n")

    add_field("model", model)
    filename = audio_path.name
    body.extend(f"--{boundary}\r\n".encode())
    body.extend(
        f'Content-Disposition: form-data; name="file"; filename="{filename}"\r\n'.encode()
    )
    body.extend(b"Content-Type: audio/wav\r\n\r\n")
    body.extend(audio_path.read_bytes())
    body.extend(b"\r\n")
    body.extend(f"--{boundary}--\r\n".encode())

    headers = {"Content-Type": f"multipart/form-data; boundary={boundary}"}
    if api_key:
        headers["Authorization"] = f"Bearer {api_key}"
    req = urllib.request.Request(endpoint, data=bytes(body), headers=headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            data = json.loads(resp.read().decode("utf-8", errors="replace"))
    except Exception as e:
        raise STTError(f"STT transcription failed: {e}") from e
    text = data.get("text")
    if not isinstance(text, str):
        raise STTError(f"Unexpected STT response: {str(data)[:400]}")
    return text.strip()


def transcribe_command(audio_path: Path, command_template: str) -> str:
    # Command should print transcript to stdout. {input} is the wav path.
    cmd = command_template.format(input=shlex.quote(str(audio_path)))
    proc = subprocess.run(cmd, shell=True, capture_output=True, text=True)
    if proc.returncode != 0:
        raise STTError(f"STT command failed: {(proc.stderr or proc.stdout).strip()[:400]}")
    text = (proc.stdout or "").strip()
    if not text:
        raise STTError("STT command returned no text.")
    return text


def record_and_transcribe(voice_config: dict[str, Any]) -> str:
    mode = str(voice_config.get("stt_mode", "command"))
    seconds = int(voice_config.get("stt_seconds", 6))
    record_cmd = str(voice_config.get("stt_command", "arecord -f S16_LE -r 16000 -c 1 -d {seconds} {output}"))
    audio = record_audio(seconds=seconds, command_template=record_cmd)
    try:
        if mode == "openai_compatible":
            return transcribe_openai_compatible(audio, voice_config)
        # command mode: if user configured stt_transcribe_command use it; otherwise try whisper.cpp-like? no.
        transcribe = str(voice_config.get("stt_transcribe_command", "")).strip()
        if transcribe:
            return transcribe_command(audio, transcribe)
        raise STTError(
            "Recording completed, but no transcription backend is configured. "
            "Set STT mode to OpenAI-compatible or configure stt_transcribe_command."
        )
    finally:
        try:
            audio.unlink(missing_ok=True)
        except Exception:
            pass
