package com.jwhisper.cli;

import com.jwhisper.audio.AudioJob;
import com.jwhisper.deps.DependencyAgent;
import com.jwhisper.export.OutputFormat;
import com.jwhisper.platform.PlatformAgent;
import com.jwhisper.transcribe.TranscriptionOptions;
import com.jwhisper.transcribe.TranscriptionResult;
import com.jwhisper.transcribe.TranscriptionSegment;
import com.jwhisper.transcribe.TranscriptionTask;
import com.jwhisper.whisper.WhisperExecutionProvider;
import com.jwhisper.whisper.WhisperProviderConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

final class JWhisperCliTest {
    @TempDir
    Path tempDir;

    @Test
    void parsesAllTranscriptionExportAndProviderFlags() {
        JWhisperCli.CliOptions options = JWhisperCli.CliOptions.parse(new String[]{
                "lecture.mp4",
                "--model", "large-v3-turbo",
                "--download-model",
                "--language", "hi",
                "--task", "translate",
                "--beam-size", "3",
                "--timestamps",
                "--prompt", "JWhisper ONNX Runtime",
                "--format", "vtt",
                "--output", "subtitles.vtt",
                "--provider", "coreml",
                "--device-id", "1",
                "--provider-fallback",
                "--quiet"
        });

        assertEquals(1, options.inputs().size());
        assertEquals(Path.of("lecture.mp4"), options.inputs().get(0));
        assertEquals("large-v3-turbo", options.modelId());
        assertTrue(options.downloadModel());
        assertEquals("hi", options.language());
        assertEquals(TranscriptionTask.TRANSLATE, options.task());
        assertEquals(3, options.beamSize());
        assertEquals(Boolean.TRUE, options.timestamps());
        assertEquals("JWhisper ONNX Runtime", options.initialPrompt());
        assertEquals(OutputFormat.VTT, options.resolvedFormat());
        assertEquals(WhisperExecutionProvider.COREML, options.provider());
        assertEquals(1, options.deviceId());
        assertEquals(Boolean.TRUE, options.providerFallback());
        assertTrue(options.quiet());

        TranscriptionOptions engineOptions = JWhisperCli.buildTranscriptionOptions(options);
        assertEquals("hi", engineOptions.language());
        assertEquals(TranscriptionTask.TRANSLATE, engineOptions.task());
        assertEquals(3, engineOptions.beamSize());
        assertTrue(engineOptions.timestamps());
        assertEquals("JWhisper ONNX Runtime", engineOptions.initialPrompt());
        // Must preserve default hallucination and silence thresholds rather than nulling them out.
        assertEquals(2.4, engineOptions.compressionRatioThreshold());
        assertEquals(-1.0, engineOptions.logProbabilityThreshold());
        assertEquals(0.6, engineOptions.noSpeechThreshold());
    }

    @Test
    void preservesDeviceIdAndProviderFallbackWithoutExplicitProviderFlag() {
        JWhisperCli.CliOptions options = JWhisperCli.CliOptions.parse(new String[]{
                "clip.wav", "--device-id", "2", "--no-provider-fallback"
        });
        assertNull(options.provider());
        assertEquals(2, options.deviceId());
        assertEquals(Boolean.FALSE, options.providerFallback());

        WhisperProviderConfig resolved = JWhisperCli.resolveProviderConfig(options);
        assertEquals(2, resolved.deviceId());
        assertFalse(resolved.allowCpuFallback());
    }

    @Test
    void mergesEnvironmentDeviceIdAndFallbackWhenExplicitProviderOmitsThem() {
        String prevDevice = System.getProperty("jwhisper.deviceId");
        String prevFallback = System.getProperty("jwhisper.providerFallback");
        try {
            System.setProperty("jwhisper.deviceId", "3");
            System.setProperty("jwhisper.providerFallback", "true");
            JWhisperCli.CliOptions options = JWhisperCli.CliOptions.parse(new String[]{
                    "clip.wav", "--provider", "cuda"
            });
            WhisperProviderConfig resolved = JWhisperCli.resolveProviderConfig(options);
            assertEquals(WhisperExecutionProvider.CUDA, resolved.requestedProvider());
            assertEquals(3, resolved.deviceId());
            assertTrue(resolved.allowCpuFallback());
        } finally {
            if (prevDevice == null) {
                System.clearProperty("jwhisper.deviceId");
            } else {
                System.setProperty("jwhisper.deviceId", prevDevice);
            }
            if (prevFallback == null) {
                System.clearProperty("jwhisper.providerFallback");
            } else {
                System.setProperty("jwhisper.providerFallback", prevFallback);
            }
        }
    }

    @Test
    void infersOutputFormatFromOutputExtensionAndEnablesTimestampsForSubtitles() {
        JWhisperCli.CliOptions srtOptions = JWhisperCli.CliOptions.parse(new String[]{
                "clip.mp4", "--output", "clip.srt"
        });
        assertEquals(OutputFormat.SRT, srtOptions.resolvedFormat());
        assertTrue(JWhisperCli.buildTranscriptionOptions(srtOptions).timestamps());

        JWhisperCli.CliOptions jsonOptions = JWhisperCli.CliOptions.parse(new String[]{
                "clip.mp4", "--output", "clip.json"
        });
        assertEquals(OutputFormat.JSON, jsonOptions.resolvedFormat());
        assertFalse(JWhisperCli.buildTranscriptionOptions(jsonOptions).timestamps());

        JWhisperCli.CliOptions autoLang = JWhisperCli.CliOptions.parse(new String[]{
                "clip.mp4", "--language", "auto", "--translate"
        });
        assertNull(autoLang.language());
        assertEquals(TranscriptionTask.TRANSLATE, autoLang.task());
    }

    @Test
    void rejectsUnsupportedTaskValuesDuringParsing() {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> JWhisperCli.CliOptions.parse(new String[]{"clip.flac", "--task", "translte"})
        );
        assertTrue(ex.getMessage().contains("Unsupported task"));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = JWhisperCli.run(
                new String[]{"clip.flac", "--task", "translte"},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8)
        );
        assertEquals(2, code);
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("Unsupported task"));
    }

    @Test
    void rejectsFollowingLongOrShortFlagConsumedAsOptionValue() {
        assertThrows(
                IllegalArgumentException.class,
                () -> JWhisperCli.CliOptions.parse(new String[]{"clip.flac", "--language", "--quiet"})
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> JWhisperCli.CliOptions.parse(new String[]{"clip.flac", "-m", "-q"})
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> JWhisperCli.CliOptions.parse(new String[]{"clip.flac", "--prompt", "--quiet"})
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> JWhisperCli.CliOptions.parse(new String[]{"clip.flac", "--output", "-f"})
        );
    }

    @Test
    void rejectsEnglishOnlyModelWithTranslationBeforeDownloading() throws Exception {
        assumeTrue(
                new DependencyAgent(new PlatformAgent()).checkStartupDependencies().canTranscribe(),
                "Requires transcription dependencies"
        );
        Path wav = Files.createFile(tempDir.resolve("clip.wav"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = JWhisperCli.run(
                new String[]{wav.toString(), "--model", "base.en", "--translate", "--download-model"},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8)
        );
        assertEquals(8, code);
        String errText = err.toString(StandardCharsets.UTF_8);
        assertTrue(errText.contains("English-only"));
        assertFalse(errText.contains("Downloading"), "Must reject incompatible .en + --translate before downloading");
    }

    @Test
    void rejectsNonPositiveOrInvalidBeamSizeBeforeStartupWork() {
        assertThrows(
                IllegalArgumentException.class,
                () -> JWhisperCli.CliOptions.parse(new String[]{"clip.flac", "--beam-size", "0"})
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> JWhisperCli.CliOptions.parse(new String[]{"clip.flac", "--beam-size", "-2"})
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> JWhisperCli.CliOptions.parse(new String[]{"clip.flac", "--beam-size", "abc"})
        );

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = JWhisperCli.run(
                new String[]{"nonexistent.flac", "--beam-size", "0"},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8)
        );
        assertEquals(2, code);
    }

    @Test
    void rejectsNoTimestampsWhenSubtitleFormatRequested() {
        assertThrows(
                IllegalArgumentException.class,
                () -> JWhisperCli.CliOptions.parse(new String[]{"clip.flac", "--format", "srt", "--no-timestamps"})
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> JWhisperCli.CliOptions.parse(new String[]{"clip.flac", "--output", "out.vtt", "--no-timestamps"})
        );
    }

    @Test
    void supportsHelpListModelsAndDiagnosticsWithoutInputFile() {
        for (String flag : new String[]{"--help", "--list-models", "--diagnostics"}) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ByteArrayOutputStream err = new ByteArrayOutputStream();
            int exitCode = JWhisperCli.run(
                    new String[]{flag},
                    new PrintStream(out, true, StandardCharsets.UTF_8),
                    new PrintStream(err, true, StandardCharsets.UTF_8)
            );
            assertEquals(0, exitCode, "Expected exit code 0 for " + flag);
            String stdout = out.toString(StandardCharsets.UTF_8);
            assertNotNull(stdout);
            assertFalse(stdout.isBlank());
        }
    }

    @Test
    void rejectsSingleOutputFileOrStdoutSubtitlesWithMultipleBatchInputs() throws Exception {
        assumeTrue(
                new DependencyAgent(new PlatformAgent()).checkStartupDependencies().canTranscribe(),
                "Requires transcription dependencies"
        );
        Path a = Files.createFile(tempDir.resolve("a.wav"));
        Path b = Files.createFile(tempDir.resolve("b.wav"));
        Path singleOut = tempDir.resolve("out.txt");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int exitCode = JWhisperCli.run(
                new String[]{a.toString(), b.toString(), "--output", singleOut.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8)
        );
        assertEquals(2, exitCode);
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("--output-dir"));

        ByteArrayOutputStream srtErr = new ByteArrayOutputStream();
        int srtStdoutCode = JWhisperCli.run(
                new String[]{a.toString(), b.toString(), "--format", "srt"},
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(srtErr, true, StandardCharsets.UTF_8)
        );
        assertEquals(2, srtStdoutCode);
        assertTrue(srtErr.toString(StandardCharsets.UTF_8).contains("--output-dir"));
    }

    @Test
    void rejectsOutputFileThatOverwritesInputMediaFile() throws Exception {
        assumeTrue(
                new DependencyAgent(new PlatformAgent()).checkStartupDependencies().canTranscribe(),
                "Requires transcription dependencies"
        );
        Path media = Files.writeString(tempDir.resolve("clip.wav"), "RIFF-FAKE-AUDIO", StandardCharsets.UTF_8);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int exitCode = JWhisperCli.run(
                new String[]{media.toString(), "--output", media.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8)
        );
        assertEquals(2, exitCode);
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("--output must not overwrite an input media file"));
        assertEquals("RIFF-FAKE-AUDIO", Files.readString(media, StandardCharsets.UTF_8));
    }

    @Test
    void batchOutputDirectoryTargetAvoidsOverwritingExistingTranscriptsOnDisk() throws Exception {
        Path outDir = Files.createDirectories(tempDir.resolve("exports"));
        Path existing = Files.writeString(outDir.resolve("clip.txt"), "existing transcript", StandardCharsets.UTF_8);
        Set<Path> used = new HashSet<>();

        Path first = JWhisperCli.resolveTargetFile(Path.of("clip.wav"), null, outDir, OutputFormat.TXT, used);
        Path second = JWhisperCli.resolveTargetFile(Path.of("clip.mp4"), null, outDir, OutputFormat.TXT, used);

        assertEquals(outDir.resolve("clip-2.txt").toAbsolutePath().normalize(), first);
        assertEquals(outDir.resolve("clip-3.txt").toAbsolutePath().normalize(), second);
        assertEquals("existing transcript", Files.readString(existing, StandardCharsets.UTF_8));
    }

    @Test
    void batchLoopWritesOneTranscriptPerInputAndAvoidsNameCollisions() throws Exception {
        Path outDir = Files.createDirectories(tempDir.resolve("exports"));
        List<AudioJob> jobs = List.of(
                new AudioJob(tempDir.resolve("first/clip.wav").toAbsolutePath(), null),
                new AudioJob(tempDir.resolve("second/clip.wav").toAbsolutePath(), null)
        );
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int code = JWhisperCli.processBatchJobs(
                jobs, null, outDir, OutputFormat.TXT, false, true,
                stream(out), stream(err),
                (job, listener) -> result(job.file().getParent().getFileName() + " text")
        );

        assertEquals(0, code);
        assertEquals("first text" + System.lineSeparator(), Files.readString(outDir.resolve("clip.txt")));
        assertEquals("second text" + System.lineSeparator(), Files.readString(outDir.resolve("clip-2.txt")));
        assertTrue(err.toString(StandardCharsets.UTF_8).isEmpty());
    }

    @Test
    void batchLoopRendersAllStdoutEntriesInInputOrder() throws Exception {
        List<AudioJob> jobs = List.of(
                new AudioJob(tempDir.resolve("first/clip.wav").toAbsolutePath(), null),
                new AudioJob(tempDir.resolve("second/clip.wav").toAbsolutePath(), null)
        );
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int code = JWhisperCli.processBatchJobs(
                jobs, null, null, OutputFormat.TXT, false, false,
                stream(out), stream(err),
                (job, listener) -> result(job.file().getParent().getFileName() + " text")
        );

        assertEquals(0, code);
        String stdout = out.toString(StandardCharsets.UTF_8);
        assertEquals(
                "=== clip.wav ===\nfirst text\n\n=== clip.wav ===\nsecond text\n",
                stdout.replace(System.lineSeparator(), "\n")
        );
        String stderr = err.toString(StandardCharsets.UTF_8);
        assertTrue(stderr.contains("[1/2] clip.wav"));
        assertTrue(stderr.contains("[2/2] clip.wav"));
    }

    @Test
    void batchLoopStopsOnFailureAndKeepsCompletedOutput() throws Exception {
        Path outDir = Files.createDirectories(tempDir.resolve("exports"));
        List<AudioJob> jobs = List.of(
                new AudioJob(tempDir.resolve("first/clip.wav").toAbsolutePath(), null),
                new AudioJob(tempDir.resolve("second/clip.wav").toAbsolutePath(), null),
                new AudioJob(tempDir.resolve("third/clip.wav").toAbsolutePath(), null)
        );
        AtomicInteger calls = new AtomicInteger();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        int code = JWhisperCli.processBatchJobs(
                jobs, null, outDir, OutputFormat.TXT, false, true,
                stream(new ByteArrayOutputStream()), stream(err),
                (job, listener) -> {
                    if (calls.incrementAndGet() == 2) {
                        throw new IllegalStateException("decoder exploded");
                    }
                    return result(job.file().getParent().getFileName() + " text");
                }
        );

        assertEquals(8, code);
        assertEquals(2, calls.get(), "No further jobs may run after a failure");
        assertTrue(Files.isRegularFile(outDir.resolve("clip.txt")));
        assertFalse(Files.exists(outDir.resolve("clip-2.txt")));
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("Transcription failed: decoder exploded"));
    }

    private static PrintStream stream(ByteArrayOutputStream buffer) {
        return new PrintStream(buffer, true, StandardCharsets.UTF_8);
    }

    private static TranscriptionResult result(String text) {
        return new TranscriptionResult(
                text,
                "en",
                "transcribe",
                List.of(new TranscriptionSegment(0, 0.0, 1.0, text, null, null)),
                "tiny.en",
                "CPU",
                null
        );
    }
    @Test
    void keepGoingTranscribesTheRemainingFilesAndStillReportsFailure() {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        java.io.ByteArrayOutputStream err = new java.io.ByteArrayOutputStream();
        java.util.List<com.jwhisper.audio.AudioJob> jobs = java.util.List.of(
                new com.jwhisper.audio.AudioJob(java.nio.file.Path.of("bad.wav"), null),
                new com.jwhisper.audio.AudioJob(java.nio.file.Path.of("good.wav"), null));

        int code = JWhisperCli.processBatchJobs(jobs, null, null, com.jwhisper.export.OutputFormat.TXT, false, true,
                new java.io.PrintStream(out), new java.io.PrintStream(err), (job, listener) -> {
                    if (job.file().toString().startsWith("bad")) {
                        throw new java.io.IOException("unreadable");
                    }
                    return new com.jwhisper.transcribe.TranscriptionResult(
                            "fine", "en", "transcribe", java.util.List.of(), "tiny.en", "CPU", null);
                }, true);

        org.junit.jupiter.api.Assertions.assertEquals(8, code);
        org.junit.jupiter.api.Assertions.assertTrue(out.toString().contains("fine"));
        org.junit.jupiter.api.Assertions.assertTrue(err.toString().contains("bad.wav: unreadable"));
    }

}
