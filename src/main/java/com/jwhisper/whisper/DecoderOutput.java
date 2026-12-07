package com.jwhisper.whisper;

/** Logits produced by one decoder step, addressed by sequence position. */
interface DecoderOutput extends AutoCloseable {
    float[] lastLogits() throws WhisperException;

    float[] logitsAt(int position) throws WhisperException;

    @Override
    void close();
}
