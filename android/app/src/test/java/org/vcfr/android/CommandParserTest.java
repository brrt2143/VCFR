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
            {"es", "Leer notas", "Omitir notas", "Cambiar voz de notas", "Explícame esto",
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
        check("unknown".equals(CommandParser.parse("Dijo explícame esto ayer", "es")), "Exact match only");
        System.out.println("Android command parser: existing and contextual command checks passed");
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }
}
