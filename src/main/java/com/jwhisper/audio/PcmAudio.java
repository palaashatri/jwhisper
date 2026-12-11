package com.jwhisper.audio;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/** Mono 16 kHz audio read in slices, so long recordings do not have to fit in the heap. */
public interface PcmAudio extends AutoCloseable {
    /** Total number of samples. */
    int length();

    /** Returns samples {@code [from, to)}, clipped to the audio. */
    float[] slice(int from, int to) throws IOException;

    @Override
    void close();

    static PcmAudio of(float[] samples) {
        return new PcmAudio() {
            @Override
            public int length() {
                return samples.length;
            }

            @Override
            public float[] slice(int from, int to) {
                int start = Math.max(0, Math.min(from, samples.length));
                return Arrays.copyOfRange(samples, start, Math.max(start, Math.min(to, samples.length)));
            }

            @Override
            public void close() {
            }
        };
    }

    /** Wraps a raw little-endian float32 file and deletes it on close. */
    static PcmAudio ofRawFloatFile(Path file) throws IOException {
        FileChannel channel = FileChannel.open(file, StandardOpenOption.READ);
        long samples = channel.size() / Float.BYTES;
        int length = (int) Math.min(Integer.MAX_VALUE / Float.BYTES, samples);
        return new PcmAudio() {
            @Override
            public int length() {
                return length;
            }

            @Override
            public float[] slice(int from, int to) throws IOException {
                int start = Math.max(0, Math.min(from, length));
                int end = Math.max(start, Math.min(to, length));
                ByteBuffer buffer = ByteBuffer.allocate((end - start) * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
                long position = (long) start * Float.BYTES;
                while (buffer.hasRemaining()) {
                    int read = channel.read(buffer, position + buffer.position());
                    if (read < 0) {
                        throw new IOException("Decoded audio ended unexpectedly.");
                    }
                }
                float[] result = new float[end - start];
                buffer.flip().asFloatBuffer().get(result);
                return result;
            }

            @Override
            public void close() {
                try {
                    channel.close();
                    Files.deleteIfExists(file);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        };
    }
}
