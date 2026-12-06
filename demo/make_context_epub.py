"""Generate an original, deterministic EPUB 3 fixture for contextual narration."""
import argparse
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile, ZipInfo

FILES = {
    "mimetype": "application/epub+zip",
    "META-INF/container.xml": """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
<rootfiles><rootfile full-path="EPUB/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
    "EPUB/book.opf": """<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
<metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">urn:vcfr:lectura-contextual</dc:identifier>
<dc:title>El cuaderno de campo</dc:title><dc:language>es</dc:language><meta property="dcterms:modified">2026-11-30T00:00:00Z</meta></metadata>
<manifest><item id="cap" href="capitulo.xhtml" media-type="application/xhtml+xml"/>
<item id="notes" href="notas.xhtml" media-type="application/xhtml+xml"/>
<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/></manifest>
<spine><itemref idref="cap"/><itemref idref="notes"/></spine></package>""",
    "EPUB/capitulo.xhtml": """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="es">
<head><title>El cuaderno de campo</title></head><body><h1>El cuaderno de campo</h1>
<p>Al amanecer cantó un mirlo<a id="r1" epub:type="noteref" href="notas.xhtml#n1">[1]</a> junto al río.</p>
<p>La observadora anotó la hora y guardó el cuaderno.</p></body></html>""",
    "EPUB/notas.xhtml": """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="es">
<head><title>Notas</title></head><body><aside id="n1" epub:type="footnote">
<p>El mirlo es un ave de canto melodioso. <a role="doc-backlink" href="capitulo.xhtml#r1">Volver</a></p>
</aside></body></html>""",
    "EPUB/nav.xhtml": """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="es">
<head><title>Contenido</title></head><body><nav epub:type="toc"><h1>Contenido</h1>
<ol><li><a href="capitulo.xhtml">El cuaderno de campo</a></li></ol></nav></body></html>""",
}


def write_epub(path):
    with ZipFile(path, "x") as archive:
        for name, content in FILES.items():
            member = ZipInfo(name, date_time=(2026, 11, 30, 0, 0, 0))
            member.compress_type = ZIP_STORED if name == "mimetype" else ZIP_DEFLATED
            archive.writestr(member, content.encode("utf-8"))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, help="Ruta de un EPUB nuevo")
    write_epub(parser.parse_args().output)
