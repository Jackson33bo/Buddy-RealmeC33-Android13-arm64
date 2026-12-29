import unittest

from buddy_desktop.agent import mcp, safety, screen


class Safety(unittest.TestCase):
    def test_labels(self):
        for label in ("Enviar", "Send message", "Eliminar", "Comprar ahora", "Cerrar sesión"):
            self.assertTrue(safety.risky_label(label), label)
        for label in ("Buscar", "Nueva pestaña", "Postal", "Settings"):
            self.assertFalse(safety.risky_label(label), label)

    def test_keys(self):
        self.assertTrue(safety.key_needs_yes("enter", "gnome-terminal"))
        self.assertTrue(safety.key_needs_yes("ctrl+m", "xterm, XTerm"))
        self.assertTrue(safety.key_needs_yes("shift+delete", "nautilus"))
        self.assertTrue(safety.key_needs_yes("Return", "telegram-desktop"))
        self.assertFalse(safety.key_needs_yes("enter", "firefox"))


class Protocol(unittest.TestCase):
    def test_list_and_unknown(self):
        t = mcp.Tools(confirm=lambda q: False)
        names = [s["name"] for s in mcp.handle(t, {"id": 1, "method": "tools/list"})["result"]["tools"]]
        self.assertIn("read_screen", names)
        bad = mcp.handle(t, {"id": 2, "method": "tools/call", "params": {"name": "_act", "arguments": {}}})
        self.assertTrue(bad["result"]["isError"])
        self.assertIsNone(mcp.handle(t, {"method": "notifications/initialized"}))

    def test_denied_click_and_password(self):
        t = mcp.Tools(confirm=lambda q: False)
        t.elements = [screen.Element(1, "push button", "Enviar", 0, 0, 10, 10),
                      screen.Element(2, "password text", "", 0, 20, 10, 10, password=True)]
        self.assertTrue(t.click(element=1).startswith("DENIED"))
        self.assertTrue(t.click(x=5, y=5).startswith("DENIED"))
        self.assertTrue(t.type_text("x", element=2).startswith("Not typed"))


if __name__ == "__main__":
    unittest.main()
