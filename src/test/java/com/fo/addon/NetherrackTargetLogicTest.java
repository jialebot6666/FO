package com.fo.addon;

import com.fo.addon.utils.NetherrackTargetLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetherrackTargetLogicTest {

    @Test
    void Y只限制最低6() {
        assertTrue(NetherrackTargetLogic.isYInRange(6));
        assertTrue(NetherrackTargetLogic.isYInRange(70));
        assertTrue(NetherrackTargetLogic.isYInRange(256));
        assertFalse(NetherrackTargetLogic.isYInRange(5));
        assertFalse(NetherrackTargetLogic.isYInRange(0));
    }

    @Test
    void 只认合法下界岩() {
        assertTrue(NetherrackTargetLogic.isLegalTarget(true, 6, false, false));
        assertTrue(NetherrackTargetLogic.isLegalTarget(true, 100, false, false));
        assertFalse(NetherrackTargetLogic.isLegalTarget(false, 70, false, false));
        assertFalse(NetherrackTargetLogic.isLegalTarget(true, 70, true, false));
        assertFalse(NetherrackTargetLogic.isLegalTarget(true, 70, false, true));
        assertFalse(NetherrackTargetLogic.isLegalTarget(true, 5, false, false));
    }

    @Test
    void 湖边一格缓冲() {
        assertFalse(NetherrackTargetLogic.isLegalTarget(true, 70, false, false, true));
        assertTrue(NetherrackTargetLogic.isLegalTarget(true, 70, false, false, false));
        assertFalse(NetherrackTargetLogic.isLegalTarget(true, 70, true, false, false));
        assertFalse(NetherrackTargetLogic.isLegalTarget(true, 70, false, true, false));
    }

    @Test
    void 二百点耐久阈值边界() {
        // 1000 耐久：剩 200 = 不触发；剩 199 = 触发
        assertFalse(NetherrackTargetLogic.isLowDurability(1000, 800, 200));
        assertTrue(NetherrackTargetLogic.isLowDurability(1000, 801, 200));
        // 2500 耐久：剩 200 不触发；剩 199 触发
        assertFalse(NetherrackTargetLogic.isLowDurability(2500, 2300, 200));
        assertTrue(NetherrackTargetLogic.isLowDurability(2500, 2301, 200));
        // 不可损坏不触发
        assertFalse(NetherrackTargetLogic.isLowDurability(0, 0, 200));
    }

    @Test
    void 玩家脚底头与脚下方块都保护() {
        assertTrue(NetherrackTargetLogic.isProtectedPlayerOffset(0, -1, 0));
        assertTrue(NetherrackTargetLogic.isProtectedPlayerOffset(0, 0, 0));
        assertTrue(NetherrackTargetLogic.isProtectedPlayerOffset(0, 1, 0));
        assertFalse(NetherrackTargetLogic.isProtectedPlayerOffset(0, 2, 0));
        assertFalse(NetherrackTargetLogic.isProtectedPlayerOffset(0, -2, 0));
        assertFalse(NetherrackTargetLogic.isProtectedPlayerOffset(1, -1, 0));
        assertFalse(NetherrackTargetLogic.isProtectedPlayerOffset(0, -1, 1));
    }

    @Test
    void 修镐超时边界照残骸模式() {
        assertFalse(NetherrackTargetLogic.isRepairTimedOut(1200));
        assertTrue(NetherrackTargetLogic.isRepairTimedOut(1201));
        assertTrue(NetherrackTargetLogic.isRepairTimedOut(5000));
    }

    @Test
    void 启动只允许脚所在Y等于6() {
        assertTrue(NetherrackTargetLogic.isStartYAllowed(6));
        assertFalse(NetherrackTargetLogic.isStartYAllowed(5));
        assertFalse(NetherrackTargetLogic.isStartYAllowed(7));
    }

    @Test
    void 少于一组不算满组() {
        assertFalse(NetherrackTargetLogic.isFullGroup(63, 64));
        assertTrue(NetherrackTargetLogic.isFullGroup(64, 64));
        assertTrue(NetherrackTargetLogic.isFullGroup(65, 64));
        assertFalse(NetherrackTargetLogic.isFullGroup(0, 0));
    }

    @Test
    void 核爆破坏按间隔节流() {
        // 默认 5 tick：第 4 tick 不允许，第 5 tick 才允许
        assertFalse(NetherrackTargetLogic.canNukeBreak(14, 10, 5));
        assertTrue(NetherrackTargetLogic.canNukeBreak(15, 10, 5));
        // 配置成 0 也按 1 tick 兜底，不能一 tick 连发
        assertFalse(NetherrackTargetLogic.canNukeBreak(10, 10, 0));
        assertTrue(NetherrackTargetLogic.canNukeBreak(11, 10, 0));
    }

    @Test
    void 核爆连发上限边界() {
        assertTrue(NetherrackTargetLogic.canContinueNukeBurst(0, 30));
        assertTrue(NetherrackTargetLogic.canContinueNukeBurst(29, 30));
        assertFalse(NetherrackTargetLogic.canContinueNukeBurst(30, 30));
        assertFalse(NetherrackTargetLogic.canContinueNukeBurst(1, 1));
        // 上限配置为 0 时按 1 兜底，至少允许一块
        assertTrue(NetherrackTargetLogic.canContinueNukeBurst(0, 0));
        assertFalse(NetherrackTargetLogic.canContinueNukeBurst(1, 0));
    }

    @Test
    void 剩余耐久与满耐久() {
        assertEquals(40, NetherrackTargetLogic.remainingDurability(100, 60));
        assertEquals(0, NetherrackTargetLogic.remainingDurability(100, 120));
        assertTrue(NetherrackTargetLogic.isFullyRepaired(0));
        assertFalse(NetherrackTargetLogic.isFullyRepaired(1));
    }
}
