package com.fo.addon;

import com.fo.addon.utils.Pitch40FlightLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FO Pitch40 修复版 · 纯逻辑。 */
class Pitch40FlightLogicTest {

    // ---- 抬头/低头滞回 ----

    @Test
    void stopsClimbingAtUpperBound() {
        assertFalse(Pitch40FlightLogic.nextClimbing(300, 240, 300, true));
        assertFalse(Pitch40FlightLogic.nextClimbing(305, 240, 300, true));
    }

    @Test
    void startsClimbingAtLowerBound() {
        assertTrue(Pitch40FlightLogic.nextClimbing(240, 240, 300, false));
        assertTrue(Pitch40FlightLogic.nextClimbing(200, 240, 300, false));
    }

    @Test
    void keepsPreviousStateInMiddle() {
        assertTrue(Pitch40FlightLogic.nextClimbing(270, 240, 300, true));
        assertFalse(Pitch40FlightLogic.nextClimbing(270, 240, 300, false));
    }

    // ---- 边界数学 ----

    @Test
    void upperSitsFiveBelowPlayer() {
        assertEquals(295.0, Pitch40FlightLogic.upperFor(300), 1e-9);
        assertEquals(-5.0, Pitch40FlightLogic.upperFor(0), 1e-9);
    }

    @Test
    void upperIsClampedToWorldHeight() {
        assertEquals(Pitch40FlightLogic.MAX_UPPER, Pitch40FlightLogic.upperFor(400), 1e-9);
        assertEquals(Pitch40FlightLogic.MIN_UPPER, Pitch40FlightLogic.upperFor(-200), 1e-9);
    }

    @Test
    void gapNeverGoesBelowFortyOne() {
        assertEquals(41.0, Pitch40FlightLogic.gapOf(40), 1e-9);
        assertEquals(41.0, Pitch40FlightLogic.gapOf(10), 1e-9);
        assertEquals(60.0, Pitch40FlightLogic.gapOf(60), 1e-9);
        assertEquals(200.0, Pitch40FlightLogic.gapOf(999), 1e-9);
    }

    @Test
    void lowerFollowsUpperAndGap() {
        double upper = Pitch40FlightLogic.upperFor(300);
        assertEquals(235.0, Pitch40FlightLogic.lowerFor(upper, 60), 1e-9);
        // 间距填 0 也按 41 算，保证"离下界 40 格"的启动校验能过
        assertEquals(upper - 41.0, Pitch40FlightLogic.lowerFor(upper, 0), 1e-9);
    }

    @Test
    void nearUpperWindow() {
        assertTrue(Pitch40FlightLogic.nearUpper(295, 295));
        assertTrue(Pitch40FlightLogic.nearUpper(290, 295));
        assertFalse(Pitch40FlightLogic.nearUpper(289.9, 295));
    }

    // ---- 补烟花 ----

    @Test
    void boostsWhenClimbingAndFallingSlowly() {
        assertTrue(Pitch40FlightLogic.shouldBoost(true, 280, 295, -0.06, -0.05, 0));
    }

    @Test
    void doesNotBoostWhileCoolingDown() {
        assertFalse(Pitch40FlightLogic.shouldBoost(true, 280, 295, -0.5, -0.05, 3));
    }

    @Test
    void doesNotBoostWhenDiving() {
        assertFalse(Pitch40FlightLogic.shouldBoost(false, 280, 295, -0.5, -0.05, 0));
    }

    @Test
    void doesNotBoostAboveUpperBound() {
        assertFalse(Pitch40FlightLogic.shouldBoost(true, 296, 295, -0.5, -0.05, 0));
    }

    @Test
    void thresholdIsStrict() {
        assertFalse(Pitch40FlightLogic.shouldBoost(true, 280, 295, -0.05, -0.05, 0));
        assertTrue(Pitch40FlightLogic.shouldBoost(true, 280, 295, -0.0501, -0.05, 0));
    }

    // ---- 掉界兜底 ----

    @Test
    void resetsWhenFarBelowLowerBound() {
        assertTrue(Pitch40FlightLogic.shouldResetFallback(225, 235));
        assertFalse(Pitch40FlightLogic.shouldResetFallback(226, 235));
    }

    // ---- 重连闸门 ----

    @Test
    void resumesOnlyWhenAllGatesPass() {
        assertTrue(Pitch40FlightLogic.mayResume(true, true, false, false, false, true, true));
        assertFalse(Pitch40FlightLogic.mayResume(false, true, false, false, false, true, true));
        assertFalse(Pitch40FlightLogic.mayResume(true, false, false, false, false, true, true));
        assertFalse(Pitch40FlightLogic.mayResume(true, true, true, false, false, true, true));
        assertFalse(Pitch40FlightLogic.mayResume(true, true, false, true, false, true, true));
        assertFalse(Pitch40FlightLogic.mayResume(true, true, false, false, true, true, true));
        assertFalse(Pitch40FlightLogic.mayResume(true, true, false, false, false, false, true));
        assertFalse(Pitch40FlightLogic.mayResume(true, true, false, false, false, true, false));
    }

    // ---- 顶点判定 ----

    @Test
    void apexNeedsThreeFlatTicks() {
        Pitch40FlightLogic.ApexTracker tracker = new Pitch40FlightLogic.ApexTracker();

        // 贴近上界开始跟踪
        assertFalse(tracker.tick(true, 290, 295, 3));
        assertTrue(tracker.tracking());

        // 还在往上爬：不判到顶
        assertFalse(tracker.tick(true, 292, 295, 3));
        assertFalse(tracker.tick(true, 294, 295, 3));

        // 第一、二刻持平不算
        assertFalse(tracker.tick(true, 294, 295, 3));
        assertFalse(tracker.tick(true, 294, 295, 3));

        // 第三刻持平 → 到顶
        assertTrue(tracker.tick(true, 294, 295, 3));
        assertFalse(tracker.tracking());
    }

    @Test
    void apexIgnoresMidBandStall() {
        Pitch40FlightLogic.ApexTracker tracker = new Pitch40FlightLogic.ApexTracker();
        // 离上界还差很远，就算一直不动也不认到顶，避免把高度带往下带
        for (int i = 0; i < 10; i++) {
            assertFalse(tracker.tick(true, 250, 295, 3));
        }
        assertFalse(tracker.tracking());
    }

    @Test
    void apexRestartsWhenStateLeavesClimb() {
        Pitch40FlightLogic.ApexTracker tracker = new Pitch40FlightLogic.ApexTracker();
        tracker.tick(true, 292, 295, 3);
        assertTrue(tracker.tracking());

        // 转俯冲：跟踪器清零
        assertFalse(tracker.tick(false, 290, 295, 3));
        assertFalse(tracker.tracking());

        // 重新抬头，要重新数三刻
        assertFalse(tracker.tick(true, 290, 295, 3));
        assertFalse(tracker.tick(true, 291, 295, 3));
        assertFalse(tracker.tick(true, 291, 295, 3));
        assertFalse(tracker.tick(true, 291, 295, 3));
        assertTrue(tracker.tick(true, 291, 295, 3));
    }

    @Test
    void fireworkBoostRestartsApexCountdown() {
        Pitch40FlightLogic.ApexTracker tracker = new Pitch40FlightLogic.ApexTracker();
        tracker.tick(true, 290, 295, 3);
        tracker.tick(true, 290, 295, 3);
        tracker.tick(true, 290, 295, 3);

        // 补一发烟花之后又创新高，计数清零
        assertFalse(tracker.tick(true, 296, 295, 3));
        assertFalse(tracker.tick(true, 296, 295, 3));
        assertFalse(tracker.tick(true, 296, 295, 3));
        assertTrue(tracker.tick(true, 296, 295, 3));
    }
}