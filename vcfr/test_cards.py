import unittest
from .card_ui import format_card


class AnkiExport(unittest.TestCase):
    def test_multiline_unicode_and_reference(self):
        for source in ("Una charla · 00:42:08", "Don Quijote · Capítulo I"):
            lines = format_card("¿Qué?\t¿Por qué?", "A < B\ny C", source).splitlines()
            self.assertEqual(lines[:2], ["#separator:Tab", "#html:true"])
            front, back = lines[2].split("\t")
            self.assertIn("¿Qué?", front)
            self.assertIn("A &lt; B<br>y C", back)
            self.assertIn(source, back)

    def test_incomplete_card(self):
        with self.assertRaises(ValueError):
            format_card(" ", "respuesta", "libro")
