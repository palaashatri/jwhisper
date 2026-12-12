package com.jwhisper.ui;

import com.jwhisper.audio.AudioJob;
import com.jwhisper.export.OutputFormat;
import com.jwhisper.transcribe.TranscriptionResult;
import com.jwhisper.transcribe.TranscriptionSegment;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BatchSessionTest {
    private final BatchSession session = new BatchSession();

    @Test
    void aFailedFileDoesNotDropTheRestOfTheQueue() {
        session.start(List.of(job("a.wav"), job("b.wav"), job("c.wav")));

        session.complete(session.next().orElseThrow().file(), result("one"), false);
        session.fail(session.next().orElseThrow().file(), "bad file");

        assertEquals("c.wav", session.next().orElseThrow().file().toString());
        assertEquals(1, session.failures().size());
        assertEquals(1, session.completed().size());
        assertEquals(2.5 / 3, session.overallProgress(0.5), 1e-9);
    }

    @Test
    void editsAreKeptPerViewAndTrackedUntilSaved() {
        session.start(List.of(job("a.wav"), job("b.wav")));
        session.complete(Path.of("a.wav"), result("one"), false);
        session.complete(Path.of("b.wav"), result("two"), false);
        assertEquals("one", session.text(0, OutputFormat.TXT, false));

        session.edit(0, OutputFormat.TXT, "ONE", false);

        assertEquals("ONE", session.text(0, OutputFormat.TXT, false));
        assertEquals("two", session.text(1, OutputFormat.TXT, false));
        assertTrue(session.text(BatchSession.COMBINED, OutputFormat.TXT, false).contains("=== b.wav ==="));
        assertTrue(session.hasUnsavedEdits());
        session.markSaved(0, OutputFormat.TXT, "ONE");
        assertFalse(session.hasUnsavedEdits());
    }

    private static AudioJob job(String name) {
        return new AudioJob(Path.of(name), null);
    }

    private static TranscriptionResult result(String text) {
        return new TranscriptionResult(text, "en", "transcribe",
                List.of(new TranscriptionSegment(0, 0, 1, text, -0.1, 0.0)), "tiny.en", "CPU", null);
    }
}
