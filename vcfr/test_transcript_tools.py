import unittest

from .subtitles import render_srt
from .video_notes import TranscriptSegment


class SubtitleTests(unittest.TestCase):
    def test_numbering_rounding_and_multiline(self):
        segments = [TranscriptSegment(0, 1, " "), TranscriptSegment(59.9999, 61.2, "¡Sí!\n\nHola")]
        self.assertEqual(render_srt(segments), "1\n00:01:00,000 --> 00:01:01,200\n¡Sí!\nHola\n")
