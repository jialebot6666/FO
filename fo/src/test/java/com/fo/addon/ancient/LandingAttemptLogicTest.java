package com.fo.addon.ancient;

import com.fo.addon.ancient.core.LandingAttemptLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 落点偏移计数。 */
class LandingAttemptLogicTest {

    @Test
    void insideToleranceResets() {
        assertEquals(0, LandingAttemptLogic.onTouchdown(2, 0.8));
        assertEquals(0, LandingAttemptLogic.onTouchdown(2, 0.1));
    }

    @Test
    void outsideToleranceIncrements() {
        assertEquals(1, LandingAttemptLogic.onTouchdown(0, 0.81));
        assertEquals(2, LandingAttemptLogic.onTouchdown(1, 3.0));
    }

    @Test
    void threeFailuresBlacklist() {
        int f = 0;
        f = LandingAttemptLogic.onTouchdown(f, 2.0);
        assertFalse(LandingAttemptLogic.shouldBlacklist(f));
        f = LandingAttemptLogic.onTouchdown(f, 2.0);
        assertFalse(LandingAttemptLogic.shouldBlacklist(f));
        f = LandingAttemptLogic.onTouchdown(f, 2.0);
        assertTrue(LandingAttemptLogic.shouldBlacklist(f));
    }

    @Test
    void successBetweenFailuresResets() {
        int f = LandingAttemptLogic.onTouchdown(2, 2.0);
        assertEquals(3, f);
        f = LandingAttemptLogic.onTouchdown(f, 0.0);
        assertEquals(0, f);
        assertFalse(LandingAttemptLogic.shouldBlacklist(f));
    }

    @Test
    void negativeCounterTreatedAsZero() {
        assertEquals(1, LandingAttemptLogic.onTouchdown(-5, 1.0));
    }
}
