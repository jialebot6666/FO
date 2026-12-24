package com.fo.addon;

import com.fo.addon.utils.HighlightFadeLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HighlightFadeLogicTest {

    private static final double EPS = 1e-4;

    @Test
    void defaultFadeSeconds() {
        assertEquals(0.4, HighlightFadeLogic.DEFAULT_FADE_SECONDS, 1e-9);
    }

    @Test
    void zeroDurationSnapsImmediately() {
        assertEquals(1f, HighlightFadeLogic.step(0f, true, 0.016, 0.0), EPS);
        assertEquals(0f, HighlightFadeLogic.step(1f, false, 0.016, 0.0), EPS);
        assertEquals(1f, HighlightFadeLogic.step(0f, true, 0.016, -1.0), EPS);
    }

    @Test
    void fadeInStepsLinearlyAndClampsAtOne() {
        assertEquals(0.25f, HighlightFadeLogic.step(0f, true, 0.1, 0.4), EPS);
        assertEquals(0.5f, HighlightFadeLogic.step(0.25f, true, 0.1, 0.4), EPS);
        assertEquals(1.0f, HighlightFadeLogic.step(0.9f, true, 1.0, 0.4), EPS);
        assertEquals(1.0f, HighlightFadeLogic.step(1.0f, true, 0.1, 0.4), EPS);
    }

    @Test
    void fadeOutStepsLinearlyAndClampsAtZero() {
        assertEquals(0.5f, HighlightFadeLogic.step(1.0f, false, 0.2, 0.4), EPS);
        assertEquals(0.25f, HighlightFadeLogic.step(0.5f, false, 0.1, 0.4), EPS);
        assertEquals(0.0f, HighlightFadeLogic.step(0.1f, false, 0.5, 0.4), EPS);
        assertEquals(0.0f, HighlightFadeLogic.step(0.0f, false, 0.1, 0.4), EPS);
    }

    @Test
    void negativeDeltaDoesNotMoveProgress() {
        assertEquals(0.5f, HighlightFadeLogic.step(0.5f, true, -1.0, 0.4), EPS);
        assertEquals(0.5f, HighlightFadeLogic.step(0.5f, false, -1.0, 0.4), EPS);
    }

    @Test
    void smoothstepAndAlpha() {
        assertEquals(0f, HighlightFadeLogic.smoothstep(-1f), EPS);
        assertEquals(0f, HighlightFadeLogic.smoothstep(0f), EPS);
        assertEquals(0.5f, HighlightFadeLogic.smoothstep(0.5f), EPS);
        assertEquals(1f, HighlightFadeLogic.smoothstep(1f), EPS);

        assertEquals(0, HighlightFadeLogic.alpha(150, 0f));
        assertEquals(75, HighlightFadeLogic.alpha(150, 0.5f));
        assertEquals(150, HighlightFadeLogic.alpha(150, 1f));
        assertEquals(255, HighlightFadeLogic.alpha(300, 1f));
        assertEquals(0, HighlightFadeLogic.alpha(-20, 1f));
    }

    @Test
    void shouldRemoveOnlyWhenInactiveAndFadedOut() {
        assertTrue(HighlightFadeLogic.shouldRemove(0f, false));
        assertFalse(HighlightFadeLogic.shouldRemove(0.01f, false));
        assertFalse(HighlightFadeLogic.shouldRemove(0f, true));
        assertFalse(HighlightFadeLogic.shouldRemove(1f, true));
    }
}