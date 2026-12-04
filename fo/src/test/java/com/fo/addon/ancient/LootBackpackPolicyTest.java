package com.fo.addon.ancient;

import com.fo.addon.ancient.core.LootBackpackPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 开箱满包三态。 */
class LootBackpackPolicyTest {

    @Test
    void appleAndSpaceMeansTake() {
        assertEquals(LootBackpackPolicy.Outcome.TAKEN,
            LootBackpackPolicy.decide(true, true));
    }

    @Test
    void appleWithoutSpaceMeansAscend() {
        assertEquals(LootBackpackPolicy.Outcome.NO_SPACE,
            LootBackpackPolicy.decide(true, false));
    }

    @Test
    void noAppleMeansDoneEvenWhenFull() {
        assertEquals(LootBackpackPolicy.Outcome.EMPTY,
            LootBackpackPolicy.decide(false, false));
    }

    @Test
    void autoReturnSwitchControlsAscend() {
        assertTrue(LootBackpackPolicy.shouldAscendAndPack(true));
        assertFalse(LootBackpackPolicy.shouldAscendAndPack(false));
    }
}
