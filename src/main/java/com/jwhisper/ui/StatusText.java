package com.jwhisper.ui;

import com.jwhisper.transcribe.TranscriptionResult;
import com.jwhisper.transcribe.TranscriptionTimings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Wording for the status line and runtime badge. */
final class StatusText {
    private StatusText() {
    }

    static String speed(double audioSeconds, long millis) {
        double seconds = millis / 1000.0;
        String timing = String.format(Locale.ROOT, "%.1fs audio in %.2fs", audioSeconds, seconds);
        if (audioSeconds <= 0 || seconds <= 0) {
            return timing;
        }
        double ratio = audioSeconds / seconds;
        return timing + (ratio >= 1
                ? String.format(Locale.ROOT, " (%.1f× faster than real time)", ratio)
                : String.format(Locale.ROOT, " (%.1f× slower than real time)", 1 / ratio));
    }

    static String metrics(TranscriptionResult result) {
        List<String> parts = new ArrayList<>();
        TranscriptionTimings timings = result.timings();
        if (timings != null && timings.audioSeconds() > 0) {
            parts.add(speed(timings.audioSeconds(), timings.totalMillis()));
        }
        if (result.language() != null && !"und".equals(result.language())) {
            parts.add("lang: " + result.language());
        }
        if (result.provider() != null && !"unknown".equals(result.provider())) {
            parts.add(result.provider());
        }
        int segments = result.segments().size();
        parts.add(segments + (segments == 1 ? " segment" : " segments"));
        return String.join("  ·  ", parts);
    }

    static String runtimeBadge(String providerName) {
        if (providerName == null || providerName.isBlank()) {
            return "CPU · LOCAL ONNX";
        }
        String lower = providerName.trim().toLowerCase(Locale.ROOT);
        for (String provider : List.of("coreml", "cuda", "tensorrt", "rocm", "gpu")) {
            if (lower.contains(provider)) {
                String name = provider.toUpperCase(Locale.ROOT);
                if (lower.contains("unavailable")) {
                    return name + " UNAVAILABLE";
                }
                if (!"gpu".equals(provider)) {
                    return name + " · LOCAL ONNX";
                }
            }
        }
        return lower.contains("unavailable") ? "PROVIDER UNAVAILABLE" : "CPU · LOCAL ONNX";
    }
}
