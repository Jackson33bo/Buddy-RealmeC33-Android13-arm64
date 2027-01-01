"""What needs the user's yes before it happens. Plain Python (tests/)."""
from __future__ import annotations

import re
import unicodedata

_RISKY = re.compile(
    r"\b(send|enviar|envia|reply|responder|buy|comprar|pay|pagar|checkout|order now|realizar pedido|delete|borrar|"
    r"eliminar|remove|quitar|vaciar|empty trash|publish|publicar|post|tweet|install|instalar|uninstall|desinstalar|"
    r"format|formatear|transfer|transferir|confirm|confirmar|subscribe|suscribirse|shut ?down|apagar|restart|"
    r"reiniciar|log ?out|cerrar sesion)\b")
_TERMINAL = re.compile(r"term|konsole|kitty|alacritty|tilix|wezterm|\bfoot\b|console|consola|ptyxis")
_CHAT = re.compile(r"telegram|whatsapp|discord|signal|slack|thunderbird|evolution|geary|element|teams")


def plain(text: str) -> str:
    n = unicodedata.normalize("NFD", text or "")
    return "".join(c for c in n if not unicodedata.combining(c)).lower()


def risky_label(label: str) -> bool:
    return bool(_RISKY.search(plain(label)))


def is_terminal(app: str) -> bool:
    return bool(_TERMINAL.search(plain(app)))


def is_chat(app: str) -> bool:
    return bool(_CHAT.search(plain(app)))


def enter_needs_yes(app: str) -> bool:
    """Enter runs a command in a terminal and sends a message in a chat."""
    return is_terminal(app) or is_chat(app)


def key_needs_yes(keys: str, app: str) -> bool:
    k = plain(keys).replace(" ", "")
    last = k.split("+")[-1]
    if last in ("return", "enter", "kp_enter"):
        return enter_needs_yes(app)
    if last == "delete" and "shift" in k:
        return True
    if is_terminal(app) and ("ctrl" in k and last in ("m", "j", "v") or last == "insert"):
        return True
    return False
