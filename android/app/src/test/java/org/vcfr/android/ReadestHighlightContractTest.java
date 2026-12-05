package org.vcfr.android;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Recorrido del contrato VCFR → Readest contra un Readest de prueba que lo
 * implementa tal como está escrito: resuelve la frase narrada por su Range TTS,
 * la persiste idempotente por CFI y responde el JSON del contrato.
 *
 * Valida lo exigido para esta orden:
 *   1. dos frases idénticas tienen ubicaciones (CFI) distintas;
 *   2. la segunda se subraya una sola vez al repetir la orden;
 *   3. el subrayado persiste tras reabrir el libro.
 *
 * El cliente VCFR solo confirma lo que la respuesta ya confirmó.
 * Dependency-free; run with tools/test-command-parser.sh.
 */
public final class ReadestHighlightContractTest {
    private static final String SENTENCE = "El viento dejaba de soplar al atardecer.";
    private static final String PARAGRAPH = SENTENCE + " " + SENTENCE;
    private static final String VCFR_PACKAGE = "org.vcfr.android";
    private static final String READ_EST_PACKAGE = "com.bilingify.readest";

    public static void main(String[] args) throws IOException {
        File epub = buildFixtureEpub();
        twoIdenticalSentencesEndUpInDifferentLocations(epub);
        repeatingTheOrderHighlightsTheSecondSentenceOnlyOnce(epub);
        theHighlightSurvivesReopeningTheBook(epub);
        aForeignCallerIsRejectedBeforeWriting(epub);
        anOrderWithoutNarrationWritesNothing(epub);
        anOrderWithoutRequestIdIsRejectedWithoutWriting(epub);
        epub.delete();
        System.out.println("Readest highlight contract: two identical sentences, single highlight, reopen persistence passed");
    }

    // ------------------------------------------------------------------ fixture

    /** EPUB mínimo con un párrafo que contiene la misma frase dos veces. */
    private static File buildFixtureEpub() throws IOException {
        File epub = File.createTempFile("vcfr-dos-frases-", ".epub");
        epub.deleteOnExit();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(epub))) {
            zip.putNextEntry(new ZipEntry("mimetype"));
            zip.write("application/epub+zip".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("META-INF/container.xml"));
            zip.write(("<?xml version=\"1.0\"?><container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">"
                + "<rootfiles><rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles>"
                + "</container>").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("OEBPS/content.opf"));
            zip.write(("<?xml version=\"1.0\"?><package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"uid\">"
                + "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>Prueba dos frases</dc:title>"
                + "<dc:identifier id=\"uid\">vcfr-fixture</dc:identifier></metadata>"
                + "<manifest><item id=\"c1\" href=\"chapter1.xhtml\" media-type=\"application/xhtml+xml\"/></manifest>"
                + "<spine><itemref idref=\"c1\"/></spine></package>").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("OEBPS/chapter1.xhtml"));
            zip.write(("<?xml version=\"1.0\"?><html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>C1</title></head>"
                + "<body><p>" + PARAGRAPH + "</p></body></html>").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return epub;
    }

    // ------------------------------------------------------- Readest de prueba

    private static final class Reply {
        final int resultCode;
        final String json;

        Reply(int resultCode, String json) {
            this.resultCode = resultCode;
            this.json = json;
        }
    }

    private static final class LiveAnnotation {
        final String id;
        final String cfi;
        final String text;

        LiveAnnotation(String id, String cfi, String text) {
            this.id = id;
            this.cfi = cfi;
            this.text = text;
        }
    }

    /**
     * Imita al Readest parcheado (bd4c6cf) en lo que el contrato obliga:
     * rechazo nativo por paquete, validación de action/request_id, resolución
     * selección > narración, escritura idempotente por CFI y respuesta JSON.
     */
    private static final class FakeReadest {
        final String paragraph;
        final List<LiveAnnotation> annotations = new ArrayList<>();
        int idCounter;
        /** -1: sin narración; en otro caso, qué ocurrencia de la frase está sonando. */
        int spokenIndex = -1;

        FakeReadest(File epub) throws IOException {
            this.paragraph = epub == null ? PARAGRAPH : readParagraph(epub);
        }

        /** Lee el párrafo del XHTML del EPUB, como el visor de Readest leería su copia. */
        private static String readParagraph(File epub) throws IOException {
            try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(epub.toPath()))) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    if (!entry.getName().endsWith("chapter1.xhtml")) continue;
                    String html = new String(readAll(zip), StandardCharsets.UTF_8);
                    int start = html.indexOf("<p>") + 3;
                    int end = html.indexOf("</p>", start);
                    return html.substring(start, end);
                }
            }
            throw new IOException("El EPUB de prueba no trae capítulo");
        }

        private static byte[] readAll(InputStream input) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) out.write(buffer, 0, read);
            return out.toByteArray();
        }

        /** CFI del contrato: la posición distingue dos frases con el mismo texto. */
        private String cfiOf(String sentence) {
            int first = paragraph.indexOf(sentence);
            int start = spokenIndex == 0 ? first : paragraph.indexOf(sentence, first + 1);
            return "epubcfi(/6/4!/4/2,/1:" + start + ",/1:" + (start + sentence.length()) + ")";
        }

        Reply send(String callerPackage, String action, String requestId) {
            if (!VCFR_PACKAGE.equals(callerPackage) && !READ_EST_PACKAGE.equals(callerPackage)) {
                return new Reply(1, null); // Rechazo nativo antes de invocar a JS.
            }
            if (!"highlight_spoken_sentence".equals(action) || requestId == null || requestId.trim().isEmpty()) {
                return new Reply(0, errorJson("invalid_request", "La petición no trae action y request_id válidos."));
            }
            String cfi;
            String text;
            String source;
            if (spokenIndex >= 0) {
                cfi = cfiOf(SENTENCE);
                text = SENTENCE;
                source = "narration";
            } else {
                return new Reply(0, errorJson("no_location", "No hay selección ni frase narrada con CFI."));
            }
            for (LiveAnnotation alive : annotations) {
                if (alive.cfi.equals(cfi)) {
                    return new Reply(0, successJson(false, alive.id, cfi, text, source));
                }
            }
            LiveAnnotation created = new LiveAnnotation("an" + Integer.toHexString(++idCounter), cfi, text);
            annotations.add(created);
            return new Reply(0, successJson(true, created.id, cfi, text, source));
        }

        /** Serializa el config.json de las anotaciones para simular reabrir el libro. */
        String serializeStore() {
            StringBuilder lines = new StringBuilder();
            for (LiveAnnotation annotation : annotations) {
                lines.append(annotation.id).append("\t").append(annotation.cfi).append("\t")
                    .append(annotation.text.replace("\n", " ")).append("\n");
            }
            return lines.toString();
        }

        static FakeReadest reopen(String serializedStore) throws IOException {
            FakeReadest fresh = new FakeReadest(null);
            for (String line : serializedStore.split("\n")) {
                if (line.isEmpty()) continue;
                String[] parts = line.split("\t", 3);
                fresh.annotations.add(new LiveAnnotation(parts[0], parts[1], parts[2]));
            }
            return fresh;
        }

        private static String quote(String value) {
            return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }

        private static String successJson(boolean created, String id, String cfi, String text, String source) {
            return "{\"ok\":true,\"created\":" + created + ",\"annotation_id\":" + quote(id)
                + ",\"book_hash\":" + quote("c9f7c5aa") + ",\"book_title\":" + quote("Prueba dos frases")
                + ",\"cfi\":" + quote(cfi) + ",\"text\":" + quote(text) + ",\"source\":" + quote(source) + "}";
        }

        private static String errorJson(String error, String message) {
            return "{\"ok\":false,\"error\":" + quote(error) + ",\"message\":" + quote(message) + "}";
        }
    }

    private static ReadestHighlightProtocol.Result order(FakeReadest readest, String requestId) {
        Reply reply = readest.send(VCFR_PACKAGE, "highlight_spoken_sentence", requestId);
        return ReadestHighlightProtocol.parse(reply.resultCode, reply.json);
    }

    // ----------------------------------------------------------------- pruebas

    private static void twoIdenticalSentencesEndUpInDifferentLocations(File epub) throws IOException {
        FakeReadest readest = new FakeReadest(epub);
        check(PARAGRAPH.equals(readest.paragraph), "el fixture trae la frase dos veces");

        readest.spokenIndex = 0;
        ReadestHighlightProtocol.Result first = order(readest, ReadestHighlightProtocol.newRequestId());
        readest.spokenIndex = 1;
        ReadestHighlightProtocol.Result second = order(readest, ReadestHighlightProtocol.newRequestId());

        check(first.ok && first.created, "la primera ocurrencia se crea");
        check(second.ok && second.created, "la segunda ocurrencia también se crea");
        check(first.text.equals(second.text), "la frase subrayada es la misma");
        check(!first.cfi.equals(second.cfi), "dos frases iguales no comparten CFI");
        check(!first.annotationId.equals(second.annotationId), "tampoco comparten anotación");
        check(ReadestHighlightProtocol.describe(second).contains("guardada en Readest"),
            "la confirmación nombra el guardado");
    }

    private static void repeatingTheOrderHighlightsTheSecondSentenceOnlyOnce(File epub) throws IOException {
        FakeReadest readest = new FakeReadest(epub);
        readest.spokenIndex = 1;
        ReadestHighlightProtocol.Result firstOrder = order(readest, ReadestHighlightProtocol.newRequestId());
        ReadestHighlightProtocol.Result repeat = order(readest, ReadestHighlightProtocol.newRequestId());

        check(firstOrder.ok && firstOrder.created, "la primera orden sobre la segunda frase crea la anotación");
        check(repeat.ok, "repetir la orden sigue respondiendo ok");
        check(!repeat.created, "repetir la orden no crea otra anotación");
        check(firstOrder.annotationId.equals(repeat.annotationId), "repetir devuelve la misma anotación");
        check(firstOrder.cfi.equals(repeat.cfi), "misma ubicación en ambas respuestas");
        check(readest.annotations.size() == 1, "el libro guarda un solo subrayado para esa ubicación");
        check(ReadestHighlightProtocol.describe(repeat).contains("ya estaba subrayada"),
            "la UI avisa que ya estaba subrayada");
    }

    private static void theHighlightSurvivesReopeningTheBook(File epub) throws IOException {
        FakeReadest readest = new FakeReadest(epub);
        readest.spokenIndex = 1;
        ReadestHighlightProtocol.Result before = order(readest, ReadestHighlightProtocol.newRequestId());
        check(before.ok && before.created, "la orden inicial guarda la anotación");

        FakeReadest reopened = FakeReadest.reopen(readest.serializeStore());
        // Reabrir el libro no reanuda la narración: el usuario vuelve a escuchar
        // la misma frase y repite la orden sobre ella.
        reopened.spokenIndex = 1;
        ReadestHighlightProtocol.Result afterReopen = order(reopened, ReadestHighlightProtocol.newRequestId());

        check(afterReopen.ok, "el libro reabierto sigue respondiendo");
        check(!afterReopen.created, "repetir sobre el libro reabierto no duplica nada");
        check(before.annotationId.equals(afterReopen.annotationId), "la anotación sobrevivió al reabrir");
        check(before.cfi.equals(afterReopen.cfi), "el CFI persistió");
        check(reopened.annotations.size() == 1, "una sola anotación tras reabrir");
    }

    private static void aForeignCallerIsRejectedBeforeWriting(File epub) throws IOException {
        FakeReadest readest = new FakeReadest(epub);
        readest.spokenIndex = 0;
        Reply reply = readest.send("otra.app", "highlight_spoken_sentence", ReadestHighlightProtocol.newRequestId());
        ReadestHighlightProtocol.Result result = ReadestHighlightProtocol.parse(reply.resultCode, reply.json);

        check(result.nativeUnauthorized, "el rechazo nativo llega sin JSON");
        check(ReadestHighlightProtocol.describe(result).contains("Nada se guardó"), "el rechazo no guardó nada");
        check(readest.annotations.isEmpty(), "el libro no recibió anotaciones");
    }

    private static void anOrderWithoutNarrationWritesNothing(File epub) throws IOException {
        FakeReadest readest = new FakeReadest(epub);
        ReadestHighlightProtocol.Result result = order(readest, ReadestHighlightProtocol.newRequestId());

        check(!result.ok, "sin narración no hay éxito");
        check("no_location".equals(result.error), "sin narración el error es no_location");
        check(readest.annotations.isEmpty(), "sin narración no se escribió nada");
        check(ReadestHighlightProtocol.describe(result).contains("Nada se guardó"), "el aviso aclara que no se guardó");
    }

    private static void anOrderWithoutRequestIdIsRejectedWithoutWriting(File epub) throws IOException {
        FakeReadest readest = new FakeReadest(epub);
        Reply reply = readest.send(VCFR_PACKAGE, "highlight_spoken_sentence", "  ");
        ReadestHighlightProtocol.Result result = ReadestHighlightProtocol.parse(reply.resultCode, reply.json);

        check(!result.ok, "sin request_id no hay éxito");
        check("invalid_request".equals(result.error), "sin request_id el error es invalid_request");
        check(readest.annotations.isEmpty(), "sin request_id no se escribió nada");
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }
}
