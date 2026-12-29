package com.fo.addon;

import com.fo.addon.utils.AutoRepairLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FO 自动修复 纯逻辑（{@link AutoRepairLogic}）的单元测试。 */
class AutoRepairLogicTest {

    // ---------- isRepairable ----------

    @Test
    void 带经验修补且掉耐久才可修() {
        assertTrue(AutoRepairLogic.isRepairable(432, 10, true));
        assertTrue(AutoRepairLogic.isRepairable(2031, 1, true));
    }

    @Test
    void 满耐久的不修() {
        assertFalse(AutoRepairLogic.isRepairable(432, 0, true));
        assertFalse(AutoRepairLogic.isRepairable(1, 0, true));
    }

    @Test
    void 没有经验修补的不修() {
        assertFalse(AutoRepairLogic.isRepairable(432, 10, false));
        assertFalse(AutoRepairLogic.isRepairable(432, 431, false));
    }

    @Test
    void 没有耐久条的物品不修() {
        // 附魔书 / 方块这类 maxDamage 为 0
        assertFalse(AutoRepairLogic.isRepairable(0, 0, true));
        assertFalse(AutoRepairLogic.isRepairable(0, 10, true));
        assertFalse(AutoRepairLogic.isRepairable(-1, 5, true));
    }

    // ---------- isCandidate ----------

    @Test
    void 取货条件只要带经验修补且有耐久条_满耐久也拿() {
        assertTrue(AutoRepairLogic.isCandidate(432, true));
        assertTrue(AutoRepairLogic.isCandidate(2031, true));
        assertTrue(AutoRepairLogic.isCandidate(1, true));
    }

    @Test
    void 取货条件没有经验修补或没有耐久条都不拿() {
        assertFalse(AutoRepairLogic.isCandidate(432, false));
        assertFalse(AutoRepairLogic.isCandidate(0, true));
        assertFalse(AutoRepairLogic.isCandidate(-1, true));
    }

    // ---------- remainingPercent ----------

    @Test
    void 剩余耐久百分比基础值() {
        assertEquals(100.0, AutoRepairLogic.remainingPercent(100, 0), 1e-9);
        assertEquals(50.0, AutoRepairLogic.remainingPercent(100, 50), 1e-9);
        assertEquals(0.0, AutoRepairLogic.remainingPercent(100, 100), 1e-9);
        assertEquals(90.0 + 20.0 / 432.0, AutoRepairLogic.remainingPercent(432, 43), 1e-9);
    }

    @Test
    void 剩余耐久百分比边界与越界() {
        assertEquals(0.0, AutoRepairLogic.remainingPercent(0, 0), 1e-9);
        assertEquals(0.0, AutoRepairLogic.remainingPercent(-5, 3), 1e-9);
        assertEquals(0.0, AutoRepairLogic.remainingPercent(100, 150), 1e-9);
        assertEquals(100.0, AutoRepairLogic.remainingPercent(100, -3), 1e-9);
    }

    // ---------- reachedTarget ----------

    @Test
    void 目标一百必须修满() {
        assertTrue(AutoRepairLogic.reachedTarget(432, 0, 100));
        assertFalse(AutoRepairLogic.reachedTarget(432, 1, 100));
        assertFalse(AutoRepairLogic.reachedTarget(100, 2, 100));
    }

    @Test
    void 目标九十按剩余比例算且边界刚好达标() {
        assertTrue(AutoRepairLogic.reachedTarget(100, 10, 90));
        assertFalse(AutoRepairLogic.reachedTarget(100, 11, 90));
        // 432 耐久：剩 389 点 = 90.046% ≥ 90；剩 388 点 = 89.81% < 90
        assertTrue(AutoRepairLogic.reachedTarget(432, 43, 90));
        assertFalse(AutoRepairLogic.reachedTarget(432, 44, 90));
    }

    @Test
    void 目标五十边界() {
        assertTrue(AutoRepairLogic.reachedTarget(100, 50, 50));
        assertFalse(AutoRepairLogic.reachedTarget(100, 51, 50));
    }

    @Test
    void 已经满耐久或不可损坏都算达标() {
        assertTrue(AutoRepairLogic.reachedTarget(432, 0, 99));
        assertTrue(AutoRepairLogic.reachedTarget(0, 5, 100));
        assertTrue(AutoRepairLogic.reachedTarget(-1, 5, 50));
    }

    // ---------- firstRepairable ----------

    @Test
    void 按槽位顺序挑第一件可修的() {
        assertEquals(1, AutoRepairLogic.firstRepairable(new boolean[]{false, true, true}));
        assertEquals(0, AutoRepairLogic.firstRepairable(new boolean[]{true, false}));
    }

    @Test
    void 没有可修的或空数组返回负一() {
        assertEquals(-1, AutoRepairLogic.firstRepairable(new boolean[]{false, false}));
        assertEquals(-1, AutoRepairLogic.firstRepairable(new boolean[0]));
        assertEquals(-1, AutoRepairLogic.firstRepairable(null));
    }
}