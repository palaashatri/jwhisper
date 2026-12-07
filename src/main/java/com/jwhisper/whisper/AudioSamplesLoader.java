package com.jwhisper.whisper;

import java.io.IOException;
import java.nio.file.Path;

/** Loads mono 16 kHz samples for a media file. Production uses {@code FfmpegAudioDecoder}. */
@FunctionalInterface
interface AudioSamplesLoader {
    float[] load(Path file) throws IOException, InterruptedException;
}
