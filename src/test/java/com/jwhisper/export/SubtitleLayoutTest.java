package com.jwhisper.export;

import com.jwhisper.transcribe.TranscriptionSegment;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SubtitleLayoutTest {
    @Test
    void shortSegmentsStayAsOneCue() {
        List<SubtitleLayout.Cue> cues = SubtitleLayout.cues(segment("ask what you can do", 0, 3));

        assertEquals(1, cues.size());
        assertEquals("ask what you can do", cues.get(0).text());
    }

    @Test
    void longSegmentsAreSplitIntoShortLinesAndCues() {
        String text = "And so my fellow Americans ask not what your country can do for you ".repeat(3).strip();

        List<SubtitleLayout.Cue> cues = SubtitleLayout.cues(segment(text, 10, 28));

        assertTrue(cues.size() >= 3);
        assertEquals(10.0, cues.get(0).startSeconds(), 1e-9);
        assertEquals(28.0, cues.get(cues.size() - 1).endSeconds(), 1e-9);
        for (SubtitleLayout.Cue cue : cues) {
            List<String> lines = cue.text().lines().toList();
            assertTrue(lines.size() <= 2);
            assertTrue(lines.stream().allMatch(line -> line.length() <= SubtitleLayout.LINE_CHARS), cue.text());
        }
        assertEquals(text, String.join(" ", cues.stream().map(c -> c.text().replace('\n', ' ')).toList()));
    }

    @Test
    void longSegmentsOfShortTextStillRespectTheCueDuration() {
        List<SubtitleLayout.Cue> cues = SubtitleLayout.cues(segment("a".repeat(42) + " b", 0, 14));

        assertTrue(cues.size() >= 2);
        for (SubtitleLayout.Cue cue : cues) {
            assertTrue(cue.endSeconds() - cue.startSeconds() <= 7.0 + 1e-9, cue.toString());
        }
    }

    @Test
    void veryShortSegmentsKeepTwoLineCuesWithPositiveDurations() {
        for (double end : new double[] {0, 0.08}) {
            List<SubtitleLayout.Cue> cues = SubtitleLayout.cues(segment("字".repeat(100), 0, end));

            assertEquals(2, cues.size());
            for (SubtitleLayout.Cue cue : cues) {
                assertTrue(cue.text().lines().count() <= 2, cue.text());
                assertTrue(Math.round(cue.endSeconds() * 1000) > Math.round(cue.startSeconds() * 1000), cue.toString());
            }
        }
    }

    @Test
    void aLabelPrefixIsCountedInTheLineWidth() {
        String text = "x".repeat(20) + " " + "y".repeat(20) + " " + "z".repeat(20);
        String label = "[clip.wav] ";

        for (SubtitleLayout.Cue cue : SubtitleLayout.cues(segment(text, 0, 5), label.length())) {
            assertTrue(cue.text().lines().allMatch(l -> l.length() + label.length() <= SubtitleLayout.LINE_CHARS), cue.text());
        }
    }

    @Test
    void textWithoutSpacesIsCutByLength() {
        List<SubtitleLayout.Cue> cues = SubtitleLayout.cues(segment("字".repeat(100), 0, 5));

        assertTrue(cues.stream().flatMap(cue -> cue.text().lines()).allMatch(line -> line.length() <= 42));
    }

    private static TranscriptionSegment segment(String text, double start, double end) {
        return new TranscriptionSegment(0, start, end, text, -0.1, 0.0);
    }
}
