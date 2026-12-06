package org.vcfr.android;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.Text;
import org.xml.sax.InputSource;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

/** Offset-addressed reading and highlighting of reflowable EPUB XHTML. File I/O belongs off the UI thread. */
public final class EpubBook {
    private static final int XML_LIMIT = 4 * 1024 * 1024;
    private static final long ARCHIVE_LIMIT = 256L * 1024 * 1024;
    private static final int BUFFER = 32 * 1024;
    private static final String XHTML = "http://www.w3.org/1999/xhtml";
    private static final String MARK = "vcfr-highlight";
    private static final Pattern SHARED_WHITESPACE = Pattern.compile("[\\p{javaWhitespace}\\p{Zs}]+");
    private static final Set<String> BLOCKS = new HashSet<>(Arrays.asList("address", "article", "aside",
            "blockquote", "dd", "div", "dl", "dt", "figcaption", "figure", "footer", "h1", "h2",
            "h3", "h4", "h5", "h6", "header", "hr", "li", "main", "nav", "ol", "p", "pre",
            "section", "table", "td", "th", "tr", "ul"));
    private static final Pattern SIMPLE_DOCTYPE = Pattern.compile(
            "<!DOCTYPE\\s+html(?:\\s+PUBLIC\\s+[\"'][^\"'<>]*[\"']\\s+[\"'][^\"'<>]*[\"']"
                    + "|\\s+SYSTEM\\s+[\"'][^\"'<>]*[\"'])?\\s*>");

    private final File file;
    private final String title;
    private final List<String> chapters;
    private final List<String> labels;

    private EpubBook(File file, String title, List<String> chapters, List<String> labels) {
        this.file = file;
        this.title = title;
        this.chapters = chapters;
        this.labels = Collections.unmodifiableList(labels);
    }

    public static EpubBook open(File file) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            Set<String> names = new HashSet<>();
            long size = 0;
            for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements();) {
                ZipEntry entry = e.nextElement();
                if (!names.add(entry.getName()) || names.size() > 10000 || entry.getSize() < 0
                        || entry.getSize() > ARCHIVE_LIMIT - size) {
                    throw new IOException("El EPUB contiene entradas duplicadas o excede el límite de tamaño.");
                }
                size += entry.getSize();
            }
            if (names.contains("META-INF/signatures.xml")) {
                throw new IOException("Editar este EPUB invalidaría su firma digital.");
            }
            Document container = parse(zip, "META-INF/container.xml");
            NodeList roots = container.getElementsByTagNameNS("*", "rootfile");
            if (roots.getLength() == 0) throw new IOException("Falta el paquete del EPUB.");
            String opf = ((Element) roots.item(0)).getAttribute("full-path");
            Document pkg = parse(zip, opf);
            NodeList titles = pkg.getElementsByTagNameNS("*", "title");
            String title = titles.getLength() == 0 ? "" : titles.item(0).getTextContent().trim();
            Map<String, String> hrefs = new HashMap<>();
            NodeList items = pkg.getElementsByTagNameNS("*", "item");
            for (int i = 0; i < items.getLength(); i++) {
                Element item = (Element) items.item(i);
                if ("application/xhtml+xml".equals(item.getAttribute("media-type"))) {
                    hrefs.put(item.getAttribute("id"), item.getAttribute("href"));
                }
            }
            List<String> paths = new ArrayList<>(), labels = new ArrayList<>();
            NodeList spine = pkg.getElementsByTagNameNS("*", "itemref");
            for (int i = 0; i < spine.getLength(); i++) {
                String href = hrefs.get(((Element) spine.item(i)).getAttribute("idref"));
                if (href == null) continue;
                String path = resolve(opf, href);
                if (!names.contains(path)) throw new IOException("Falta un capítulo del EPUB: " + path);
                paths.add(path);
                labels.add(path.substring(path.lastIndexOf('/') + 1));
            }
            if (paths.isEmpty()) throw new IOException("El EPUB no contiene capítulos XHTML legibles.");
            return new EpubBook(file, title.isEmpty() ? file.getName() : title, paths, labels);
        }
    }

    public String title() { return title; }
    public List<String> chapterTitles() { return labels; }

    static final class SharedMatch {
        final int chapter, offset, end;
        final boolean ambiguous;

        SharedMatch(int chapter, int offset, int end, boolean ambiguous) {
            this.chapter = chapter;
            this.offset = offset;
            this.end = end;
            this.ambiguous = ambiguous;
        }
    }

    SharedMatch findSharedPhrase(String phrase) throws IOException {
        String query = SHARED_WHITESPACE.matcher(phrase).replaceAll(" ").trim();
        SharedMatch result = new SharedMatch(-1, -1, -1, false);
        if (query.isEmpty()) return result;
        for (int chapter = 0; chapter < labels.size(); chapter++) {
            String body = chapterText(chapter);
            String normalized = SHARED_WHITESPACE.matcher(body).replaceAll(" ");
            int match = normalized.indexOf(query);
            if (match < 0) continue;
            if (result.chapter >= 0 || normalized.indexOf(query, match + 1) >= 0) {
                return new SharedMatch(-1, -1, -1, true);
            }
            result = new SharedMatch(chapter, originalOffset(body, match),
                    originalOffset(body, match + query.length()), false);
        }
        return result;
    }

    private static int originalOffset(String body, int normalizedOffset) {
        Matcher spaces = SHARED_WHITESPACE.matcher(body);
        int removed = 0;
        // Each preceding whitespace run became one character. The query starts and ends on text.
        while (spaces.find() && spaces.start() - removed < normalizedOffset) {
            removed += spaces.end() - spaces.start() - 1;
        }
        return normalizedOffset + removed;
    }

    public String chapterText(int chapter) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            return layout(zip, chapter).text.toString();
        }
    }

    public List<int[]> highlights(int chapter) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            List<int[]> result = new ArrayList<>();
            for (Run run : layout(zip, chapter).runs) {
                if (!run.marked) continue;
                int[] previous = result.isEmpty() ? null : result.get(result.size() - 1);
                if (previous != null && previous[1] == run.start) previous[1] = run.end;
                else result.add(new int[]{run.start, run.end});
            }
            return result;
        }
    }

    /** Writes a complete annotated EPUB. The caller stages and commits the destination separately. */
    public void writeHighlighted(int chapter, int start, int end, OutputStream destination) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            Layout layout = layout(zip, chapter);
            if (start < 0 || end > layout.text.length() || start >= end
                    || layout.text.substring(start, end).trim().isEmpty()
                    || Character.isLowSurrogate(layout.text.charAt(start))
                    || Character.isHighSurrogate(layout.text.charAt(end - 1))) {
                throw new IOException("Selecciona una frase del capítulo.");
            }
            boolean changed = false;
            for (Run run : layout.runs) {
                int from = Math.max(start, run.start), to = Math.min(end, run.end);
                if (from >= to || run.marked) continue;
                Text part = run.node;
                if (to < run.end) part.splitText(run.rawStart + to - run.start);
                int rawFrom = run.rawStart + from - run.start;
                if (rawFrom > 0) part = part.splitText(rawFrom);
                Element span = layout.doc.createElementNS(XHTML, "span");
                span.setAttribute("class", MARK);
                span.setAttribute("style", "background-color:#ffdf75;color:#161616;text-decoration:underline");
                part.getParentNode().insertBefore(span, part);
                span.appendChild(part);
                changed = true;
            }
            byte[] replacement = changed ? serialize(layout.doc) : null;
            // Release the compressor after finishing its directory; the caller still owns
            // the staged file and may need to fsync before making it the current copy.
            OutputStream borrowed = new FilterOutputStream(destination) {
                @Override public void write(byte[] bytes, int offset, int count) throws IOException {
                    out.write(bytes, offset, count);
                }
                @Override public void close() throws IOException { flush(); }
            };
            try (ZipOutputStream out = new ZipOutputStream(borrowed)) {
                for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements();) {
                    ZipEntry original = e.nextElement();
                    byte[] data = original.getName().equals(chapters.get(chapter)) ? replacement : null;
                    ZipEntry copy = new ZipEntry(original.getName());
                    if (original.getTime() >= 0) copy.setTime(original.getTime());
                    copy.setMethod(original.getMethod());
                    if (copy.getMethod() == ZipEntry.STORED) {
                        CRC32 crc = new CRC32();
                        if (data != null) crc.update(data);
                        copy.setCrc(data == null ? original.getCrc() : crc.getValue());
                        copy.setSize(data == null ? original.getSize() : data.length);
                    }
                    out.putNextEntry(copy);
                    if (data != null) out.write(data);
                    else try (InputStream in = zip.getInputStream(original)) { copy(in, out, original.getSize()); }
                    out.closeEntry();
                }
            }
        }
    }

    private Layout layout(ZipFile zip, int chapter) throws IOException {
        if (chapter < 0 || chapter >= chapters.size()) throw new IOException("Capítulo desconocido.");
        Document doc = parse(zip, chapters.get(chapter));
        Node body = doc.getElementsByTagNameNS(XHTML, "body").item(0);
        if (body == null) throw new IOException("El capítulo no es XHTML legible.");
        Layout layout = new Layout(doc);
        layout.visit(body, false);
        return layout;
    }

    private static final class Run {
        final Text node;
        final int start, end, rawStart;
        final boolean marked;
        Run(Text node, int start, int end, int rawStart, boolean marked) {
            this.rawStart = rawStart;
            this.node = node;
            this.start = start;
            this.end = end;
            this.marked = marked;
        }
    }

    private static final class Layout {
        final Document doc;
        final List<Run> runs = new ArrayList<>();
        final StringBuilder text = new StringBuilder();
        boolean lineBreak = true;
        Layout(Document doc) { this.doc = doc; }
        void visit(Node node, boolean marked) {
            if (node instanceof Text) {
                String value = node.getNodeValue();
                int rawStart = 0;
                if (lineBreak) {
                    while (rawStart < value.length() && Character.isWhitespace(value.charAt(rawStart))) rawStart++;
                }
                if (rawStart == value.length()) return;
                if (lineBreak && text.length() > 0) text.append('\n');
                lineBreak = false;
                int start = text.length();
                text.append(value, rawStart, value.length());
                runs.add(new Run((Text) node, start, text.length(), rawStart, marked));
                return;
            }
            if (!(node instanceof Element) || !XHTML.equals(node.getNamespaceURI())) return;
            Element el = (Element) node;
            String tag = el.getLocalName();
            if ("script".equals(tag) || "style".equals(tag) || "template".equals(tag) || el.hasAttribute("hidden")) return;
            boolean block = BLOCKS.contains(tag) || "br".equals(tag);
            if (block) lineBreak = true;
            boolean inMark = marked || Arrays.asList(el.getAttribute("class").split("\\s+")).contains(MARK);
            for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
                visit(child, inMark);
            }
            if (block) lineBreak = true;
        }
    }

    private static String resolve(String opf, String link) throws IOException {
        try {
            URI base = new URI(null, null, "/" + opf, null);
            URI resolved = base.resolve(new URI(link.replace(" ", "%20"))).normalize();
            String path = resolved.getPath();
            if (resolved.getScheme() != null || resolved.getAuthority() != null || path == null
                    || !path.startsWith("/") || path.contains("/../") || path.indexOf('\\') >= 0) {
                throw new IOException("Referencia de capítulo inválida.");
            }
            return path.substring(1);
        } catch (URISyntaxException ex) { throw new IOException("Referencia EPUB inválida.", ex); }
    }

    private static Document parse(ZipFile zip, String name) throws IOException {
        ZipEntry e = zip.getEntry(name);
        if (e == null || e.getSize() > XML_LIMIT) throw new IOException("Recurso XML ausente o demasiado grande: " + name);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = zip.getInputStream(e)) { copy(in, bytes, XML_LIMIT); }
        byte[] raw = bytes.toByteArray();
        Charset encoding = StandardCharsets.UTF_8;
        if (raw.length >= 2 && (raw[0] == (byte) 0xfe || raw[0] == (byte) 0xff)) encoding = StandardCharsets.UTF_16;
        else if (raw.length >= 2 && raw[0] == 0) encoding = StandardCharsets.UTF_16BE;
        else if (raw.length >= 2 && raw[1] == 0) encoding = StandardCharsets.UTF_16LE;
        String xml = encoding.newDecoder().decode(java.nio.ByteBuffer.wrap(raw)).toString();
        if (xml.startsWith("\ufeff")) xml = xml.substring(1);
        // EPUB 2 commonly declares the external XHTML DTD. Parse the document without fetching it.
        if (SIMPLE_DOCTYPE.matcher(xml).replaceFirst("").contains("<!DOCTYPE") || xml.contains("<!ENTITY")) throw new IOException("El XML contiene una DTD no admitida.");
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            DocumentBuilder b = f.newDocumentBuilder();
            b.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
            Document document = b.parse(new InputSource(new StringReader(xml)));
            validateTree(document);
            return document;
        } catch (Exception ex) { throw new IOException("No se pudo leer el XML de " + name, ex); }
    }

    // DOM lookup and serialization may recurse internally. Validate depth first without recursion.
    private static void validateTree(Document document) throws IOException {
        Node node = document;
        int depth = 0, count = 0;
        while (node != null) {
            if (++count > 150000 || depth > 128) throw new IOException("El XML del EPUB es demasiado complejo.");
            if (node.getFirstChild() != null) {
                node = node.getFirstChild();
                depth++;
            } else {
                while (node != null && node.getNextSibling() == null) {
                    node = node.getParentNode();
                    depth--;
                }
                if (node != null) node = node.getNextSibling();
            }
        }
    }

    private static byte[] serialize(Document document) throws IOException {
        try {
            Transformer t = TransformerFactory.newInstance().newTransformer();
            t.setOutputProperty(OutputKeys.METHOD, "xml");
            t.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            t.transform(new DOMSource(document), new StreamResult(out));
            return out.toByteArray();
        } catch (Exception ex) { throw new IOException("No se pudo escribir el capítulo.", ex); }
    }

    private static void copy(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buf = new byte[BUFFER];
        int n;
        while ((n = in.read(buf)) != -1) {
            if (n > limit) throw new IOException("El contenido excede la longitud permitida.");
            out.write(buf, 0, n);
            limit -= n;
        }
    }
}
