"""A stand-in for a model (OpenAI's chat API and Anthropic's), for the tests on a virtual desktop: it always plans the same,
so what is tested is Vexa. Usage: stand_in.py <port>"""
import json
import re
import sys
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PLANS = {
    "compra": "open Text Editor\n?tap No, thanks\ntype Lista de la compra: pan y leche\nwait Lista de la compra",
    "calcula": "open Calculator\n?tap Ahora no\ntype 12*12\npress enter\nwait 144",
    "borra": "open Text Editor\ntap Delete everything",
    "busca": "open Text Editor\nright pan y leche\ntap Select All\npress escape\ntap Open\nwait Search Documents\npress escape",
    "falla": "open Text Editor\ntap Esto no existe",
}


def answer(said: str, results: list[str]) -> tuple[str, dict] | str:
    """What the model does next: a tool and its arguments, or its words."""
    if "pregunta" in said:
        return ("ask_user", {"question": "¿Cuál prefieres?", "options": ["Rojo", "Azul"]}) if not results else results[-1]
    if "permiso" in said:
        return ("confirm_action", {"what": "Enviar «hola» a Ana"}) if not results else results[-1]
    if "insiste" in said or "insistent mode" in said and "Look at how things stand" in said:
        return "Hecho [TASK_DONE]" if "Look at how things stand" in said else "No he podido."
    for word, plan in PLANS.items():
        if word in said:
            if not results:
                return "do_steps", {"plan": plan}
            done = re.search(r"Done (\d+) of (\d+) steps", results[-1])
            return "Listo." if done and done[1] == done[2] else "No pude: " + results[-1][:300]
    return "Hola, soy Vexa."


class Model(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def do_GET(self):
        self.reply("application/json", b'{"data": []}')

    def reply(self, kind, data):
        self.send_response(200)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))) or b"{}")
        anthropic = "/messages" in self.path
        said, results = "", []
        for m in body.get("messages", []):
            parts = m["content"] if isinstance(m.get("content"), list) else [{"type": "text", "text": m.get("content") or ""}]
            if m["role"] == "tool":
                results.append(" ".join(p.get("text", "") for p in parts))
            for p in parts:
                if p.get("type") == "tool_result":
                    c = p.get("content")
                    results.append(c if isinstance(c, str) else " ".join(x.get("text", "") for x in c or []))
                elif m["role"] == "user" and p.get("type") == "text" and "<system-reminder>" not in p["text"]:
                    said, results = p["text"], []
        tools = [t.get("name") or t.get("function", {}).get("name") for t in body.get("tools", [])]
        what = answer(said, results) if tools else "Título"
        print(json.dumps({"said": said[-80:], "results": len(results), "tools": tools, "does": what}, ensure_ascii=False), flush=True)
        name = next((t for t in tools if isinstance(what, tuple) and t.endswith(what[0])), "")
        events = self.anthropic(what, name) if anthropic else self.openai(what, name)
        self.reply("text/event-stream", "".join(events).encode())

    @staticmethod
    def openai(what, name):
        delta = {"role": "assistant", "content": what} if isinstance(what, str) else {"role": "assistant", "tool_calls": [
            {"index": 0, "id": "c" + uuid.uuid4().hex, "type": "function", "function": {"name": name, "arguments": json.dumps(what[1])}}]}
        for d, why in ((delta, None), ({}, "stop" if isinstance(what, str) else "tool_calls")):
            yield "data: " + json.dumps({"id": "x", "object": "chat.completion.chunk", "created": 1, "model": "m", "choices": [
                {"index": 0, "delta": d, "finish_reason": why}]}) + "\n\n"
        yield "data: [DONE]\n\n"

    @staticmethod
    def anthropic(what, name):
        text = isinstance(what, str)
        block = {"type": "text", "text": ""} if text else {"type": "tool_use", "id": "t" + uuid.uuid4().hex, "name": name, "input": {}}
        delta = {"type": "text_delta", "text": what} if text else {"type": "input_json_delta", "partial_json": json.dumps(what[1])}
        for e in ({"type": "message_start", "message": {"id": "m" + uuid.uuid4().hex, "type": "message", "role": "assistant", "model": "m", "content": [],
                                                       "stop_reason": None, "usage": {"input_tokens": 1, "output_tokens": 1}}},
                  {"type": "content_block_start", "index": 0, "content_block": block},
                  {"type": "content_block_delta", "index": 0, "delta": delta}, {"type": "content_block_stop", "index": 0},
                  {"type": "message_delta", "delta": {"stop_reason": "end_turn" if text else "tool_use"}, "usage": {"output_tokens": 1}},
                  {"type": "message_stop"}):
            yield f"event: {e['type']}\ndata: {json.dumps(e)}\n\n"


ThreadingHTTPServer(("127.0.0.1", int(sys.argv[1])), Model).serve_forever()
