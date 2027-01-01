"""A plan as the model writes it in few words, one step a line ("tap Guardar"), read into the steps do_steps takes: what a
model writes is the slow part of a run. A line that can't be read stops the whole plan before anything is done. The same
plans as on the phone (ShortPlan.java), with a desktop's own steps. Plain Python (tests/)."""
from __future__ import annotations

import re

IN = " > "
HOW = ("One step a line, no quotes: open App | window Title | tap Words | double Words | right Words | fill Field > text | "
       "type text | submit text (type and press enter) | press ctrl+s | scroll down | wait Words (until they show). Start a "
       "line with ? if its target may not be there, or with \"if Words: \" or \"unless Words: \". Example:\n"
       "open Editor de texto\n?tap Ahora no\ntype Lista de la compra\npress ctrl+s\nfill Nombre > lista.txt")


class PlanError(ValueError):
    pass


def _bare(s: str) -> str:
    """Words named in quotes, without them."""
    s = s.strip()
    return s[1:-1].strip() if len(s) > 2 and (s[0], s[-1]) in (('"', '"'), ("«", "»")) and s.count(s[-1]) <= 2 else s


def _need(s: str, what: str) -> str:
    if not s:
        raise PlanError(f"{what} is missing")
    return s


def _step(line: str) -> dict:
    st: dict = {}
    when = re.match(r"(if|unless) (.*?): (.*)$", line, re.I)
    if when:
        st[when[1].lower()] = _need(_bare(when[2]), "the words to look for")
        line = when[3].strip()
    elif re.match(r"(if|unless)\b", line, re.I):
        raise PlanError('write it as "if words: tap words"')
    if line.startswith("?"):
        st["optional"] = True
        line = line[1:].strip()
    verb, _, rest = line.partition(" ")
    verb, rest = verb.lower(), rest.strip()
    if verb in ("open", "open_app"):
        st.update(tool="open_app", name=_need(_bare(rest), "the app's name"))
    elif verb == "window":
        st.update(tool="window", title=_need(_bare(rest), "the window's title"))
    elif verb in ("tap", "click", "double", "right"):
        st.update(tool="click", name=_need(_bare(rest), "the words on it"))
        if verb in ("double", "right"):
            st[verb] = True
    elif verb in ("type", "submit"):  # as it is: quotes are part of what is typed
        st.update(tool="type_text", text=_need(rest, "the text"))
        if verb == "submit":
            st["submit"] = True
    elif verb == "fill":
        field, sep, text = rest.partition(IN)
        if not sep:
            raise PlanError('write it as "fill field > text"')
        st.update(tool="type_text", field=_need(_bare(field), "the field"), text=_need(text.strip(), "the text"))
    elif verb == "press":
        st.update(tool="press", keys=_need(rest, "the key"))
    elif verb == "scroll":
        direction = rest.lower() or "down"
        if direction not in ("up", "down", "left", "right"):
            raise PlanError("scroll up, down, left or right")
        st.update(tool="scroll", direction=direction)
    elif verb in ("wait", "wait_for"):
        st.update(tool="wait_for", text=_need(_bare(rest), "the words to wait for"))
    else:
        raise PlanError("a line starts with open, window, tap, double, right, fill, type, submit, press, scroll or wait")
    return st


def read(plan: str) -> list[dict]:
    out = []
    for raw in plan.splitlines():
        if not raw.strip():
            continue
        try:
            out.append(_step(raw.strip()))
        except PlanError as e:
            raise PlanError(f"line {len(out) + 1} of the plan (\"{raw.strip()[:60]}\"): {e}") from None
    if not out:
        raise PlanError("the plan is empty")
    return out


def line(st: dict) -> str | None:
    """A step as its line, or None when it has no short form that says the same."""
    tool = st.get("tool")
    if tool == "open_app":
        s = f"open {st.get('name')}"
    elif tool == "window":
        s = f"window {st.get('title')}"
    elif tool == "click":
        s = ("double" if st.get("double") else "right" if st.get("right") else "tap") + f" {st.get('name')}"
    elif tool == "type_text":
        s = f"fill {st['field']}{IN}{st.get('text')}" if st.get("field") else \
            ("submit" if st.get("submit") else "type") + f" {st.get('text')}"
    elif tool == "press":
        s = f"press {st.get('keys')}"
    elif tool == "scroll":
        s = f"scroll {st.get('direction')}"
    elif tool == "wait_for":
        s = f"wait {st.get('text')}"
    else:
        return None
    if st.get("optional"):
        s = "?" + s
    for when in ("if", "unless"):
        if when in st:
            s = f"{when} {st[when]}: {s}"
    try:
        return s if read(s) == [st] else None
    except PlanError:
        return None


def short(steps: list[dict]) -> str | None:
    lines = [line(s) for s in steps]
    return None if None in lines else "\n".join(lines)
