"""The window's words, in Spanish or English as the computer is."""
import os

SPANISH = (os.environ.get("LC_ALL") or os.environ.get("LC_MESSAGES") or os.environ.get("LANG") or "es").lower()[:2] in ("es", "c", "c.", "po")


def tr(es: str, en: str) -> str:
    return es if SPANISH else en


_DOING = {
    "read_screen": ("Mirando la pantalla", "Looking at the screen"),
    "screenshot": ("Mirando la pantalla", "Looking at the screen"),
    "open_app": ("Abriendo {}", "Opening {}"),
    "window": ("Pasando a {}", "Going to {}"),
    "click": ("Pulsando {}", "Clicking {}"),
    "type_text": ("Escribiendo {}", "Typing {}"),
    "press": ("Pulsando {}", "Pressing {}"),
    "scroll": ("Bajando por la pantalla", "Scrolling"),
    "wait": ("Esperando", "Waiting"),
    "wait_for": ("Esperando a que cargue", "Waiting for it to load"),
}


def doing(tool: str, words: str) -> str:
    es, en = _DOING.get(tool, ("Trabajando", "Working"))
    return tr(es, en).format(f"«{words}»" if words else "").strip()
