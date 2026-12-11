package com.jwhisper.whisper;

import com.jwhisper.audio.PcmAudio;

import java.io.IOException;
import java.nio.file.Path;

/** Loads mono 16 kHz samples for a media file. Production uses {@code FfmpegAudioDecoder}. */
@FunctionalInterface
interface AudioSamplesLoader {
    PcmAudio load(Path file) throws IOException, InterruptedException;
}
