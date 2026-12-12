package com.jwhisper.whisper;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import com.jwhisper.audio.PcmAudio;

import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Voice activity detection with the bundled Silero VAD model (MIT licence, see resources). */
final class SpeechDetector implements AutoCloseable {
    private static final int RATE = 16_000;
    private static final int FRAME = 512;
    private static final int CONTEXT = 64;
    private static final float START_THRESHOLD = 0.5f;
    private static final float END_THRESHOLD = 0.35f;
    private static final int MIN_SPEECH = RATE / 4;
    private static final int MIN_SILENCE = RATE / 2;
    private static final int PADDING = RATE / 5;
    /** Gaps shorter than this are decoded rather than skipped. */
    private static final int SKIPPABLE_GAP = RATE;

    private final OrtEnvironment environment;
    private final OrtSession session;

    SpeechDetector(OrtEnvironment environment) throws WhisperException {
        this.environment = environment;
        try (InputStream model = SpeechDetector.class.getResourceAsStream("/com/jwhisper/vad/silero_vad.onnx")) {
            if (model == null) throw new WhisperException("The bundled voice activity model is missing.");
            this.session = environment.createSession(model.readAllBytes());
        } catch (IOException | OrtException e) {
            throw new WhisperException("Could not load the voice activity model.", e);
        }
    }

    List<Region> detect(PcmAudio audio, BooleanSupplier canceled) throws IOException, WhisperException {
        int total = audio.length();
        List<Float> probabilities = new ArrayList<>(total / FRAME + 1);
        float[] state = new float[2 * 128];
        float[] input = new float[CONTEXT + FRAME];
        float[] block = new float[0];
        int blockStart = 0;
        try (OnnxTensor rate = OnnxTensor.createTensor(environment, LongBuffer.wrap(new long[]{RATE}), new long[0])) {
            for (int position = 0; position < total && !canceled.getAsBoolean(); position += FRAME) {
                if (position >= blockStart + block.length) {
                    blockStart = position;
                    block = audio.slice(position, position + FRAME * 1024);
                }
                System.arraycopy(input, FRAME, input, 0, CONTEXT);
                java.util.Arrays.fill(input, CONTEXT, input.length, 0f);
                int offset = position - blockStart;
                System.arraycopy(block, offset, input, CONTEXT, Math.min(FRAME, block.length - offset));
                try (OnnxTensor samples = OnnxTensor.createTensor(
                             environment, FloatBuffer.wrap(input), new long[]{1, input.length});
                     OnnxTensor memory = OnnxTensor.createTensor(
                             environment, FloatBuffer.wrap(state), new long[]{2, 1, 128});
                     OrtSession.Result result = session.run(Map.of("input", samples, "state", memory, "sr", rate))) {
                    probabilities.add(((OnnxTensor) result.get(0)).getFloatBuffer().get(0));
                    ((OnnxTensor) result.get(1)).getFloatBuffer().get(state);
                }
            }
        } catch (OrtException e) {
            throw new WhisperException("Voice activity detection failed.", e);
        }
        return regions(probabilities, total);
    }

    static List<Region> regions(List<Float> probabilities, int total) {
        List<Region> raw = new ArrayList<>();
        int start = -1;
        int silenceFrom = -1;
        for (int i = 0; i < probabilities.size(); i++) {
            int position = i * FRAME;
            float probability = probabilities.get(i);
            if (probability >= START_THRESHOLD) {
                if (start < 0) start = position;
                silenceFrom = -1;
            } else if (start >= 0 && probability < END_THRESHOLD) {
                if (silenceFrom < 0) silenceFrom = position;
                if (position + FRAME - silenceFrom >= MIN_SILENCE) {
                    raw.add(new Region(start, silenceFrom));
                    start = -1;
                    silenceFrom = -1;
                }
            }
        }
        if (start >= 0) raw.add(new Region(start, total));

        List<Region> merged = new ArrayList<>();
        for (Region region : raw) {
            if (region.end() - region.start() < MIN_SPEECH) continue;
            Region padded = new Region(Math.max(0, region.start() - PADDING), Math.min(total, region.end() + PADDING));
            if (!merged.isEmpty() && padded.start() <= merged.get(merged.size() - 1).end()) {
                merged.set(merged.size() - 1, new Region(merged.get(merged.size() - 1).start(), padded.end()));
            } else {
                merged.add(padded);
            }
        }
        return merged;
    }

    /**
     * The next stretch to decode from {@code seek}, or null when no speech remains. Positions stay
     * absolute, so timestamps need no remapping.
     */
    static Span nextWindow(List<Region> speech, int seek, int total, int windowSamples) {
        int index = 0;
        while (index < speech.size() && speech.get(index).end() <= seek) index++;
        if (index == speech.size()) return null;
        int start = speech.get(index).start() - seek > SKIPPABLE_GAP ? speech.get(index).start() : seek;
        int limit = Math.min(total, start + windowSamples);
        int end = speech.get(index).end();
        while (index + 1 < speech.size() && speech.get(index + 1).start() < limit
                && speech.get(index + 1).start() - end <= windowSamples / 6) {
            end = speech.get(++index).end();
        }
        return new Span(start, Math.min(limit, end));
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (OrtException ignored) {
            // Nothing useful to do while shutting down.
        }
    }

    record Region(int start, int end) {
    }

    record Span(int start, int end) {
    }
}
