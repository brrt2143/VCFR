#!/usr/bin/env python3
"""Comprueba la selección de una frase repetida con un EPUB sintético.

El emulador debe tener instalada la variante org.vcfr.android.prueba. La prueba
abre el libro desde Descargas, comparte una frase y comprueba los controles al
cambiar de capítulo, reiniciar VCFR y elegir una aparición.

Uso:
    python3 android/tools/test-shared-chapter.py --serial emulator-5554 [--adb adb]
"""
import argparse
import os
import re
import runpy
import shlex
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE, ACTIVITY = "org.vcfr.android.prueba", "org.vcfr.android.MainActivity"
SENTENCE = "La luciernaga vuelve."
MARK, EXPLAIN = "Subrayar y guardar en Markdown", "Explicar esta frase"
OPEN_BUTTON, CAP1, CAP2, FIXTURE = "Abrir un EPUB…", "capitulo.xhtml", "notas.xhtml", "VCFR-Confirmacion-QA"
PICKER, BUTTON_CLASS, LIST_CLASS = r"^Frase \d+ de \d+$", "android.widget.Button", "android.widget.ListView"


def chapter(first, fixture_id):
    return ('<html xmlns="http://www.w3.org/1999/xhtml" lang="es">'
            f'<head><title>{first}</title></head><body><!-- {fixture_id} -->'
            f'<p>{first}</p><p>{SENTENCE}</p></body></html>')


def build_epub(demo, path):
    module = runpy.run_path(str(demo), run_name="vcfr_shared_chapter_fixture")
    files = module["FILES"]
    files["EPUB/capitulo.xhtml"] = chapter("Capitulo uno empieza aqui.", path.stem)
    files["EPUB/notas.xhtml"] = chapter("Capitulo dos empieza aqui.", path.stem)
    module["write_epub"](path)


class Device:
    def __init__(self, adb, serial):
        self.adb, self.serial, self.screen = adb, serial, None

    def call(self, *args, timeout=90):
        try:
            return subprocess.run([self.adb, "-s", self.serial, *args],
                                  capture_output=True, text=True, timeout=timeout)
        except FileNotFoundError:
            sys.exit(f"FALLO: no se encontró el ejecutable adb: {self.adb}")
        except subprocess.TimeoutExpired:
            sys.exit(f"FALLO: adb {args[0]} excedió el tiempo límite.")

    def run(self, *args, timeout=90):
        done = self.call(*args, timeout=timeout)
        if done.returncode != 0:
            sys.exit(f"FALLO de adb ({' '.join(args)}): {(done.stderr or done.stdout).strip()}")
        return done.stdout

    def size(self):
        if self.screen is None:
            self.screen = tuple(int(v) for v in re.search(r"(\d+)x(\d+)", self.run("shell", "wm", "size")).groups())
        return self.screen

    def dump(self):
        for _ in range(5):
            self.call("shell", "uiautomator", "dump", "/sdcard/window_dump.xml", timeout=45)
            try:
                return ET.fromstring(self.call("exec-out", "cat", "/sdcard/window_dump.xml").stdout)
            except ET.ParseError:
                time.sleep(2)
        sys.exit("FALLO: uiautomator dump no devolvió XML utilizable.")


def center(el):
    left, top, right, bottom = [int(v) for v in re.findall(r"-?\d+", el.get("bounds", ""))]
    return (left + right) // 2, (top + bottom) // 2


def find(root, pred):
    return [el for el in root.iter() if pred(el)]


def node(root, pred):
    hits = find(root, pred)
    return hits[0] if hits else None


def button(root, text):
    return node(root, lambda el: el.get("text") == text and el.get("class") == BUTTON_CLASS)


def phrase_button(root):
    return node(root, lambda el: re.match(PICKER, el.get("text") or "") and el.get("class") == BUTTON_CLASS)


def picker_ready(root):
    picker = phrase_button(root)
    return picker is not None and picker.get("enabled") == "true"


def list_row(text):
    def locate(root):
        for group in find(root, lambda el: el.get("class") == LIST_CLASS):
            hits = [el for el in group.iter() if el.get("text") == text]
            if hits:
                return hits[0]
        return None
    return locate


def tap(dev, locate, what, timeout=30):
    limit = time.time() + timeout
    while time.time() < limit:
        el = locate(dev.dump())
        if el is None:
            time.sleep(1.5)
            continue
        x, y = center(el)
        w, h = dev.size()
        if 0 <= x <= w and 0 <= y <= h:
            dev.run("shell", "input", "tap", str(x), str(y))
            return
        dev.run("shell", "input", "swipe", str(w // 2), str(int(h * 0.7)), str(w // 2), str(int(h * 0.3)), "400")
        time.sleep(1)
    sys.exit(f"FALLO: no apareció «{what}» para tocar.")


def wait_for(dev, condition, timeout, what):
    limit = time.time() + timeout
    while time.time() < limit:
        if condition(dev.dump()):
            return
        time.sleep(1.5)
    sys.exit(f"FALLO: no se alcanzó {what} en {timeout}s.")


def check_state(dev, want, when, settle=lambda root: True):
    limit, last = time.time() + 30, None
    while time.time() < limit:
        root = dev.dump()
        if settle(root):
            mark, explain = button(root, MARK), button(root, EXPLAIN)
            if mark is not None and explain is not None:
                last = (mark.get("enabled") == "true", explain.get("enabled") == "true")
                if last == want:
                    print(f"OK   {when}: Subrayar {'habilitado' if last[0] else 'desactivado'}, "
                          f"Explicar {'habilitado' if last[1] else 'desactivado'}.")
                    return
        time.sleep(1.5)
    sys.exit(f"FALLO ({when}): se esperaba Subrayar/Explicar "
             f"{'habilitados' if want[0] else 'desactivados'}; último estado {last}.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="Serie de un emulador, p. ej. emulator-5554")
    parser.add_argument("--adb", default="adb", help="Ejecutable adb")
    args = parser.parse_args()
    if not args.serial.startswith("emulator-"):
        sys.exit(f"FALLO: serial no emulador rechazado: {args.serial}")
    dev = Device(args.adb, args.serial)
    row = [line.split() for line in dev.call("devices").stdout.splitlines() if line.startswith(args.serial)]
    if not row or row[0][-1:] != ["device"]:
        sys.exit(f"FALLO: {args.serial} no figura como «device» en adb devices.")
    props = dev.call("shell", "getprop").stdout
    if not (re.search(r"\[ro\.kernel\.qemu\]: \[1\]", props)
            or re.search(r"\[ro\.build\.fingerprint\]: \[[^\]]*(emulator|generic)", props)):
        sys.exit(f"FALLO: {args.serial} no parece un emulador; la prueba solo corre en emuladores.")
    if not re.search(r"\[sys\.boot_completed\]: \[1\]", props):
        sys.exit("FALLO: el emulador no terminó de arrancar.")
    if not dev.call("shell", "pm", "path", PACKAGE).stdout.strip():
        sys.exit(f"FALLO: falta {PACKAGE}; paso manual del responsable: instalar el APK bajo prueba.")
    version = re.search(r"versionName=([^\s,]+)", dev.call("shell", "dumpsys", "package", PACKAGE).stdout)
    print(f"== {PACKAGE} {version.group(1) if version else '?'} en {args.serial} ==")

    demo = Path(__file__).resolve().parents[2] / "demo" / "make_context_epub.py"
    if not demo.is_file():
        sys.exit(f"FALLO: falta {demo}; ejecuta la prueba desde el repositorio.")
    with tempfile.TemporaryDirectory(prefix="vcfr-epub-") as lab:
        epub = Path(lab) / f"{FIXTURE}-{os.getpid()}.epub"
        build_epub(demo, epub)
        remote = f"/sdcard/Download/{epub.name}"
        dev.run("push", str(epub), remote)
    print(f"EPUB sintético en {remote}: «{SENTENCE}» repetida en {CAP1} y {CAP2}.")

    dev.run("shell", "am", "start", "-n", f"{PACKAGE}/{ACTIVITY}")
    tap(dev, lambda root: node(root, lambda el: el.get("text") == OPEN_BUTTON), "Abrir un EPUB…", timeout=40)
    ours = lambda root: node(root, lambda el: el.get("text") == epub.name)
    limit = time.time() + 12
    while time.time() < limit and ours(dev.dump()) is None:
        time.sleep(1.5)
    if ours(dev.dump()) is None:  # Si Descargas no está a la vista, abrir el cajón de raíces del selector.
        tap(dev, lambda root: node(root, lambda el: "Show roots" in (el.get("content-desc") or "")
                                   or el.get("text") in ("Show roots", "Mostrar raíces")), "Show roots")
        tap(dev, lambda root: node(root, lambda el: el.get("text") in ("Downloads", "Descargas")), "Descargas")
    tap(dev, ours, epub.name, timeout=40)
    wait_for(dev, in_chapter(CAP1), 45, "la apertura del EPUB en VCFR")
    go_to_chapter(dev, CAP1, CAP2)
    check_state(dev, (True, True), "al navegar sin frase compartida", in_chapter(CAP2))
    go_to_chapter(dev, CAP2, CAP1)

    dev.run("shell", "am", "start", "-a", "android.intent.action.SEND", "-t", "text/plain",
            "-n", f"{PACKAGE}/{ACTIVITY}", "--es", "android.intent.extra.TEXT", shlex.quote(SENTENCE))
    wait_for(dev, lambda root: node(root, lambda el: el.get("class") == "android.widget.EditText"
                                    and el.get("text") == SENTENCE) is not None and picker_ready(root),
             30, "la frase compartida en el borrador")
    check_state(dev, (False, False), "tras compartir la frase repetida", picker_ready)

    go_to_chapter(dev, CAP1, CAP2)
    check_state(dev, (False, False), "tras elegir solo el capítulo", in_chapter(CAP2))
    dev.run("shell", "am", "force-stop", PACKAGE)
    dev.run("shell", "am", "start", "-n", f"{PACKAGE}/{ACTIVITY}")
    check_state(dev, (False, False), "tras reiniciar VCFR", in_chapter(CAP2))

    tap(dev, phrase_button, "«Frase 1 de 2»")
    tap(dev, list_row(SENTENCE), "frase repetida del diálogo")
    check_state(dev, (True, True), "tras elegir la frase repetida")
    print("PRUEBA SUPERADA: el subrayado solo se habilita al confirmar la frase repetida; no se escribió nota.")
    print(f"Nota: el EPUB {remote} queda en Descargas como evidencia sintética.")
    return 0


def in_chapter(name):
    return lambda root: button(root, name + " ▾") is not None and picker_ready(root)


def go_to_chapter(dev, current, target):
    tap(dev, lambda root: button(root, current + " ▾"), "selector de capítulo")
    tap(dev, list_row(target), f"capítulo {target} del diálogo")
    wait_for(dev, in_chapter(target), 30, f"la carga del capítulo {target}")


if __name__ == "__main__":
    raise SystemExit(main())
