package com.jwhisper.whisper;

import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import com.jwhisper.audio.FfmpegAudioDecoder;
import com.jwhisper.audio.PcmAudio;
import com.jwhisper.model.ModelDescriptor;
import com.jwhisper.transcribe.TranscriptionJob;
import com.jwhisper.transcribe.TranscriptionListener;
import com.jwhisper.transcribe.TranscriptionOptions;
import com.jwhisper.transcribe.TranscriptionResult;
import com.jwhisper.transcribe.TranscriptionSegment;
import com.jwhisper.transcribe.TranscriptionTask;
import com.jwhisper.transcribe.TranscriptionTimings;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;

public final class WhisperOnnxEngine implements WhisperEngineAgent {
    private static final double TIMESTAMP_PRECISION_SECONDS = 0.02;

    private final OrtEnvironment environment;
    private final AudioSamplesLoader samplesLoader;
    private final WhisperProviderConfig providerConfig;
    private final AtomicBoolean canceled = new AtomicBoolean(false);
    private final AtomicReference<InferenceRunContext> activeRunOptions = new AtomicReference<>();

    private WhisperInference injectedInference;
    private WhisperInference inference;

    private ModelDescriptor loadedModel;
    private Path loadedRoot;
    private OrtSession encoderSession;
    private OrtSession decoderSession;
    private OrtSession decoderWithPastSession;
    private WhisperFeatureExtractor featureExtractor;
    private WhisperGenerationConfig generationConfig;
    private WhisperTokenizer tokenizer;
    private SpeechDetector speechDetector;
    private WhisperExecutionProvider activeProvider = WhisperExecutionProvider.CPU;

    public WhisperOnnxEngine() {
        this(WhisperProviderConfig.fromEnvironment());
    }

    public WhisperOnnxEngine(WhisperProviderConfig providerConfig) {
        this(providerConfig, new FfmpegAudioDecoder()::decode);
    }

    WhisperOnnxEngine(WhisperProviderConfig providerConfig, AudioSamplesLoader samplesLoader) {
        this.environment = OrtEnvironment.getEnvironment();
        this.samplesLoader = samplesLoader == null ? new FfmpegAudioDecoder()::decode : samplesLoader;
        this.providerConfig = providerConfig == null ? WhisperProviderConfig.fromEnvironment() : providerConfig;
    }

    /** Builds an engine whose model assets and inference are supplied by a test. */
    static WhisperOnnxEngine forTesting(
            WhisperModelAssets assets,
            WhisperInference inference,
            AudioSamplesLoader samplesLoader
    ) {
        WhisperOnnxEngine engine = new WhisperOnnxEngine(WhisperProviderConfig.fromEnvironment(), samplesLoader);
        engine.injectedInference = inference;
        engine.featureExtractor = assets.featureExtractor();
        engine.generationConfig = assets.generationConfig();
        engine.tokenizer = assets.tokenizer();
        return engine;
    }

    @Override
    public synchronized void loadModel(ModelDescriptor descriptor, Path modelRoot) throws WhisperException {
        if (descriptor.equals(loadedModel) && modelRoot.equals(loadedRoot)
                && (inference != null || encoderSession != null)) {
            return;
        }
        closeSessions();
        if (injectedInference != null) {
            inference = injectedInference;
            activeProvider = WhisperExecutionProvider.CPU;
            loadedModel = descriptor;
            loadedRoot = modelRoot;
            return;
        }
        try {
            Path encoder = modelRoot.resolve(descriptor.encoderPath());
            boolean merged = descriptor.mergedDecoderPath().isPresent();
            Path decoder = modelRoot.resolve(descriptor.mergedDecoderPath().orElse("onnx/decoder_model.onnx"));
            Path decoderWithPast = modelRoot.resolve("onnx/decoder_with_past_model.onnx");
            if (!Files.isRegularFile(encoder) || !Files.isRegularFile(decoder)) {
                throw new WhisperException("Model file is invalid. Delete and re-download.");
            }

            featureExtractor = new WhisperFeatureExtractor(
                    WhisperPreprocessorConfig.from(modelRoot.resolve("preprocessor_config.json"))
            );
            generationConfig = WhisperGenerationConfig.from(modelRoot.resolve("generation_config.json"));
            tokenizer = WhisperTokenizer.from(
                    modelRoot.resolve("tokenizer.json"),
                    modelRoot.resolve("tokenizer_config.json")
            );

            SessionBundle sessions = createSessions(
                    encoder,
                    decoder,
                    !merged && Files.isRegularFile(decoderWithPast) ? decoderWithPast : null
            );
            encoderSession = sessions.encoderSession();
            decoderSession = sessions.decoderSession();
            decoderWithPastSession = sessions.decoderWithPastSession();
            activeProvider = sessions.provider();
            OrtSession cached = merged ? decoderSession : decoderWithPastSession;
            inference = new OnnxWhisperInference(
                    environment,
                    encoderSession,
                    decoderSession,
                    cached,
                    merged,
                    chooseName(encoderSession.getInputNames(), "input_features", null),
                    chooseName(decoderSession.getInputNames(), "input_ids", "input"),
                    chooseName(decoderSession.getInputNames(), "encoder_hidden_states", "encoder"),
                    cached == null ? null : chooseName(cached.getInputNames(), "input_ids", "input")
            );
            loadedModel = descriptor;
            loadedRoot = modelRoot;
        } catch (OrtException | IOException e) {
            closeSessions();
            throw new WhisperException("Model file is invalid. Delete and re-download.", e);
        }
    }

    @Override
    public String transcribe(TranscriptionJob job, TranscriptionListener listener) throws WhisperException {
        return transcribeResult(job, listener).text();
    }

    @Override
    public TranscriptionResult transcribeResult(TranscriptionJob job, TranscriptionListener listener)
            throws WhisperException {
        long totalStart = System.nanoTime();
        canceled.set(false);
        loadModel(job.model(), job.modelRoot());
        TimingAccumulator timing = new TimingAccumulator();
        try (InferenceRunContext runContext = inference.newRunContext()) {
            activeRunOptions.set(runContext);
            listener.onStatus("Preparing audio...");
            listener.onProgress(0.02);
            try (PcmAudio audio = samplesLoader.load(job.audioJob().file())) {
                checkCanceled();
                return transcribeAudio(job, audio, listener, runContext, timing, totalStart);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (canceled.get()) throw new WhisperException("Canceled.", e);
            throw new WhisperException("Something went wrong. Try another file.", e);
        } catch (WhisperException e) {
            if (canceled.get()) throw new WhisperException("Canceled.", e);
            throw e;
        } catch (IOException e) {
            String message = e.getMessage();
            throw new WhisperException(message == null ? "Something went wrong. Try another file." : message, e);
        } finally {
            activeRunOptions.set(null);
        }
    }

    private TranscriptionResult transcribeAudio(
            TranscriptionJob job,
            PcmAudio audio,
            TranscriptionListener listener,
            InferenceRunContext runContext,
            TimingAccumulator timing,
            long totalStart
    ) throws WhisperException, IOException {
        int total = audio.length();
        if (total == 0) throw new WhisperException("Something went wrong. Try another file.");
        double audioSeconds = total / (double) FfmpegAudioDecoder.SAMPLE_RATE;
        int windowSamples = featureExtractor.maxSamples();

        TranscriptionOptions requested = job.options();
        List<SpeechDetector.Region> speech = null;
        if (requested.skipSilence()) {
            listener.onStatus("Detecting speech...");
            if (speechDetector == null) speechDetector = new SpeechDetector(environment);
            speech = speechDetector.detect(audio, canceled::get);
            checkCanceled();
        }
        String language = requested.language();
        if (generationConfig.isMultilingual() && language == null) {
            listener.onStatus("Detecting language...");
            int from = speech == null || speech.isEmpty() ? 0 : speech.get(0).start();
            language = detectLanguage(audio.slice(from, from + windowSamples), runContext, timing);
        } else if (!generationConfig.isMultilingual()) {
            if (requested.task() == TranscriptionTask.TRANSLATE) {
                throw new WhisperException("Model " + job.model().id()
                        + " is English-only and does not support translation. Use a multilingual model.");
            }
            if (language != null && !"en".equalsIgnoreCase(language) && !"english".equalsIgnoreCase(language)) {
                throw new WhisperException("Model " + job.model().id()
                        + " is English-only and cannot transcribe language '" + language
                        + "'. Use a multilingual model.");
            }
            language = "en";
        }

        listener.onStatus("Transcribing with " + activeProvider.displayName() + "...");
        boolean longForm = total > windowSamples;
        TranscriptionOptions decodingOptions = copyOptions(requested, language, requested.timestamps() || longForm);
        List<Long> promptTokens = initialPromptTokens(requested.initialPrompt());
        List<Long> previousTextTokens = new ArrayList<>(promptTokens);
        List<TranscriptionSegment> segments = new ArrayList<>();
        StringBuilder transcript = new StringBuilder();
        WindowPlanner planner = new WindowPlanner(generationConfig.timestampBeginTokenId(),
                tokenizer::isSpecial);

        int seek = 0;
        while (seek < total) {
            checkCanceled();
            int to = Math.min(total, seek + windowSamples);
            if (speech != null) {
                SpeechDetector.Span span = SpeechDetector.nextWindow(speech, seek, total, windowSamples);
                if (span == null) break;
                seek = span.start();
                to = span.end();
            }
            float[] window = audio.slice(seek, to);
            double progressStart = 0.08 + 0.88 * (seek / (double) total);
            double progressEnd = 0.08 + 0.88 * (to / (double) total);
            List<Long> context = requested.conditionOnPreviousText() ? previousTextTokens : promptTokens;
            ChunkDecoding chunk = decodeWithFallback(
                    window, decodingOptions, context, listener,
                    progressStart, progressEnd, runContext, timing
            );

            boolean silence = isSilence(chunk, requested);
            double seekSeconds = seek / (double) FfmpegAudioDecoder.SAMPLE_RATE;
            WindowPlanner.Plan plan = planner.plan(chunk.generatedTokens(), window.length);
            if (!silence) {
                List<Long> emitted = new ArrayList<>();
                StringBuilder windowText = new StringBuilder();
                for (WindowPlanner.Piece piece : plan.pieces()) {
                    String text = tokenizer.decode(piece.textTokens());
                    if (text.isBlank()) continue;
                    TranscriptionSegment segment = new TranscriptionSegment(
                            segments.size(), seekSeconds + piece.startSeconds(), seekSeconds + piece.endSeconds(),
                            text, chunk.averageLogProbability(), chunk.noSpeechProbability());
                    segments.add(segment);
                    emitted.addAll(piece.textTokens());
                    listener.onTranscriptChunk(segment.text());
                }
                windowText.append(tokenizer.decode(emitted));
                if (!windowText.toString().isBlank()) {
                    if (!transcript.isEmpty()) transcript.append(System.lineSeparator());
                    transcript.append(windowText);
                }
                if (requested.conditionOnPreviousText()) {
                    previousTextTokens.addAll(emitted);
                    trimPrompt(previousTextTokens);
                }
            }
            // As in OpenAI's implementation, a high-temperature window is not trusted as context.
            if (chunk.temperature() > 0.5) previousTextTokens.clear();

            seek += silence ? window.length : plan.advanceSamples();
            if (total - seek < FfmpegAudioDecoder.SAMPLE_RATE / 10) break;
        }

        listener.onProgress(1.0);
        listener.onStatus("Done.");
        long totalMillis = nanosToMillis(System.nanoTime() - totalStart);
        TranscriptionTimings timings = new TranscriptionTimings(
                audioSeconds,
                totalMillis,
                nanosToMillis(timing.preprocessingNanos),
                nanosToMillis(timing.encoderNanos),
                nanosToMillis(timing.decodingNanos),
                timing.decodingNanos > 0
                        ? timing.generatedTokens / (timing.decodingNanos / 1_000_000_000.0)
                        : null,
                null
        );
        return new TranscriptionResult(
                transcript.toString().trim(),
                language == null ? "und" : language,
                requested.task().wireName(),
                segments,
                job.model().id(),
                activeProvider.displayName(),
                timings
        );
    }

    private String detectLanguage(float[] window, InferenceRunContext runContext, TimingAccumulator timing)
            throws WhisperException {
        if (!generationConfig.isMultilingual() || generationConfig.languageToId().isEmpty()) return "en";
        long start = System.nanoTime();
        float[][][] features = featureExtractor.extract(window);
        timing.preprocessingNanos += System.nanoTime() - start;
        checkCanceled();
        start = System.nanoTime();
        try (EncoderStates hidden = inference.encode(features, runContext)) {
            timing.encoderNanos += System.nanoTime() - start;
            List<Long> tokens = List.of((long) generationConfig.decoderStartTokenId());
            try (DecoderOutput result = inference.decode(tokens, hidden, runContext)) {
                float[] logits = result.lastLogits();
                int bestToken = -1;
                float best = Float.NEGATIVE_INFINITY;
                for (Integer tokenId : generationConfig.languageToId().values()) {
                    if (tokenId >= 0 && tokenId < logits.length && logits[tokenId] > best) {
                        best = logits[tokenId];
                        bestToken = tokenId;
                    }
                }
                String language = generationConfig.languageForToken(bestToken);
                if (language == null) throw new WhisperException("Language detection failed for this model.");
                return language;
            }
        }
    }

    private ChunkDecoding decodeWithFallback(
            float[] samples,
            TranscriptionOptions options,
            List<Long> promptTokens,
            TranscriptionListener listener,
            double progressStart,
            double progressEnd,
            InferenceRunContext runContext,
            TimingAccumulator timing
    ) throws WhisperException {
        ChunkDecoding result = null;
        for (double temperature : options.temperatures()) {
            result = decodeWindow(samples, options, promptTokens, temperature, listener,
                    progressStart, progressEnd, runContext, timing);
            boolean failed = (options.compressionRatioThreshold() != null
                    && result.compressionRatio() > options.compressionRatioThreshold())
                    || (options.logProbabilityThreshold() != null
                    && result.averageLogProbability() < options.logProbabilityThreshold());
            if (options.noSpeechThreshold() != null && options.logProbabilityThreshold() != null
                    && result.noSpeechProbability() > options.noSpeechThreshold()
                    && result.averageLogProbability() < options.logProbabilityThreshold()) {
                failed = false;
            }
            if (!failed) break;
        }
        return result;
    }

    private ChunkDecoding decodeWindow(
            float[] samples,
            TranscriptionOptions options,
            List<Long> promptTokens,
            double temperature,
            TranscriptionListener listener,
            double progressStart,
            double progressEnd,
            InferenceRunContext runContext,
            TimingAccumulator timing
    ) throws WhisperException {
        long started = System.nanoTime();
        float[][][] features = featureExtractor.extract(samples);
        timing.preprocessingNanos += System.nanoTime() - started;
        checkCanceled();
        started = System.nanoTime();
        Integer languageToken = generationConfig.isMultilingual()
                ? generationConfig.languageToken(options.language())
                : null;
        List<Long> initialTokens = generationConfig.initialTokens(options, languageToken, promptTokens);

        try (EncoderStates encoderHiddenStates = inference.encode(features, runContext)) {
            timing.encoderNanos += System.nanoTime() - started;
            started = System.nanoTime();
            ChunkDecoding decoded;
            if (temperature == 0.0 && options.beamSize() > 1) {
                decoded = decodeBeam(initialTokens, options, encoderHiddenStates, listener,
                        progressStart, progressEnd, runContext);
            } else {
                decoded = decodeAutoregressive(initialTokens, options, temperature, encoderHiddenStates,
                        listener, progressStart, progressEnd, runContext);
            }
            timing.decodingNanos += System.nanoTime() - started;
            timing.generatedTokens += decoded.generatedTokens().size();
            return decoded;
        }
    }

    private ChunkDecoding decodeAutoregressive(
            List<Long> initialTokens,
            TranscriptionOptions options,
            double temperature,
            EncoderStates encoderHiddenStates,
            TranscriptionListener listener,
            double progressStart,
            double progressEnd,
            InferenceRunContext runContext
    ) throws WhisperException {
        List<Long> tokens = new ArrayList<>(initialTokens);
        List<Long> generated = new ArrayList<>();
        double sumLogProb = 0.0;
        double noSpeech = 0.0;
        int maxLength = generationConfig.maxLength();
        DecoderOutput initialResult = null;
        DecoderOutput cacheResult = null;
        try {
            initialResult = inference.decode(tokens, encoderHiddenStates, runContext);
            cacheResult = initialResult;
            noSpeech = noSpeechProbability(initialResult, tokens);
            float[] logits = initialResult.lastLogits();
            while (tokens.size() < maxLength) {
                checkCanceled();
                TokenChoice choice = chooseNextToken(logits, generated, options, temperature);
                if (choice.tokenId() == generationConfig.eosTokenId()) break;
                tokens.add((long) choice.tokenId());
                generated.add((long) choice.tokenId());
                sumLogProb += choice.logProbability();
                updateGenerationProgress(tokens.size(), generated.size(), maxLength, listener, progressStart, progressEnd);
                if (tokens.size() >= maxLength) break;

                if (inference.supportsPast()) {
                    DecoderOutput next = inference.decodeWithPast(
                            choice.tokenId(), encoderHiddenStates, initialResult, cacheResult, runContext
                    );
                    if (cacheResult != initialResult) cacheResult.close();
                    cacheResult = next;
                    logits = cacheResult.lastLogits();
                } else {
                    if (cacheResult != initialResult) cacheResult.close();
                    cacheResult = inference.decode(tokens, encoderHiddenStates, runContext);
                    logits = cacheResult.lastLogits();
                }
            }
        } finally {
            if (cacheResult != null && cacheResult != initialResult) cacheResult.close();
            if (initialResult != null) initialResult.close();
        }
        return finishChunk(generated, sumLogProb, noSpeech, temperature);
    }

    private ChunkDecoding decodeBeam(
            List<Long> initialTokens,
            TranscriptionOptions options,
            EncoderStates encoderHiddenStates,
            TranscriptionListener listener,
            double progressStart,
            double progressEnd,
            InferenceRunContext runContext
    ) throws WhisperException {
        int beamSize = options.beamSize();
        int maxLength = generationConfig.maxLength();
        List<Beam> beams = new ArrayList<>();
        beams.add(new Beam(new ArrayList<>(initialTokens), new ArrayList<>(), 0.0, false, null));
        double noSpeech = 0.0;
        // The first output also holds the encoder-side cache, so it lives until the search ends.
        DecoderOutput initial = null;
        // Decoder caches: "previous" is read by this step, "current" is read by the next one.
        List<DecoderOutput> previous = new ArrayList<>();
        List<DecoderOutput> current = new ArrayList<>();
        try {
            for (int step = 0; step < maxLength; step++) {
                checkCanceled();
                List<Beam> expanded = new ArrayList<>();
                for (Beam beam : beams) {
                    if (beam.complete() || beam.tokens().size() >= maxLength) {
                        expanded.add(beam.finished());
                        continue;
                    }
                    DecoderOutput output;
                    if (initial == null) {
                        initial = inference.decode(beam.tokens(), encoderHiddenStates, runContext);
                        output = initial;
                        noSpeech = noSpeechProbability(initial, beam.tokens());
                    } else if (inference.supportsPast()) {
                        output = inference.decodeWithPast(
                                beam.tokens().get(beam.tokens().size() - 1).intValue(),
                                encoderHiddenStates, initial, beam.past(), runContext);
                        current.add(output);
                    } else {
                        output = inference.decode(beam.tokens(), encoderHiddenStates, runContext);
                        current.add(output);
                    }
                    for (TokenChoice choice : topChoices(output.lastLogits(), beam.generated(), options, beamSize)) {
                        List<Long> nextTokens = new ArrayList<>(beam.tokens());
                        List<Long> nextGenerated = new ArrayList<>(beam.generated());
                        boolean complete = choice.tokenId() == generationConfig.eosTokenId();
                        if (!complete) {
                            nextTokens.add((long) choice.tokenId());
                            nextGenerated.add((long) choice.tokenId());
                        }
                        expanded.add(new Beam(nextTokens, nextGenerated,
                                beam.sumLogProbability() + choice.logProbability(), complete,
                                complete ? null : output));
                    }
                }
                previous.forEach(DecoderOutput::close);
                previous = current;
                current = new ArrayList<>();
                expanded.sort(Comparator.comparingDouble(Beam::score).reversed());
                beams = new ArrayList<>(expanded.subList(0, Math.min(beamSize, expanded.size())));
                updateGenerationProgress(initialTokens.size() + step, step, maxLength,
                        listener, progressStart, progressEnd);
                if (beams.stream().allMatch(Beam::complete)) break;
            }
        } finally {
            previous.forEach(DecoderOutput::close);
            current.forEach(DecoderOutput::close);
            if (initial != null) initial.close();
        }
        Beam best = beams.stream().max(Comparator.comparingDouble(Beam::score)).orElseThrow();
        return finishChunk(best.generated(), best.sumLogProbability(), noSpeech, 0.0);
    }

    private ChunkDecoding finishChunk(List<Long> generated, double sumLogProb, double noSpeech, double temperature) {
        String text = tokenizer.decode(generated);
        double averageLogProb = sumLogProb / (generated.size() + 1.0);
        return new ChunkDecoding(List.copyOf(generated), text, averageLogProb, noSpeech,
                temperature, compressionRatio(text));
    }

    private boolean isSilence(ChunkDecoding chunk, TranscriptionOptions options) {
        if (options.noSpeechThreshold() == null) return false;
        boolean silence = chunk.noSpeechProbability() > options.noSpeechThreshold();
        if (options.logProbabilityThreshold() != null
                && chunk.averageLogProbability() > options.logProbabilityThreshold()) {
            silence = false;
        }
        return silence;
    }

    private List<Long> initialPromptTokens(String prompt) {
        if (prompt == null || prompt.isBlank()) return List.of();
        return tokenizer.encode(" " + prompt.trim());
    }

    private void trimPrompt(List<Long> tokens) {
        int max = Math.max(1, generationConfig.maxLength() / 2 - 1);
        if (tokens.size() > max) tokens.subList(0, tokens.size() - max).clear();
    }

    private TranscriptionOptions copyOptions(TranscriptionOptions source, String language, boolean timestamps) {
        return new TranscriptionOptions(language, source.task(), timestamps, source.beamSize(), source.temperatures(),
                source.compressionRatioThreshold(), source.logProbabilityThreshold(), source.noSpeechThreshold(),
                source.conditionOnPreviousText(), source.initialPrompt(), source.skipSilence());
    }

    private double noSpeechProbability(DecoderOutput result, List<Long> tokens)
            throws WhisperException {
        var noSpeechId = tokenizer.tokenId("<|nospeech|>");
        if (noSpeechId.isEmpty()) return 0.0;
        int sotPosition = tokens.lastIndexOf((long) generationConfig.decoderStartTokenId());
        float[] logits = result.logitsAt(Math.max(0, sotPosition));
        return probability(logits, noSpeechId.getAsInt());
    }

    private TokenChoice chooseNextToken(
            float[] rawLogits,
            List<Long> generated,
            TranscriptionOptions options,
            double temperature
    ) {
        float[] logits = Arrays.copyOf(rawLogits, rawLogits.length);
        applyLogitRules(logits, generated, options);
        int token;
        if (temperature <= 0.0) {
            token = argmax(logits);
        } else {
            token = sample(logits, temperature);
        }
        return new TokenChoice(token, logProbability(logits, token));
    }

    private List<TokenChoice> topChoices(
            float[] rawLogits,
            List<Long> generated,
            TranscriptionOptions options,
            int count
    ) {
        float[] logits = Arrays.copyOf(rawLogits, rawLogits.length);
        applyLogitRules(logits, generated, options);
        // Keep the best "count" tokens in a min-heap instead of sorting the whole vocabulary.
        PriorityQueue<Integer> best = new PriorityQueue<>(count + 1, (a, b) -> Float.compare(logits[a], logits[b]));
        for (int i = 0; i < logits.length; i++) {
            if (!Float.isFinite(logits[i])) continue;
            if (best.size() < count) {
                best.add(i);
            } else if (logits[i] > logits[best.peek()]) {
                best.poll();
                best.add(i);
            }
        }
        double denominator = logSumExp(logits, 0, logits.length);
        List<TokenChoice> choices = new ArrayList<>(best.size());
        while (!best.isEmpty()) {
            int token = best.poll();
            choices.add(0, new TokenChoice(token, logits[token] - denominator));
        }
        return choices;
    }

    private void applyLogitRules(float[] logits, List<Long> generated, TranscriptionOptions options) {
        for (Integer tokenId : generationConfig.suppressTokens()) mask(logits, tokenId);
        if (generated.isEmpty()) {
            for (Integer tokenId : generationConfig.beginSuppressTokens()) mask(logits, tokenId);
        }
        if (!options.timestamps()) return;

        int timestampBegin = generationConfig.timestampBeginTokenId();
        if (timestampBegin < 0 || timestampBegin >= logits.length) return;
        mask(logits, generationConfig.noTimestampsTokenId());

        boolean lastWasTimestamp = !generated.isEmpty() && generated.get(generated.size() - 1) >= timestampBegin;
        boolean penultimateWasTimestamp = generated.size() < 2
                || generated.get(generated.size() - 2) >= timestampBegin;
        if (lastWasTimestamp) {
            if (penultimateWasTimestamp) maskRange(logits, timestampBegin, logits.length);
            else maskRange(logits, 0, generationConfig.eosTokenId());
        }

        long lastTimestamp = -1;
        for (Long token : generated) if (token >= timestampBegin) lastTimestamp = Math.max(lastTimestamp, token);
        if (lastTimestamp >= timestampBegin) {
            int minimum = (int) lastTimestamp + (lastWasTimestamp && !penultimateWasTimestamp ? 1 : 0);
            maskRange(logits, timestampBegin, Math.min(minimum, logits.length));
        }

        if (generated.isEmpty()) {
            maskRange(logits, 0, timestampBegin);
            int lastAllowed = timestampBegin + generationConfig.maxInitialTimestampIndex();
            if (lastAllowed + 1 < logits.length) maskRange(logits, lastAllowed + 1, logits.length);
        }

        double timestampLogSum = logSumExp(logits, timestampBegin, logits.length);
        float maxText = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < Math.min(timestampBegin, logits.length); i++) maxText = Math.max(maxText, logits[i]);
        if (timestampLogSum > maxText) maskRange(logits, 0, timestampBegin);
    }

    private int argmax(float[] logits) {
        int best = generationConfig.eosTokenId();
        float bestValue = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < logits.length; i++) {
            if (logits[i] > bestValue) {
                bestValue = logits[i];
                best = i;
            }
        }
        return best;
    }

    private int sample(float[] logits, double temperature) {
        float max = Float.NEGATIVE_INFINITY;
        for (float value : logits) if (Float.isFinite(value)) max = Math.max(max, value);
        if (!Float.isFinite(max)) return generationConfig.eosTokenId();
        double total = 0.0;
        double[] weights = new double[logits.length];
        for (int i = 0; i < logits.length; i++) {
            if (Float.isFinite(logits[i])) {
                weights[i] = Math.exp((logits[i] - max) / temperature);
                total += weights[i];
            }
        }
        double target = ThreadLocalRandom.current().nextDouble() * total;
        double cumulative = 0.0;
        for (int i = 0; i < weights.length; i++) {
            cumulative += weights[i];
            if (cumulative >= target) return i;
        }
        return argmax(logits);
    }

    private double logProbability(float[] logits, int token) {
        if (token < 0 || token >= logits.length || !Float.isFinite(logits[token])) return Double.NEGATIVE_INFINITY;
        double denominator = logSumExp(logits, 0, logits.length);
        return logits[token] - denominator;
    }

    private double probability(float[] logits, int token) {
        double log = logProbability(logits, token);
        return Double.isFinite(log) ? Math.exp(log) : 0.0;
    }

    private double logSumExp(float[] logits, int from, int to) {
        float max = Float.NEGATIVE_INFINITY;
        for (int i = Math.max(0, from); i < Math.min(to, logits.length); i++) {
            if (Float.isFinite(logits[i])) max = Math.max(max, logits[i]);
        }
        if (!Float.isFinite(max)) return Double.NEGATIVE_INFINITY;
        double sum = 0.0;
        for (int i = Math.max(0, from); i < Math.min(to, logits.length); i++) {
            if (Float.isFinite(logits[i])) sum += Math.exp(logits[i] - max);
        }
        return max + Math.log(sum);
    }

    private static void mask(float[] logits, int token) {
        if (token >= 0 && token < logits.length) logits[token] = Float.NEGATIVE_INFINITY;
    }

    private static void maskRange(float[] logits, int from, int to) {
        Arrays.fill(logits, Math.max(0, from), Math.max(Math.max(0, from), Math.min(to, logits.length)),
                Float.NEGATIVE_INFINITY);
    }

    private double compressionRatio(String text) {
        if (text == null || text.isEmpty()) return 0.0;
        byte[] raw = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
                gzip.write(raw);
            }
            return raw.length / (double) Math.max(1, bytes.size());
        } catch (IOException impossible) {
            return 0.0;
        }
    }

    private void updateGenerationProgress(
            int tokenCount,
            int generated,
            int maxLength,
            TranscriptionListener listener,
            double progressStart,
            double progressEnd
    ) {
        if (generated % 4 == 0) {
            double fraction = Math.min(1.0, tokenCount / (double) maxLength);
            listener.onProgress(progressStart + (progressEnd - progressStart) * fraction);
        }
    }

    private SessionBundle createSessions(Path encoder, Path decoder, Path decoderWithPast)
            throws OrtException, WhisperException {
        WhisperExecutionProvider requested = providerConfig.resolve(OrtEnvironment.getAvailableProviders());
        try {
            return openSessionBundle(encoder, decoder, decoderWithPast, requested);
        } catch (OrtException e) {
            if (requested != WhisperExecutionProvider.CPU && providerConfig.allowCpuFallback()) {
                return openSessionBundle(encoder, decoder, decoderWithPast, WhisperExecutionProvider.CPU);
            }
            throw new WhisperException(requested.displayName() + " provider failed. Check the runtime build and drivers.", e);
        }
    }

    private SessionBundle openSessionBundle(Path encoder, Path decoder, Path decoderWithPast, WhisperExecutionProvider provider)
            throws OrtException {
        OrtSession openedEncoder = null;
        OrtSession openedDecoder = null;
        OrtSession openedDecoderWithPast = null;
        try {
            openedEncoder = createSession(encoder, provider);
            openedDecoder = createSession(decoder, provider);
            if (decoderWithPast != null) openedDecoderWithPast = createSession(decoderWithPast, provider);
            return new SessionBundle(openedEncoder, openedDecoder, openedDecoderWithPast, provider);
        } catch (OrtException e) {
            closeQuietly(openedDecoderWithPast);
            closeQuietly(openedDecoder);
            closeQuietly(openedEncoder);
            throw e;
        }
    }

    private OrtSession createSession(Path model, WhisperExecutionProvider provider) throws OrtException {
        try {
            return createSession(model, provider, OrtSession.SessionOptions.OptLevel.ALL_OPT);
        } catch (OrtException e) {
            // ONNX Runtime 1.26 cannot fully optimize some quantized decoders.
            return createSession(model, provider, OrtSession.SessionOptions.OptLevel.BASIC_OPT);
        }
    }

    private OrtSession createSession(Path model, WhisperExecutionProvider provider,
                                     OrtSession.SessionOptions.OptLevel level) throws OrtException {
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setOptimizationLevel(level);
            options.setIntraOpNumThreads(resolveThreadCount("jwhisper.intraOpThreads",
                    Math.max(1, Runtime.getRuntime().availableProcessors())));
            options.setInterOpNumThreads(resolveThreadCount("jwhisper.interOpThreads", 1));
            provider.applyTo(options, providerConfig.deviceId());
            return environment.createSession(model.toString(), options);
        }
    }

    private int resolveThreadCount(String property, int fallback) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) return fallback;
        try {
            return Math.max(1, Integer.parseInt(value.trim()));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private void checkCanceled() throws WhisperException {
        if (canceled.get()) throw new WhisperException("Canceled.");
    }

    private String chooseName(Set<String> names, String preferred, String contains) throws WhisperException {
        if (names.contains(preferred)) return preferred;
        if (contains != null) {
            for (String name : names) {
                if (name.toLowerCase().contains(contains.toLowerCase())) return name;
            }
        }
        return names.stream().findFirst()
                .orElseThrow(() -> new WhisperException("Model file is invalid. Delete and re-download."));
    }

    @Override
    public void cancel() {
        canceled.set(true);
        InferenceRunContext runContext = activeRunOptions.get();
        if (runContext != null) {
            runContext.terminate();
        }
    }

    @Override
    public synchronized void unloadModel(ModelDescriptor descriptor) {
        if (descriptor != null && loadedModel != null && descriptor.id().equals(loadedModel.id())) {
            closeSessions();
        }
    }

    @Override
    public synchronized String activeProviderDisplayName() {
        if (loadedModel != null && encoderSession != null) {
            return activeProvider.displayName();
        }
        try {
            return providerConfig.resolve(OrtEnvironment.getAvailableProviders()).displayName();
        } catch (WhisperException e) {
            return providerConfig.requestedProvider().displayName() + " (unavailable)";
        } catch (Throwable ignored) {
            return WhisperExecutionProvider.CPU.displayName();
        }
    }

    @Override
    public synchronized void close() {
        cancel();
        closeSessions();
        if (speechDetector != null) {
            speechDetector.close();
            speechDetector = null;
        }
    }

    private synchronized void closeSessions() {
        closeQuietly(decoderWithPastSession);
        decoderWithPastSession = null;
        closeQuietly(decoderSession);
        decoderSession = null;
        closeQuietly(encoderSession);
        encoderSession = null;
        if (inference != null && inference != injectedInference) {
            inference.close();
        }
        inference = null;
        loadedModel = null;
        loadedRoot = null;
        activeProvider = WhisperExecutionProvider.CPU;
    }

    private static void closeQuietly(OrtSession session) {
        if (session == null) return;
        try {
            session.close();
        } catch (OrtException ignored) {
        }
    }

    private static long nanosToMillis(long nanos) {
        return Math.max(0L, Math.round(nanos / 1_000_000.0));
    }

    private record SessionBundle(
            OrtSession encoderSession,
            OrtSession decoderSession,
            OrtSession decoderWithPastSession,
            WhisperExecutionProvider provider
    ) {}

    private record TokenChoice(int tokenId, double logProbability) {}

    private record Beam(
            List<Long> tokens,
            List<Long> generated,
            double sumLogProbability,
            boolean complete,
            DecoderOutput past
    ) {
        double score() {
            return sumLogProbability / (generated.size() + 1.0);
        }

        Beam finished() {
            return complete ? this : new Beam(tokens, generated, sumLogProbability, true, null);
        }
    }

    private record ChunkDecoding(
            List<Long> generatedTokens,
            String text,
            double averageLogProbability,
            double noSpeechProbability,
            double temperature,
            double compressionRatio
    ) {}

    private static final class TimingAccumulator {
        long preprocessingNanos;
        long encoderNanos;
        long decodingNanos;
        long generatedTokens;
    }
}
