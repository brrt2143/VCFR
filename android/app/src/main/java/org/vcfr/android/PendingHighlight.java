package org.vcfr.android;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Read-only view of unbound journals; binding remains an explicit picker operation. */
final class PendingHighlight {
    final String filename, source, text;
    final int chapter, left, right;

    private PendingHighlight(String filename, int chapter, int left, int right, String source, String text) {
        this.filename = filename; this.chapter = chapter; this.left = left; this.right = right;
        this.source = source; this.text = text;
    }

    static List<PendingHighlight> unbound(File directory, File epub) throws IOException {
        List<PendingHighlight> result = new ArrayList<>();
        File[] files = directory.listFiles();
        if (files == null) return result;
        EpubBook book = null;
        Map<Integer, String> chapters = new HashMap<>();
        for (File file : files) {
            String name = file.getName();
            if (!name.matches("[0-9]+-[0-9]+-[0-9]+\\.pending") || !file.isFile() || file.length() != 0) continue;
            String[] parts = name.substring(0, name.length() - ".pending".length()).split("-");
            try {
                int chapter = Integer.parseInt(parts[0]), left = Integer.parseInt(parts[1]), right = Integer.parseInt(parts[2]);
                if (left >= right) continue;
                if (book == null) book = EpubBook.open(epub);
                if (chapter >= book.chapterTitles().size()) continue;
                String body = chapters.get(chapter);
                if (body == null) {
                    body = book.chapterText(chapter);
                    chapters.put(chapter, body);
                }
                if (right > body.length()) continue;
                result.add(new PendingHighlight(name, chapter, left, right,
                        book.chapterTitles().get(chapter), body.substring(left, right)));
            } catch (NumberFormatException invalid) {
                // Never interpret malformed journal names as paths or destinations.
            }
        }
        result.sort(Comparator.comparingInt((PendingHighlight entry) -> entry.chapter)
                .thenComparingInt(entry -> entry.left).thenComparingInt(entry -> entry.right));
        return result;
    }
}
