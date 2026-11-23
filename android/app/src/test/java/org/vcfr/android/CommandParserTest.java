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
        System.out.println("Android command parser: 6 checks passed");
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
    }
}
