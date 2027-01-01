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


def why(error: str) -> str:
    """Why a step didn't go well, in the user's words."""
    if error == "ok":
        return error
    for en, es, says in (("isn't on the screen", "no está en la pantalla", "it isn't on the screen"),
                         ("didn't show", "no ha aparecido", "it didn't show"), ("DENIED", "no lo permitiste", "you did not allow it"),
                         ("is disabled", "está desactivado", "it is disabled"), ("No installed app", "no está instalada", "it isn't installed"),
                         ("password field", "es una contraseña: la escribes tú", "it is a password: you type it"),
                         ("No field", "no encuentro dónde escribir", "there is nowhere to type"),
                         ("elements are called", "hay varios que se llaman igual", "several are called the same")):
        if en in error:
            return tr(es, says)
    return tr("no salió", "it didn't work")
