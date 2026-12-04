package com.fo.addon;

import com.fo.addon.utils.PickaxeModeLogic;
import com.fo.addon.utils.PickaxeModeLogic.Mode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PickaxeModeLogicTest {

    @Test
    void onlyMultiModeNeedsPickaxeBox() {
        assertFalse(PickaxeModeLogic.requiresPickaxeBox(Mode.NORMAL));
        assertTrue(PickaxeModeLogic.requiresPickaxeBox(Mode.MULTI));
    }

    @Test
    void normalModeStopsOnLowDurability() {
        assertTrue(PickaxeModeLogic.shouldStopForLowDurability(Mode.NORMAL, true));
        assertFalse(PickaxeModeLogic.shouldStopForLowDurability(Mode.NORMAL, false));
    }

    @Test
    void multiModeNeverStopsForLowDurability() {
        assertFalse(PickaxeModeLogic.shouldStopForLowDurability(Mode.MULTI, true));
        assertFalse(PickaxeModeLogic.shouldStopForLowDurability(Mode.MULTI, false));
    }

    @Test
    void modeLabelsAreChinese() {
        assertEquals("普通模式", Mode.NORMAL.toString());
        assertEquals("多镐模式", Mode.MULTI.toString());
    }
}
