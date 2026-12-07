package com.jwhisper.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

final class FfmpegAudioDecoderTest {
    @TempDir
    Path tempDir;

    @Test
    void decodesAudioFromAMp4VideoFile() throws Exception {
        assumeTrue(ffmpegAvailable(), "ffmpeg is required to exercise video decoding");
        Path video = tempDir.resolve("clip.mp4");
        run("ffmpeg", "-y", "-v", "error",
                "-f", "lavfi", "-i", "testsrc=duration=1:size=160x120:rate=10",
                "-f", "lavfi", "-i", "sine=frequency=440:duration=1",
                "-c:v", "mpeg4", "-c:a", "aac", "-shortest", video.toString());
        assertTrue(Files.size(video) > 0, "ffmpeg must produce a non-empty video fixture");

        float[] samples = new FfmpegAudioDecoder().decodeToMono16k(video);

        assertEquals(FfmpegAudioDecoder.SAMPLE_RATE, samples.length, 2_000,
                "One second at 16 kHz must decode to about 16000 mono samples");
        boolean audible = false;
        for (float sample : samples) {
            assertTrue(Float.isFinite(sample), "Decoded samples must be finite");
            assertTrue(Math.abs(sample) <= 1.5f, "Decoded samples must stay in normal audio range");
            if (Math.abs(sample) > 0.01f) {
                audible = true;
            }
        }
        assertTrue(audible, "The sine tone must survive video-to-audio extraction");
    }

    @Test
    void decodesMono16kFromAWavFile() throws Exception {
        assumeTrue(ffmpegAvailable(), "ffmpeg is required to exercise audio decoding");
        Path wav = tempDir.resolve("tone.wav");
        run("ffmpeg", "-y", "-v", "error",
                "-f", "lavfi", "-i", "sine=frequency=440:duration=0.5",
                "-ar", "16000", "-ac", "1", wav.toString());

        float[] samples = new FfmpegAudioDecoder().decodeToMono16k(wav);

        assertEquals(FfmpegAudioDecoder.SAMPLE_RATE / 2, samples.length, 500);
    }

    private static boolean ffmpegAvailable() {
        try {
            Process process = new ProcessBuilder("ffmpeg", "-version").start();
            return process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static void run(String... command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Command timed out: " + String.join(" ", command));
        assertEquals(0, process.exitValue(), "Command failed: " + String.join(" ", command) + "\n" + output);
    }
}
