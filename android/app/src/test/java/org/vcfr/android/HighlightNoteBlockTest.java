package org.vcfr.android;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class HighlightNoteBlockTest {
    private static final String SOURCE = "Libro · Capítulo 2";
    private static final String TEXT = "Él dijo: «Sí».\nOtra línea.";
    private static final String ID = "book-hash/chapter:2/sentence:11";

    private static byte[] bytes(String value) { return value.getBytes(StandardCharsets.UTF_8); }

    private static byte[] export(byte[] original, String anchor) throws IOException {
        HighlightNoteBlock.Append append = HighlightNoteBlock.plan(new ByteArrayInputStream(original), anchor, SOURCE, TEXT);
        check(append.originalSize == original.length);
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        result.write(original);
        result.write(append.block, append.offset, append.block.length - append.offset);
        return result.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        for (String original : new String[]{"", "nota", "nota\n", "nota\n\n"}) {
            byte[] before = bytes(original);
            byte[] full = export(before, ID);
            String text = new String(full, StandardCharsets.UTF_8);
            check(text.startsWith(original));
            check(text.contains("> Él dijo: «Sí».\n> Otra línea."));
            check(text.contains("_Fuente: Libro · Capítulo 2_"));
            for (int cut = before.length; cut <= full.length; cut++) {
                check(Arrays.equals(export(Arrays.copyOf(full, cut), ID), full));
            }
            check(export(full, "book-hash/chapter:2/sentence:12").length > full.length);
            byte[] edited = bytes(text.replace("Otra línea.", "Una edición."));
            check(Arrays.equals(edited, export(edited, ID)));
            byte[] conflicting = bytes(text.substring(0, text.indexOf("> Él")) + "Otra captura intercalada\n");
            try {
                export(conflicting, ID);
                throw new AssertionError("Expected conflict");
            } catch (IOException expected) {
                check(expected.getMessage().contains("incompleto"));
            }
        }
        System.out.println("Markdown highlights: source, exact quote, distinct anchors, edits and every partial UTF-8 append passed");
    }

    private static void check(boolean expected) {
        if (!expected) throw new AssertionError();
    }
}
