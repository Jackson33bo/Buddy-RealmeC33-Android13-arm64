import json
import tempfile
import unittest
from pathlib import Path
from unittest import mock

from buddy_desktop.agent import mcp, memory, runner, screen


class MemoryTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.m = memory.Memory(Path(self.dir.name))

    def tearDown(self):
        self.dir.cleanup()

    def test_facts(self):
        self.assertTrue(self.m.command("Oye, recuerda que mi madre es Ana.").startswith("Apuntado"))
        self.assertIn("mi madre es Ana", self.m.context("llama a mi madre"))
        self.assertTrue(self.m.command("recuerda que la contraseña es hola").startswith("No lo guardo"))
        self.assertEqual("Olvidado.", self.m.command("olvida lo de mi madre"))
        self.assertEqual("", self.m.context("llama a mi madre"))
        self.assertIsNone(self.m.command("abre el editor"))

    def test_shortcut_mistake_and_wrong(self):
        steps = [{"tool": "open_app", "name": "Editor"}, {"tool": "type_text", "text": "{value}"}]
        self.m.record("abre el editor y escribe hola", "hecho", [], steps)
        self.assertIn("do_steps", self.m.context("Buddy, abre el editor y escribe hola"))
        self.assertNotIn("do_steps", self.m.context("abre el editor y escribe adiós"))
        self.m.command("eso está mal")
        context = self.m.context("abre el editor y escribe hola")
        self.assertNotIn("do_steps", context)
        self.assertIn("went wrong", context)

    def test_long_numbers_not_kept(self):
        self.m.record("llama al 612 345 678", "hecho", [], None)
        self.assertIn("apuntadas: 0", self.m.show())


class TeamTest(unittest.TestCase):
    def test_split_needs_yes(self):
        with tempfile.TemporaryDirectory() as d:
            env = {"BUDDY_TEAM_FILE": str(Path(d) / "team.json")}
            no = mcp.Tools(confirm=lambda q: False, env=env)
            self.assertIn("said no", no.call("split_task", {"tasks": ["a", "b"]}))
            self.assertFalse(Path(env["BUDDY_TEAM_FILE"]).exists())
            yes = mcp.Tools(confirm=lambda q: True, env=env)
            yes.call("split_task", {"tasks": ["a", "b"]})
            self.assertEqual(["a", "b"], json.loads(Path(env["BUDDY_TEAM_FILE"]).read_text()))

    def test_member_needs_its_window(self):
        t = mcp.Tools(confirm=lambda q: True, env={"BUDDY_SLOT": "1/2"})
        with self.assertRaises(screen.ScreenError):
            t.call("type_text", {"text": "x"})
        self.assertIn("Not available", t.call("split_task", {"tasks": ["a", "b"]}))

    def test_cells_and_recipe(self):
        self.assertEqual((960, 0, 960, 1080), screen.cell(1, 2, 1920, 1080))
        self.assertEqual((0, 540, 960, 540), screen.cell(2, 4, 1920, 1080))
        log = [{"tool": "open_app", "args": {"name": "Editor"}, "ok": True, "label": ""},
               {"tool": "click", "args": {"element": 3}, "ok": True, "label": "Nuevo"}]
        self.assertEqual([{"tool": "open_app", "name": "Editor"}, {"tool": "click", "name": "Nuevo"}],
                         runner.recipe(log))
        log[1]["label"] = ""
        self.assertIsNone(runner.recipe(log))


if __name__ == "__main__":
    unittest.main()
