"""EPUB indexing contracts for contextual narration and legacy callers."""
from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

from demo.make_context_epub import write_epub
from .prepare_book import extract, extract_all, spine_items


def indexed(main, notes="", *, single=False):
    namespace = 'xmlns:epub="http://www.idpf.org/2007/ops"'
    buf = BytesIO()
    with ZipFile(buf, "w") as z:
        z.writestr("c/c.xhtml", f'<html {namespace}><body>{main}</body></html>')
        z.writestr("n.xhtml", f'<html {namespace}><body>{notes}</body></html>')
    with ZipFile(buf) as archive:
        return extract(archive, "c/c.xhtml") if single else extract_all(archive, ["c/c.xhtml", "n.xhtml"])


class EpubNotesTest(unittest.TestCase):
    def test_fixture_has_only_main_paragraphs_and_linked_body(self):
        with TemporaryDirectory() as temp:
            book = Path(temp) / "demo.epub"
            write_epub(book)
            with ZipFile(book) as archive:
                data = extract_all(archive, spine_items(archive))
        self.assertEqual(data["paragraphs"], [
            "Al amanecer cantó un mirlo junto al río.",
            "La observadora anotó la hora y guardó el cuaderno.",
        ])
        self.assertEqual(data["references"], [[
            {"id": "EPUB/notas.xhtml#n1", "offset": len("Al amanecer cantó un mirlo")}
        ], []])
        self.assertEqual(data["footnotes"], {"EPUB/notas.xhtml#n1": "El mirlo es un ave de canto melodioso."})
        self.assertEqual(data["skipped_items"], ["EPUB/notas.xhtml"])

    def test_repeated_references_and_aliases_share_note_without_backlink(self):
        data = indexed(
            '<p>  El <b> ave</b><a id="r1" href="../n.xhtml#íntegra">1</a>'
            ' canta<a href="../n.xhtml#alias">otra vez</a>.</p>'
            '<p>Al final<a epub:type="noteref" href="../n.xhtml#%C3%ADntegra">1</a>.</p>',
            '<aside role="doc-endnote" id="íntegra"><p id="alias">Nota <em>útil</em>.</p>'
            '<p>Más datos. <a href="c/c.xhtml#r1">regresar</a></p></aside>',
        )
        note_id = "n.xhtml#%C3%ADntegra"
        self.assertEqual(data["references"], [
            [{"id": note_id, "offset": 6}], [{"id": note_id, "offset": 8}],
        ])
        self.assertEqual(data["paragraphs"], ["El ave canta.", "Al final."])
        self.assertEqual(data["footnotes"], {note_id: "Nota útil. Más datos."})

    def test_traditional_target_in_non_spine_file(self):
        data = indexed('<p>A<a role="doc-noteref" href="../n.xhtml#n">¹</a> B.</p>',
                       '<p><a name="n"/>Observación.</p>', single=True)
        self.assertEqual(data["references"][0][0]["offset"], 1)
        self.assertEqual(data["footnotes"], {"n.xhtml#n": "Observación."})
        self.assertEqual(data["chapter_title"], "Capítulo")

    def test_same_document_note_and_links_that_do_not_resolve(self):
        data = indexed('<p>Mira <a href="#x">2</a> el <a href="https://example.org/#x">mapa</a>'
                       ' y <a epub:type="noteref" href="ausente.xhtml#m">otra fuente</a>.</p>'
                       '<aside id="x" role="doc-footnote"><p>Una nota.</p></aside>')
        self.assertEqual(data["paragraphs"], ["Mira el mapa y otra fuente."])
        self.assertEqual(data["references"], [[{"offset": 4, "id": "c/c.xhtml#x"}]])

    def test_note_list_wrapper_id_and_unlabelled_reverse_link(self):
        data = indexed('<p>Texto<sup id="r"><a href="../n.xhtml#n" epub:type="noteref">1</a></sup>.</p>',
                       '<section epub:type="endnotes"><ol><li id="n"><p>Detalle. '
                       '<a href="c/c.xhtml#r">Volver</a></p></li></ol></section>')
        self.assertEqual(data["paragraphs"], ["Texto."])
        self.assertEqual(data["footnotes"], {"n.xhtml#n": "Detalle."})

    def test_plain_book_and_equal_paragraphs_with_different_notes(self):
        plain = indexed('<p>Libro <em>sin</em> notas.</p>')
        self.assertEqual(plain["references"], [[]])
        self.assertEqual(plain["footnotes"], {})
        data = indexed(
            '<p>Igual<a href="#n1">1</a></p><p>Igual<a href="#n2">2</a></p>'
            '<aside id="n1" role="doc-footnote">Primera.</aside>'
            '<aside id="n2" role="doc-footnote">Segunda.</aside>')
        self.assertEqual(data["paragraphs"], ["Igual", "Igual"])
        self.assertEqual(len(data["footnotes"]), 2)

    def test_epub2_reciprocal_marker_with_untyped_body(self):
        data = indexed('<p id="p">Alba<sup><a href="../n.xhtml#n">[1]</a></sup> azul.</p>',
                       '<p><a id="n"/>Antes del amanecer. <a href="c/c.xhtml#p">Volver</a></p>')
        self.assertEqual(data["paragraphs"], ["Alba azul."])
        self.assertEqual(data["footnotes"], {"n.xhtml#n": "Antes del amanecer."})
        self.assertEqual(data["references"], [[{"id": "n.xhtml#n", "offset": 4}]])

    def test_epub2_unrelated_links_do_not_become_notes(self):
        data = indexed('<p id="p">Mira <sup><a href="../n.xhtml#n">1</a></sup>'
                       ' y <a href="../n.xhtml#r">el resumen</a>.</p>',
                       '<p id="n">Referencia sin retorno.</p>'
                       '<p id="r">Resumen. <a href="c/c.xhtml#p">Regresar</a></p>')
        self.assertEqual(data["footnotes"], {})
        self.assertEqual(data["paragraphs"][0], "Mira 1 y el resumen.")
        self.assertEqual(len(data["paragraphs"]), 3)
