package com.jwhisper.whisper;

/** Opaque encoder hidden states, kept alive across the decoder steps of one window. */
interface EncoderStates extends AutoCloseable {
    @Override
    void close();
}
