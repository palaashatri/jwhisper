package com.jwhisper.audio;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicReference;

/** Records the default microphone to a 16 kHz mono WAV file. */
public final class MicrophoneRecorder {
    private static final AudioFormat FORMAT = new AudioFormat(16_000, 16, 1, true, false);

    private final Path directory;
    private TargetDataLine line;
    private Thread writer;
    private Path file;
    private AtomicReference<IOException> failure = new AtomicReference<>();

    public MicrophoneRecorder(Path directory) {
        this.directory = directory;
    }

    public synchronized boolean isRecording() {
        return line != null;
    }

    public synchronized void start() throws LineUnavailableException, IOException {
        if (isRecording()) {
            return;
        }
        Files.createDirectories(directory);
        file = directory.resolve("recording-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")) + ".wav");
        TargetDataLine opened;
        try {
            opened = AudioSystem.getTargetDataLine(FORMAT);
            opened.open(FORMAT);
        } catch (IllegalArgumentException e) {
            throw new LineUnavailableException("No microphone found.");
        }
        opened.start();
        line = opened;
        // Each recording owns its error slot, so a late failure cannot leak into the next one.
        AtomicReference<IOException> error = new AtomicReference<>();
        failure = error;
        Path target = file;
        writer = new Thread(() -> {
            try {
                AudioSystem.write(new AudioInputStream(opened), AudioFileFormat.Type.WAVE, target.toFile());
            } catch (IOException e) {
                error.set(e);
            }
        }, "jwhisper-recorder");
        writer.start();
    }

    /** Stops and returns the recorded file. */
    public Path stop() throws IOException, InterruptedException {
        TargetDataLine closing;
        Thread finishing;
        Path recorded;
        AtomicReference<IOException> error;
        synchronized (this) {
            // Claim the whole recording at once, so a second caller finds nothing left to stop.
            if (line == null) {
                throw new IOException("Not recording.");
            }
            closing = line;
            finishing = writer;
            recorded = file;
            error = failure;
            line = null;
            writer = null;
        }
        closing.stop();
        closing.close();
        finishing.join(5_000);
        if (finishing.isAlive()) {
            throw new IOException("The recording did not finish writing, so it was not transcribed.");
        }
        if (error.get() != null) {
            throw error.get();
        }
        return recorded;
    }
}
