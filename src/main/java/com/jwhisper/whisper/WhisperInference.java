package com.jwhisper.whisper;

import java.util.List;

/**
 * Test seam over the Whisper ONNX encoder/decoder pair. The production implementation wraps
 * {@code OrtSession}s; tests drive the decoding loops with scripted logits.
 */
interface WhisperInference extends AutoCloseable {
    InferenceRunContext newRunContext() throws WhisperException;

    EncoderStates encode(float[][][] features, InferenceRunContext runContext) throws WhisperException;

    DecoderOutput decode(List<Long> tokens, EncoderStates encoderStates, InferenceRunContext runContext)
            throws WhisperException;

    DecoderOutput decodeWithPast(
            int lastToken,
            EncoderStates encoderStates,
            DecoderOutput initialOutput,
            DecoderOutput cachedOutput,
            InferenceRunContext runContext
    ) throws WhisperException;

    boolean supportsPast();

    @Override
    void close();
}
