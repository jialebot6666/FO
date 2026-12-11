package com.fo.addon;

import com.fo.addon.modules.FONetherrackCollector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 下界岩采集的安全点 Y 下限：安全点本身 >= 6，不再按 y-2 计算。 */
class NetherrackSafeSpotTest {

    @Test
    void 下界安全点Y不低于6() {
        assertTrue(FONetherrackCollector.isSafeSpotCandidate(6, 6, true));
        assertTrue(FONetherrackCollector.isSafeSpotCandidate(7, 6, true));
        assertTrue(FONetherrackCollector.isSafeSpotCandidate(8, 6, true));
        assertFalse(FONetherrackCollector.isSafeSpotCandidate(5, 6, true));
        assertFalse(FONetherrackCollector.isSafeSpotCandidate(6, 6, false));
    }
}
