package com.jwhisper.ui;

import com.jwhisper.audio.AudioJob;
import com.jwhisper.export.OutputFormat;
import com.jwhisper.export.TranscriptionExporter;
import com.jwhisper.transcribe.TranscriptionResult;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Queue, results, failures and transcript edits of one desktop batch. It holds no Swing state, so it
 * can be tested directly. Not thread safe: the window confines it to the event thread.
 */
final class BatchSession {
    /** View index that stands for all files rendered together. */
    static final int COMBINED = -1;

    private final Deque<AudioJob> pending = new ArrayDeque<>();
    private final List<Item> completed = new ArrayList<>();
    private final List<Failure> failures = new ArrayList<>();
    private final Edits combined = new Edits();
    private int total;
    private int position;

    void start(List<AudioJob> jobs) {
        clear();
        pending.addAll(jobs);
        total = jobs.size();
    }

    void clear() {
        pending.clear();
        completed.clear();
        failures.clear();
        combined.clear();
        total = 0;
        position = 0;
    }

    Optional<AudioJob> next() {
        AudioJob job = pending.pollFirst();
        if (job != null) {
            position++;
        }
        return Optional.ofNullable(job);
    }

    void cancelPending() {
        pending.clear();
    }

    int total() {
        return total;
    }

    /** One-based number of the running job. */
    int position() {
        return position;
    }

    double overallProgress(double currentFraction) {
        if (total <= 1) {
            return currentFraction;
        }
        return (Math.max(0, position - 1) + Math.max(0.0, Math.min(1.0, currentFraction))) / total;
    }

    void complete(Path source, TranscriptionResult result, boolean timestampsCaptured) {
        completed.add(new Item(source, result, timestampsCaptured));
    }

    void fail(Path source, String message) {
        failures.add(new Failure(source, message));
    }

    List<Item> completed() {
        return Collections.unmodifiableList(completed);
    }

    List<Failure> failures() {
        return Collections.unmodifiableList(failures);
    }

    boolean isEmpty() {
        return completed.isEmpty();
    }

    /** The user's edited text for a view, or the exporter output when it was not edited. */
    String text(int view, OutputFormat format, boolean timestampsWanted) {
        Edits edits = edits(view);
        String edited = edits.edited.get(format);
        if (edited != null) {
            return edited;
        }
        String rendered = render(view, format, timestampsWanted);
        edits.saved.put(format, rendered);
        return rendered;
    }

    void edit(int view, OutputFormat format, String text, boolean timestampsWanted) {
        Edits edits = edits(view);
        edits.saved.computeIfAbsent(format, ignored -> render(view, format, timestampsWanted));
        edits.edited.put(format, text);
    }

    void markSaved(int view, OutputFormat format, String text) {
        edits(view).saved.put(format, text);
    }

    Optional<String> editedText(int item, OutputFormat format) {
        return Optional.ofNullable(edits(item).edited.get(format));
    }

    boolean hasUnsavedEdits() {
        return combined.dirty() || completed.stream().anyMatch(item -> item.edits.dirty());
    }

    /** Exporter output for one item, ignoring edits. Subtitles always carry timestamps when captured. */
    String render(int view, OutputFormat format, boolean timestampsWanted) {
        return export(view, format, timestampsWanted).stripTrailing();
    }

    /** The exact file content, including the exporter's trailing newlines. */
    String export(int view, OutputFormat format, boolean timestampsWanted) {
        boolean subtitles = format == OutputFormat.SRT || format == OutputFormat.VTT;
        if (isItem(view)) {
            Item item = completed.get(view);
            boolean include = item.timestampsCaptured && (subtitles || timestampsWanted);
            return TranscriptionExporter.render(item.result, format, include);
        }
        boolean include = completed.stream().allMatch(Item::timestampsCaptured) && (subtitles || timestampsWanted);
        List<TranscriptionExporter.BatchEntry> entries = completed.stream()
                .map(item -> new TranscriptionExporter.BatchEntry(item.source.getFileName().toString(), item.result))
                .toList();
        return TranscriptionExporter.renderBatch(entries, format, include);
    }

    private boolean isItem(int view) {
        return view >= 0 && view < completed.size();
    }

    private Edits edits(int view) {
        return isItem(view) ? completed.get(view).edits : combined;
    }

    static final class Item {
        private final Path source;
        private final TranscriptionResult result;
        private final boolean timestampsCaptured;
        private final Edits edits = new Edits();

        private Item(Path source, TranscriptionResult result, boolean timestampsCaptured) {
            this.source = source;
            this.result = result;
            this.timestampsCaptured = timestampsCaptured;
        }

        Path sourceFile() {
            return source;
        }

        TranscriptionResult result() {
            return result;
        }

        boolean timestampsCaptured() {
            return timestampsCaptured;
        }
    }

    record Failure(Path source, String message) {
    }

    private static final class Edits {
        private final Map<OutputFormat, String> edited = new EnumMap<>(OutputFormat.class);
        private final Map<OutputFormat, String> saved = new EnumMap<>(OutputFormat.class);

        private boolean dirty() {
            return edited.entrySet().stream()
                    .anyMatch(entry -> !Objects.equals(entry.getValue(), saved.get(entry.getKey())));
        }

        private void clear() {
            edited.clear();
            saved.clear();
        }
    }
}
