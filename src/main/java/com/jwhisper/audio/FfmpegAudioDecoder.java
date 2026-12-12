package com.jwhisper.audio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class FfmpegAudioDecoder {
    public static final int SAMPLE_RATE = 16_000;
    private static final int ERROR_TAIL_CHARS = 600;
    private static final System.Logger LOG = System.getLogger(FfmpegAudioDecoder.class.getName());

    private final FfmpegLocator locator;

    public FfmpegAudioDecoder() {
        this(new FfmpegLocator());
    }

    FfmpegAudioDecoder(FfmpegLocator locator) {
        this.locator = locator;
    }

    public float[] decodeToMono16k(Path inputFile) throws IOException, InterruptedException {
        try (PcmAudio audio = decode(inputFile)) {
            return audio.slice(0, audio.length());
        }
    }

    /** Decodes into a temporary file; the returned audio deletes it when closed. */
    public PcmAudio decode(Path inputFile) throws IOException, InterruptedException {
        Path pcm = Files.createTempFile("jwhisper-", ".f32");
        boolean handedOver = false;
        try {
            run(List.of(
                    locator.command(), "-v", "error", "-nostdin", "-y",
                    "-i", inputFile.toString(),
                    "-f", "f32le", "-ac", "1", "-ar", String.valueOf(SAMPLE_RATE),
                    pcm.toString()
            ));
            if (Files.size(pcm) == 0) {
                throw new IOException("No audio found in this file.");
            }
            PcmAudio audio = PcmAudio.ofRawFloatFile(pcm);
            handedOver = true;
            return audio;
        } finally {
            if (!handedOver) {
                Files.deleteIfExists(pcm);
            }
        }
    }

    static void run(List<String> command) throws IOException, InterruptedException {
        Path errors = Files.createTempFile("jwhisper-ffmpeg-", ".log");
        Process process = null;
        try {
            process = new ProcessBuilder(command)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(errors.toFile())
                    .start();
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                String detail = new String(Files.readAllBytes(errors), StandardCharsets.UTF_8).strip();
                if (detail.length() > ERROR_TAIL_CHARS) {
                    detail = detail.substring(detail.length() - ERROR_TAIL_CHARS);
                }
                LOG.log(System.Logger.Level.WARNING, "ffmpeg exited with " + exitCode + ": " + detail);
                String lastLine = detail.substring(detail.lastIndexOf('\n') + 1);
                throw new IOException("ffmpeg could not read this file"
                        + (lastLine.isEmpty() ? "." : ": " + lastLine));
            }
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
                try {
                    // On Windows the log stays locked until the process is really gone.
                    process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            try {
                Files.deleteIfExists(errors);
            } catch (IOException e) {
                errors.toFile().deleteOnExit();
            }
        }
    }
}
