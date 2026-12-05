package org.vcfr.android;

/** Pruebas del cliente del contrato VCFR → Readest; run with tools/test-command-parser.sh. */
public final class ReadestHighlightProtocolTest {
    private static final String SUCCESS_FIRST =
        "{\"ok\":true,\"created\":true,\"annotation_id\":\"abc12de\","
        + "\"book_hash\":\"c9f7c5aa\",\"book_title\":\"Libro de prueba\","
        + "\"cfi\":\"epubcfi(/6/4!/4/2,/1:0,/1:26)\","
        + "\"text\":\"Frase idéntica.\",\"source\":\"narration\"}";

    private static final String SUCCESS_REPEAT =
        "{\"ok\":true,\"created\":false,\"annotation_id\":\"abc12de\","
        + "\"book_hash\":\"c9f7c5aa\",\"book_title\":\"Libro de prueba\","
        + "\"cfi\":\"epubcfi(/6/4!/4/2,/1:40,/1:66)\","
        + "\"text\":\"Frase idéntica.\",\"source\":\"narration\"}";

    public static void main(String[] args) {
        onlyTheTwoContractPackagesCountAsReadest();
        everyRequestCarriesAFreshRequestId();
        successResponseCarriesThePersistedLocation();
        repeatResponseKeepsTheSameAnnotationWithoutClaimingCreation();
        everyContractErrorRefusesToConfirmASave();
        nativeRejectionHappensBeforeAnyWrite();
        unexpectedResultCodesAreNotInterpreted();
        malformedResponsesNeverConfirmASave();
        missingAnnotationOrCfiOnSuccessIsRefused();
        unknownFieldsStayForwardCompatible();
        escapedTextAndUnicodeRoundTrip();
        successMessageNamesTheAnnotationAndTheLocation();
        System.out.println("Readest highlight protocol: contract client checks passed");
    }

    private static void onlyTheTwoContractPackagesCountAsReadest() {
        check(ReadestHighlightProtocol.isReadestSession("com.bilingify.readest"), "official Readest package");
        check(ReadestHighlightProtocol.isReadestSession("com.bilingify.readest.vcfr"), "side-by-side VCFR variant");
        check(!ReadestHighlightProtocol.isReadestSession(null), "null package");
        check(!ReadestHighlightProtocol.isReadestSession(""), "empty package");
        check(!ReadestHighlightProtocol.isReadestSession("org.vcfr.android"), "VCFR itself is not Readest");
        check(!ReadestHighlightProtocol.isReadestSession("com.bilingify.readest2"), "prefix lookalike rejected");
        check(!ReadestHighlightProtocol.isReadestSession("com.bilingify.reades"), "truncated prefix rejected");
        check(!ReadestHighlightProtocol.isReadestSession("otro.reproductor"), "other player rejected");
    }

    private static void everyRequestCarriesAFreshRequestId() {
        String first = ReadestHighlightProtocol.newRequestId();
        String second = ReadestHighlightProtocol.newRequestId();
        check(!first.equals(second), "request ids differ per request");
        check(first.length() == 36 && first.split("-", -1).length == 5, "request id is a UUID");
    }

    private static void successResponseCarriesThePersistedLocation() {
        ReadestHighlightProtocol.Result result = ReadestHighlightProtocol.parse(0, SUCCESS_FIRST);
        check(result.ok, "success is ok");
        check(result.created, "first order creates the annotation");
        check("abc12de".equals(result.annotationId), "annotation id travels");
        check("c9f7c5aa".equals(result.bookHash), "book hash travels");
        check("Libro de prueba".equals(result.bookTitle), "book title travels");
        check("epubcfi(/6/4!/4/2,/1:0,/1:26)".equals(result.cfi), "cfi travels");
        check("Frase idéntica.".equals(result.text), "text travels");
        check("narration".equals(result.source), "source is narration");
        check(result.error == null, "success has no error");
    }

    private static void repeatResponseKeepsTheSameAnnotationWithoutClaimingCreation() {
        ReadestHighlightProtocol.Result first = ReadestHighlightProtocol.parse(0, SUCCESS_FIRST);
        ReadestHighlightProtocol.Result repeat = ReadestHighlightProtocol.parse(0, SUCCESS_REPEAT);
        check(repeat.ok, "repeat is ok");
        check(!repeat.created, "repeat does not claim creation");
        check(first.annotationId.equals(repeat.annotationId), "repeat returns the saved annotation");
        check(!first.cfi.equals(repeat.cfi), "the two responses keep their distinct cfis");
        check(!ReadestHighlightProtocol.describe(repeat).contains("guardada"), "repeat never claims a fresh save");
        check(ReadestHighlightProtocol.describe(repeat).contains("ya estaba subrayada"), "repeat says it already existed");
    }

    private static void everyContractErrorRefusesToConfirmASave() {
        String[] codes = {"unauthorized", "invalid_request", "no_book", "no_location",
            "incomplete_selection", "incomplete_narration", "timeout", "internal"};
        for (String code : codes) {
            ReadestHighlightProtocol.Result result = ReadestHighlightProtocol.parse(0,
                "{\"ok\":false,\"error\":\"" + code + "\",\"message\":\"detalle\"}");
            check(!result.ok, code + " is not ok");
            check(code.equals(result.error), code + " keeps its code");
            String described = ReadestHighlightProtocol.describe(result);
            check(!described.contains("guardada en Readest"), code + " never claims a save");
            check(!described.contains("ya estaba subrayada"), code + " never claims an existing annotation");
        }
    }

    private static void nativeRejectionHappensBeforeAnyWrite() {
        ReadestHighlightProtocol.Result result = ReadestHighlightProtocol.parse(1, SUCCESS_FIRST);
        check(!result.ok, "resultCode 1 is a rejection");
        check(result.nativeUnauthorized, "resultCode 1 is the native unauthorized path");
        check("unauthorized".equals(result.error), "native rejection error code");
        check(ReadestHighlightProtocol.describe(result).contains("no es VCFR"), "rejection names the emitter");
        check(ReadestHighlightProtocol.describe(result).contains("Nada se guardó"), "rejection wrote nothing");
    }

    private static void unexpectedResultCodesAreNotInterpreted() {
        ReadestHighlightProtocol.Result result = ReadestHighlightProtocol.parse(7, SUCCESS_FIRST);
        check(!result.ok, "unknown resultCode is not ok");
        check("invalid_response".equals(result.error), "unknown resultCode is invalid_response");
    }

    private static void malformedResponsesNeverConfirmASave() {
        String[] malformed = {null, "", "   ", "{", "{\"ok\":true}",
            "{\"ok\":true,\"created\":\"sí\",\"annotation_id\":\"a\",\"cfi\":\"c\"}",
            "{\"ok\":true,\"created\":true,\"annotation_id\":\"a\",\"cfi\":\"c\",\"nested\":{\"x\":1}}",
            "{\"ok\":true,\"created\":true,\"annotation_id\":\"a\",\"cfi\":\"c\",\"count\":nulo}"};
        for (String json : malformed) {
            ReadestHighlightProtocol.Result result = ReadestHighlightProtocol.parse(0, json);
            check(!result.ok, "malformed is refused: " + json);
            check("invalid_response".equals(result.error), "malformed error code: " + json);
            check(!ReadestHighlightProtocol.describe(result).contains("guardada en Readest"),
                "malformed never claims a save: " + json);
        }
    }

    private static void missingAnnotationOrCfiOnSuccessIsRefused() {
        ReadestHighlightProtocol.Result withoutId = ReadestHighlightProtocol.parse(0,
            "{\"ok\":true,\"created\":true,\"cfi\":\"epubcfi(/6/4)\"}");
        check(!withoutId.ok && "invalid_response".equals(withoutId.error), "success without annotation id is refused");
        ReadestHighlightProtocol.Result withoutCfi = ReadestHighlightProtocol.parse(0,
            "{\"ok\":true,\"created\":true,\"annotation_id\":\"abc\"}");
        check(!withoutCfi.ok, "success without cfi is refused");
    }

    private static void unknownFieldsStayForwardCompatible() {
        ReadestHighlightProtocol.Result result = ReadestHighlightProtocol.parse(0,
            "{\"ok\":true,\"created\":true,\"annotation_id\":\"abc12de\","
            + "\"cfi\":\"epubcfi(/6/4)\",\"page\":3,\"future\":null,\"note\":\"extra\"}");
        check(result.ok && result.created, "unknown fields do not break parsing");
        check("abc12de".equals(result.annotationId), "known fields still travel");
    }

    private static void escapedTextAndUnicodeRoundTrip() {
        ReadestHighlightProtocol.Result result = ReadestHighlightProtocol.parse(0,
            "{\"ok\":true,\"created\":true,\"annotation_id\":\"a1\","
            + "\"cfi\":\"epubcfi(/6/4)\",\"text\":\"Cita \\\"entre comillas\\\" y caf\\u00e9.\"}");
        check("Cita \"entre comillas\" y café.".equals(result.text), "escapes and unicode round-trip");
    }

    private static void successMessageNamesTheAnnotationAndTheLocation() {
        ReadestHighlightProtocol.Result result = ReadestHighlightProtocol.parse(0, SUCCESS_FIRST);
        String described = ReadestHighlightProtocol.describe(result);
        check(described.contains("abc12de"), "message names the annotation");
        check(described.contains("epubcfi(/6/4!/4/2,/1:0,/1:26)"), "message names the cfi");
        check(described.contains("Frase idéntica."), "message quotes the sentence");
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }
}
