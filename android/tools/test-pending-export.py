#!/usr/bin/env python3
"""Synthetic emulator-only SAF regression. Never addresses a physical device.

baseline REINSTALLS the disposable test package (erases its app data), then
creates a unique EPUB and leaves an unbound highlight across restart.
recover updates the same disposable installation and completes that journal.
"""
import argparse
import hashlib
import json
import re
import runpy
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = 'org.vcfr.android.prueba'
ACTIVITY = PACKAGE + '/org.vcfr.android.MainActivity'
QUOTE = 'La luciernaga conserva su luz al volver.'


class Device:
    def __init__(self, serial, output, adb="adb"):
        if not re.fullmatch(r'emulator-[0-9]+', serial):
            raise ValueError('--serial must explicitly name emulator-NNNN; physical devices forbidden')
        self.adb_path = adb
        self.serial = serial
        self.output = output
        output.mkdir(parents=True, exist_ok=True)

    def adb(self, *args, binary=False):
        return subprocess.check_output([self.adb_path, '-s', self.serial, *args],
                                       text=not binary)

    def shell(self, *args):
        return self.adb('shell', *map(str, args))

    def ui(self, name=None):
        for _ in range(4):
            try:
                status = self.shell('uiautomator', 'dump', '/sdcard/vcfr-pending-ui.xml')
            except subprocess.CalledProcessError:
                status = ''
            if 'dumped to' in status:
                break
            time.sleep(1)
        else:
            raise AssertionError('UI hierarchy unavailable')
        raw = self.adb('exec-out', 'cat', '/sdcard/vcfr-pending-ui.xml')
        if name:
            (self.output / (name + '.xml')).write_text(raw)
        return ET.fromstring(raw)

    def screenshot(self, name):
        (self.output / (name + '.png')).write_bytes(self.adb('exec-out', 'screencap', '-p', binary=True))
        self.ui(name)

    def tap(self, text, *, scroll=False):
        for attempt in range(8 if scroll else 3):
            root = self.ui()
            for node in reversed(list(root.iter('node'))):
                if text in (node.get('text'), node.get('content-desc')):
                    bounds = list(map(int, re.findall(r'[0-9]+', node.get('bounds', ''))))
                    if len(bounds) == 4 and bounds[3] > bounds[1]:
                        print('TAP', text, bounds, flush=True)
                        self.shell('input', 'tap', (bounds[0] + bounds[2]) // 2, (bounds[1] + bounds[3]) // 2)
                        time.sleep(.5)
                        return
            if scroll:
                self.shell('input', 'swipe', 540, 2020, 540, 750, 300)
            else:
                time.sleep(1)
        raise AssertionError('Missing UI label: ' + text)

    def restart(self):
        self.shell('am', 'force-stop', PACKAGE)
        self.shell('am', 'start', '-n', ACTIVITY)
        time.sleep(1)

    def private(self, *args):
        return self.shell('su', '0', *args)

    def journals(self, key):
        directory = '/data/data/' + PACKAGE + '/files/reading-copies/' + key
        output = self.private('find', directory, '-name', '*.pending', '-type', 'f')
        return {path: self.private('cat', path) for path in output.splitlines() if path}


def baseline(device):
    # Disposable package only: ensure baseline and candidate share the public test key.
    device.adb('uninstall', PACKAGE)
    device.adb('install', str(ROOT / '.100x/artifacts/VCFR-0.2.5-emulador.apk'))
    device.shell('pm', 'clear', PACKAGE)
    namespace = runpy.run_path(str(ROOT / 'demo/make_context_epub.py'))
    namespace['FILES']['EPUB/capitulo.xhtml'] = (
        '<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Prueba pendiente</title></head>'
        '<body><p>' + QUOTE + '</p><p>Otra frase queda fuera de esta cita.</p></body></html>')
    filename = 'VCFR-Pendiente-' + str(int(time.time())) + '.epub'
    fixture = device.output / filename
    namespace['write_epub'](fixture)
    key = hashlib.sha256(fixture.read_bytes()).hexdigest()
    device.adb('push', str(fixture), '/sdcard/Download/' + filename)
    device.restart()
    device.tap('Abrir un EPUB…')
    time.sleep(2)
    # Android DocumentsUI: use Downloads from navigation, not a direct file intent.
    device.tap('Show roots')
    device.tap('Downloads')
    device.tap(filename, scroll=True)
    time.sleep(1)
    device.tap('Subrayar y guardar en Markdown')
    device.shell('input', 'keyevent', 'KEYCODE_BACK')
    time.sleep(.5)
    journals = device.journals(key)
    assert len(journals) == 1 and list(journals.values()) == [''], journals
    assert 'Retomar citas sin nota' not in ET.tostring(device.ui(), encoding='unicode')
    device.screenshot('pending-025')
    state = {'filename': filename, 'key': key, 'quote': QUOTE, 'journals': journals}
    (device.output / 'state.json').write_text(json.dumps(state, ensure_ascii=False, indent=2))
    device.restart()
    assert device.journals(key) == journals
    device.screenshot('pending-025-restart')
    print('BASELINE RED: empty journal survives cancellation/restart; 0.2.5 offers no recovery button', flush=True)


def recover(device, apk):
    state = json.loads((device.output / 'state.json').read_text())
    note_name = state['filename'].replace('.epub', '-nota.md')
    note = device.output / note_name
    note.write_text('# Nota sintetica pendiente\n\nTexto inicial.\n')
    device.adb('push', str(note), '/sdcard/Download/' + note_name)
    device.adb('install', '-r', str(apk))
    device.restart()
    assert device.journals(state['key']) == state['journals']
    device.tap('Retomar citas sin nota', scroll=True)
    device.screenshot('dialog-026')
    root = device.ui()
    option = next(node.get('text') for node in root.iter('node') if state['quote'] in node.get('text', ''))
    device.tap(option)
    device.screenshot('dialog-note-026')
    # Cancel a new-document picker: journal stays unbound and returns after restart.
    device.tap('Crear una nota con esta cita…')
    device.shell('input', 'keyevent', 'KEYCODE_BACK')
    time.sleep(1)
    assert device.journals(state['key']) == state['journals']
    assert 'Cita conservada sin nota.' in ET.tostring(device.ui(), encoding='unicode')
    device.screenshot('pending-cancel-026')
    device.restart()
    device.tap('Retomar citas sin nota', scroll=True)
    device.tap(option)
    device.tap('Añadir a una nota existente…')
    time.sleep(2)
    device.tap('Show roots')
    device.tap('Downloads')
    device.tap(note_name, scroll=True)
    time.sleep(1)
    assert not device.journals(state['key']), device.journals(state['key'])
    original = device.shell('sha256sum', '/sdcard/Download/' + state['filename']).split()[0]
    assert original == state['key']
    markdown = device.adb('exec-out', 'cat', '/sdcard/Download/' + note_name)
    assert markdown.count('> ' + state['quote']) == 1, markdown
    assert markdown.count('<!-- vcfr-highlight:') == 1, markdown
    assert 'Texto inicial.' in markdown
    assert f'Cita guardada en «{note_name}».' in ET.tostring(device.ui(), encoding='unicode')
    (device.output / 'nota-recuperada.md').write_text(markdown)
    device.screenshot('pending-026')
    # Full scroll verifies no recovery control remains, rather than only one viewport.
    for _ in range(4):
        assert 'Retomar citas sin nota' not in ET.tostring(device.ui(), encoding='unicode')
        device.shell('input', 'swipe', 540, 2020, 540, 750, 300)
    device.screenshot('note-026')
    device.restart()
    assert not device.journals(state['key'])
    device.screenshot('pending-026-restart')
    device.tap('Subrayar y guardar en Markdown')
    time.sleep(1)
    assert device.adb('exec-out', 'cat', '/sdcard/Download/' + note_name) == markdown
    assert not device.journals(state['key'])
    assert device.shell('sha256sum', '/sdcard/Download/' + state['filename']).split()[0] == state['key']
    print('RECOVERY GREEN: canceled create picker preserved unbound journal; chosen note has exact quote once; original SHA unchanged; button gone; restart/re-highlight do not duplicate', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--adb', default='adb', help='ADB executable (default: adb from PATH)')
    parser.add_argument('--stage', choices=('baseline', 'recover'), required=True)
    parser.add_argument('--output', type=Path, default=ROOT / '.100x/android-qa')
    parser.add_argument('--apk', type=Path, default=ROOT / '.100x/artifacts/VCFR-0.2.6-emulador-final.apk')
    args = parser.parse_args()
    device = Device(args.serial, args.output, args.adb)
    if args.stage == 'baseline':
        baseline(device)
    else:
        recover(device, args.apk)
