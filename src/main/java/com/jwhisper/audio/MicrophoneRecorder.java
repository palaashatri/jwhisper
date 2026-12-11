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

/** Records the default microphone to a 16 kHz mono WAV file. */
public final class MicrophoneRecorder {
    private static final AudioFormat FORMAT = new AudioFormat(16_000, 16, 1, true, false);

    private final Path directory;
    private TargetDataLine line;
    private Thread writer;
    private Path file;
    private volatile IOException failure;

    public MicrophoneRecorder(Path directory) {
        this.directory = directory;
    }

    public boolean isRecording() {
        return line != null;
    }

    public void start() throws LineUnavailableException, IOException {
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
        failure = null;
        Path target = file;
        writer = new Thread(() -> {
            try {
                AudioSystem.write(new AudioInputStream(opened), AudioFileFormat.Type.WAVE, target.toFile());
            } catch (IOException e) {
                failure = e;
            }
        }, "jwhisper-recorder");
        writer.start();
    }

    /** Stops and returns the recorded file. */
    public Path stop() throws IOException, InterruptedException {
        if (!isRecording()) {
            throw new IOException("Not recording.");
        }
        line.stop();
        line.close();
        line = null;
        writer.join(5_000);
        if (failure != null) {
            throw failure;
        }
        return file;
    }
}
