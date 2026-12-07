package com.jwhisper.whisper;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxTensorLike;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Production {@link WhisperInference} backed by ONNX Runtime sessions. */
final class OnnxWhisperInference implements WhisperInference {
    private final OrtEnvironment environment;
    private final OrtSession encoderSession;
    private final OrtSession decoderSession;
    private final OrtSession decoderWithPastSession;
    private final String encoderInputName;
    private final String decoderInputIdsName;
    private final String decoderEncoderStatesName;
    private final String decoderWithPastInputIdsName;

    OnnxWhisperInference(
            OrtEnvironment environment,
            OrtSession encoderSession,
            OrtSession decoderSession,
            OrtSession decoderWithPastSession,
            String encoderInputName,
            String decoderInputIdsName,
            String decoderEncoderStatesName,
            String decoderWithPastInputIdsName
    ) {
        this.environment = environment;
        this.encoderSession = encoderSession;
        this.decoderSession = decoderSession;
        this.decoderWithPastSession = decoderWithPastSession;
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
        try {
            OnnxTensor input = OnnxTensor.createTensor(environment, features);
            try (input;
                 OrtSession.Result result = encoderSession.run(
                         Map.of(encoderInputName, input),
                         ((OnnxRunContext) runContext).runOptions())) {
                Object value = result.get(0).getValue();
                if (value instanceof float[][][] hiddenStates) {
                    return new OnnxEncoderStates(environment, hiddenStates);
                }
                throw new WhisperException("Model file is invalid. Delete and re-download.");
            }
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
        try (OnnxTensor inputIdsTensor = OnnxTensor.createTensor(environment, inputIds)) {
            Map<String, OnnxTensor> inputs = new LinkedHashMap<>();
            inputs.put(decoderInputIdsName, inputIdsTensor);
            inputs.put(decoderEncoderStatesName, ((OnnxEncoderStates) encoderStates).tensor());
            return new OnnxDecoderOutput(decoderSession.run(
                    inputs,
                    ((OnnxRunContext) runContext).runOptions()));
        } catch (OrtException e) {
            throw new WhisperException("Something went wrong while running the model.", e);
        }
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
        try (OnnxTensor inputIdsTensor = OnnxTensor.createTensor(environment, inputIds)) {
            Map<String, OnnxTensorLike> inputs = new LinkedHashMap<>();
            for (String inputName : decoderWithPastSession.getInputNames()) {
                if (inputName.equals(decoderWithPastInputIdsName)) {
                    inputs.put(inputName, inputIdsTensor);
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

    private static final class OnnxEncoderStates implements EncoderStates {
        private final OrtEnvironment environment;
        private final float[][][] hiddenStates;
        private OnnxTensor tensor;

        private OnnxEncoderStates(OrtEnvironment environment, float[][][] hiddenStates) {
            this.environment = environment;
            this.hiddenStates = hiddenStates;
        }

        private OnnxTensor tensor() throws OrtException {
            if (tensor == null) {
                tensor = OnnxTensor.createTensor(environment, hiddenStates);
            }
            return tensor;
        }

        @Override
        public void close() {
            if (tensor != null) {
                tensor.close();
                tensor = null;
            }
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
            float[][] sequence = logitsSequence();
            return sequence[sequence.length - 1];
        }

        @Override
        public float[] logitsAt(int position) throws WhisperException {
            float[][] sequence = logitsSequence();
            int safe = Math.max(0, Math.min(position, sequence.length - 1));
            return sequence[safe];
        }

        private float[][] logitsSequence() throws WhisperException {
            OnnxValue value = result.get("logits").orElseGet(() -> result.get(0));
            Object raw;
            try {
                raw = value.getValue();
            } catch (OrtException e) {
                throw new WhisperException("Something went wrong while running the model.", e);
            }
            if (raw instanceof float[][][] logits && logits.length > 0 && logits[0].length > 0) {
                return logits[0];
            }
            throw new WhisperException("Model file is invalid. Delete and re-download.");
        }

        @Override
        public void close() {
            result.close();
        }
    }
}
