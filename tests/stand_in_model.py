#!/usr/bin/env python3
"""A stand-in for a Chat Completions service, for tests/device.sh: opens Settings, scrolls, taps, goes back, then says what it saw.
It writes down what it was sent, so the test's log shows the size and pace of the requests."""
import json
import re
import sys
import time
from http.server import BaseHTTPRequestHandler, HTTPServer

last = [0.0]


class Service(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def do_POST(self):
        raw = self.rfile.read(int(self.headers["Content-Length"]))
        body = json.loads(raw)
        results = [m for m in body["messages"] if m["role"] == "tool"]
        now = time.time()
        print("request %d: %d bytes, %d tools, %d ms after the last answer" % (
            len(results) + 1, len(raw), len(body.get("tools", [])), (now - last[0]) * 1000 if last[0] else 0), flush=True)
        if not results:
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
        self.wfile.write(("data: %s\n\ndata: [DONE]\n\n" % json.dumps({"choices": [{"index": 0, "delta": delta}]})).encode())
        last[0] = time.time()


def call(name, args):
    return {"tool_calls": [{"index": 0, "id": "c%d" % time.time_ns(), "type": "function",
                            "function": {"name": name, "arguments": json.dumps(args)}}]}


HTTPServer(("0.0.0.0", int(sys.argv[1])), Service).serve_forever()
