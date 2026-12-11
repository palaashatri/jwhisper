package com.jwhisper.whisper;

import ai.onnxruntime.OrtEnvironment;
import com.jwhisper.audio.PcmAudio;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SpeechDetectorTest {
    @Test
    void groupsSpeechFramesAndIgnoresBlips() {
        List<Float> probabilities = new ArrayList<>(Collections.nCopies(200, 0.01f));
        for (int i = 20; i < 60; i++) probabilities.set(i, 0.9f);
        probabilities.set(120, 0.9f);

        List<SpeechDetector.Region> regions = SpeechDetector.regions(probabilities, 200 * 512);

        assertEquals(1, regions.size());
        assertEquals(20 * 512 - 3_200, regions.get(0).start());
        assertEquals(60 * 512 + 3_200, regions.get(0).end());
    }

    @Test
    void skipsLongSilenceBeforeSpeechAndStopsAfterIt() {
        List<SpeechDetector.Region> speech = List.of(new SpeechDetector.Region(160_000, 240_000));

        assertEquals(new SpeechDetector.Span(160_000, 240_000),
                SpeechDetector.nextWindow(speech, 0, 960_000, 480_000));
        assertNull(SpeechDetector.nextWindow(speech, 240_000, 960_000, 480_000));
    }

    @Test
    void bundledModelFindsNoSpeechInDigitalSilence() throws Exception {
        try (SpeechDetector detector = new SpeechDetector(OrtEnvironment.getEnvironment())) {
            assertTrue(detector.detect(PcmAudio.of(new float[48_000]), () -> false).isEmpty());
        }
    }
}
