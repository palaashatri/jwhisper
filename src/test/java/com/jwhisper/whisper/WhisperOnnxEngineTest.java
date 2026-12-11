package com.jwhisper.whisper;

import com.jwhisper.audio.AudioJob;
import com.jwhisper.model.ModelDescriptor;
import com.jwhisper.transcribe.TranscriptionJob;
import com.jwhisper.transcribe.TranscriptionListener;
import com.jwhisper.transcribe.TranscriptionOptions;
import com.jwhisper.transcribe.TranscriptionResult;
import com.jwhisper.transcribe.TranscriptionTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WhisperOnnxEngineTest {
    private static final int SOT = 100;
    private static final int EOS = 101;
    private static final int NO_SPEECH = 102;
    private static final int PREV_SOT = 99;
    private static final int NO_TIMESTAMPS = 110;
    private static final int TIMESTAMP_BASE = 111;
    private static final int EN = 120;
    private static final int ES = 121;
    private static final int TRANSCRIBE = 130;
    private static final int TRANSLATE = 131;
    private static final int HELLO = 50;
    private static final int WORLD = 51;
    private static final int REPEATED = 53;
    private static final int LOGIT_COUNT = 400;

    @TempDir
    Path tempDir;

    private final ModelDescriptor model = new ModelDescriptor(
            "tiny.en", "Tiny English", "test/whisper", "main", "test model", 1_000, List.of());

    @Test
    void greedyTranscriptionDecodesTextTokens() throws Exception {
        ScriptedInference inference = new ScriptedInference((tokens, call) ->
                tokens.contains((long) HELLO) ? logits(EOS, 10f) : logits(HELLO, 10f));

        TranscriptionResult result = transcribe(inference, 16_000, TranscriptionOptions.defaults());

        assertEquals("hello", result.text());
        assertEquals("tiny.en", result.modelId());
        assertTrue(inference.decodeCalls.size() >= 2, "Decoder must run once per generated token");
    }

    @Test
    void beamSearchKeepsTheHighestScoringSequence() throws Exception {
        ScriptedInference inference = new ScriptedInference((tokens, call) -> {
            if (tokens.contains((long) HELLO)) return logits(EOS, 10f);
            if (tokens.contains((long) WORLD)) return logits(EOS, 9f);
            float[] logits = logits(HELLO, 5f);
            logits[WORLD] = 4f;
            return logits;
        });

        TranscriptionResult result = transcribe(
                inference, 16_000, TranscriptionOptions.defaults().withBeamSize(2));

        assertEquals("hello", result.text());
        assertEquals(3, inference.decodeCalls.size(),
                "Two beam steps decode the initial beam and then both surviving beams");
    }

    @Test
    void temperatureFallbackRetriesWhenCompressionRatioIsTooHigh() throws Exception {
        ScriptedInference inference = new ScriptedInference((tokens, call) -> switch (call) {
            case 0 -> logits(REPEATED, 10f);
            case 1 -> logits(EOS, 10f);
            case 2 -> logits(HELLO, 1_000f);
            default -> logits(EOS, 10f);
        });
        TranscriptionOptions options = new TranscriptionOptions(
                null, TranscriptionTask.TRANSCRIBE, false, 1, List.of(0.0, 0.2),
                1.0, null, null, true, null);

        TranscriptionResult result = transcribe(inference, 16_000, options);

        assertEquals("hello", result.text(), "The second temperature must replace the failed attempt");
        assertEquals(4, inference.decodeCalls.size(), "Both attempts decode two tokens");
    }

    @Test
    void longFormAudioUsesTimestampSeekingAcrossWindows() throws Exception {
        ScriptedInference inference = new ScriptedInference((tokens, call) -> {
            if (tokens.contains((long) HELLO)) return logits(TIMESTAMP_BASE + 50, 10f);
            if (tokens.contains((long) TIMESTAMP_BASE + 25)) return logits(HELLO, 10f);
            return logits(TIMESTAMP_BASE + 25, 10f);
        });

        TranscriptionResult result = transcribe(inference, 20_000, TranscriptionOptions.defaults());

        assertTrue(inference.encodeCalls >= 3,
                "A 0.5 s last timestamp must advance the seek by 0.5 s and re-encode: " + inference.encodeCalls);
        assertFalse(result.segments().isEmpty(), "Timestamped windows must produce segments");
        assertEquals("hello", result.segments().get(0).text(), "segments: " + result.segments());
    }

    @Test
    void initialPromptIsPrependedToDecoderTokens() throws Exception {
        ScriptedInference inference = new ScriptedInference((tokens, call) ->
                tokens.contains((long) HELLO) ? logits(EOS, 10f) : logits(HELLO, 10f));
        WhisperTokenizer tokenizer = tokenizer();
        List<Long> promptTokens = tokenizer.encode(" hello");

        transcribe(inference, 16_000, TranscriptionOptions.defaults().withInitialPrompt("hello"));

        List<Long> firstCall = inference.decodeCalls.get(0);
        assertEquals(PREV_SOT, firstCall.get(0));
        assertEquals(promptTokens, firstCall.subList(1, 1 + promptTokens.size()));
    }

    @Test
    void detectedLanguageIsReportedAndUsedForDecoding() throws Exception {
        ScriptedInference inference = new ScriptedInference((tokens, call) -> {
            if (tokens.size() == 1) {
                float[] logits = logits(ES, 5f);
                logits[EN] = 1f;
                return logits;
            }
            return tokens.contains((long) HELLO) ? logits(EOS, 10f) : logits(HELLO, 10f);
        });

        TranscriptionResult result = transcribeMultilingual(inference, TranscriptionOptions.defaults());

        assertEquals("es", result.language());
        assertTrue(
                inference.decodeCalls.stream().anyMatch(tokens -> tokens.contains((long) ES)),
                "The detected language token must seed the transcription decoder"
        );
    }

    @Test
    void translateTaskUsesTheTranslateToken() throws Exception {
        ScriptedInference inference = new ScriptedInference((tokens, call) ->
                tokens.contains((long) HELLO) ? logits(EOS, 10f) : logits(HELLO, 10f));

        transcribeMultilingual(inference, TranscriptionOptions.defaults()
                .withLanguage("en")
                .withTask(TranscriptionTask.TRANSLATE));

        assertTrue(
                inference.decodeCalls.stream().anyMatch(tokens -> tokens.contains((long) TRANSLATE)),
                "Translate token must be part of the decoder prefix"
        );
        assertTrue(
                inference.decodeCalls.stream().noneMatch(tokens -> tokens.contains((long) TRANSCRIBE)),
                "Transcribe token must not appear when translating"
        );
    }

    @Test
    void englishOnlyModelRejectsTranslationAndForeignLanguage() throws Exception {
        ScriptedInference inference = new ScriptedInference((tokens, call) -> logits(EOS, 10f));

        WhisperException translation = assertThrows(WhisperException.class, () ->
                transcribe(inference, 16_000, TranscriptionOptions.defaults()
                        .withTask(TranscriptionTask.TRANSLATE)));
        assertTrue(translation.getMessage().contains("English-only"));

        WhisperException language = assertThrows(WhisperException.class, () ->
                transcribe(inference, 16_000, TranscriptionOptions.defaults().withLanguage("es")));
        assertTrue(language.getMessage().contains("English-only"));
    }

    @Test
    void canceledRunReportsCanceledInsteadOfAModelError() throws Exception {
        ScriptedInference inference = new ScriptedInference((tokens, call) -> {
            throw new WhisperException("Something went wrong while running the model.");
        });

        WhisperException error = assertThrows(WhisperException.class, () ->
                transcribe(false, inference, 16_000, TranscriptionOptions.defaults(),
                        engine -> inference.onDecode = engine::cancel));

        assertEquals("Canceled.", error.getMessage());
    }

    private TranscriptionResult transcribe(
            ScriptedInference inference,
            int sampleCount,
            TranscriptionOptions options
    ) throws Exception {
        return transcribe(false, inference, sampleCount, options, engine -> {
        });
    }

    private TranscriptionResult transcribeMultilingual(
            ScriptedInference inference,
            TranscriptionOptions options
    ) throws Exception {
        return transcribe(true, inference, 16_000, options, engine -> {
        });
    }

    private TranscriptionResult transcribe(
            boolean multilingual,
            ScriptedInference inference,
            int sampleCount,
            TranscriptionOptions options,
            java.util.function.Consumer<WhisperOnnxEngine> configure
    ) throws Exception {
        WhisperFeatureExtractor extractor = new WhisperFeatureExtractor(
                new WhisperPreprocessorConfig(80, 160, 400, 16_000, 100, 16_000));
        WhisperModelAssets assets = new WhisperModelAssets(extractor, generationConfig(multilingual), tokenizer());
        float[] samples = new float[sampleCount];
        WhisperOnnxEngine engine = WhisperOnnxEngine.forTesting(assets, inference, file -> com.jwhisper.audio.PcmAudio.of(samples));
        configure.accept(engine);
        try {
            TranscriptionJob job = new TranscriptionJob(
                    model, tempDir, new AudioJob(tempDir.resolve("clip.wav"), null), options);
            return engine.transcribeResult(job, new TranscriptionListener() {
            });
        } finally {
            engine.close();
        }
    }

    private WhisperGenerationConfig generationConfig(boolean multilingual) throws IOException {
        Path file = tempDir.resolve("generation_config-" + multilingual + ".json");
        Files.writeString(file, """
                {
                  "decoder_start_token_id": %d,
                  "eos_token_id": %d,
                  "pad_token_id": %d,
                  "no_timestamps_token_id": %d,
                  "prev_sot_token_id": %d,
                  "max_initial_timestamp_index": 50,
                  "max_length": 20,
                  "is_multilingual": %s,
                  "forced_decoder_ids": [],
                  "suppress_tokens": [],
                  "begin_suppress_tokens": [],
                  "lang_to_id": {"en": %d, "es": %d},
                  "task_to_id": {"transcribe": %d, "translate": %d}
                }
                """.formatted(SOT, EOS, EOS, NO_TIMESTAMPS, PREV_SOT, multilingual,
                EN, ES, TRANSCRIBE, TRANSLATE));
        return WhisperGenerationConfig.from(file);
    }

    private WhisperTokenizer tokenizer() throws IOException {
        Path file = tempDir.resolve("tokenizer.json");
        StringBuilder vocab = new StringBuilder();
        appendToken(vocab, "<|startoftranscript|>", SOT);
        appendToken(vocab, "<|endoftext|>", EOS);
        appendToken(vocab, "<|nospeech|>", NO_SPEECH);
        appendToken(vocab, "<|startofprev|>", PREV_SOT);
        appendToken(vocab, "<|notimestamps|>", NO_TIMESTAMPS);
        appendToken(vocab, "<|0.00|>", TIMESTAMP_BASE);
        appendToken(vocab, "<|0.50|>", TIMESTAMP_BASE + 25);
        appendToken(vocab, "<|1.00|>", TIMESTAMP_BASE + 50);
        appendToken(vocab, "<|en|>", EN);
        appendToken(vocab, "<|es|>", ES);
        appendToken(vocab, "<|transcribe|>", TRANSCRIBE);
        appendToken(vocab, "<|translate|>", TRANSLATE);
        appendToken(vocab, "hello", HELLO);
        appendToken(vocab, " world", WORLD);
        appendToken(vocab, " again", 52);
        appendToken(vocab, "a".repeat(1000), REPEATED);
        int id = 60;
        for (String character : List.of("\u0120", "h", "e", "l", "o", "p", "r", "m", "t")) {
            appendToken(vocab, character, id++);
        }
        String json = "{\"model\":{\"vocab\":{" + vocab + "},\"merges\":[]}}";
        Files.writeString(file, json);
        return WhisperTokenizer.from(file, null);
    }

    private static void appendToken(StringBuilder vocab, String token, int id) {
        if (!vocab.isEmpty()) vocab.append(',');
        vocab.append('"').append(token.replace("\\", "\\\\").replace("\"", "\\\"")).append("\":").append(id);
    }

    private static float[] logits(int token, float value) {
        float[] logits = new float[LOGIT_COUNT];
        java.util.Arrays.fill(logits, -1_000f);
        logits[token] = value;
        return logits;
    }

    private static final class ScriptedInference implements WhisperInference {
        private interface Script {
            float[] logits(List<Long> tokens, int call) throws WhisperException;
        }

        private final Script script;
        private final List<List<Long>> decodeCalls = new ArrayList<>();
        private int encodeCalls;
        private int calls;
        private Runnable onDecode;

        private ScriptedInference(Script script) {
            this.script = script;
        }

        @Override
        public InferenceRunContext newRunContext() {
            return new InferenceRunContext() {
                @Override
                public void terminate() {
                }

                @Override
                public void close() {
                }
            };
        }

        @Override
        public EncoderStates encode(float[][][] features, InferenceRunContext runContext) {
            encodeCalls++;
            return () -> {
            };
        }

        @Override
        public DecoderOutput decode(List<Long> tokens, EncoderStates encoderStates, InferenceRunContext runContext)
                throws WhisperException {
            decodeCalls.add(List.copyOf(tokens));
            if (onDecode != null) {
                Runnable action = onDecode;
                onDecode = null;
                action.run();
            }
            float[] logits = script.logits(tokens, calls++);
            return new DecoderOutput() {
                @Override
                public float[] lastLogits() {
                    return logits;
                }

                @Override
                public float[] logitsAt(int position) {
                    return logits;
                }

                @Override
                public void close() {
                }
            };
        }

        @Override
        public DecoderOutput decodeWithPast(
                int lastToken,
                EncoderStates encoderStates,
                DecoderOutput initialOutput,
                DecoderOutput cachedOutput,
                InferenceRunContext runContext
        ) {
            throw new AssertionError("Cached decoding is not scripted in this test");
        }

        @Override
        public boolean supportsPast() {
            return false;
        }

        @Override
        public void close() {
        }
    }
}
