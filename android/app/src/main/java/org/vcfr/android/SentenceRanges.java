package org.vcfr.android;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Half-open UTF-16 ranges into chapterText, including repeated identical sentences. */
final class SentenceRanges {
    static List<int[]> split(String text) {
        List<int[]> ranges = new ArrayList<>();
        BreakIterator boundaries = BreakIterator.getSentenceInstance(Locale.getDefault());
        boundaries.setText(text);
        int start = boundaries.first();
        for (int end = boundaries.next(); end != BreakIterator.DONE; end = boundaries.next()) {
            int part = start;
            for (int i = start; i < end; i++) {
                if (text.charAt(i) == '\n') {
                    addTrimmed(text, ranges, part, i);
                    part = i + 1;
                }
            }
            addTrimmed(text, ranges, part, end);
            start = end;
        }
        return ranges;
    }

    private static void addTrimmed(String text, List<int[]> items, int start, int end) {
        while (start < end && Character.isWhitespace(text.charAt(start))) start++;
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        if (start < end) items.add(new int[]{start, end});
    }

    static int containing(List<int[]> ranges, int offset) {
        for (int i = 0; i < ranges.size(); i++) if (ranges.get(i)[1] > offset) return i;
        return Math.max(0, ranges.size() - 1);
    }
}
