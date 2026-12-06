package org.vcfr.android;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Plans an append without loading the user's existing note into memory. */
final class HighlightNoteBlock {
    static final class Append {
        final long originalSize;
        final byte[] block;
        final int offset;

        Append(long originalSize, byte[] block, int offset) {
            this.originalSize = originalSize;
            this.block = block;
            this.offset = offset;
        }
    }

    private static String identifier(String anchor) {
        if (anchor == null || anchor.isEmpty()) throw new IllegalArgumentException("Falta la ubicación del subrayado.");
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(anchor.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) {
                hex.append(Character.forDigit((b >>> 4) & 15, 16));
                hex.append(Character.forDigit(b & 15, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static Append plan(InputStream note, String anchor, String source, String sentence) throws IOException {
        if (sentence == null || sentence.trim().isEmpty()) throw new IllegalArgumentException("Selecciona una frase.");
        String id = identifier(anchor);
        StringBuilder body = new StringBuilder("## Subrayado VCFR\n");
        String cleanSource = MarkdownNoteWriter.singleLine(source);
        if (!cleanSource.isEmpty()) body.append("\n_Fuente: ").append(cleanSource).append("_\n");
        for (String line : sentence.split("\\R", -1)) body.append(line.isEmpty() ? "\n>" : "\n> ").append(line);
        return planAppend(note, "highlight", id, body.toString());
    }

    static Append planCapture(InputStream note, String id, String timestamp, String source, String body)
            throws IOException {
        return planAppend(note, "capture", identifier(id), MarkdownNoteWriter.buildCaptureBlock(
                timestamp, source, body, MarkdownNoteWriter.EMPTY_FILE));
    }

    private static Append planAppend(InputStream note, String kind, String id, String body) throws IOException {
        String start = "<!-- vcfr-" + kind + ":" + id + " -->\n";
        String end = "\n<!-- /vcfr-" + kind + ":" + id + " -->\n";
        byte[] block = ("\n\n" + start + body + end).getBytes(StandardCharsets.UTF_8);
        Prefix suffix = new Prefix(block);
        // A file beginning with this capture needs no leading blank lines.
        suffix.accept((byte) '\n');
        suffix.accept((byte) '\n');
        Prefix opening = new Prefix(start.getBytes(StandardCharsets.UTF_8));
        Prefix closing = new Prefix(end.getBytes(StandardCharsets.UTF_8));
        boolean opened = false;
        boolean complete = false;
        long size = 0;
        byte[] buffer = new byte[8192];
        int count;
        while ((count = note.read(buffer)) != -1) {
            size += count;
            for (int i = 0; i < count; i++) {
                opened |= opening.accept(buffer[i]);
                complete |= closing.accept(buffer[i]);
                suffix.accept(buffer[i]);
            }
        }
        if (complete) return new Append(size, block, block.length);
        if (opened && suffix.length < 2 + opening.pattern.length) {
            throw new IOException("Hay una entrada incompleta seguida de otros cambios en la nota. Revisa el bloque antes de reintentar.");
        }
        return new Append(size, block, suffix.length);
    }

    /** Streaming prefix matcher; its state also identifies a partially written tail. */
    private static final class Prefix {
        final byte[] pattern;
        private final int[] fallback;
        int length;

        Prefix(byte[] pattern) {
            this.pattern = pattern;
            fallback = new int[pattern.length];
            for (int i = 1, prefix = 0; i < pattern.length; i++) {
                while (prefix > 0 && pattern[i] != pattern[prefix]) prefix = fallback[prefix - 1];
                if (pattern[i] == pattern[prefix]) prefix++;
                fallback[i] = prefix;
            }
        }

        boolean accept(byte b) {
            while (length > 0 && b != pattern[length]) length = fallback[length - 1];
            if (b == pattern[length]) length++;
            if (length < pattern.length) return false;
            length = fallback[length - 1];
            return true;
        }
    }
}
