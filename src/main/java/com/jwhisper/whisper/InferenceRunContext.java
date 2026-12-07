package com.jwhisper.whisper;

/** Opaque handle for one transcription run: carries native run options in production. */
interface InferenceRunContext extends AutoCloseable {
    void terminate();

    @Override
    void close();
}
