package com.fo.addon.ancient;

import com.fo.addon.ancient.core.ChestTimeBudgetLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 单箱作业超时。 */
class ChestTimeBudgetLogicTest {

    @Test
    void eightMinutesBoundary() {
        int limit = 8 * 20 * 60;
        assertFalse(ChestTimeBudgetLogic.expired(limit, 8));
        assertTrue(ChestTimeBudgetLogic.expired(limit + 1, 8));
    }

    @Test
    void zeroDisables() {
        assertFalse(ChestTimeBudgetLogic.expired(Integer.MAX_VALUE, 0));
        assertFalse(ChestTimeBudgetLogic.expired(Integer.MAX_VALUE, -1));
    }

    @Test
    void shorterBudgetWorksToo() {
        assertFalse(ChestTimeBudgetLogic.expired(599, 1));
        assertTrue(ChestTimeBudgetLogic.expired(1201, 1));
    }
}
