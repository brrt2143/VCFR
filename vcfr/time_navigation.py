"""Map user-entered media times to a transcript segment."""

import re


def segment_at_time(segments, value):
    parts = value.strip().split(":")
    if not 1 <= len(parts) <= 3 or any(not re.fullmatch(r"[0-9]+", part) for part in parts):
        raise ValueError("Escribe segundos, MM:SS o HH:MM:SS.")
    if any(len(part) != 2 or int(part) >= 60 for part in parts[1:]):
        raise ValueError("Usa dos dígitos entre 00 y 59 después de cada separador.")
    seconds = 0
    for part in parts:
        seconds = seconds * 60 + int(part)
    if not segments:
        raise ValueError("La transcripción no tiene fragmentos.")
    if seconds < segments[0].start:
        raise ValueError("El tiempo indicado es anterior al primer fragmento.")
    for index, segment in enumerate(segments):
        if seconds < segment.end or seconds <= segment.start:
            return index
    raise ValueError("El tiempo indicado supera la transcripción.")
