"""Orders Vexa does itself, at once, without asking any AI: "sube el volumen", "abre Firefox", "pausa". Only when the whole
message is one of these; anything more goes to the agent. Nothing here writes, sends, buys or deletes."""
from __future__ import annotations

import re
import shutil
import subprocess
import time
from pathlib import Path

from .safety import plain

_LEAD = set("vexa bexa becsa buddy oye hey hola ok vale por favor porfa puedes podrias me quiero que please can could you".split())
_TAIL = set("por favor porfa please gracias thanks ahora now ya vexa vale ok".split())
_FILLER = set("la el los las mi un una app aplicacion programa de the my llamada llamado que se llama".split())
_VOL = r"(?:(?:el|the) )?(?:volumen|volume|sonido|sound)"
_TRACK = r"(?:(?:la|el|the) )?(?:cancion|tema|pista|song|track)"
_ORDERS = [(re.compile(p + r"\Z"), kind) for p, kind in (
    (rf"(?:sube|subeme|subir|aumenta) {_VOL}( un poco| mucho| mas)?|turn up {_VOL}|turn {_VOL} up|volume up", "up"),
    (rf"(?:baja|bajame|bajar|reduce) {_VOL}( un poco| mucho| mas)?|turn down {_VOL}|turn {_VOL} down|volume down", "down"),
    (rf"(?:sube|baja|pon|subir|bajar|poner|set|turn) {_VOL} (?:al?|to|en) (?:el )?(\d{{1,3}}|maximo|minimo|max|(?:la )?mitad)"
     r" ?(?:%|por ciento|percent)?", "set"),
    (rf"(?:silencia|silenciar|mute|quita|quitar) {_VOL}|silencia|mute", "mute"),
    (r"(?:pausa|pausar|pause|para|stop)(?: (?:la |el |the )?(?:musica|video|cancion|music))?", "pause"),
    (r"(?:reanuda|reanudar|resume|play|continua|sigue con)(?: (?:la |el |the )?(?:musica|video|cancion|music))?", "play"),
    (rf"(?:(?:pon|pasa a|play) )?(?:la |the )?(?:siguiente|next) (?:cancion|tema|pista|song|track)|{_TRACK} siguiente", "next"),
    (r"(?:(?:pon|vuelve a|play) )?(?:la |the )?(?:cancion anterior|previous (?:song|track))", "previous"),
    (r"(?:ve al |muestra el |ensename el |show the )?(?:escritorio|desktop)|minimiza todo", "desktop"),
    (r"(?:haz|hazme|toma|saca|hacer) (?:una )?captura(?: de(?: la)? pantalla)?|take a screenshot", "shot"),
)]
_OPEN = re.compile(r"(?:abre|abreme|abrir|open|launch|lanza|inicia) (.+)\Z")


def bare(message: str) -> str:
    """The message without case, accents, greeting or courtesy; "" when more than one thing is said."""
    words = re.sub(r"[.;:!?¡¿]+", " ", plain(message)).replace(",", " , ").split()
    while words and (words[0] in _LEAD or words[0] == ","):
        words.pop(0)
    while words and (words[-1] in _TAIL or words[-1] == ","):
        words.pop()
    return "" if "," in words or len(words) > 10 else " ".join(words)


def order(message: str, apps: list[str] = ()) -> tuple[str, object] | None:
    """What the whole message asks for, or None: ("volume+", percent), ("volume=", percent), ("open", app), ("next", None)…"""
    s = bare(message)
    for pattern, kind in _ORDERS:
        m = pattern.match(s)
        if not m:
            continue
        if kind in ("up", "down"):
            how = m.group(1) or ""
            n = 5 if "poco" in how else 30 if "mucho" in how else 10
            return "volume+", n if kind == "up" else -n
        if kind == "set":
            v = m.group(1)
            n = 100 if v.startswith("max") else 0 if v == "minimo" else 50 if v.endswith("mitad") else int(v)
            return ("volume=", n) if n <= 100 else None
        return ("volume=", 0) if kind == "mute" else (kind, None)
    m = _OPEN.match(s)
    if m:
        words = m.group(1).split()
        while words:
            same = [a for a in apps if plain(a) == " ".join(words)]
            if same:
                return ("open", same[0]) if len(same) == 1 else None
            if words[0] not in _FILLER:
                return None
            words.pop(0)
    return None


def _volume(how: str) -> bool:
    if shutil.which("pactl"):
        if how != "0%":
            subprocess.run(["pactl", "set-sink-mute", "@DEFAULT_SINK@", "0"], capture_output=True)
        return subprocess.run(["pactl", "set-sink-volume", "@DEFAULT_SINK@", how], capture_output=True).returncode == 0
    if shutil.which("wpctl"):
        amount = how.lstrip("+-") + (how[0] if how[0] in "+-" else "")
        return subprocess.run(["wpctl", "set-volume", "-l", "1", "@DEFAULT_AUDIO_SINK@", amount],
                              capture_output=True).returncode == 0
    return False


def do(what: tuple[str, object]) -> str | None:
    """Does it and says so, or None when this computer can't: the agent gets the order then."""
    from . import screen
    kind, value = what
    if kind == "volume+":
        return ("Volumen más alto." if value > 0 else "Volumen más bajo.") if _volume(f"{value:+d}%") else None
    if kind == "volume=":
        return (f"Volumen al {value} %." if value else "Sonido silenciado.") if _volume(f"{value}%") else None
    if kind in ("play", "pause", "next", "previous"):
        if not shutil.which("playerctl") or subprocess.run(["playerctl", kind], capture_output=True).returncode:
            return None
        return {"play": "Sigue sonando.", "pause": "En pausa.", "next": "Siguiente.", "previous": "La anterior."}[kind]
    try:
        if kind == "open":
            return f"{screen.open_app(str(value))[0]} abierto."
        if kind == "desktop":
            screen.run(["wmctrl", "-k", "on"])
            return "Ahí tienes el escritorio."
        if kind == "shot":
            import base64
            folder = Path.home()
            for name in ("Imágenes", "Pictures"):
                folder = folder / name if (Path.home() / name).is_dir() and folder == Path.home() else folder
            out = folder / time.strftime("Captura %Y-%m-%d %H-%M-%S.png")
            out.write_bytes(base64.b64decode(screen.screenshot_png()))
            return f"Captura guardada en {out}."
    except (screen.ScreenError, OSError):
        return None
    return None
