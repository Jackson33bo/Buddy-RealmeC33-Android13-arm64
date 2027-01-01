"""Insistent mode: the agent works on until the order is done, however long it takes (Insist.java on the phone). Only the
user ends it: Stop, a card they denied; or the agent, when it is done or needs something only they can give."""
from __future__ import annotations

import re

from .safety import plain

DONE, USER = "[TASK_DONE]", "[NEEDS_USER]"
WAIT = (1.5, 10, 60, 300, 900, 1800)  # seconds before the next turn when one did nothing or failed
_EXCUSE = re.compile(r"\b(no puedo|no podre|no he podido|no pude|no (me )?es posible|no tengo (la )?(forma|manera|capacidad|"
                     r"acceso)|no soy capaz|no (he )?(consigo|conseguido|logro|logrado)|no se puede|i can'?t|i cannot|"
                     r"i'?m (not able|unable)|i am (not able|unable)|i couldn'?t|i could not|unable to|not possible)\b")
ENDS = (f"Vexa sends you back to work each time you end, until your answer ends with one of these two marks (Vexa hides them): "
        f"{DONE} when all of the order is done and you have checked it, or there was nothing to do but answer; {USER} only when "
        "you can't go on without something only the user can give, or it is unsafe: say what it is.")
RULES = ("\n\n[Vexa, insistent mode (the user turned it on): work until this order is done. Don't stop halfway to report or to ask "
         "whether to go on. When one way fails, try others; don't repeat one that failed. This doesn't change what needs the "
         "user's permission: if they denied a card, stop there. " + ENDS + "]")


def mark(reply: str) -> str:
    return USER if USER in reply else DONE if DONE in reply else ""


def strip(reply: str) -> str:
    return reply.replace(DONE, "").replace(USER, "").strip()


def again(reply: str, refused: bool, doubted: bool) -> bool:
    """Does it go on after this turn? "Done" with a "can't" is sent back once."""
    m = mark(reply)
    if refused or m == USER:
        return False
    return m != DONE or bool(_EXCUSE.search(plain(reply)[:300])) and not doubted


def wait(idle: int) -> float:
    return WAIT[max(0, min(idle, len(WAIT) - 1))]


def next_turn(failed: bool) -> str:
    return ("[Vexa, insistent mode: " + ("your last turn was cut off by an error. " if failed else "the order isn't done yet. ")
            + "Look at how things stand now, don't redo what is done, and go on with what is left. " + ENDS + "]")
