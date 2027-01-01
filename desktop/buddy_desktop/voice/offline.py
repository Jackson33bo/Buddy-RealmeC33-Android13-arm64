"""Hearing without internet: speech to text and the word "Vexa", with the same sherpa-onnx as on the phone. Its files are
downloaded the first time (about 130 MB); after that nothing leaves the computer."""
from __future__ import annotations

import hashlib
import json
import platform
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
import threading
import time
import urllib.request
import zipfile
from pathlib import Path
from typing import Callable

from ..core.config import DATA_DIR
from ..core.words import SPANISH, tr

HOME = DATA_DIR / "voice"
VERSION = "2.0.4"
_RELEASES = "https://github.com/k2-fsa/sherpa-onnx/releases/download/"
_KWS = ("kws-models/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01",
        "f170013b4716e41b62b9bfd809687c207cef798ef9bc6534d524e17af9b6561a")
_ASR = {True: ("asr-models/sherpa-onnx-nemo-fast-conformer-transducer-es-1424-int8", "d6d29ffd560c366da1b177b71e79d8733a9a9910dd1ace282d9bfae94e056210"),
        False: ("asr-models/sherpa-onnx-nemo-fast-conformer-transducer-en-de-es-fr-14288-int8", "69416bd0845a8c1e78a110e7a6434fcf94af0c0c905d4d4d288e42d7b013af74")}[SPANISH]
# "Vexa" in the pieces of the model, which is English, and as it takes it from Spanish speakers
_WAKE = "".join(f"{w} :3.0 #0.1 @WAKE\n" for w in (
    "▁ VE X A", "▁VI X A", "▁BE X A", "▁BI X A", "▁ VE X ER", "▁BE CK S A", "▁ VE CK S A", "▁ B E X A", "▁ V E X A", "▁BE X ER", "▁ VE X"))
RATE, CHUNK = 16000, 1600  # a tenth of a second
_lock = threading.Lock()


class VoiceError(RuntimeError):
    pass


def _download(url: str, sha256: str, say: Callable[[str], None], what: str):
    f = tempfile.TemporaryFile()
    h = hashlib.sha256()
    with urllib.request.urlopen(url, timeout=60) as r:
        total = int(r.headers.get("Content-Length") or 0)
        while part := r.read(1 << 20):
            f.write(part)
            h.update(part)
            if total:
                say(f"{what} {f.tell() * 100 // total} %")
    if h.hexdigest() != sha256:
        raise VoiceError(tr("la descarga llegó mal", "the download arrived damaged"))
    f.seek(0)
    return f


def _wheels() -> list[tuple[str, str]]:
    tag, machine = f"cp{sys.version_info[0]}{sys.version_info[1]}", platform.machine()
    found = []
    for name in ("sherpa-onnx", "sherpa-onnx-core"):
        with urllib.request.urlopen(f"https://pypi.org/pypi/{name}/{VERSION}/json", timeout=30) as r:
            files = json.load(r)["urls"]
        fits = [u for u in files if "linux" in u["filename"] and machine in u["filename"] and u["filename"].endswith(".whl")
                and (f"-{tag}-{tag}-" in u["filename"] or "-py3-none-" in u["filename"])]
        if not fits:
            raise VoiceError(tr(f"no hay versión para este ordenador ({machine}, Python {tag[2]}.{tag[3:]})",
                                f"there is none for this computer ({machine}, Python {tag[2]}.{tag[3:]})"))
        found.append((fits[0]["url"], fits[0]["digests"]["sha256"]))
    return found


def has(*names: str) -> bool:
    return (HOME / f"lib-{sys.version_info[1]}" / "sherpa_onnx").is_dir() and all(
        any((HOME / Path(name).name / end).exists() for end in ("tokens.txt", "tts.json")) for name in names)


def installed() -> bool:
    return has(_KWS[0], _ASR[0])


def library():
    """(numpy, sherpa_onnx)"""
    path = str(HOME / f"lib-{sys.version_info[1]}")
    if path not in sys.path:
        sys.path.append(path)
    try:
        import numpy
        import sherpa_onnx
    except ImportError as e:
        raise VoiceError(tr(f"Falta una pieza de la voz: {e}", f"A piece of the voice is missing: {e}"))
    return numpy, sherpa_onnx


def install(say: Callable[[str], None] = lambda text: None, models: tuple = (_KWS, _ASR), what: str = "") -> None:
    with _lock:
        if has(*(name for name, _ in models)):
            return
        what = what or tr("Instalando la voz (solo la primera vez)…", "Installing the voice (only the first time)…")
        say(what)
        HOME.mkdir(parents=True, exist_ok=True)
        try:
            lib = HOME / f"lib-{sys.version_info[1]}"
            if not (lib / "sherpa_onnx").is_dir():
                with tempfile.TemporaryDirectory(dir=HOME) as d:
                    for url, sha in _wheels():
                        with _download(url, sha, say, what) as f, zipfile.ZipFile(f) as z:
                            z.extractall(d)
                    shutil.rmtree(lib, ignore_errors=True)
                    shutil.copytree(d, lib)
            for name, sha in models:
                to = HOME / Path(name).name
                if has(name):
                    continue
                with tempfile.TemporaryDirectory(dir=HOME) as d, _download(_RELEASES + name + ".tar.bz2", sha, say, what) as f:
                    with tarfile.open(fileobj=f) as tar:
                        for m in tar:
                            if m.isfile() and "test_wavs" not in m.name and m.name.endswith((".onnx", "tokens.txt", ".json", ".bin", "LICENSE")):
                                with open(Path(d) / Path(m.name).name, "wb") as out:
                                    shutil.copyfileobj(tar.extractfile(m), out)
                    shutil.rmtree(to, ignore_errors=True)
                    shutil.copytree(d, to)
        except (OSError, KeyError, ValueError, tarfile.TarError, zipfile.BadZipFile) as e:
            raise VoiceError(tr(f"No pude instalar la voz: {e}", f"The voice could not be installed: {e}"))


def _one(folder: Path, part: str) -> str:
    got = sorted(folder.glob(f"{part}*.onnx"), key=lambda p: (".int8." not in p.name, p.name))
    return str(got[0])


def clean(text: str, called: bool = False) -> str:
    """What was said, without the call itself: "Bexa, abre el reloj" → "abre el reloj". called: its name was surely heard,
    so a first word written in any near way is it ("Decha", "Vex")."""
    name = r"[vbdpgm]?[eéi][xcksjthz]{1,3}(?:[aeiou]r?)?" if called else r"[vb][eéi](?:x|ks|cs|cks)[ae]r?"
    rest = re.sub(rf"^\W*(?:(?:oye|hoy|hola|hey|ok|eh)\W+)?{name}\b\W*", "", text.strip(), flags=re.I)
    return rest[:1].upper() + rest[1:] if rest else ""


class Ear:
    """The microphone. One user of it at a time."""

    def __init__(self) -> None:
        self._asr = self._kws = None
        self._mic = threading.Lock()
        self.level = 0.0  # how loud it is while someone speaks
        self.quiet = threading.Event()  # set: whoever listens lets go of the microphone

    def _load(self):
        return library()

    def _recorder(self) -> subprocess.Popen:
        for cmd in (["arecord", "-q", "-t", "raw", "-f", "S16_LE", "-r", str(RATE), "-c", "1"],
                    ["parec", "--raw", "--format=s16le", f"--rate={RATE}", "--channels=1"]):
            if shutil.which(cmd[0]):
                return subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, stdin=subprocess.DEVNULL)
        raise VoiceError(tr("Falta «arecord»: instala alsa-utils.", "\"arecord\" is missing: install alsa-utils."))

    def _chunks(self, mic: subprocess.Popen):
        np, _ = self._load()
        while not self.quiet.is_set():
            data = mic.stdout.read(CHUNK * 2)
            if len(data) < CHUNK * 2:
                raise VoiceError(tr("No hay micrófono, o no deja usarlo.", "There is no microphone, or it can't be used."))
            yield np.frombuffer(data, np.int16).astype(np.float32) / 32768

    def _phrase(self, chunks, before: list, seconds: float = 15) -> str:
        """Hears until a second of silence after the words, and gives them written."""
        np, so = self._load()
        if self._asr is None:
            d = HOME / Path(_ASR[0]).name
            self._asr = so.OfflineRecognizer.from_transducer(_one(d, "encoder"), _one(d, "decoder"), _one(d, "joiner"),
                                                             str(d / "tokens.txt"), model_type="nemo_transducer", num_threads=2)
        heard, levels = list(before), [float(np.sqrt(np.mean(c * c))) for c in before]
        spoke, still, end = False, 0, time.time() + seconds
        for c in chunks:
            level = self.level = float(np.sqrt(np.mean(c * c)))
            heard.append(c)
            levels.append(level)
            floor = sorted(levels)[len(levels) // 5]  # the noise of the room
            loud = level > max(0.006, floor * 2.5)
            spoke, still = spoke or loud, 0 if loud else still + 1
            if spoke and still >= 10 or not spoke and len(heard) - len(before) > 50 or time.time() > end:
                break
        self.level = 0.0
        s = self._asr.create_stream()
        s.accept_waveform(RATE, np.concatenate(heard + [np.zeros(RATE // 2, np.float32)]))
        self._asr.decode_stream(s)
        return s.result.text.strip()

    def once(self, say: Callable[[str], None] = lambda text: None) -> str:
        """One thing said now."""
        install(say)
        self.quiet.set()  # (the wake word lets go of it)
        with self._mic:
            self.quiet.clear()
            mic = self._recorder()
            try:
                say(tr("Te escucho…", "Listening…"))
                return clean(self._phrase(self._chunks(mic), []))
            finally:
                mic.kill()
                mic.wait()

    def wait_for_name(self, called: Callable[[], None]) -> str | None:
        """Waits for "Vexa" and gives back what was asked with it; "" when nothing came after it, None when told to let go."""
        np, so = self._load()
        with self._mic:
            if self._kws is None:
                d = HOME / Path(_KWS[0]).name
                words = HOME / "keywords.txt"
                words.write_text(_WAKE, encoding="utf-8")
                self._kws = so.KeywordSpotter(str(d / "tokens.txt"), _one(d, "encoder"), _one(d, "decoder"), _one(d, "joiner"),
                                              str(words), num_threads=1)
            mic = self._recorder()
            try:
                stream, last, chunks = self._kws.create_stream(), [], self._chunks(mic)
                for c in chunks:
                    last = last[-14:] + [c]  # (the word itself goes with the order, so nothing said right after is lost)
                    stream.accept_waveform(RATE, c)
                    while self._kws.is_ready(stream):
                        self._kws.decode_stream(stream)
                        if self._kws.get_result(stream):
                            called()
                            return clean(self._phrase(chunks, last), True)
                return None
            finally:
                mic.kill()
                mic.wait()
