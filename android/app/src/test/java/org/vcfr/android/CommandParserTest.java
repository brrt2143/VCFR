package org.vcfr.android;

/** Dependency-free smoke checks; run with tools/test-command-parser.sh. */
public final class CommandParserTest {
    public static void main(String[] args) {
        check("pause".equals(CommandParser.parse("¡PÁUSA!", "es")), "Spanish accent normalization");
        check("dictate".equals(CommandParser.parse("dictate a note", "en-US")), "BCP-47 language fallback");
        check("save".equals(CommandParser.parse("enregistre ce texte", "fr")), "French command");
        check("next".equals(CommandParser.parse("próxima frase", "pt-BR")), "Portuguese command");
        check("unknown".equals(CommandParser.parse("borra todos mis archivos", "es")), "closed command catalog");
        check("hello world".equals(CommandParser.normalize("  Héllo,   World!  ")), "normalization");
        String[][] desktopPhrases = {
            {"es", "Leer notas", "Omitir notas", "Cambiar voz de notas",
                    "Explica el último párrafo", "Leer notas al final del párrafo"},
            {"en-US", "explain the last paragraph", "read footnotes"},
            {"fr", "explique le dernier paragraphe", "lire les notes de bas de page"},
            {"pt-BR", "explique o último parágrafo", "ler notas de rodapé"}
        };
        for (String[] cases : desktopPhrases) {
            for (int i = 1; i < cases.length; i++) {
                check("desktop_reader".equals(CommandParser.parse(cases[i], cases[0])), cases[i]);
            }
        }
        String[][] selectionPhrases = {
            {"es-MX", "¡Subraya esta frase!", "Explica esta frase", "Explícame esto"},
            {"en-US", "highlight this sentence", "explain this sentence", "explain this"},
            {"fr", "surligne cette phrase", "explique cette phrase", "explique ceci"},
            {"pt-BR", "sublinhe esta frase", "explique esta frase", "explique isto"}
        };
        for (String[] cases : selectionPhrases) {
            check("highlight_sentence".equals(CommandParser.parse(cases[1], cases[0])), cases[1]);
            check("explain_sentence".equals(CommandParser.parse(cases[2], cases[0])), cases[2]);
            check("explain_sentence".equals(CommandParser.parse(cases[3], cases[0])), cases[3]);
        }
        check("unknown".equals(CommandParser.parse("Dijo explícame esto ayer", "es")), "Exact match only");
        String grammar = CommandParser.spanishGrammar();
        check(grammar.startsWith("[\"") && grammar.endsWith("\"[unk]\"]"), "JSON grammar with unknown token");
        java.util.List<String> grammarPhrases = java.util.Arrays.asList(
                grammar.substring(2, grammar.length() - 2).split("\",\""));
        check(grammarPhrases.contains("continúa"), "model vocabulary preserves accents");
        for (String phrase : grammarPhrases) {
            check("[unk]".equals(phrase) || !"unknown".equals(CommandParser.parse(phrase, "es")),
                    "grammar phrase is actionable: " + phrase);
        }
        for (String phrase : new String[]{"pausa", "sigue leyendo", "siguiente", "frase anterior",
                "guardar nota", "dicta una nota", "ayuda", "subraya esta frase", "explica esta frase", "explícame esto", "leer notas al final del párrafo"}) {
            check(grammarPhrases.contains(phrase), "grammar covers " + phrase);
        }
        java.util.List<String> alternatives = java.util.Arrays.asList("la pausa", "pausa", "ayuda");
        check("pausa".equals(CommandParser.selectHypothesis(alternatives, "es-MX", false)), "highest ranked exact command");
        check("la pausa".equals(CommandParser.selectHypothesis(alternatives, "es-MX", true)), "dictation preserves best transcript");
        check("".equals(CommandParser.selectHypothesis(null, "es-MX", false)), "missing recognition results");
        check("texto".equals(CommandParser.selectHypothesis(java.util.Arrays.asList(null, " ", "texto"), "es", false)), "unmatched nonempty transcript");
        System.out.println("Android command parser: existing and contextual command checks passed");
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }
}
