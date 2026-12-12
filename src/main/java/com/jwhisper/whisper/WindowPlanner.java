package com.jwhisper.whisper;

import com.jwhisper.audio.FfmpegAudioDecoder;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/**
 * Turns one window's tokens into segments and decides how far to move. Follows the seek rule of
 * OpenAI's {@code transcribe.py}: only text that is closed by a timestamp pair is emitted when more
 * speech is still pending, so no audio is transcribed twice.
 */
final class WindowPlanner {
    private static final double TIMESTAMP_SECONDS = 0.02;

    private final int timestampBegin;
    private final IntPredicate special;

    WindowPlanner(int timestampBegin, IntPredicate special) {
        this.timestampBegin = timestampBegin;
        this.special = special;
    }

    Plan plan(List<Long> tokens, int windowSamples) {
        double duration = windowSamples / (double) FfmpegAudioDecoder.SAMPLE_RATE;
        int size = tokens.size();
        boolean singleTimestampEnding = size >= 2 && !isTimestamp(tokens.get(size - 2))
                && isTimestamp(tokens.get(size - 1));
        List<Integer> boundaries = new ArrayList<>();
        for (int i = 1; i < size; i++) {
            if (isTimestamp(tokens.get(i)) && isTimestamp(tokens.get(i - 1))) {
                boundaries.add(i);
            }
        }

        List<Piece> pieces = new ArrayList<>();
        int advance = windowSamples;
        if (!boundaries.isEmpty()) {
            if (singleTimestampEnding) {
                boundaries.add(size);
            }
            int from = 0;
            for (int to : boundaries) {
                List<Long> slice = tokens.subList(from, to);
                add(pieces, slice, seconds(slice.get(0), 0.0), seconds(slice.get(slice.size() - 1), duration), duration);
                from = to;
            }
            if (!singleTimestampEnding) {
                double last = seconds(tokens.get(from - 1), duration);
                advance = (int) Math.round(last * FfmpegAudioDecoder.SAMPLE_RATE);
            }
        } else if (size > 0) {
            double end = duration;
            for (Long token : tokens) {
                if (isTimestamp(token) && token > timestampBegin) {
                    end = seconds(token, duration);
                }
            }
            add(pieces, tokens, seconds(tokens.get(0), 0.0), end, duration);
        }
        if (advance <= 0 || advance > windowSamples) {
            advance = windowSamples;
        }
        return new Plan(pieces, advance);
    }

    private void add(List<Piece> pieces, List<Long> slice, double start, double end, double duration) {
        List<Long> text = slice.stream()
                .filter(token -> !isTimestamp(token) && !special.test(token.intValue()))
                .toList();
        if (!text.isEmpty()) {
            double from = Math.min(start, duration);
            pieces.add(new Piece(from, Math.max(from, Math.min(end, duration)), text));
        }
    }

    private boolean isTimestamp(long token) {
        return timestampBegin >= 0 && token >= timestampBegin;
    }

    private double seconds(long token, double otherwise) {
        return isTimestamp(token) ? (token - timestampBegin) * TIMESTAMP_SECONDS : otherwise;
    }

    record Piece(double startSeconds, double endSeconds, List<Long> textTokens) {
    }

    record Plan(List<Piece> pieces, int advanceSamples) {
    }
}
