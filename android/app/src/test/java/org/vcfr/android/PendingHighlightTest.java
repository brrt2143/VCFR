package org.vcfr.android;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Journal discovery is read-only and cannot bind an unrelated note. */
public final class PendingHighlightTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        File epub = new File(args[0]);
        EpubBook book = EpubBook.open(epub);
        Path shelf = Files.createTempDirectory("vcfr-pending-test-");
        try {
            Path current = Files.createDirectory(shelf.resolve("current"));
            Path other = Files.createDirectory(shelf.resolve("other"));
            Files.createFile(current.resolve("0-0-3.pending"));
            Files.createFile(current.resolve("0-4-8.pending"));
            Files.writeString(current.resolve("0-8-10.pending"), "content://notes/original", StandardCharsets.UTF_8);
            Files.createFile(other.resolve("0-0-4.pending"));
            Files.createFile(current.resolve("0-9-2.pending"));
            Files.createFile(current.resolve("999-0-3.pending"));
            Files.createFile(current.resolve("0-0-2147483648.pending"));
            Files.createFile(current.resolve("bad.pending"));
            List<PendingHighlight> found = PendingHighlight.unbound(current.toFile(), epub);
            check(found.size() == 2, "Only valid, unbound journals of the open book");
            check(found.get(0).filename.equals("0-0-3.pending"), "Original chapter/offset order");
            check(found.get(0).source.equals(book.chapterTitles().get(0)), "Chapter label");
            check(found.get(0).text.equals(book.chapterText(0).substring(0, 3)), "Exact quote range");
            check(found.get(1).text.equals(book.chapterText(0).substring(4, 8)), "Second exact quote range");
            check(Files.size(current.resolve("0-0-3.pending")) == 0, "Discovery/cancel does not bind");
            check(PendingHighlight.unbound(current.toFile(), epub).size() == 2,
                    "Pending choices survive reopening");
            Files.writeString(current.resolve("0-0-3.pending"), "content://notes/confirmed", StandardCharsets.UTF_8);
            check(PendingHighlight.unbound(current.toFile(), epub).size() == 1, "Bound journal cannot be reassigned");
            Files.delete(current.resolve("0-4-8.pending"));
            check(PendingHighlight.unbound(current.toFile(), epub).isEmpty(), "Completed journal disappears");
            check(Files.readString(current.resolve("0-8-10.pending")).equals("content://notes/original"),
                    "Existing destination remains intact");
            check(Files.size(other.resolve("0-0-4.pending")) == 0, "Other book untouched");
            System.out.println("Pending journals: exact quote/chapter, order, current book, cancel/reopen, bound exclusion passed");
        } finally {
            try (java.util.stream.Stream<Path> entries = Files.walk(shelf)) {
                entries.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                    try { Files.deleteIfExists(path); } catch (java.io.IOException error) { throw new RuntimeException(error); }
                });
            }
        }
    }
}
