package com.jwhisper.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;

/** Seekable playback of any media file ffmpeg can read, through a temporary PCM file. */
public final class AudioPlayer implements AutoCloseable {
    private static final int RATE = 22_050;
    private static final int BYTES_PER_SECOND = RATE * 2;

    private final Path pcm;
    private final long bytes;
    private Thread thread;
    private volatile long position;
    private volatile boolean playing;
    /** Bumped by every pause, so a worker that outlives its join can tell it no longer owns the state. */
    private volatile int generation;

    private AudioPlayer(Path pcm) throws IOException {
        this.pcm = pcm;
        this.bytes = Files.size(pcm);
    }

    public static AudioPlayer open(Path media) throws IOException, InterruptedException {
        Path pcm = Files.createTempFile("jwhisper-play-", ".s16");
        pcm.toFile().deleteOnExit();
        try {
            FfmpegAudioDecoder.run(java.util.List.of(
                    new FfmpegLocator().command(), "-v", "error", "-nostdin", "-y", "-i", media.toString(),
                    "-vn", "-f", "s16le", "-ac", "1", "-ar", String.valueOf(RATE), pcm.toString()));
            return new AudioPlayer(pcm);
        } catch (IOException | InterruptedException e) {
            Files.deleteIfExists(pcm);
            throw e;
        }
    }

    public double durationSeconds() {
        return bytes / (double) BYTES_PER_SECOND;
    }

    public double positionSeconds() {
        return position / (double) BYTES_PER_SECOND;
    }

    public boolean isPlaying() {
        return playing;
    }

    public synchronized void seek(double seconds) {
        boolean resume = playing;
        pause();
        long target = Math.round(Math.max(0, seconds) * RATE) * 2;
        position = Math.min(target, bytes);
        if (resume && position < bytes) {
            try {
                play();
            } catch (LineUnavailableException e) {
                playing = false;
            }
        }
    }

    public synchronized void play() throws LineUnavailableException {
        if (playing) {
            return;
        }
        AudioFormat format = new AudioFormat(RATE, 16, 1, true, false);
        SourceDataLine line;
        try {
            line = AudioSystem.getSourceDataLine(format);
            line.open(format, BYTES_PER_SECOND / 5);
        } catch (IllegalArgumentException e) {
            throw new LineUnavailableException("No audio output device.");
        }
        if (position >= bytes) {
            position = 0;
        }
        playing = true;
        int owner = generation;
        thread = new Thread(() -> stream(line, owner), "jwhisper-playback");
        thread.setDaemon(true);
        thread.start();
    }

    private void stream(SourceDataLine line, int owner) {
        try (line; RandomAccessFile file = new RandomAccessFile(pcm.toFile(), "r")) {
            line.start();
            file.seek(position);
            byte[] buffer = new byte[BYTES_PER_SECOND / 20 & ~1];
            int read;
            while (playing && generation == owner && (read = file.read(buffer)) > 0) {
                int whole = read & ~1;
                if (whole < read) {
                    file.seek(file.getFilePointer() - (read - whole));
                }
                line.write(buffer, 0, whole);
                if (generation == owner) {
                    position += whole;
                }
            }
            if (playing && generation == owner) {
                line.drain();
            }
        } catch (IOException e) {
            System.getLogger(AudioPlayer.class.getName()).log(System.Logger.Level.WARNING, "Playback failed", e);
        } finally {
            if (generation == owner) {
                playing = false;
            }
        }
    }

    public synchronized void pause() {
        playing = false;
        generation++;
        if (thread != null) {
            try {
                thread.join(1_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            thread = null;
        }
    }

    @Override
    public synchronized void close() {
        pause();
        try {
            Files.deleteIfExists(pcm);
        } catch (IOException ignored) {
            // The file is also registered for deletion on exit.
        }
    }
}
