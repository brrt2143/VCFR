#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
TEMP_DIR=$(mktemp -d)
trap 'rm -rf "$TEMP_DIR"' EXIT HUP INT TERM
SRC="$ROOT/app/src/main/java/org/vcfr/android"
TEST="$ROOT/app/src/test/java/org/vcfr/android"
javac -encoding UTF-8 -d "$TEMP_DIR" \
  "$SRC/CommandParser.java" "$SRC/MarkdownNoteWriter.java" \
  "$SRC/EpubBook.java" "$SRC/SentenceRanges.java" "$SRC/HighlightNoteBlock.java" "$SRC/ExplanationRequest.java" \
  "$SRC/ReadestHighlightProtocol.java" \
  "$TEST/CommandParserTest.java" "$TEST/MarkdownNoteWriterTest.java" \
  "$TEST/EpubBookTest.java" "$TEST/HighlightNoteBlockTest.java" \
  "$TEST/ExplanationRequestTest.java" "$TEST/ReadingCaptureIntegrationTest.java" \
  "$TEST/ReadestHighlightProtocolTest.java" "$TEST/ReadestHighlightContractTest.java"
for suite in CommandParserTest MarkdownNoteWriterTest EpubBookTest HighlightNoteBlockTest ExplanationRequestTest ReadestHighlightProtocolTest ReadestHighlightContractTest
do
    java -cp "$TEMP_DIR" "org.vcfr.android.$suite"
done
python3 "$ROOT/../demo/make_context_epub.py" "$TEMP_DIR/libro.epub"
java -cp "$TEMP_DIR" org.vcfr.android.ReadingCaptureIntegrationTest "$TEMP_DIR/libro.epub"
