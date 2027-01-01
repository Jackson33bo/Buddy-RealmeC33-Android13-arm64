import unittest
from unittest import mock

from buddy_desktop.agent import insist, local, mcp, plan, runner, safety, screen


class Plans(unittest.TestCase):
    def test_read(self):
        self.assertEqual([{"tool": "open_app", "name": "Editor de texto"}, {"optional": True, "tool": "click", "name": "Ahora no"},
                          {"tool": "type_text", "text": '"hola" > adiós'}, {"tool": "type_text", "field": "Nombre", "text": "a > b"},
                          {"unless": "Listo", "tool": "press", "keys": "ctrl+s"}, {"tool": "wait_for", "text": "Guardado"}],
                         plan.read('open Editor de texto\n?tap "Ahora no"\n\ntype "hola" > adiós\nfill Nombre > a > b\n'
                                   'unless Listo: press ctrl+s\nwait Guardado'))

    def test_bad_lines(self):
        for bad in ("", "tap", "fill Nombre", "if Algo tap X", "scroll dentro", "rm -rf /"):
            with self.assertRaises(plan.PlanError):
                plan.read(bad)
        with self.assertRaisesRegex(plan.PlanError, "line 2"):
            plan.read("open X\nvuela")

    def test_back_to_lines(self):
        text = "open Editor\n?tap Ahora no\nif Aviso: double Cerrar\nfill Nombre > {value}\nsubmit hola\nscroll down\nwait Listo"
        self.assertEqual(text, plan.short(plan.read(text)))
        self.assertIsNone(plan.short([{"tool": "click", "name": "x", "odd": 1}]))


class WithoutAI(unittest.TestCase):
    APPS = ["Firefox", "Editor de texto", "Calculadora"]

    def test_orders(self):
        for said, want in {"Sube el volumen": ("volume+", 10), "Vexa, baja el volumen un poco, por favor": ("volume+", -5),
                           "pon el volumen al 30%": ("volume=", 30), "silencia el sonido": ("volume=", 0),
                           "siguiente canción": ("next", None), "haz una captura de pantalla": ("shot", None),
                           "¿Puedes abrir la aplicación Firefox, por favor?": ("open", "Firefox"),
                           "abre el editor de texto": ("open", "Editor de texto")}.items():
            self.assertEqual(want, local.order(said, self.APPS), said)

    def test_the_rest_is_for_the_agent(self):
        for said in ("abre Firefox y busca el tiempo", "abre YouTube", "sube el volumen, y abre Firefox", "pon el volumen al 300",
                     "no abras Firefox", "¿qué es una pausa?", "abre Firefox cuando llegue a casa"):
            self.assertIsNone(local.order(said, self.APPS), said)


class Insistent(unittest.TestCase):
    def test_again(self):
        self.assertTrue(insist.again("Voy por la mitad", False, False))
        self.assertFalse(insist.again("Hecho [TASK_DONE]", False, False))
        self.assertTrue(insist.again("No he podido [TASK_DONE]", False, False))
        self.assertFalse(insist.again("No he podido [TASK_DONE]", False, True))
        self.assertFalse(insist.again("Falta tu contraseña [NEEDS_USER]", False, False))
        self.assertFalse(insist.again("Voy por la mitad", True, False))
        self.assertEqual("Hecho", insist.strip("Hecho [TASK_DONE]"))

    def test_runs_until_done(self):
        said = iter([(True, "Voy por la mitad", "s"), (False, "Error", "s"), (True, "Ya está [TASK_DONE]", "s")])
        orders = []

        def turn(job, order, *_):
            orders.append(order)
            return next(said)
        memory = mock.Mock(command=lambda o: None, context=lambda o: "")
        with mock.patch.object(runner, "_turn", turn), mock.patch.object(insist, "wait", lambda n: 0), \
                mock.patch.object(runner.screen, "apps", dict), mock.patch.object(runner.install, "find", lambda n: "/x"):
            self.assertEqual("Ya está", runner.run_order("haz algo largo", runner.Job(insistent=True), memory))
        self.assertEqual(3, len(orders))
        self.assertIn("cut off by an error", orders[2])


class Agents(unittest.TestCase):
    def test_only_its_tools(self):
        import json
        import tempfile
        from pathlib import Path
        with tempfile.TemporaryDirectory() as d:
            cmd, _ = runner._command(runner.Job(engine="claude"), "claude", "--hola", Path(d), "P", {}, "")
            self.assertEqual("", cmd[cmd.index("--tools") + 1])
            self.assertEqual(["--", "--hola"], cmd[-2:])
            _, env = runner._command(runner.Job(), "opencode", "hola", Path(d), "P", {}, "")
            # (the free models don't answer without OpenCode's own tools: they are there, and turned down)
            self.assertEqual({"*": "ask", "buddy_*": "allow"}, json.loads(env["OPENCODE_CONFIG_CONTENT"])["permission"])
            _, env = runner._command(runner.Job(model="anthropic/x"), "opencode", "hola", Path(d), "P", {}, "")
            self.assertEqual({"*": "deny", "buddy_*": "allow"}, json.loads(env["OPENCODE_CONFIG_CONTENT"])["permission"])

    def test_what_they_say(self):
        self.assertEqual(("s", "Hola", ""), runner._hear("opencode", {"type": "text", "sessionID": "s", "part": {"text": "Hola"}}))
        self.assertEqual("Free usage limit reached", runner._hear("opencode", {"type": "error", "error": {
            "name": "APIError", "data": {"message": "Free usage limit reached"}}})[2])
        self.assertIn("OpenCode", runner._explain("Free usage limit reached", "opencode"))
        self.assertEqual("", runner._hear("claude", {"type": "result", "result": "bien", "session_id": "s"})[2])
        self.assertEqual("mal", runner._hear("claude", {"type": "result", "result": "mal", "is_error": True})[2])


class Finding(unittest.TestCase):
    def setUp(self):
        self.all = [screen.Element(1, "push button", "Guardar", 0, 0, 50, 20, usable=True),
                    screen.Element(2, "push button", "Guardar como…", 60, 0, 50, 20, usable=True),
                    screen.Element(3, "menu item", "Selec All", 0, 50, 50, 20, usable=True),
                    screen.Element(4, "push button", "Abrir", 0, 90, 50, 20, usable=True),
                    screen.Element(5, "push button", "Abrir", 200, 90, 50, 20, usable=True)]

    def test_find(self):
        self.assertEqual(1, screen.find(self.all, "guardar").id)
        self.assertEqual(2, screen.find(self.all, "Guardar como").id)
        self.assertEqual(3, screen.find(self.all, "Select All").id)
        for bad in ("Abrir", "Borrar"):
            with self.assertRaises(screen.ScreenError):
                screen.find(self.all, bad)

    def test_a_misread_word_still_asks(self):
        asked = []
        t = mcp.Tools(confirm=lambda q: asked.append(q) or False, env={})
        with mock.patch.object(screen, "read_elements", lambda: [screen.Element(1, "menu item", "Elimlnar", 0, 0, 9, 9, usable=True)]), \
                mock.patch.object(screen, "active_window", lambda: ("a", "b", 1)), mock.patch.object(screen, "windows", list):
            self.assertIn("DENIED", t.call("do_steps", {"plan": "tap Eliminar"}))
        self.assertEqual(1, len(asked))


class Later(unittest.TestCase):
    def setUp(self):
        import tempfile
        from pathlib import Path
        from buddy_desktop.core import tasks
        self.tasks, folder = tasks, tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        patch = mock.patch.object(tasks, "FILE", Path(folder.name) / "tasks.json")
        patch.start()
        self.addCleanup(patch.stop)
        self.now = self.at(2027, 1, 1, 9)  # a Friday

    @staticmethod
    def at(*when):
        from datetime import datetime
        return datetime(*when).timestamp()

    def test_once(self):
        t = self.tasks.add("abre el correo", "08:00", now=self.now)
        self.assertEqual(self.at(2027, 1, 2, 8), t["at"])
        self.assertEqual(([], []), self.tasks.due(self.now))
        self.assertEqual("abre el correo", self.tasks.due(t["at"] + 5)[0][0]["order"])
        self.assertEqual([], self.tasks.every())
        for when, repeat in (("2026-12-31 08:00", "once"), ("mañana", "once"), ("08:00", "always")):
            with self.assertRaises(ValueError):
                self.tasks.add("x", when, repeat, now=self.now)

    def test_again(self):
        self.tasks.add("lee las noticias", "08:00", "weekdays", now=self.now)
        t = self.tasks.every()[0]
        self.assertEqual(self.at(2027, 1, 4, 8), t["at"])  # Monday
        self.assertEqual(1, len(self.tasks.due(t["at"] + 60)[0]))
        self.assertEqual(self.at(2027, 1, 5, 8), self.tasks.every()[0]["at"])
        do, missed = self.tasks.due(self.at(2027, 1, 8, 20))  # it was off for days
        self.assertEqual((0, 1), (len(do), len(missed)))
        self.assertEqual(self.at(2027, 1, 11, 8), self.tasks.every()[0]["at"])
        self.assertTrue(self.tasks.remove(t["id"]))
        self.assertFalse(self.tasks.remove(t["id"]))

    def test_the_user_allows_it(self):
        t = mcp.Tools(confirm=lambda q: False, env={})
        self.assertIn("DENIED", t.call("schedule_task", {"order": "x", "when": "08:00", "repeat": "day"}))
        self.assertEqual([], self.tasks.every())


class Hearing(unittest.TestCase):
    def test_without_its_name(self):
        from buddy_desktop.voice.offline import clean
        for said, want in {"Vexa, abre el reloj.": "Abre el reloj.", "Oye, bexa abre el reloj": "Abre el reloj", "¿Vexa?": "",
                           "Bexa, ¿qué hora es?": "Qué hora es?", "Becas para estudiar": "Becas para estudiar",
                           "abre el reloj": "Abre el reloj"}.items():
            self.assertEqual(want, clean(said), said)
        self.assertEqual("Abre el reloj.", clean("Vex abre el reloj.", True))
        self.assertEqual("Abre el reloj.", clean("Abre el reloj.", True))
        self.assertEqual("Dice mi madre que sí", clean("dice mi madre que sí"))



class ToolsGoOn(unittest.TestCase):
    def test_any_error_is_told(self):
        """One that ended the process would leave the agent without tools."""
        from unittest import mock
        from buddy_desktop.agent import mcp
        tools = mcp.Tools({})
        with mock.patch.object(tools, "call", side_effect=KeyError("x")):
            got = mcp.handle(tools, {"id": 1, "method": "tools/call", "params": {"name": "read_screen", "arguments": {}}})
        self.assertTrue(got["result"]["isError"])


class NewVersions(unittest.TestCase):
    def test_newest(self):
        from buddy_desktop.core import update
        from buddy_desktop import __version__
        from pathlib import Path
        self.assertIn(f'version = "{__version__}"', (Path(__file__).parents[1] / "pyproject.toml").read_text())

        def release(tag, name="", sha="a" * 64, **more):
            v = tag.removeprefix("linux-v")
            return {"tag_name": tag, "assets": [{"name": name or f"vexa_{v}_all.deb", "digest": f"sha256:{sha}", "size": 5,
                    "browser_download_url": more.pop("url", f"https://github.com/Jackson33bo/vexa/releases/download/{tag}/vexa_{v}_all.deb")}], **more}
        every = [release("v2.13.20"), release("linux-v0.9.0"), release("linux-v0.10.0"), release("linux-v0.11.0", draft=True),
                 release("linux-v0.12.0", sha="x"), release("linux-v0.13.0", url="https://example.com/vexa.deb")]
        self.assertEqual(update.newest(every, "0.9.0")["version"], "0.10.0")
        self.assertIsNone(update.newest(every, "0.10.0"))


class Speaking(unittest.TestCase):
    def test_sentences(self):
        from buddy_desktop.voice.natural import sentences
        self.assertEqual(sentences("Listo. **He abierto** el [menú](http://a.b/c).\n- Pan\n- Leche\n¿Algo más?  Mira https://www.ejemplo.com/uno"),
                         ["Listo. He abierto el menú.", "Pan. Leche. ¿Algo más? Mira www.ejemplo.com"])
        self.assertEqual(sentences(" \n "), [])
        self.assertLess(len(" ".join(sentences("Una frase cualquiera. " * 200))), 800)

if __name__ == "__main__":
    unittest.main()
