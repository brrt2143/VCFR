"""Portable subtitle output for transcribed audio and video."""


def _timestamp(milliseconds):
    seconds, millis = divmod(milliseconds, 1000)
    minutes, seconds = divmod(seconds, 60)
    hours, minutes = divmod(minutes, 60)
    return f"{hours:02}:{minutes:02}:{seconds:02},{millis:03}"


def render_srt(segments):
    cues = []
    for part in segments:
        lines = [line.strip() for line in part.text.splitlines() if line.strip()]
        if not lines:
            continue
        start = max(0, round(part.start * 1000))
        end = max(start + 1, round(part.end * 1000))
        interval = f"{_timestamp(start)} --> {_timestamp(end)}"
        cues.append("\n".join([str(len(cues) + 1), interval, *lines]))
    return "\n\n".join(cues) + ("\n" if cues else "")
