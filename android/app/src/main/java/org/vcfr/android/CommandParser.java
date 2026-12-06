package org.vcfr.android;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/** Exact, closed command catalog; unknown speech is never interpreted as an action. */
public final class CommandParser {
    private CommandParser() { }

    public static String normalize(String input) {
        String decomposed = Normalizer.normalize(input == null ? "" : input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        StringBuilder result = new StringBuilder();
        boolean space = true;
        for (int offset = 0; offset < decomposed.length();) {
            int codePoint = decomposed.codePointAt(offset);
            offset += Character.charCount(codePoint);
            int type = Character.getType(codePoint);
            if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK || type == Character.ENCLOSING_MARK) continue;
            if (Character.isLetterOrDigit(codePoint)) {
                result.appendCodePoint(codePoint);
                space = false;
            } else if (!space) {
                result.append(' ');
                space = true;
            }
        }
        int length = result.length();
        if (length > 0 && result.charAt(length - 1) == ' ') result.deleteCharAt(length - 1);
        return result.toString();
    }

    /** Keep the best transcription for dictation; for commands, try exact matches in rank order. */
    public static String selectHypothesis(List<String> phrases, String language, boolean dictating) {
        String first = "";
        if (phrases == null) return first;
        for (String phrase : phrases) {
            if (phrase == null || phrase.trim().isEmpty()) continue;
            if (dictating || !"unknown".equals(parse(phrase, language))) return phrase;
            if (first.isEmpty()) first = phrase;
        }
        return first;
    }

    public static String parse(String utterance, String language) {
        String phrase = normalize(utterance);
        String lang = language == null ? "es" : language.toLowerCase(Locale.ROOT).split("[-_]")[0];
        String[][] catalog;
        switch (lang) {
            case "en": catalog = EN; break;
            case "fr": catalog = FR; break;
            case "pt": catalog = PT; break;
            default: catalog = ES;
        }
        for (String[] entry : catalog) {
            for (int i = 1; i < entry.length; i++) {
                if (phrase.equals(normalize(entry[i]))) return entry[0];
            }
        }
        return "unknown";
    }

    /** Vosk expects a JSON array of phrases in the model's spelling, including accents. */
    public static String spanishGrammar() {
        java.util.StringJoiner grammar = new java.util.StringJoiner(",", "[", "]");
        for (String[] command : ES) {
            for (int i = 1; i < command.length; i++) {
                String escaped = command[i].replace("\\", "\\\\").replace("\"", "\\\"");
                grammar.add("\"" + escaped + "\"");
            }
        }
        grammar.add("\"[unk]\"");
        return grammar.toString();
    }

    private static final String[][] ES = {
        {"desktop_reader", "lee notas", "leer notas", "omitir notas", "leer notas al final del párrafo", "cambiar voz de notas", "explica el último párrafo"},
        {"highlight_sentence", "subraya esta frase", "subrayar esta frase", "subraya", "subrayar", "marca esta frase"},
        {"explain_sentence", "explica esta frase", "explícame esta frase", "explícame esto"},
        {"pause", "pausa", "detente", "para"}, {"play", "continúa", "reanuda", "sigue leyendo"},
        {"next", "siguiente frase", "siguiente"}, {"previous", "frase anterior", "anterior"},
        {"save", "guarda nota", "guarda este texto", "guardar nota"},
        {"dictate", "dicta una nota", "nueva nota dictada"}, {"help", "ayuda", "lista de comandos"}
    };
    private static final String[][] EN = {
        {"desktop_reader", "read footnotes", "skip footnotes", "read footnotes at paragraph end", "change footnote voice", "explain the last paragraph"},
        {"highlight_sentence", "highlight this sentence", "highlight this"},
        {"explain_sentence", "explain this sentence", "explain this"},
        {"pause", "pause", "stop reading"}, {"play", "continue", "resume", "keep reading"},
        {"next", "next sentence", "next"}, {"previous", "previous sentence", "previous"},
        {"save", "save note", "save this text"}, {"dictate", "dictate a note", "new dictated note"}, {"help", "help", "list commands"}
    };
    private static final String[][] FR = {
        {"desktop_reader", "lire les notes de bas de page", "ignorer les notes", "changer la voix des notes", "explique le dernier paragraphe"},
        {"highlight_sentence", "surligne cette phrase", "souligne cette phrase"},
        {"explain_sentence", "explique cette phrase", "explique ceci"},
        {"pause", "pause", "arrête la lecture"}, {"play", "continue", "reprends la lecture"},
        {"next", "phrase suivante", "suivant"}, {"previous", "phrase précédente", "précédent"},
        {"save", "enregistre la note", "enregistre ce texte"}, {"dictate", "dicte une note", "nouvelle note dictée"}, {"help", "aide", "liste des commandes"}
    };
    private static final String[][] PT = {
        {"desktop_reader", "ler notas de rodapé", "omitir notas", "mudar a voz das notas", "explique o último parágrafo"},
        {"highlight_sentence", "sublinhe esta frase", "destaque esta frase"},
        {"explain_sentence", "explique esta frase", "explique isto"},
        {"pause", "pausa", "pare a leitura"}, {"play", "continue", "retome a leitura"},
        {"next", "próxima frase", "próximo"}, {"previous", "frase anterior", "anterior"},
        {"save", "salve a nota", "salve este texto"}, {"dictate", "ditar uma nota", "nova nota ditada"}, {"help", "ajuda", "lista de comandos"}
    };
}
