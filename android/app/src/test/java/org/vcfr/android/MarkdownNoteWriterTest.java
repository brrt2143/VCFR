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

        System.out.println("Android note writer: 13 checks passed");
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }
}
