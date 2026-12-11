package com.jwhisper.whisper;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class WindowPlannerTest {
    private static final int T = 1_000;
    private static final int WINDOW = 30 * 16_000;
    private final WindowPlanner planner = new WindowPlanner(T, token -> false);

    private static long at(double seconds) {
        return T + Math.round(seconds / 0.02);
    }

    @Test
    void unfinishedTrailingSegmentIsLeftForTheNextWindow() {
        WindowPlanner.Plan plan = planner.plan(List.of(at(0), 1L, at(8), at(8), 2L), WINDOW);

        assertEquals(1, plan.pieces().size(), "the open segment must not be emitted twice");
        assertEquals(List.of(1L), plan.pieces().get(0).textTokens());
        assertEquals(8 * 16_000, plan.advanceSamples());
    }

    @Test
    void singleClosingTimestampConsumesTheWholeWindow() {
        WindowPlanner.Plan plan = planner.plan(List.of(at(0), 1L, at(8), at(9), 2L, at(11)), WINDOW);

        assertEquals(2, plan.pieces().size());
        assertEquals(9.0, plan.pieces().get(1).startSeconds(), 1e-9);
        assertEquals(11.0, plan.pieces().get(1).endSeconds(), 1e-9);
        assertEquals(WINDOW, plan.advanceSamples());
    }

    @Test
    void textWithoutTimestampPairsIsOneSegment() {
        WindowPlanner.Plan plan = planner.plan(List.of(1L, 2L), 16_000);

        assertEquals(1, plan.pieces().size());
        assertEquals(1.0, plan.pieces().get(0).endSeconds(), 1e-9);
        assertEquals(16_000, plan.advanceSamples());
    }
}
