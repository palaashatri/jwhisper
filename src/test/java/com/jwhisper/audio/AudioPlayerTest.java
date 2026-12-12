package com.jwhisper.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

final class AudioPlayerTest {
    @TempDir
    Path tempDir;

    @Test
    void preparesMediaForSeekingWithoutNeedingASoundDevice() throws Exception {
        assumeTrue(new FfmpegLocator().find().isPresent(), "ffmpeg is not installed");
        Path wav = tempDir.resolve("tone.wav");
        Process ffmpeg = new ProcessBuilder(new FfmpegLocator().command(), "-v", "error", "-f", "lavfi",
                "-i", "sine=duration=2", wav.toString()).inheritIO().start();
        if (!ffmpeg.waitFor(30, TimeUnit.SECONDS)) {
            ffmpeg.destroyForcibly();
            fail("ffmpeg did not finish generating the test tone");
        }
        assertEquals(0, ffmpeg.exitValue(), "ffmpeg could not generate the test tone");

        try (AudioPlayer player = AudioPlayer.open(wav)) {
            assertEquals(2.0, player.durationSeconds(), 0.05);
            player.seek(1.5);
            assertEquals(1.5, player.positionSeconds(), 0.001);
            player.seek(99);
            assertEquals(player.durationSeconds(), player.positionSeconds(), 0.001);
        }
    }
}
