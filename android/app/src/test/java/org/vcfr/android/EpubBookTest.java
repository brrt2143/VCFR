package org.vcfr.android;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public final class EpubBookTest {
    private static final String XHTML = "http://www.w3.org/1999/xhtml";
    private static final String CONTENT = "<!DOCTYPE html><html xmlns='" + XHTML + "'><head><title>Test</title></head>"
            + "<body><p>    Frase <i>repetida</i>.</p>\n<p id='dos'>Frase <b>repetida</b>.</p>"
            + "<p>𝄞 Fin.</p><script>oculto</script></body></html>";
    private static final String CAP = "OPS/Text/Cap 1.xhtml";

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("epub-book").toFile();
        try {
            File original = new File(dir, "libro.epub");
            make(original, CONTENT);
            EpubBook book = EpubBook.open(original);
            check(book.title().equals("Libro") && book.chapterTitles().size() == 1, "Spine and title");
            String text = book.chapterText(0);
            check(text.equals("Frase repetida.\nFrase repetida.\n𝄞 Fin."), "Readable XHTML and inline offsets");
            int start = text.indexOf("Frase", 1), end = start + "Frase repetida.".length();
            byte[] originalBytes = Files.readAllBytes(original.toPath());
            EpubBook.SharedMatch unique = book.findSharedPhrase(" 𝄞 Fin. ");
            check(unique.chapter == 0 && unique.offset == text.indexOf("𝄞 Fin.") && !unique.ambiguous,
                    "Unique shared phrase locates the exact offset");
            EpubBook.SharedMatch absent = book.findSharedPhrase("Frase ausente.");
            check(absent.chapter == -1 && absent.offset == -1 && !absent.ambiguous,
                    "Missing shared phrase has no location");
            EpubBook.SharedMatch repeated = book.findSharedPhrase("Frase repetida.");
            check(repeated.chapter == -1 && repeated.offset == -1 && repeated.ambiguous,
                    "Repeated shared phrase has no selected occurrence");
            File spacing = new File(dir, "espacios.epub");
            make(spacing, "<html xmlns='" + XHTML + "'><body><p>Una&#160;frase.</p><p>Una frase.</p>"
                    + "<p>Con    𝄞<br/>espacios.</p><p>“Comillas”.</p></body></html>");
            EpubBook spaced = EpubBook.open(spacing);
            check(spaced.findSharedPhrase("Una frase.").ambiguous,
                    "A literal match plus a nonbreaking-space match is ambiguous");
            EpubBook.SharedMatch shared = spaced.findSharedPhrase("Con 𝄞\r\nespacios.");
            String originalChapter = spaced.chapterText(0);
            int expectedStart = originalChapter.indexOf("Con");
            int expectedEnd = originalChapter.indexOf("espacios.") + "espacios.".length();
            check(shared.chapter == 0 && shared.offset == expectedStart && shared.end == expectedEnd && !shared.ambiguous,
                    "Collapsed share spacing locates one original UTF-16 range");
            check(spaced.findSharedPhrase("\"Comillas\".").chapter == -1,
                    "Whitespace normalization preserves punctuation distinctions");
            check(java.util.Arrays.equals(originalBytes, Files.readAllBytes(original.toPath())),
                    "Shared phrase lookup leaves the original EPUB unchanged");
            File target = new File(dir, "marcado.epub");
            try (FileOutputStream out = new FileOutputStream(target)) {
                book.writeHighlighted(0, start, end, out);
                out.flush();
                out.getFD().sync();
            }
            check(java.util.Arrays.equals(originalBytes, Files.readAllBytes(original.toPath())), "Original untouched");
            EpubBook marked = EpubBook.open(target);
            List<int[]> spans = marked.highlights(0);
            check(marked.chapterText(0).equals(text) && spans.size() == 1 && spans.get(0)[0] == start
                    && spans.get(0)[1] == end, "Exact second occurrence across inline markup");
            try (ZipFile before = new ZipFile(original); ZipFile after = new ZipFile(target)) {
                check(after.entries().nextElement().getName().equals("mimetype")
                        && after.getEntry("mimetype").getMethod() == ZipEntry.STORED, "EPUB mimetype first and stored");
                for (ZipEntry e : Collections.list(before.entries())) {
                    if (!CAP.equals(e.getName())) check(java.util.Arrays.equals(bytes(before,e),bytes(after,after.getEntry(e.getName()))),
                            "Unchanged resource " + e.getName());
                }
                String chapter = new String(bytes(after, after.getEntry(CAP)), StandardCharsets.UTF_8);
                check(chapter.contains("text-decoration:underline") && chapter.contains("id=\"dos\"") && chapter.contains("<b>"),
                        "Visible underline, markup and anchor retained");
            }
            File twice = new File(dir, "otra.epub");
            try (OutputStream out = Files.newOutputStream(twice.toPath())) { marked.writeHighlighted(0, start + 1, end, out); }
            try (ZipFile first = new ZipFile(target); ZipFile second = new ZipFile(twice)) {
                check(java.util.Arrays.equals(bytes(first, first.getEntry(CAP)), bytes(second, second.getEntry(CAP))),
                        "Repeated mark is idempotent");
            }
            try (OutputStream out = Files.newOutputStream(twice.toPath())) { marked.writeHighlighted(0, 1, 9, out); }
            EpubBook reread = EpubBook.open(twice);
            check(reread.highlights(0).size() == 2 && reread.chapterText(0).equals(text), "Cumulative offsets with indented text");
            try {
                int symbol = text.indexOf("𝄞");
                book.writeHighlighted(0, symbol + 1, symbol + 2, new java.io.ByteArrayOutputStream());
                throw new AssertionError("Broken surrogate accepted");
            } catch (IOException expected) { }
            File unsafe = new File(dir, "dtd.epub");
            make(unsafe, "<!DOCTYPE html [<!ENTITY local SYSTEM 'file:///etc/passwd'>]>"
                    + "<html xmlns='" + XHTML + "'><body>&local;</body></html>");
            try {
                EpubBook.open(unsafe).chapterText(0);
                throw new AssertionError("Unsafe entity accepted");
            } catch (IOException expected) { }
            make(unsafe, "<html xmlns='" + XHTML + "'><body>" + "<div>".repeat(140) + "deep"
                    + "</div>".repeat(140) + "</body></html>");
            try {
                EpubBook.open(unsafe).chapterText(0);
                throw new AssertionError("Deeply nested XHTML accepted");
            } catch (IOException expected) { }
            System.out.println("EPUB: shared phrase lookup, offsets, repeat/overlap, archive preservation, safety checks passed");
        } finally {
            File[] files = dir.listFiles();
            if (files != null) for (File file : files) Files.deleteIfExists(file.toPath());
            Files.deleteIfExists(dir.toPath());
        }
    }

    private static void make(File file, String content) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            entry(zip, "mimetype", "application/epub+zip", true);
            entry(zip, "META-INF/container.xml", "<container><rootfiles><rootfile full-path='OPS/package.opf'/></rootfiles></container>", false);
            entry(zip, "OPS/package.opf", "<package><metadata><title>Libro</title></metadata><manifest><item id='c' "
                    + "href='Text/Cap%201.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='c'/></spine></package>", false);
            entry(zip, CAP, content, false);
            entry(zip, "OPS/style.css", "body {color: black}", true);
        }
    }
    private static byte[] bytes(ZipFile z, ZipEntry e) throws IOException {
        try (InputStream in = z.getInputStream(e)) { return in.readAllBytes(); }
    }
    private static void entry(ZipOutputStream zip, String name, String content, boolean stored) throws IOException {
        byte[] data = content.getBytes(StandardCharsets.UTF_8);
        ZipEntry entry = new ZipEntry(name);
        if (stored) {
            entry.setMethod(ZipEntry.STORED);
            CRC32 crc = new CRC32();
            crc.update(data);
            entry.setSize(data.length);
            entry.setCrc(crc.getValue());
        }
        zip.putNextEntry(entry);
        zip.write(data);
        zip.closeEntry();
    }
    private static void check(boolean ok, String name) { if (!ok) throw new AssertionError(name); }
}
