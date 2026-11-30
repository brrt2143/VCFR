"""Find text in a transcript, wrapping after the last segment."""

import unicodedata


def _search_text(text):
    decomposed = unicodedata.normalize("NFD", text.casefold())
    return "".join(char for char in decomposed if not unicodedata.combining(char))


def find_next(segments, current, query):
    needle = _search_text(query.strip())
    if needle:
        for offset in range(1, len(segments) + 1):
            index = (current + offset) % len(segments)
            if needle in _search_text(segments[index].text):
                return index
    return None
