package com.fo.addon.ancient;

import com.fo.addon.ancient.core.LandingSpotLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 补给落点判定。 */
class LandingSpotLogicTest {

    private static final double FAR = 256.0;
    private static final double NEAR = 16.0;

    @Test
    void cleanColumnPasses() {
        assertEquals(LandingSpotLogic.Verdict.OK,
            LandingSpotLogic.check(true, true, true, true, false, FAR));
    }

    @Test
    void unloadedChunkRejectedFirst() {
        assertEquals(LandingSpotLogic.Verdict.UNLOADED,
            LandingSpotLogic.check(false, true, true, true, false, FAR));
    }

    @Test
    void fluidRejected() {
        assertEquals(LandingSpotLogic.Verdict.FLUID,
            LandingSpotLogic.check(true, true, true, true, true, FAR));
    }

    @Test
    void floatingRejected() {
        assertEquals(LandingSpotLogic.Verdict.FLOATING,
            LandingSpotLogic.check(true, false, true, true, false, FAR));
    }

    @Test
    void blockedFeetOrHeadRejected() {
        assertEquals(LandingSpotLogic.Verdict.FLOATING,
            LandingSpotLogic.check(true, true, false, true, false, FAR));
        assertEquals(LandingSpotLogic.Verdict.FLOATING,
            LandingSpotLogic.check(true, true, true, false, false, FAR));
    }

    @Test
    void tooCloseToShaftRejected() {
        assertEquals(LandingSpotLogic.Verdict.TOO_CLOSE,
            LandingSpotLogic.check(true, true, true, true, false, NEAR));
        assertEquals(LandingSpotLogic.Verdict.OK,
            LandingSpotLogic.check(true, true, true, true, false,
                LandingSpotLogic.MIN_SHAFT_DISTANCE_SQ));
    }

    @Test
    void firstUsableSkipsRejected() {
        LandingSpotLogic.Verdict[] all = {
            LandingSpotLogic.Verdict.FLUID,
            LandingSpotLogic.Verdict.TOO_CLOSE,
            LandingSpotLogic.Verdict.OK,
            LandingSpotLogic.Verdict.OK
        };
        assertEquals(2, LandingSpotLogic.firstUsable(all));
    }

    @Test
    void firstUsableReturnsMinusOneWhenAllRejected() {
        LandingSpotLogic.Verdict[] all = {
            LandingSpotLogic.Verdict.UNLOADED,
            LandingSpotLogic.Verdict.FLUID
        };
        assertEquals(-1, LandingSpotLogic.firstUsable(all));
        assertEquals(-1, LandingSpotLogic.firstUsable(null));
    }
}
