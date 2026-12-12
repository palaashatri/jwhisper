package com.jwhisper.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

final class FfmpegLocatorTest {
    @TempDir
    Path tempDir;

    @Test
    void findsFfmpegOutsideAMinimalPathAndPrefersTheSavedChoice() throws Exception {
        assumeFalse(System.getProperty("os.name").startsWith("Windows"), "uses POSIX executable bits");
        Path homebrew = fake("homebrew/ffmpeg");
        Path chosen = fake("custom/ffmpeg");
        FfmpegLocator locator = new FfmpegLocator(
                Map.of("PATH", tempDir.resolve("empty").toString()), tempDir, "Mac OS X",
                List.of(homebrew.getParent()));

        assertEquals(homebrew, locator.find().orElseThrow());
        locator.save(chosen);
        assertEquals(chosen, locator.find().orElseThrow());
        Files.delete(chosen);
        assertEquals(homebrew, locator.find().orElseThrow(), "a stale saved path is ignored");
    }

    @Test
    void reportsNothingWhenFfmpegIsAbsent() {
        FfmpegLocator locator = new FfmpegLocator(Map.of(), tempDir, "Linux", List.of());
        assertTrue(locator.find().isEmpty());
        assertEquals("ffmpeg", locator.command());
    }

    @Test
    void aMalformedPathEntryDoesNotHideAValidOne() throws Exception {
        assumeFalse(System.getProperty("os.name").startsWith("Windows"), "uses POSIX executable bits");
        Path good = fake("good/ffmpeg");
        String path = "\u0000bad" + java.io.File.pathSeparator + "\"" + good.getParent() + "\"";
        FfmpegLocator locator = new FfmpegLocator(Map.of("PATH", path), tempDir, "Linux", List.of());

        assertEquals(good, locator.find().orElseThrow(), "quotes are stripped and the bad entry is skipped");
    }

    private Path fake(String relative) throws Exception {
        Path file = tempDir.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "#!/bin/sh\n");
        assertTrue(file.toFile().setExecutable(true));
        return file;
    }
}
