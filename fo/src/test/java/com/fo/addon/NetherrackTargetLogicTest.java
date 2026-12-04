package com.fo.addon;

import com.fo.addon.utils.NetherrackTargetLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetherrackTargetLogicTest {

    @Test
    void Y范围含40和100() {
        assertTrue(NetherrackTargetLogic.isYInRange(40));
        assertTrue(NetherrackTargetLogic.isYInRange(70));
        assertTrue(NetherrackTargetLogic.isYInRange(100));
        assertFalse(NetherrackTargetLogic.isYInRange(39));
        assertFalse(NetherrackTargetLogic.isYInRange(101));
    }

    @Test
    void 只认合法下界岩() {
        assertTrue(NetherrackTargetLogic.isLegalTarget(true, 40, false, false));
        assertTrue(NetherrackTargetLogic.isLegalTarget(true, 100, false, false));
        assertFalse(NetherrackTargetLogic.isLegalTarget(false, 70, false, false));
        assertFalse(NetherrackTargetLogic.isLegalTarget(true, 70, true, false));
        assertFalse(NetherrackTargetLogic.isLegalTarget(true, 70, false, true));
        assertFalse(NetherrackTargetLogic.isLegalTarget(true, 39, false, false));
        assertFalse(NetherrackTargetLogic.isLegalTarget(true, 101, false, false));
    }

    @Test
    void 四百分比边界() {
        // 1000 耐久：剩 40 = 4.00% 不触发；剩 39 = 3.90% 触发
        assertFalse(NetherrackTargetLogic.isLowDurability(1000, 960));
        assertTrue(NetherrackTargetLogic.isLowDurability(1000, 961));
        // 2500 耐久：剩 100 = 4.00% 不触发；剩 99 触发
        assertFalse(NetherrackTargetLogic.isLowDurability(2500, 2400));
        assertTrue(NetherrackTargetLogic.isLowDurability(2500, 2401));
        // 不可损坏不触发
        assertFalse(NetherrackTargetLogic.isLowDurability(0, 0));
    }

    @Test
    void 剩余耐久与满耐久() {
        assertEquals(40, NetherrackTargetLogic.remainingDurability(100, 60));
        assertEquals(0, NetherrackTargetLogic.remainingDurability(100, 120));
        assertTrue(NetherrackTargetLogic.isFullyRepaired(0));
        assertFalse(NetherrackTargetLogic.isFullyRepaired(1));
    }
}
