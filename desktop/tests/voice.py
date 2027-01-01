"""The offline voice for real, with recordings in place of the microphone. Downloads its files. Usage: voice.py"""
import os
import sys
import tempfile
import time
from pathlib import Path

HERE = Path(__file__).parent
bin_ = Path(tempfile.mkdtemp())
(bin_ / "arecord").write_text('#!/bin/sh\nexec ffmpeg -v error -re -i "$VOICE" -f s16le -ar 16000 -ac 1 -\n')
(bin_ / "arecord").chmod(0o755)
os.environ["PATH"] = f"{bin_}:{os.environ['PATH']}"
from buddy_desktop.voice import offline

failures = 0


def check(ok, what, *more):
    global failures
    failures += not ok
    print(("ok   " if ok else "FAIL ") + what, *more, flush=True)


t = time.time()
offline.install(lambda text: None)
check(offline.installed(), "the voice installs", round(time.time() - t, 1), "s")
ear, called = offline.Ear(), []
os.environ["VOICE"] = str(HERE / "voice/talk.flac")
said = ear.once()
check("la calculadora" in said.lower(), "what is said to the microphone", repr(said))
os.environ["VOICE"] = str(HERE / "voice/call.flac")
said = ear.wait_for_name(lambda: called.append(1)) or ""
check(called and said.lower().startswith("abre la calculadora"), "its name and the order in one go", repr(said))
os.environ["VOICE"] = str(HERE / "voice/other.flac")
called.clear()
try:
    ear.wait_for_name(lambda: called.append(1))
except offline.VoiceError:  # the recording ended
    pass
check(not called, "another talk does not call it")
sys.exit(failures)
