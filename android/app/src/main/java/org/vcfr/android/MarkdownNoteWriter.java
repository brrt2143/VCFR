package org.vcfr.android;

/**
 * Lógica pura para añadir una captura VCFR al final de una nota Markdown.
 * Sin imports de Android: la clase completa se prueba con tools/test-command-parser.sh.
 */
public final class MarkdownNoteWriter {
    /** Saltos de línea que deben preceder a la cabecera para que nunca se pegue al texto previo. */
    public static final int EMPTY_FILE = 0;    // El archivo aún no tiene contenido.
    public static final int AFTER_NEWLINE = 1; // Termina en '\n': deja una línea en blanco entre bloques.
    public static final int MID_TEXT = 2;      // Termina a mitad de línea: la cierra y deja la línea en blanco.

    private MarkdownNoteWriter() { }

    /** Decide cuántos saltos de línea necesita la nueva cabecera según el estado actual de la nota. */
    public static int leadingNewlines(boolean emptyFile, boolean endsWithNewline) {
        if (emptyFile) return EMPTY_FILE;
        return endsWithNewline ? AFTER_NEWLINE : MID_TEXT;
    }

    /**
     * Construye el bloque de captura: cabecera, línea de fuente opcional y cuerpo citado.
     * No confía en la forma de las entradas: recorta el texto y colapsa la fuente a una línea.
     */
    public static String buildCaptureBlock(String timestamp, String source, String body, int requestedLeadingNewlines) {
        int leading = Math.max(0, Math.min(MID_TEXT, requestedLeadingNewlines));
        StringBuilder block = new StringBuilder();
        for (int i = 0; i < leading; i++) block.append('\n');
        block.append("## Captura VCFR · ").append(timestamp == null ? "" : timestamp.trim()).append('\n');
        String cleanSource = singleLine(source);
        if (!cleanSource.isEmpty()) block.append("\n_Fuente: ").append(cleanSource).append("_\n");
        String text = body == null ? "" : body;
        for (String line : text.split("\\R", -1)) block.append(line.isEmpty() ? ">" : "> ").append(line).append('\n');
        return block.toString();
    }

    /** La etiqueta de fuente llega de otras apps; se queda como una sola línea de texto limpio. */
    public static String singleLine(String source) {
        if (source == null) return "";
        return source.replaceAll("\\s+", " ").trim();
    }
}
