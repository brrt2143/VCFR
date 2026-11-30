#!/usr/bin/env python3
"""Prueba acústica local del catálogo Android con voz sintetizada.

Uso: python3 android/tools/test-spanish-speech.py /ruta/vosk-model-small-es-0.42
Requiere el paquete Python vosk, eSpeak NG, FFmpeg y un JDK en PATH.
No accede al micrófono ni descarga modelos.
"""
import argparse
import json
import subprocess
import tempfile
from pathlib import Path

from vosk import KaldiRecognizer, Model, SetLogLevel


# El puente invoca las mismas funciones de gramática e interpretación que la app.
BRIDGE = """
import org.vcfr.android.CommandParser;

public class SpeechProbe {
    public static void main(String[] args) {
        if (args.length == 0) {
            System.out.println(CommandParser.spanishGrammar());
        } else {
            for (String phrase : args) {
                System.out.println(CommandParser.parse(phrase, "es"));
            }
        }
    }
}
"""

CASES = [
    ("ayuda", "help"), ("siguiente frase", "next"), ("frase anterior", "previous"),
    ("explícame esto", "explain_sentence"), ("leer notas", "desktop_reader"),
    ("continúa", "play"), ("lista de comandos", "help"), ("pausa", "pause"),
    ("subraya esta frase", "highlight_sentence"), ("marca esta frase", "highlight_sentence"), ("explica esta frase", "explain_sentence"),
    ("el cielo es azul", "unknown"),
]


def transcribe(model, grammar, phrase):
    wave = subprocess.check_output(["espeak-ng", "-v", "es", "-s", "145", "--stdout", phrase])
    pcm = subprocess.check_output([
        "ffmpeg", "-loglevel", "error", "-i", "pipe:0", "-ar", "16000",
        "-ac", "1", "-f", "s16le", "pipe:1",
    ], input=wave)
    recognizer = KaldiRecognizer(model, 16000, grammar)
    segments = []
    if recognizer.AcceptWaveform(pcm):
        segments.append(json.loads(recognizer.Result())["text"])
    segments.append(json.loads(recognizer.FinalResult())["text"])
    return " ".join(segment for segment in segments if segment)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model", type=Path, help="Directorio del modelo español descomprimido")
    args = parser.parse_args()
    if not args.model.is_dir():
        parser.error(f"No se encuentra el modelo en {args.model}")

    SetLogLevel(-1)
    model = Model(str(args.model))
    android = Path(__file__).resolve().parents[1]
    command_parser = android / "app/src/main/java/org/vcfr/android/CommandParser.java"
    with tempfile.TemporaryDirectory() as work:
        bridge = Path(work) / "SpeechProbe.java"
        bridge.write_text(BRIDGE, encoding="utf-8")
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", work, command_parser, bridge], check=True)
        probe = ["java", "-cp", work, "SpeechProbe"]
        grammar = subprocess.check_output(probe, text=True).strip()
        transcripts = [transcribe(model, grammar, phrase) for phrase, _ in CASES]
        actions = subprocess.check_output([*probe, *transcripts], text=True).splitlines()

    passed = True
    for (phrase, expected), transcript, action in zip(CASES, transcripts, actions, strict=True):
        print(f"{phrase!r} → {transcript!r} → {action} (esperado {expected})")
        passed = passed and action == expected
    return 0 if passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
