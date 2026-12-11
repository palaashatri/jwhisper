package com.jwhisper.whisper;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxTensorLike;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Production {@link WhisperInference} backed by ONNX Runtime sessions. */
final class OnnxWhisperInference implements WhisperInference {
    private final OrtEnvironment environment;
    private final OrtSession encoderSession;
    private final OrtSession decoderSession;
    /** The cached decoder; the same session as {@code decoderSession} for a merged graph. */
    private final OrtSession decoderWithPastSession;
    private final boolean merged;
    private final String encoderInputName;
    private final String decoderInputIdsName;
    private final String decoderEncoderStatesName;
    private final String decoderWithPastInputIdsName;

    OnnxWhisperInference(
            OrtEnvironment environment,
            OrtSession encoderSession,
            OrtSession decoderSession,
            OrtSession decoderWithPastSession,
            boolean merged,
            String encoderInputName,
            String decoderInputIdsName,
            String decoderEncoderStatesName,
            String decoderWithPastInputIdsName
    ) {
        this.environment = environment;
        this.encoderSession = encoderSession;
        this.decoderSession = decoderSession;
        this.decoderWithPastSession = decoderWithPastSession;
        this.merged = merged;
        this.encoderInputName = encoderInputName;
        this.decoderInputIdsName = decoderInputIdsName;
        this.decoderEncoderStatesName = decoderEncoderStatesName;
        this.decoderWithPastInputIdsName = decoderWithPastInputIdsName;
    }

    @Override
    public InferenceRunContext newRunContext() throws WhisperException {
        try {
            return new OnnxRunContext(new OrtSession.RunOptions());
        } catch (OrtException e) {
            throw new WhisperException("Something went wrong while running the model.", e);
        }
    }

    @Override
    public EncoderStates encode(float[][][] features, InferenceRunContext runContext) throws WhisperException {
        try (OnnxTensor input = OnnxTensor.createTensor(environment, features)) {
            // The result is kept open so its tensor feeds the decoder without a round trip through Java arrays.
            OrtSession.Result result = encoderSession.run(
                    Map.of(encoderInputName, input),
                    ((OnnxRunContext) runContext).runOptions());
            if (result.get(0) instanceof OnnxTensor hiddenStates) {
                return new OnnxEncoderStates(result, hiddenStates);
            }
            result.close();
            throw new WhisperException("Model file is invalid. Delete and re-download.");
        } catch (OrtException e) {
            throw new WhisperException("Something went wrong while running the model.", e);
        }
    }

    @Override
    public DecoderOutput decode(List<Long> tokens, EncoderStates encoderStates, InferenceRunContext runContext)
            throws WhisperException {
        long[][] inputIds = new long[1][tokens.size()];
        for (int i = 0; i < tokens.size(); i++) {
            inputIds[0][i] = tokens.get(i);
        }
        List<OnnxTensor> temporary = new ArrayList<>();
        try {
            OnnxTensor inputIdsTensor = OnnxTensor.createTensor(environment, inputIds);
            temporary.add(inputIdsTensor);
            Map<String, OnnxTensorLike> inputs = new LinkedHashMap<>();
            inputs.put(decoderInputIdsName, inputIdsTensor);
            inputs.put(decoderEncoderStatesName, ((OnnxEncoderStates) encoderStates).tensor());
            if (merged) {
                addEmptyCache(inputs, temporary);
            }
            return new OnnxDecoderOutput(decoderSession.run(
                    inputs,
                    ((OnnxRunContext) runContext).runOptions()));
        } catch (OrtException e) {
            throw new WhisperException("Something went wrong while running the model.", e);
        } finally {
            temporary.forEach(OnnxTensor::close);
        }
    }

    /** A merged graph's first pass takes zero-length past tensors with the cache branch off. */
    private void addEmptyCache(Map<String, OnnxTensorLike> inputs, List<OnnxTensor> temporary) throws OrtException {
        for (var entry : decoderSession.getInputInfo().entrySet()) {
            if (!entry.getKey().startsWith("past_key_values.")) continue;
            long[] shape = ((TensorInfo) entry.getValue().getInfo()).getShape();
            OnnxTensor empty = OnnxTensor.createTensor(
                    environment, FloatBuffer.allocate(0), new long[]{1, shape[1], 0, shape[3]});
            temporary.add(empty);
            inputs.put(entry.getKey(), empty);
        }
        OnnxTensor useCache = OnnxTensor.createTensor(environment, new boolean[]{false});
        temporary.add(useCache);
        inputs.put("use_cache_branch", useCache);
    }

    @Override
    public DecoderOutput decodeWithPast(
            int lastToken,
            EncoderStates encoderStates,
            DecoderOutput initialOutput,
            DecoderOutput cachedOutput,
            InferenceRunContext runContext
    ) throws WhisperException {
        long[][] inputIds = new long[][]{{lastToken}};
        try (OnnxTensor inputIdsTensor = OnnxTensor.createTensor(environment, inputIds);
             OnnxTensor useCache = OnnxTensor.createTensor(environment, new boolean[]{true})) {
            Map<String, OnnxTensorLike> inputs = new LinkedHashMap<>();
            for (String inputName : decoderWithPastSession.getInputNames()) {
                if (inputName.equals(decoderWithPastInputIdsName)) {
                    inputs.put(inputName, inputIdsTensor);
                } else if (inputName.equals("use_cache_branch")) {
                    inputs.put(inputName, useCache);
                } else if (inputName.equals("encoder_hidden_states")) {
                    inputs.put(inputName, ((OnnxEncoderStates) encoderStates).tensor());
                } else if (inputName.startsWith("past_key_values.")) {
                    OrtSession.Result owner = inputName.contains(".encoder.")
                            ? ((OnnxDecoderOutput) initialOutput).result()
                            : ((OnnxDecoderOutput) cachedOutput).result();
                    inputs.put(inputName, cacheTensor(owner, inputName));
                } else {
                    throw new WhisperException("Unsupported cached decoder input: " + inputName);
                }
            }
            return new OnnxDecoderOutput(decoderWithPastSession.run(
                    inputs,
                    ((OnnxRunContext) runContext).runOptions()));
        } catch (OrtException e) {
            throw new WhisperException("Something went wrong while running the model.", e);
        }
    }

    @Override
    public boolean supportsPast() {
        return decoderWithPastSession != null;
    }

    @Override
    public void close() {
        // Sessions are owned and closed by WhisperOnnxEngine.
    }

    private static OnnxTensorLike cacheTensor(OrtSession.Result owner, String inputName) throws WhisperException {
        String outputName = "present." + inputName.substring("past_key_values.".length());
        OnnxValue value = owner.get(outputName)
                .orElseThrow(() -> new WhisperException("Cached decoder output is missing: " + outputName));
        if (value instanceof OnnxTensorLike tensor) {
            return tensor;
        }
        throw new WhisperException("Cached decoder output has an unsupported type: " + outputName);
    }

    private static final class OnnxRunContext implements InferenceRunContext {
        private final OrtSession.RunOptions runOptions;

        private OnnxRunContext(OrtSession.RunOptions runOptions) {
            this.runOptions = runOptions;
        }

        private OrtSession.RunOptions runOptions() {
            return runOptions;
        }

        @Override
        public void terminate() {
            try {
                runOptions.setTerminate(true);
            } catch (OrtException ignored) {
                // The run may already have completed.
            }
        }

        @Override
        public void close() {
            runOptions.close();
        }
    }

    private record OnnxEncoderStates(OrtSession.Result result, OnnxTensor tensor) implements EncoderStates {
        @Override
        public void close() {
            result.close();
        }
    }

    private static final class OnnxDecoderOutput implements DecoderOutput {
        private final OrtSession.Result result;

        private OnnxDecoderOutput(OrtSession.Result result) {
            this.result = result;
        }

        private OrtSession.Result result() {
            return result;
        }

        @Override
        public float[] lastLogits() throws WhisperException {
            return row(Integer.MAX_VALUE);
        }

        @Override
        public float[] logitsAt(int position) throws WhisperException {
            return row(position);
        }

        /** Copies one [vocabulary] row out of the [1, sequence, vocabulary] logits tensor. */
        private float[] row(int position) throws WhisperException {
            OnnxValue value = result.get("logits").orElseGet(() -> result.get(0));
            if (value instanceof OnnxTensor tensor) {
                long[] shape = tensor.getInfo().getShape();
                if (shape.length == 3 && shape[1] > 0) {
                    int vocabulary = (int) shape[2];
                    int safe = (int) Math.max(0, Math.min(position, shape[1] - 1));
                    float[] row = new float[vocabulary];
                    tensor.getFloatBuffer().get(safe * vocabulary, row);
                    return row;
                }
            }
            throw new WhisperException("Model file is invalid. Delete and re-download.");
        }

        @Override
        public void close() {
            result.close();
        }
    }
}
