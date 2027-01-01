"""Vexa's memory on Linux: facts about the user, what went wrong in earlier orders, and learned shortcuts.
Only the user's own order adds or removes a fact. Passwords and long numbers are never kept. Plain Python."""
from __future__ import annotations

import fcntl
import json
import os
import re
import tempfile
import time
from contextlib import contextmanager
from pathlib import Path

from .safety import plain

MAX_FACTS, MAX_HISTORY, MAX_SHORTCUTS, MAX_CHARS = 40, 200, 100, 160

_START = r"^\s*(?:(?:oye|hey|vexa|buddy|por favor|please)[,!.]?\s+)*"
_KEEP = re.compile(_START + r"(?:(?:recuerda|apunta|memoriza|acu[eé]rdate(?: de)?|no (?:te )?olvides|ten en cuenta|"
                   r"guarda en (?:tu )?memoria) que|remember that|keep in mind that)[\s:]+(.+)$", re.I | re.S)
_DROP = re.compile(_START + r"(?:olvida(?:te)?(?: de)? (?:que|lo de)|forget (?:that|about))\s+(.+)$", re.I | re.S)
_WRONG = re.compile(r"^\s*(?:no[,.]?\s+)?(?:(?:eso )?(?:esta|estaba|lo has hecho|lo hiciste) mal|no era eso|"
                    r"te has equivocado|te equivocaste|that was wrong)\b")
_SECRET = re.compile(r"contrase|password|\bpin\b|\bclave\b|cvv|\d(?:[ .-]?\d){6,}", re.I)
_STOP = set("que los las una unos unas del por para con the and abre abrir pon haz luego despues".split())


def secret(text: str) -> bool:
    return bool(_SECRET.search(text))


def words(text: str) -> set[str]:
    return {w for w in re.findall(r"\w+", plain(text)) if len(w) > 2 and w not in _STOP}


def key(order: str) -> str:
    """The order, to compare: every word and number counts, greetings don't."""
    s = " " + " ".join(re.findall(r"\w+", plain(order))) + " "
    for polite in ("por favor", "please", "vexa", "buddy", "oye", "hey"):
        s = s.replace(f" {polite} ", " ")
    return s.strip()


class Memory:
    def __init__(self, folder: Path | None = None):
        base = Path(os.environ.get("XDG_DATA_HOME") or Path.home() / ".local/share")
        self.folder = folder or base / "buddy" / "memory"

    @contextmanager
    def _data(self, save: bool = False):
        self.folder.mkdir(parents=True, exist_ok=True, mode=0o700)
        path = self.folder / "memory.json"
        with open(self.folder / "lock", "w") as lock:
            fcntl.flock(lock, fcntl.LOCK_EX)
            try:
                data = json.loads(path.read_text(encoding="utf-8"))
            except (OSError, ValueError):
                data = {}
            for name, empty in (("facts", []), ("history", []), ("shortcuts", {})):
                data.setdefault(name, empty)
            yield data
            if save:
                fd, tmp = tempfile.mkstemp(dir=self.folder)
                with os.fdopen(fd, "w", encoding="utf-8") as f:
                    json.dump(data, f, ensure_ascii=False, indent=1)
                os.replace(tmp, path)

    def command(self, message: str) -> str | None:
        """An order about memory itself, done here without a model: the answer, or None if it is something else."""
        keep, drop = _KEEP.match(message), _DROP.match(message)
        if keep:
            fact = " ".join(keep.group(1).split()).rstrip(".! ")
            if len(fact) > MAX_CHARS or secret(fact):
                return "No lo guardo: no apunto contraseñas, números largos ni textos largos."
            with self._data(save=True) as d:
                d["facts"] = [f for f in d["facts"] if plain(f) != plain(fact)] + [fact]
                del d["facts"][:-MAX_FACTS]
            return f"Apuntado: {fact}."
        if drop:
            want = words(drop.group(1))
            with self._data(save=True) as d:
                left = [f for f in d["facts"] if not (want and want <= words(f))]
                gone = len(d["facts"]) - len(left)
                d["facts"] = left
            return "Olvidado." if gone else "No tenía nada apuntado sobre eso."
        if _WRONG.match(plain(message)):
            with self._data(save=True) as d:
                if not d["history"]:
                    return "No tengo ninguna orden anterior apuntada."
                last = d["history"][-1]
                last["problems"] = last.get("problems", []) + ["the user said the result was wrong"]
                d["shortcuts"].pop(key(last["order"]), None)
            return "Apuntado: esa vez salió mal, no la repetiré igual. Dime qué querías."
        return None

    def facts(self) -> str:
        with self._data() as d:
            return ("Things the user asked you to remember about them (use when they help):\n- "
                    + "\n- ".join(d["facts"])) if d["facts"] else ""

    def context(self, order: str) -> str:
        """What the agent is told before an order, or ""."""
        with self._data() as d:
            out = []
            if d["facts"]:
                out.append("Things the user asked you to remember about them (use when they help):\n- "
                           + "\n- ".join(d["facts"]))
            want = words(order)
            bad = [h for h in d["history"] if h.get("problems")
                   and len(want & words(h["order"])) * 2 >= max(1, len(want))][-3:]
            if bad:
                out.append("Earlier similar orders went wrong; do not repeat this:\n" + "\n".join(
                    f"- \"{h['order']}\": {'; '.join(h['problems'])[:300]}" for h in bad))
            steps = d["shortcuts"].get(key(order))
            if steps:
                out.append("These steps worked for this exact order. Do them in one do_steps call (fill in each "
                           "{value} from the order), then check with read_screen:\n" + json.dumps(steps,
                                                                                                 ensure_ascii=False))
        return "\n\n".join(out)

    def record(self, order: str, reply: str, problems: list[str], steps: list[dict] | None) -> None:
        if secret(order):
            return
        with self._data(save=True) as d:
            d["history"].append({"at": int(time.time()), "order": order[:400], "reply": "" if secret(reply)
                                 else reply[:300], "problems": [p[:160] for p in problems[:4]]})
            del d["history"][:-MAX_HISTORY]
            k = key(order)
            if problems:
                d["shortcuts"].pop(k, None)
            elif steps and not secret(json.dumps(steps)):
                d["shortcuts"].pop(k, None)
                d["shortcuts"][k] = steps
                for old in list(d["shortcuts"])[:-MAX_SHORTCUTS]:
                    del d["shortcuts"][old]

    def show(self) -> str:
        with self._data() as d:
            facts = "\n".join("- " + f for f in d["facts"]) or "(nada)"
            bad = sum(1 for h in d["history"] if h.get("problems"))
            return (f"Sobre ti:\n{facts}\n\nÓrdenes apuntadas: {len(d['history'])} ({bad} con fallos)\n"
                    f"Atajos aprendidos: {len(d['shortcuts'])}")

    def clear(self) -> None:
        with self._data(save=True) as d:
            d.update(facts=[], history=[], shortcuts={})
