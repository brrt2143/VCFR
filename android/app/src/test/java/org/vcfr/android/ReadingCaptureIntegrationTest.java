package org.vcfr.android;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;

/** Exercises the EPUB-to-note data path using actual files and the repository's demo EPUB. */
public final class ReadingCaptureIntegrationTest {
    public static void main(String[] args) throws Exception {
        String repeated = "Una frase.\nUna frase.";
        List<int[]> duplicates = SentenceRanges.split(repeated);
        check(duplicates.size() == 2, "line break separates identical sentences");
        int second = repeated.lastIndexOf("Una frase.");
        check(SentenceRanges.containing(duplicates, second) == 1 && duplicates.get(1)[0] == second,
                "duplicate text selected by position");

        Path original = Paths.get(args[0]);
        byte[] originalBytes = Files.readAllBytes(original);
        EpubBook source = EpubBook.open(original.toFile());
        String sentence = "La observadora anotó la hora y guardó el cuaderno.";
        int chapter = 0;
        String text = source.chapterText(chapter);
        int start = text.indexOf(sentence);
        check(start >= 0, "fixture contains selected sentence");
        List<int[]> sentences = SentenceRanges.split(text);
        int[] selection = sentences.get(SentenceRanges.containing(sentences, start));
        check(selection[0] == start && text.substring(selection[0], selection[1]).equals(sentence),
                "reader selects only the requested sentence");
        int end = selection[1];

        Path marked = original.resolveSibling("subrayado.epub");
        try (FileOutputStream out = new FileOutputStream(marked.toFile())) {
            source.writeHighlighted(chapter, start, end, out);
            out.getFD().sync();
        }
        EpubBook reopened = EpubBook.open(marked.toFile());
        List<int[]> marks = reopened.highlights(chapter);
        check(marks.size() == 1, "one persistent highlight");
        int[] range = marks.get(0);
        check(range[0] == start && range[1] == end, "exact highlight location");
        String quote = reopened.chapterText(chapter).substring(range[0], range[1]);
        check(quote.equals(sentence), "exact highlighted sentence after reopen");
        check(Arrays.equals(originalBytes, Files.readAllBytes(original)), "original EPUB preserved");

        Path note = original.resolveSibling("capturas.md");
        Files.write(note, "# Mi cuaderno\n".getBytes(StandardCharsets.UTF_8));
        String key = "demo:" + chapter + ":" + start + ":" + end;
        String citation = reopened.title() + " · " + reopened.chapterTitles().get(chapter);
        export(note, key, citation, quote);
        byte[] first = Files.readAllBytes(note);
        String markdown = new String(first, StandardCharsets.UTF_8);
        check(markdown.startsWith("# Mi cuaderno\n"), "existing Markdown preserved");
        check(markdown.contains(citation) && markdown.contains("> " + sentence + "\n"), "exact quote and source exported");
        check(!markdown.contains("Al amanecer"), "neighboring paragraph excluded");
        export(note, key, citation, quote);
        check(Arrays.equals(first, Files.readAllBytes(note)), "retry does not duplicate capture");
        System.out.println("EPUB selection, saved highlight, Markdown export and retry passed");
    }

    private static void export(Path note, String key, String source, String sentence) throws Exception {
        HighlightNoteBlock.Append append;
        try (InputStream in = Files.newInputStream(note)) {
            append = HighlightNoteBlock.plan(in, key, source, sentence);
        }
        try (OutputStream out = Files.newOutputStream(note, StandardOpenOption.APPEND)) {
            out.write(append.block, append.offset, append.block.length - append.offset);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
