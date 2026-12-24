"""Protocol checks without a network connection or real desktop input."""
import runpy
import sys
import unittest
from pathlib import Path
from unittest.mock import MagicMock, call, patch


class CompanionTests(unittest.TestCase):
    def setUp(self):
        fake = {name: MagicMock() for name in ("pynput", "pynput.keyboard", "pynput.mouse")}
        with patch.dict(sys.modules, fake):
            self.server = runpy.run_path(str(Path(__file__).with_name("server.py")))
        self.keyboard = self.server["keyboard"]
        self.mouse = self.server["mouse"]
        self.key = self.server["Key"]

    def send(self, *chunks):
        conn = MagicMock()
        conn.recv.side_effect = [*chunks, b""]
        self.server["handle_client"](conn, ("mock", 0))
        conn.close.assert_called_once()

    def test_space_caps_and_modified_navigation(self):
        self.send(b" \0__COMBO__:CAPS\0__COMBO__:MOD_2_", b"LEFT\0")
        self.assertEqual(self.keyboard.method_calls, [
            call.press(" "), call.release(" "),
            call.press(self.key.caps_lock), call.release(self.key.caps_lock),
            call.press(self.key.shift), call.press(self.key.left),
            call.release(self.key.left), call.release(self.key.shift)])

    def test_interrupted_drag(self):
        self.send(b"__MOUSE_BTN__:left:1\0__MOUSE_MOVE__:3:-5\0")
        button = self.server["Button"].left
        self.assertEqual(self.mouse.method_calls, [
            call.press(button), call.move(3, -5), call.release(button)])

    def test_no_duplicate_release(self):
        self.send(b"__MOUSE_BTN__:right:1\0__MOUSE_BTN__:right:0\0")
        self.mouse.release.assert_called_once_with(self.server["Button"].right)


if __name__ == "__main__":
    unittest.main()
