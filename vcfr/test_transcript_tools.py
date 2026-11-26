import unittest

from .subtitles import render_srt
from .video_notes import TranscriptSegment


class SubtitleTests(unittest.TestCase):
    def test_numbering_rounding_and_multiline(self):
        segments = [TranscriptSegment(0, 1, " "), TranscriptSegment(59.9999, 61.2, "¡Sí!\n\nHola")]
        self.assertEqual(render_srt(segments), "1\n00:01:00,000 --> 00:01:01,200\n¡Sí!\nHola\n")


class SearchTests(unittest.TestCase):
    def test_wrap_and_accents(self):
        from .segment_search import find_next

        parts = [TranscriptSegment(i, i + 1, s) for i, s in enumerate(("Árbol", "dos", "árboles"))]
        self.assertEqual(find_next(parts, 0, " arbol "), 2)
        self.assertEqual(find_next(parts, 2, "ÁRBOL"), 0)
        self.assertIsNone(find_next(parts, 0, " "))
        self.assertIsNone(find_next([], 0, "uno"))
