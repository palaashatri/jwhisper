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

    static List<Cue> cues(TranscriptionSegment segment) {
        double start = segment.startSeconds();
        double end = Math.max(start + 0.001, segment.endSeconds());
        List<String> lines = wrap(segment.text().strip());
        if (lines.size() <= 1) {
            return List.of(new Cue(start, end, segment.text().strip()));
        }
        int count = Math.max(
                (lines.size() + LINES_PER_CUE - 1) / LINES_PER_CUE,
                (int) Math.ceil((end - start) / MAX_CUE_SECONDS));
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
            cues.add(new Cue(from, to, String.join("\n", group)));
            line += take;
            charsBefore += chars;
        }
        return cues;
    }

    private static List<String> wrap(String text) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            // Scripts written without spaces arrive as one long "word" and are cut by length.
            while (word.codePointCount(0, word.length()) > LINE_CHARS) {
                if (!line.isEmpty()) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                int cut = word.offsetByCodePoints(0, LINE_CHARS);
                lines.add(word.substring(0, cut));
                word = word.substring(cut);
            }
            if (!line.isEmpty() && line.length() + 1 + word.length() > LINE_CHARS) {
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
