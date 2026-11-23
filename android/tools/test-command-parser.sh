#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEMP_DIR=$(mktemp -d)
trap 'rm -rf "$TEMP_DIR"' EXIT HUP INT TERM
SRC="$ROOT/app/src/main/java/org/vcfr/android"
TEST="$ROOT/app/src/test/java/org/vcfr/android"
javac -d "$TEMP_DIR" \
  "$SRC/CommandParser.java" \
  "$SRC/MarkdownNoteWriter.java" \
  "$TEST/CommandParserTest.java" \
  "$TEST/MarkdownNoteWriterTest.java"
java -cp "$TEMP_DIR" org.vcfr.android.CommandParserTest
java -cp "$TEMP_DIR" org.vcfr.android.MarkdownNoteWriterTest
