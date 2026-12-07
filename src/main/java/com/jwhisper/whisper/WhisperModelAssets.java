package com.jwhisper.whisper;

/** Tokenizer/config/feature extractor triple loaded from a model directory. */
record WhisperModelAssets(
        WhisperFeatureExtractor featureExtractor,
        WhisperGenerationConfig generationConfig,
        WhisperTokenizer tokenizer
) {
}
