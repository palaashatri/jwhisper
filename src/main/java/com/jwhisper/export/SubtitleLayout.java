package com.jwhisper.export;

import com.jwhisper.transcribe.TranscriptionSegment;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a Whisper segment into readable cues: at most two lines of 42 characters, shown for about
 * seven seconds at most. Without word timestamps, time is shared in proportion to text length.
 */
final class SubtitleLayout {
    static final int LINE_CHARS = 42;
    private static final int LINES_PER_CUE = 2;
    private static final double MAX_CUE_SECONDS = 7.0;

    private SubtitleLayout() {
    }

    /** Shortest cue; segments too short to share it get consecutive slots of this length. */
    private static final double MIN_CUE_SECONDS = 0.002;
    private static final int MIN_SPLIT_WIDTH = 8;

    static List<Cue> cues(TranscriptionSegment segment) {
        return cues(segment, 0);
    }

    /** {@code prefixChars} is a label the caller puts in front of each cue, counted in the line width. */
    static List<Cue> cues(TranscriptionSegment segment, int prefixChars) {
        double start = segment.startSeconds();
        double end = Math.max(start + 0.001, segment.endSeconds());
        String text = segment.text().strip();
        // The label sits in front of every cue's first line, so every line gets the narrower width.
        int firstWidth = Math.max(MIN_SPLIT_WIDTH, LINE_CHARS - prefixChars);
        int wanted = (int) Math.ceil((end - start) / MAX_CUE_SECONDS);
        List<String> lines = wrap(text, firstWidth, firstWidth, firstWidth);
        List<Cue> cues = build(lines, start, end, text, wanted);
        if (wanted > 1 && cues.stream().anyMatch(c -> c.endSeconds() - c.startSeconds() > MAX_CUE_SECONDS + 1e-9)) {
            // Text that wraps into too few or lopsided lines: break it into smaller pieces so no cue outlasts the limit.
            int width = Math.max(MIN_SPLIT_WIDTH, Math.min(firstWidth,
                    (int) Math.ceil(text.codePointCount(0, text.length()) / (double) wanted)));
            cues = build(wrap(text, width, width, width), start, end, text, wanted);
        }
        return cues;
    }

    private static List<Cue> build(List<String> lines, double start, double end, String text, int wanted) {
        if (lines.size() <= 1) {
            return List.of(new Cue(start, end, text));
        }
        int count = Math.max((lines.size() + LINES_PER_CUE - 1) / LINES_PER_CUE, wanted);
        count = Math.min(count, lines.size());
        int totalChars = lines.stream().mapToInt(String::length).sum();
        List<Cue> cues = new ArrayList<>(count);
        int line = 0;
        int charsBefore = 0;
        for (int i = 0; i < count; i++) {
            int take = (lines.size() - line + (count - i) - 1) / (count - i);
            List<String> group = lines.subList(line, line + take);
            int chars = group.stream().mapToInt(String::length).sum();
            double from = start + (end - start) * charsBefore / totalChars;
            double to = i == count - 1 ? end : start + (end - start) * (charsBefore + chars) / totalChars;
            if (end - start < count * MIN_CUE_SECONDS) {
                // Too short to share: keep the two-line grouping and give each cue its own positive slot.
                from = start + i * MIN_CUE_SECONDS;
                to = from + MIN_CUE_SECONDS;
            }
            cues.add(new Cue(from, to, String.join("\n", group)));
            line += take;
            charsBefore += chars;
        }
        return cues;
    }

    private static List<String> wrap(String text, int firstWidth, int width, int cutWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            // Scripts written without spaces arrive as one long "word" and are cut by length.
            while (word.codePointCount(0, word.length()) > cutWidth) {
                if (!line.isEmpty()) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                int cut = word.offsetByCodePoints(0, cutWidth);
                lines.add(word.substring(0, cut));
                word = word.substring(cut);
            }
            int limit = lines.isEmpty() ? firstWidth : width;
            if (!line.isEmpty() && line.length() + 1 + word.length() > limit) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (!line.isEmpty()) line.append(' ');
            line.append(word);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }

    record Cue(double startSeconds, double endSeconds, String text) {
    }
}
