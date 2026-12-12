package com.jwhisper.model;

import com.jwhisper.deps.DependencyAgent;
import com.jwhisper.platform.PlatformAgent;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModelManagerAgentTest {
    @TempDir
    Path tempDir;

    private final Map<String, byte[]> served = new LinkedHashMap<>();
    private final List<String> rangeHeaders = new ArrayList<>();
    private final AtomicBoolean honorRange = new AtomicBoolean(true);
    private final AtomicInteger validatorCalls = new AtomicInteger();
    private HttpServer server;
    private ModelManagerAgent manager;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/files/", this::handle);
        server.start();
        manager = new ModelManagerAgent(
                tempDir.resolve("models"),
                new DependencyAgent(new PlatformAgent()),
                (descriptor, root) -> validatorCalls.incrementAndGet(),
                (descriptor, file) -> URI.create(
                        "http://127.0.0.1:" + server.getAddress().getPort() + "/files/" + file.relativePath())
        );
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void downloadsVerifiesAndInstallsModel() throws Exception {
        ModelDescriptor descriptor = descriptor("config.json", "config-data", "onnx/encoder_model.onnx", "encoder");
        serve("config.json", "config-data");
        serve("onnx/encoder_model.onnx", "encoder");

        manager.downloadModel(descriptor, (fraction, message) -> {
        });

        Path root = manager.modelRoot(descriptor);
        assertEquals("config-data", Files.readString(root.resolve("config.json")));
        assertEquals("encoder", Files.readString(root.resolve("onnx/encoder_model.onnx")));
        assertTrue(manager.isInstalled(descriptor));
        assertEquals(descriptor.id(), manager.defaultModelId().orElseThrow());
        assertTrue(Files.readString(root.getParent().resolve("models.json")).contains(descriptor.id()));
        assertEquals(1, validatorCalls.get());
    }

    @Test
    void resumesPartialDownloadWithRangeRequest() throws Exception {
        ModelDescriptor descriptor = descriptor("onnx/decoder_model.onnx", "0123456789");
        serve("onnx/decoder_model.onnx", "0123456789");
        Path root = manager.modelRoot(descriptor);
        Files.createDirectories(root.resolve("onnx"));
        Files.writeString(root.resolve("onnx/decoder_model.onnx.download"), "0123");

        manager.downloadModel(descriptor, (fraction, message) -> {
        });

        assertEquals("0123456789", Files.readString(root.resolve("onnx/decoder_model.onnx")));
        assertEquals(List.of("bytes=4-"), rangeHeaders);
        assertFalse(Files.exists(root.resolve("onnx/decoder_model.onnx.download")));
    }

    @Test
    void restartsDownloadWhenServerIgnoresRange() throws Exception {
        honorRange.set(false);
        ModelDescriptor descriptor = descriptor("onnx/decoder_model.onnx", "0123456789");
        serve("onnx/decoder_model.onnx", "0123456789");
        Path root = manager.modelRoot(descriptor);
        Files.createDirectories(root.resolve("onnx"));
        Files.writeString(root.resolve("onnx/decoder_model.onnx.download"), "0123");

        manager.downloadModel(descriptor, (fraction, message) -> {
        });

        assertEquals("0123456789", Files.readString(root.resolve("onnx/decoder_model.onnx")));
        assertEquals(List.of("bytes=4-"), rangeHeaders);
    }

    @Test
    void rejectsCorruptedDownloadAndRemovesPartialFile() throws Exception {
        ModelDescriptor descriptor = descriptor("onnx/encoder_model.onnx", "expected-bytes");
        serve("onnx/encoder_model.onnx", "corrupt-bytes!");
        Path root = manager.modelRoot(descriptor);

        IOException error = assertThrows(IOException.class, () ->
                manager.downloadModel(descriptor, (fraction, message) -> {
                }));

        assertTrue(error.getMessage().contains("integrity"), error.getMessage());
        assertFalse(Files.exists(root.resolve("onnx/encoder_model.onnx")));
        assertFalse(Files.exists(root.resolve("onnx/encoder_model.onnx.download")));
        assertFalse(manager.isInstalled(descriptor));
        assertEquals(0, validatorCalls.get());
    }

    @Test
    void deleteModelRemovesFilesAndStoreEntry() throws Exception {
        ModelDescriptor descriptor = descriptor("config.json", "config-data");
        serve("config.json", "config-data");
        manager.downloadModel(descriptor, (fraction, message) -> {
        });
        assertTrue(manager.isInstalled(descriptor));

        manager.deleteModel(descriptor);

        assertFalse(Files.exists(manager.modelRoot(descriptor)));
        assertFalse(manager.isInstalled(descriptor));
        assertTrue(manager.defaultModelId().isEmpty());
        assertTrue(manager.installedModels().isEmpty());
    }

    @Test
    void setDefaultModelRequiresAnInstalledModel() throws Exception {
        ModelDescriptor descriptor = descriptor("config.json", "config-data");
        assertThrows(IOException.class, () -> manager.setDefaultModel(descriptor));
    }

    @Test
    void setDefaultModelPersistsInstalledChoice() throws Exception {
        ModelDescriptor first = descriptor("config.json", "config-data");
        serve("config.json", "config-data");
        manager.downloadModel(first, (fraction, message) -> {
        });
        ModelDescriptor second = new ModelDescriptor(
                "other-model", "Other", first.repository(), first.revision(), "other", first.estimatedBytes(),
                first.files());
        manager.downloadModel(second, (fraction, message) -> {
        });

        manager.setDefaultModel(second);

        assertEquals(second.id(), manager.defaultModelId().orElseThrow());
    }

    @Test
    void retryDoesNotDownloadAlreadyCompletedFilesAgain() throws Exception {
        ModelDescriptor descriptor = descriptor("config.json", "config-data", "onnx/encoder_model.onnx", "encoder");
        serve("config.json", "config-data");
        assertThrows(IOException.class, () -> manager.downloadModel(descriptor, (fraction, message) -> {
        }));
        served.remove("config.json");
        serve("onnx/encoder_model.onnx", "encoder");

        manager.downloadModel(descriptor, (fraction, message) -> {
        });

        assertTrue(manager.isInstalled(descriptor), "config.json must not be requested a second time");
    }

    @Test
    void finishedPartialFileIsInstalledWithoutAnotherRequest() throws Exception {
        ModelDescriptor descriptor = descriptor("onnx/decoder_model.onnx", "0123456789");
        Path root = manager.modelRoot(descriptor);
        Files.createDirectories(root.resolve("onnx"));
        Files.writeString(root.resolve("onnx/decoder_model.onnx.download"), "0123456789");

        manager.downloadModel(descriptor, (fraction, message) -> {
        });

        assertEquals("0123456789", Files.readString(root.resolve("onnx/decoder_model.onnx")));
        assertTrue(rangeHeaders.isEmpty());
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath().substring("/files/".length());
        byte[] body = served.get(path);
        if (body == null) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }
        String range = exchange.getRequestHeaders().getFirst("Range");
        if (range != null) {
            rangeHeaders.add(range);
        }
        if (range != null && honorRange.get()) {
            int from = Integer.parseInt(range.replace("bytes=", "").replace("-", ""));
            byte[] remainder = java.util.Arrays.copyOfRange(body, from, body.length);
            exchange.getResponseHeaders().add(
                    "Content-Range", "bytes " + from + "-" + (body.length - 1) + "/" + body.length);
            exchange.sendResponseHeaders(206, remainder.length);
            exchange.getResponseBody().write(remainder);
        } else {
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
        exchange.close();
    }

    private void serve(String relativePath, String content) {
        served.put(relativePath, content.getBytes(StandardCharsets.UTF_8));
    }

    private ModelDescriptor descriptor(String... pathsAndContents) throws Exception {
        List<ModelFile> files = new ArrayList<>();
        long total = 0;
        for (int i = 0; i < pathsAndContents.length; i += 2) {
            byte[] content = pathsAndContents[i + 1].getBytes(StandardCharsets.UTF_8);
            total += content.length;
            files.add(new ModelFile(pathsAndContents[i], content.length, sha256(content)));
        }
        return new ModelDescriptor(
                "test-model", "Test Model", "test/whisper", "main", "test model", total, files);
    }

    private static String sha256(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }
}
