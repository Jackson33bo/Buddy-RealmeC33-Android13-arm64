#!/usr/bin/env python3
"""A stand-in for a Chat Completions service, for tests/device.sh: opens Settings, scrolls, taps, goes back, then says what it saw.
It writes down what it was sent, so the test's log shows the size and pace of the requests."""
import json
import re
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

last = [0.0]


class Service(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def do_GET(self): # (is it up?)
        self.send_response(200)
        self.end_headers()

    def do_POST(self):
        raw = self.rfile.read(int(self.headers["Content-Length"]))
        body = json.loads(raw)
        results = [m for m in body["messages"] if m["role"] == "tool"]
        now = time.time()
        print("request %d: %d bytes, %d tools, %d ms after the last answer, thinking %s" % (
            len(results) + 1, len(raw), len(body.get("tools", [])), (now - last[0]) * 1000 if last[0] else 0,
            body.get("reasoning_effort", "as it likes")), flush=True)
        if body.get("reasoning_effort") == "none": # this one can't be told not to think at all: only "minimal"
            print("refused: none", flush=True)
            self.send_response(400)
            self.end_headers()
            self.wfile.write(b'{"error": {"message": "reasoning_effort: none is not supported"}}')
            return
        said = str(next(m["content"] for m in body["messages"] if m["role"] == "user"))
        if "cu\u00e1nto" in said.lower(): # words, after a think: the answer prepared while the user talks
            print("asked: " + said[-60:].replace("\n", " | "), flush=True)
            time.sleep(0.8)
            delta = {"content": "Son cuatro" if "dos m\u00e1s dos" in said else "Son otra cosa"}
        elif "calla" in said: # it would act at once: it must wait till the message is sent
            print("asked: " + said[-60:].replace("\n", " | "), flush=True)
            delta = call("phone_open_app", {"app": "Settings"}) if not results else {"content": "Hecho"}
        elif "began this by itself" in said and "Conexiones" in said: # a learned way that no longer fits: from where it is
            print("goes on: %d, sees it: %s" % (len(results), "Connection preferences" in said), flush=True)
            delta = {"content": "Listo, estoy en Conexiones"} if results else call("phone_do_steps", {"steps": [
                {"action": "tap", "text": "Connection preferences"}]})
        elif "busca " in said: # a word typed into Settings' search
            word = re.search(r"busca (\S+) en", said).group(1)
            print("searches: %s %d" % (word, len(results)), flush=True)
            time.sleep(1)
            row = re.search(r"\[(\d+)\] \S+ \"Search settings\"", results[-1]["content"], re.I) if results else None
            if not results:
                delta = call("phone_open_app", {"app": "Settings"})
            elif len(results) == 1 and row:
                delta = call("phone_tap", {"element": int(row.group(1))})
            elif len(results) == 2:
                delta = call("phone_type_text", {"text": word})
            else:
                print("search said: " + results[-1]["content"][:200].replace("\n", " | "), flush=True)
                delta = {"content": "Listo, buscado"}
        elif "corregible" in said: # corrected by voice while it works, or while it thinks
            told = any("said this to correct you" in str(m["content"]) for m in body["messages"])
            print("corregible: %d results, corrected: %s" % (len(results), told), flush=True)
            if told:
                time.sleep(0.3)
                delta = {"content": "Listo, corregido"}
            elif "lenta" in said:
                time.sleep(9)
                delta = call("phone_open_app", {"app": "Settings"}) if not results else {"content": "Hecho lo de antes"}
            elif results:
                delta = {"content": "No me he enterado"}
            else:
                time.sleep(1)
                delta = call("phone_do_steps", {"steps": [{"action": "open_app", "app": "Settings"}, {"action": "tap", "text": "Connected devices"},
                    {"action": "wait", "ms": 4000}, {"action": "tap", "text": "Connection preferences"}, {"action": "wait", "ms": 1000}]})
        elif "plan corto" in said or "plan largo" in said: # the whole task in one answer, after the same think
            print("plan: %d" % len(results), flush=True)
            time.sleep(1.5)
            if results:
                print("plan said: " + results[-1]["content"][:900].replace("\n", " | "), flush=True)
                done = re.search(r"Done (\d+) of (\d+) steps", results[-1]["content"])
                delta = {"content": "Listo, plan hecho" if done and done.group(1) == done.group(2) else "Plan a medias"}
            elif "corto" in said: # what "Conexiones" does step by step
                delta = call("phone_do_steps", {"steps": [{"action": "open_app", "app": "Settings"},
                    {"action": "tap", "text": "Connected devices"}, {"action": "tap", "text": "Connection preferences"}]})
            else: # something that isn't there, a row further down, two ways, and another place
                delta = call("phone_do_steps", {"steps": [{"action": "open_app", "app": "Settings"},
                    {"action": "tap", "text": "No thanks", "optional": True}, {"action": "tap", "text": "System"},
                    {"if": "Date & time", "action": "tap", "text": "Date & time"}, {"if": "Date & time", "action": "press", "button": "back"},
                    {"unless": "Date & time", "action": "tap", "text": "Never there"},
                    {"action": "open_app", "page": "bluetooth"}, {"action": "wait_for", "text": "Pair new device"}]})
        elif "Conexiones" in said: # several steps, each after a think: with and without thinking ahead
            guess = results and results[-1]["content"].startswith("(From Buddy: this is being done")
            print("conexiones: %s %d" % ("ahead" if guess else "usual", len(results)), flush=True)
            time.sleep(1.5)
            want = {1: "Connected devices", 2: "Connection preferences"}.get(len(results))
            if not results:
                delta = call("phone_open_app", {"app": "Settings"})
            elif want and guess:
                delta = call("phone_do_steps", {"steps": [{"action": "tap", "text": want}]})
            elif want:
                row = re.search(r"\[(\d+)\] \S+ \"%s\"" % want, results[-1]["content"])
                delta = call("phone_tap", {"element": int(row.group(1))}) if row else {"content": "No veo " + want}
                if not row:
                    print("not there: " + " | ".join(re.findall(r'"([^"]+)"', results[-1]["content"].split("com.android.systemui]")[0] + results[-1]["content"].split("## ")[-1]))[:1500], flush=True)
            else:
                delta = {"content": "?" if guess else "Listo, estoy en Conexiones"}
        elif not results:
            delta = call("phone_open_app", {"app": "Settings"})
        elif len(results) == 1:
            print("open_app said: " + results[0]["content"][:200].replace("\n", " | "), flush=True)
            delta = call("phone_scroll", {"direction": "down"})
        elif len(results) == 2: # one of each movement, to time them all
            delta = call("phone_scroll", {"direction": "up"})
        elif len(results) == 3:
            row = re.search(r"\[(\d+)\] [^\n]*\{[^}\n]*click", results[2]["content"].split("com.android.settings")[-1])
            delta = call("phone_tap", {"element": int(row.group(1)) if row else 0})
        elif len(results) == 4:
            print("tap said: " + results[3]["content"][:120].replace("\n", " | "), flush=True)
            delta = call("phone_press", {"button": "back"})
        else:
            ok = "The screen now" in results[0]["content"] and results[1]["content"].startswith("Scrolled")
            delta = {"content": "Listo, estoy en Ajustes" if ok else "No: " + results[0]["content"][:200]}
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.end_headers()
        # (with an end: OpenCode asks again for an answer that has none)
        for d, end in ((delta, None), ({}, "tool_calls" if "tool_calls" in delta else "stop")):
            self.wfile.write(("data: %s\n\n" % json.dumps({"id": "1", "object": "chat.completion.chunk", "model": "stand-in",
                "choices": [{"index": 0, "delta": d, "finish_reason": end}]})).encode())
        self.wfile.write(b"data: [DONE]\n\n")
        last[0] = time.time()


def call(name, args):
    return {"tool_calls": [{"index": 0, "id": "c%d" % time.time_ns(), "type": "function",
                            "function": {"name": name, "arguments": json.dumps(args)}}]}


ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1])), Service).serve_forever()
