"""Speaking without internet with a voice that sounds like a person's: Supertonic 3 (MIT) on the same sherpa-onnx that hears."""
from __future__ import annotations

import queue
import re
import shutil
import subprocess
import threading
import time
import unicodedata
from pathlib import Path
from typing import Callable

from ..core.words import SPANISH, tr
from . import offline

MODEL = ("tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11", "82fa96f91c4ef8abaae3a14a3f4153facf88bed821d1f7331cec2700f432c427")
VOICES = {"woman": 0, "man": 5}
LONGEST = 700  # letters read aloud; the rest is in the chat


def installed() -> bool:
    return offline.has(MODEL[0])


def install(say: Callable[[str], None] = lambda text: None) -> None:
    offline.install(say, (MODEL,), tr("Descargando la voz (solo la primera vez)…", "Downloading the voice (only the first time)…"))


def sentences(text: str) -> list[str]:
    """What is to be said, in pieces, so that it starts to speak with the first one."""
    text = re.sub(r"```.*?```", " ", text, flags=re.S)
    text = re.sub(r"\[([^\]]+)\]\([^)]*\)", r"\1", text)
    text = re.sub(r"https?://([^\s/)]+)\S*", r"\1", text)
    text = re.sub(r"[*_`#>|]+|[\U0001F000-\U0001FAFF\u2600-\u27BF\uFE0F]", " ", text)
    text = re.sub(r"[ \t]*\n\s*(?:[-•]\s*)?", ". ", text.strip())
    text = re.sub(r"([.!?…:;,])\.(?=\s)", r"\1", re.sub(r"[ \t]+", " ", text))
    if len(text) > LONGEST:
        cut = text[:LONGEST]
        text = cut[:max(cut.rfind(". "), cut.rfind("? "), cut.rfind("! ")) + 1 or cut.rfind(" ")] + tr(" El resto está en el chat.", " The rest is in the chat.")
    pieces, now = [], ""
    for part in re.split(r"(?<=[.!?…])\s+", text):
        now = f"{now} {part}".strip()
        if len(now) >= 25:  # (a very short one sounds cut)
            pieces.append(now)
            now = ""
    if now:
        pieces[-1:] = [f"{pieces[-1]} {now}"] if pieces and len(now) < 12 else [*pieces[-1:], now]
    return [p for p in pieces if re.search(r"\w", p)]


class Mouth:
    def __init__(self) -> None:
        self._tts = None
        self._one = threading.Lock()
        self._hush = threading.Event()
        self._player: subprocess.Popen | None = None
        self.level = 0.0

    def _load(self):
        so = offline.library()[1]
        if self._tts is None:
            d = offline.HOME / Path(MODEL[0]).name
            part = {k: str(d / f) for k, f in {
                "duration_predictor": "duration_predictor.int8.onnx", "text_encoder": "text_encoder.int8.onnx",
                "vector_estimator": "vector_estimator.int8.onnx", "vocoder": "vocoder.int8.onnx", "tts_json": "tts.json",
                "unicode_indexer": "unicode_indexer.bin", "voice_style": "voice.bin"}.items()}
            self._tts = so.OfflineTts(so.OfflineTtsConfig(model=so.OfflineTtsModelConfig(
                supertonic=so.OfflineTtsSupertonicModelConfig(**part), num_threads=4)))
        return so, self._tts

    def sound(self, text: str, voice: str = "woman"):
        """(samples from -1 to 1, samples a second) of one sentence."""
        np = offline.library()[0]
        so, tts = self._load()
        how = so.GenerationConfig()
        how.sid, how.speed, how.num_steps = VOICES.get(voice, 0), 1.05, 8
        how.extra = {"lang": "es" if SPANISH else "en"}
        got = tts.generate(unicodedata.normalize("NFD", text), how)  # (its accents come out better told apart from the letter)
        return np.array(got.samples, np.float32), got.sample_rate

    def _play(self, rate: int) -> subprocess.Popen:
        for cmd in (["pacat", "--raw", "--format=s16le", f"--rate={rate}", "--channels=1", "--latency-msec=60"],
                    ["aplay", "-q", "-t", "raw", "-f", "S16_LE", "-r", str(rate), "-c", "1"]):
            if shutil.which(cmd[0]):
                return subprocess.Popen(cmd, stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        raise offline.VoiceError(tr("Falta «aplay»: instala alsa-utils.", "\"aplay\" is missing: install alsa-utils."))

    def say(self, text: str, voice: str = "woman", tell: Callable[[str], None] = lambda text: None) -> None:
        """Says it, and ends when it has been heard, or when it is told to hush. It makes a sentence while it says the one before."""
        install(tell)
        np = offline.library()[0]
        with self._one:
            self._hush.clear()
            ready: queue.Queue = queue.Queue(2)

            def make() -> None:
                try:
                    for s in sentences(text):
                        if self._hush.is_set():
                            break
                        ready.put(self.sound(s, voice))
                    ready.put(None)
                except Exception as e:
                    ready.put(e)
            threading.Thread(target=make, daemon=True).start()
            sent = began = 0.0  # seconds of sound given, and when they began to be heard
            try:
                while (got := ready.get()) is not None:
                    if isinstance(got, Exception):
                        raise got
                    samples, rate = got
                    if self._player is None:
                        self._player = self._play(rate)
                    samples = np.concatenate([samples, np.zeros(rate // 6, np.float32)])
                    for i in range(0, len(samples), rate // 20):
                        if self._hush.is_set():
                            break
                        part = samples[i:i + rate // 20]
                        # only a little ahead of what is heard: its face moves with it, and it hushes at once
                        began = max(began, time.monotonic() - sent)
                        time.sleep(max(0.0, sent - (time.monotonic() - began) - 0.15))
                        sent += len(part) / rate
                        self.level = float(np.sqrt(np.mean(part * part)))
                        self._player.stdin.write((np.clip(part, -1, 1) * 32767).astype(np.int16).tobytes())
                if self._player and not self._hush.is_set():
                    self._player.stdin.close()
                    self._player.wait(60)
            except (BrokenPipeError, ValueError):
                if not self._hush.is_set():
                    raise offline.VoiceError(tr("No hay altavoces, o no deja usarlos.", "There are no speakers, or they can't be used."))
            finally:
                self.level = 0.0
                if self._player:
                    self._player.kill()
                    self._player.wait()
                self._player = None
                while self._hush.is_set() and not ready.empty():  # (whoever makes them is not left waiting)
                    ready.get_nowait()

    def hush(self) -> None:
        self._hush.set()
        if player := self._player:
            player.kill()
