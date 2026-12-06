package org.vcfr.android;

/** Comprobaciones sin dependencias para el bloque de captura; se ejecutan con tools/test-command-parser.sh. */
public final class MarkdownNoteWriterTest {
    public static void main(String[] args) {
        check(MarkdownNoteWriter.leadingNewlines(true, false) == 0, "empty file starts the heading directly");
        check(MarkdownNoteWriter.leadingNewlines(false, true) == 1, "note ending in newline gets one separator");
        check(MarkdownNoteWriter.leadingNewlines(false, false) == 2, "text cut mid-line is closed with a blank line");

        String fresh = MarkdownNoteWriter.buildCaptureBlock("2026-01-01 09:00:00", "Mi libro, cap. 3", "primera\nsegunda", 0);
        check(fresh.startsWith("## Captura VCFR · 2026-01-01"), "empty note begins with its heading");
        check(fresh.contains("_Fuente: Mi libro, cap. 3_"), "source label with clean text");
        check(fresh.contains("> primera\n> segunda\n"), "each body line is quoted");
        check(fresh.endsWith("> segunda\n"), "block keeps a final newline for the next capture");

        String resumed = MarkdownNoteWriter.buildCaptureBlock("2026", null, "d", MarkdownNoteWriter.leadingNewlines(false, true));
        check(resumed.startsWith("\n## Captura"), "after a trailing newline one blank line separates blocks");
        String glued = MarkdownNoteWriter.buildCaptureBlock("2026", null, "d", MarkdownNoteWriter.leadingNewlines(false, false));
        check(glued.startsWith("\n\n## Captura"), "mid-line text gains its own line and a blank one");
        String clamped = MarkdownNoteWriter.buildCaptureBlock("2026", null, "d", 9);
        check(clamped.startsWith("\n\n## Captura"), "leading newlines clamped to the safe range");

        check(MarkdownNoteWriter.singleLine("Libro\r\notro\nnombre  ").equals("Libro otro nombre"), "source collapses to one line");
        String emptySource = MarkdownNoteWriter.buildCaptureBlock("2026", null, "hola", 0);
        check(!emptySource.contains("_Fuente"), "missing source omits the label");
        check(!emptySource.contains("> \n"), "blank lines inside the quote leave no trailing space");

        check(MarkdownNoteWriter.removeSavedCapture("Dictado", "", "Dictado").isEmpty(),
                "recovered dictation no longer appears after saving it");
        check(MarkdownNoteWriter.removeSavedCapture("Antes\n\nDictado\n\nDespués", "Antes", "Dictado")
                .equals("Antes\n\nDespués"), "recovered dictation leaves surrounding draft");
        check(MarkdownNoteWriter.removeSavedCapture("Dictado", null, "Dictado").equals("Dictado"),
                "a separate unsaved draft is left alone");
        check(MarkdownNoteWriter.removeSavedCapture("Antes editado\n\nDictado", "Antes", "Dictado")
                .equals("Antes editado"), "an edited prefix is kept when the recovered passage is unchanged");
        check(MarkdownNoteWriter.removeSavedCapture("Antes\n\nDictado corregido", "Antes", "Dictado original")
                .equals("Antes\n\nDictado corregido"), "an edited capture is never removed");
        check(MarkdownNoteWriter.removeSavedCapture("Frase A. Frase B.", "", "Frase A.").equals("Frase B."),
                "the regular editor can append a second sentence with one space");
        check(MarkdownNoteWriter.removeSavedCapture("Informe\nLínea siguiente", "", "Informe").equals("Línea siguiente"),
                "the regular editor can append a second line");
        check(MarkdownNoteWriter.removeSavedCapture("Marcador", "", "Marca").equals("Marcador"),
                "do not remove just a prefix of an edited word");

        System.out.println("Android note writer: 21 checks passed");
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }
}
