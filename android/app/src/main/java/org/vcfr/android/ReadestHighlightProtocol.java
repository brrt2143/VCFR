package org.vcfr.android;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Cliente del contrato VCFR → Readest para la orden «subraya esta frase».
 *
 * VCFR no busca el texto ni decide la ubicación: envía el comando de la sesión
 * multimedia de Readest y Readest resuelve la frase narrada (o la selección
 * explícita), la persiste y responde con el CFI guardado. El texto del título
 * multimedia no participa en esta orden.
 *
 * Este archivo no importa clases de Android para poder probarlo con javac.
 */
public final class ReadestHighlightProtocol {
    /** Comando que atiende MediaPlaybackService.onCommand en el parche VCFR de Readest. */
    public static final String COMMAND = "com.bilingify.readest.action.HIGHLIGHT_SPOKEN_SENTENCE";
    public static final String ACTION = "highlight_spoken_sentence";
    /** Readest oficial y la variante paralela instalable junto a él. */
    public static final String READEST_PACKAGE = "com.bilingify.readest";
    public static final String READEST_VCFR_PACKAGE = "com.bilingify.readest.vcfr";
    /** El visor resuelve o responde con error en ~8 s; el cliente usa el mismo margen. */
    public static final long TIMEOUT_MS = 8000;

    private ReadestHighlightProtocol() { }

    /** Solo las dos variantes de Readest del contrato; ningún prefijo más amplio. */
    public static boolean isReadestSession(String packageName) {
        return READEST_PACKAGE.equals(packageName) || READEST_VCFR_PACKAGE.equals(packageName);
    }

    /** request_id nuevo por petición; la idempotencia la decide Readest por CFI. */
    public static String newRequestId() {
        return UUID.randomUUID().toString();
    }

    /** Resultado de una petición, tal como lo define el contrato. */
    public static final class Result {
        public final boolean ok;
        public final boolean created;
        public final String annotationId;
        public final String bookHash;
        public final String bookTitle;
        public final String cfi;
        public final String text;
        public final String source;
        public final String error;
        public final String message;
        /** true si el nativo rechazó al emisor (resultCode 1) antes de invocar a JS. */
        public final boolean nativeUnauthorized;

        private Result(boolean ok, boolean created, String annotationId, String bookHash,
                       String bookTitle, String cfi, String text, String source,
                       String error, String message, boolean nativeUnauthorized) {
            this.ok = ok;
            this.created = created;
            this.annotationId = annotationId;
            this.bookHash = bookHash;
            this.bookTitle = bookTitle;
            this.cfi = cfi;
            this.text = text;
            this.source = source;
            this.error = error;
            this.message = message;
            this.nativeUnauthorized = nativeUnauthorized;
        }

        static Result success(boolean created, String annotationId, String bookHash,
                              String bookTitle, String cfi, String text, String source) {
            return new Result(true, created, annotationId, bookHash, bookTitle, cfi, text, source,
                    null, null, false);
        }

        static Result failure(String error, String message) {
            return new Result(false, false, null, null, null, null, null, null,
                    error, message, false);
        }

        static Result nativeRejection() {
            return new Result(false, false, null, null, null, null, null, null,
                    "unauthorized", "El emisor no es VCFR.", true);
        }
    }

    /**
     * Interpreta la respuesta del ResultReceiver. resultCode 1 es el rechazo
     * nativo del emisor; resultCode 0 entrega el JSON del contrato (de éxito o
     * de error). Nunca anuncia un guardado que la respuesta no confirme.
     */
    public static Result parse(int resultCode, String json) {
        if (resultCode == 1) return Result.nativeRejection();
        if (resultCode != 0) {
            return Result.failure("invalid_response", "Readest respondió con un código inesperado: " + resultCode);
        }
        if (json == null || json.trim().isEmpty()) {
            return Result.failure("invalid_response", "Readest no devolvió JSON.");
        }
        Map<String, Object> fields;
        try {
            fields = FlatJson.parse(json);
        } catch (IllegalArgumentException error) {
            return Result.failure("invalid_response", "Respuesta de Readest ilegible: " + error.getMessage());
        }
        Object okField = fields.get("ok");
        if (!(okField instanceof Boolean)) {
            return Result.failure("invalid_response", "La respuesta no declara ok verdadero o falso.");
        }
        boolean ok = (Boolean) okField;
        if (!ok) {
            String error = text(fields.get("error"), "unknown_error");
            String message = text(fields.get("message"), "Readest no guardó nada.");
            return Result.failure(error, message);
        }
        Object createdField = fields.get("created");
        if (createdField != null && !(createdField instanceof Boolean)) {
            return Result.failure("invalid_response", "El campo created no es verdadero o falso.");
        }
        boolean created = createdField instanceof Boolean && (Boolean) createdField;
        String annotationId = text(fields.get("annotation_id"), null);
        String cfi = text(fields.get("cfi"), null);
        if (annotationId == null || cfi == null) {
            return Result.failure("invalid_response", "La respuesta de éxito no incluye anotación o CFI.");
        }
        return Result.success(created, annotationId,
                text(fields.get("book_hash"), null),
                text(fields.get("book_title"), null),
                cfi,
                text(fields.get("text"), null),
                text(fields.get("source"), null));
    }

    private static String text(Object value, String fallback) {
        if (!(value instanceof String)) return fallback;
        String result = (String) value;
        return result.trim().isEmpty() ? fallback : result;
    }

    /** Frase de estado para la persona usuaria. Los errores aclaran que nada se guardó. */
    public static String describe(Result result) {
        if (result.ok) {
            if (result.created) {
                return "Frase subrayada y guardada en Readest (anotación " + result.annotationId + ")"
                    + (result.text == null ? "" : ": «" + result.text + "»")
                    + (result.cfi == null ? "" : ". CFI " + result.cfi);
            }
            return "La frase ya estaba subrayada en Readest (anotación " + result.annotationId + "); no se duplicó"
                + (result.cfi == null ? "" : ". CFI " + result.cfi);
        }
        String guard = " Nada se guardó.";
        switch (result.error) {
            case "unauthorized":
                return "Readest rechazó la petición: el emisor no es VCFR." + guard;
            case "invalid_request":
                return "La petición llegó incompleta (falta action o request_id)." + guard;
            case "no_book":
                return "Readest no tiene un libro abierto. Abre el libro y activa la narración antes de pedir el subrayado." + guard;
            case "no_location":
                return "Readest no tiene una frase narrada ni una selección con ubicación. Activa la lectura en voz alta y vuelve a pedirlo." + guard;
            case "incomplete_selection":
            case "incomplete_narration":
                return "Readest no pudo determinar una ubicación fiable para esa frase." + guard;
            case "timeout":
                return "Readest no resolvió el subrayado a tiempo." + guard;
            case "internal":
                return "Readest falló al guardar la anotación; no se confirmó ningún subrayado.";
            default:
                String detail = result.message == null ? "" : " " + result.message;
                return "Readest no guardó nada (" + result.error + ")." + detail + guard;
        }
    }
}

/** JSON plano del contrato: un objeto con cadenas, booleanos y números. */
final class FlatJson {
    private FlatJson() { }

    static Map<String, Object> parse(String json) {
        Parser parser = new Parser(json);
        parser.skipSpace();
        Map<String, Object> result = parser.object();
        parser.skipSpace();
        if (!parser.done()) throw new IllegalArgumentException("quedan datos después del objeto");
        return result;
    }

    private static final class Parser {
        private final String source;
        private int position;

        Parser(String source) {
            if (source == null) throw new IllegalArgumentException("JSON nulo");
            this.source = source;
        }

        boolean done() { return position >= source.length(); }

        void skipSpace() {
            while (!done() && Character.isWhitespace(source.charAt(position))) position++;
        }

        private char peek() {
            if (done()) throw new IllegalArgumentException("JSON terminado antes de tiempo");
            return source.charAt(position);
        }

        private char next() {
            char value = peek();
            position++;
            return value;
        }

        Map<String, Object> object() {
            if (next() != '{') throw new IllegalArgumentException("se esperaba '{'");
            Map<String, Object> result = new LinkedHashMap<>();
            skipSpace();
            if (!done() && peek() == '}') { position++; return result; }
            while (true) {
                skipSpace();
                String key = string();
                skipSpace();
                if (next() != ':') throw new IllegalArgumentException("se esperaba ':'");
                skipSpace();
                char value = peek();
                if (value == '"') {
                    result.put(key, string());
                } else if (value == 't') {
                    expect("true");
                    result.put(key, Boolean.TRUE);
                } else if (value == 'f') {
                    expect("false");
                    result.put(key, Boolean.FALSE);
                } else if (value == 'n') {
                    expect("null");
                    result.put(key, null);
                } else if (value == '-' || (value >= '0' && value <= '9')) {
                    result.put(key, number());
                } else {
                    throw new IllegalArgumentException("valor no admitido en un objeto plano: '" + value + "'");
                }
                skipSpace();
                char separator = next();
                if (separator == '}') return result;
                if (separator != ',') throw new IllegalArgumentException("se esperaba ',' o '}'");
            }
        }

        private void expect(String word) {
            if (!source.startsWith(word, position)) throw new IllegalArgumentException("se esperaba " + word);
            position += word.length();
        }

        private String string() {
            if (next() != '"') throw new IllegalArgumentException("se esperaba '\"'");
            StringBuilder value = new StringBuilder();
            while (true) {
                if (done()) throw new IllegalArgumentException("cadena sin cerrar");
                char current = next();
                if (current == '"') return value.toString();
                if (current != '\\') { value.append(current); continue; }
                if (done()) throw new IllegalArgumentException("escape incompleto");
                char escape = next();
                switch (escape) {
                    case '"': value.append('"'); break;
                    case '\\': value.append('\\'); break;
                    case '/': value.append('/'); break;
                    case 'b': value.append('\b'); break;
                    case 'f': value.append('\f'); break;
                    case 'n': value.append('\n'); break;
                    case 'r': value.append('\r'); break;
                    case 't': value.append('\t'); break;
                    case 'u':
                        if (position + 4 > source.length()) throw new IllegalArgumentException("escape unicode incompleto");
                        value.append((char) Integer.parseInt(source.substring(position, position + 4), 16));
                        position += 4;
                        break;
                    default:
                        throw new IllegalArgumentException("escape desconocido: \\" + escape);
                }
            }
        }

        private Double number() {
            int start = position;
            if (!done() && peek() == '-') position++;
            boolean digits = false;
            while (!done() && Character.isDigit(source.charAt(position))) { position++; digits = true; }
            if (!digits) throw new IllegalArgumentException("número sin dígitos");
            if (!done() && peek() == '.') {
                position++;
                while (!done() && Character.isDigit(source.charAt(position))) position++;
            }
            return Double.parseDouble(source.substring(start, position));
        }
    }
}
