package com.jwhisper.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModelCatalogTest {
    @Test
    void catalogIncludesRequiredWhisperFilesForEveryModel() {
        assertFalse(ModelCatalog.availableModels().isEmpty());
        for (ModelDescriptor descriptor : ModelCatalog.availableModels()) {
            assertTrue(hasFile(descriptor, descriptor.encoderPath()), descriptor.id());
            assertTrue(descriptor.mergedDecoderPath().isPresent()
                    || hasFile(descriptor, "onnx/decoder_model.onnx")
                    && hasFile(descriptor, "onnx/decoder_with_past_model.onnx"), descriptor.id() + " has no cached decoder");
            assertTrue(hasFile(descriptor, "tokenizer.json"));
            assertTrue(hasFile(descriptor, "generation_config.json"));
            assertTrue(hasFile(descriptor, "preprocessor_config.json"));
        }
    }

    @Test
    void everyCatalogFileHasASizeAndSha256() {
        for (ModelDescriptor descriptor : ModelCatalog.availableModels()) {
            for (ModelFile file : descriptor.files()) {
                String name = descriptor.id() + "/" + file.relativePath();
                assertTrue(file.expectedBytes() > 0, name);
                assertTrue(file.hasSha256() && file.sha256().matches("[0-9a-f]{64}"), name);
            }
        }
    }

    @Test
    void largeModelListsItsExternalWeights() {
        ModelDescriptor large = ModelCatalog.find("large-v3").orElseThrow();
        assertTrue(hasFile(large, "onnx/encoder_model.onnx_data"));
        assertTrue(hasFile(large, "onnx/decoder_model_merged.onnx_data"));
    }

    @Test
    void baseEnglishModelIsAvailableForTheDefaultUiChoice() {
        assertTrue(ModelCatalog.find("base.en").isPresent());
        assertTrue(ModelCatalog.find("base.en").orElseThrow().isEnglishOnly());
        assertFalse(ModelCatalog.find("base.en").orElseThrow().isMultilingual());
        assertTrue(ModelCatalog.find("large-v3-turbo").orElseThrow().isMultilingual());
        assertTrue(ModelCatalog.find("tiny.en-int8").orElseThrow().isEnglishOnly());
        assertTrue(ModelCatalog.find("large-v3-turbo-q4").orElseThrow().isMultilingual());
        assertEquals("268 MB", ModelCatalog.find("tiny.en").orElseThrow().formattedSize());
        assertEquals("3.9 GB", ModelCatalog.find("large-v3-turbo").orElseThrow().formattedSize());
    }

    private boolean hasFile(ModelDescriptor descriptor, String path) {
        return descriptor.files().stream().anyMatch(file -> file.relativePath().equals(path));
    }
}
