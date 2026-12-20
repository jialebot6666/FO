package com.fo.addon;

import com.fo.addon.utils.Pitch40FlightLogic;
import com.fo.addon.utils.Pitch40FlightLogic.ClimbTracker;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FO Pitch40 修复版 · 纯逻辑（7.6p3 按 1.21.11 Meteor Pitch40 锯齿循环重写后的判据）。 */
class Pitch40FlightLogicTest {

    // ---- 边界数学 ----

    @Test
    void upperSitsFiveBelowPlayer() {
        assertEquals(295.0, Pitch40FlightLogic.upperFor(300), 1e-9);
        assertEquals(-5.0, Pitch40FlightLogic.upperFor(0), 1e-9);
    }

    @Test
    void upperIsNotClampedAtHighAltitude() {
        // jefff 不钳制：1000 格开就是上界 995，不能像 7.6p2/p3 那样被钳回 320
        assertEquals(995.0, Pitch40FlightLogic.upperFor(1000), 1e-9);
        assertEquals(4995.0, Pitch40FlightLogic.upperFor(5000), 1e-9);
        assertEquals(-205.0, Pitch40FlightLogic.upperFor(-200), 1e-9);
    }

    @Test
    void gapNeverGoesBelowFortyOne() {
        assertEquals(41.0, Pitch40FlightLogic.gapOf(40), 1e-9);
        assertEquals(41.0, Pitch40FlightLogic.gapOf(10), 1e-9);
        assertEquals(60.0, Pitch40FlightLogic.gapOf(60), 1e-9);
        assertEquals(999.0, Pitch40FlightLogic.gapOf(999), 1e-9);
        assertEquals(Pitch40FlightLogic.MAX_GAP, Pitch40FlightLogic.gapOf(5000), 1e-9);
    }

    @Test
    void lowerFollowsUpperAndGap() {
        double upper = Pitch40FlightLogic.upperFor(300);
        assertEquals(235.0, Pitch40FlightLogic.lowerFor(upper, 60), 1e-9);
        // 1000 格高开：上界 995、下界 935（跟 jefff 一致）
        assertEquals(935.0, Pitch40FlightLogic.lowerFor(Pitch40FlightLogic.upperFor(1000), 60), 1e-9);
        // 间距填 0 也按 41 算，保证“离下界 40 格”的启动校验能过
        assertEquals(upper - 41.0, Pitch40FlightLogic.lowerFor(upper, 0), 1e-9);
    }

    // ---- 补烟花（必须大幅抬头 + 每轮限量） ----

    @Test
    void boostsWhenClimbingLookingSteeplyUpAndFallingSlowly() {
        assertTrue(Pitch40FlightLogic.shouldBoost(true, true, 280, 295, -0.06, -45f, -0.05, 0, 0, 1));
    }

    @Test
    void doesNotBoostWhileCooldown() {
        assertFalse(Pitch40FlightLogic.shouldBoost(true, true, 280, 295, -0.5, -45f, -0.05, 3, 0, 2));
    }

    @Test
    void doesNotBoostWhenNotClimbing() {
        assertFalse(Pitch40FlightLogic.shouldBoost(false, true, 280, 295, -0.5, -45f, -0.05, 0, 0, 1));
    }

    @Test
    void doesNotBoostWhenNotGliding() {
        assertFalse(Pitch40FlightLogic.shouldBoost(true, false, 280, 295, -0.5, -45f, -0.05, 0, 0, 1));
    }

    @Test
    void doesNotBoostAboveUpperBound() {
        assertFalse(Pitch40FlightLogic.shouldBoost(true, true, 295, 295, -0.5, -45f, -0.05, 0, 0, 1));
    }

    @Test
    void doesNotBoostWhenNotSteeplyUp() {
        // 新版 Meteor 跌到下界后要十几刻才把头转到 -54.77°，这期间放烟花等于沿视线往下推；
        // 扫回一半（-35° 以上）再补推力方向已经不够陡了，也不补。
        assertFalse(Pitch40FlightLogic.shouldBoost(true, true, 230, 295, -0.9, 37.72f, -0.05, 0, 0, 1));
        assertFalse(Pitch40FlightLogic.shouldBoost(true, true, 230, 295, -0.9, 0f, -0.05, 0, 0, 1));
        assertFalse(Pitch40FlightLogic.shouldBoost(true, true, 230, 295, -0.9, -20f, -0.05, 0, 0, 1));
        assertFalse(Pitch40FlightLogic.shouldBoost(true, true, 230, 295, -0.9, -34.9f, -0.05, 0, 0, 1));
    }

    @Test
    void boostPitchGateIsInclusive() {
        assertTrue(Pitch40FlightLogic.shouldBoost(true, true, 230, 295, -0.9, Pitch40FlightLogic.BOOST_MAX_PITCH, -0.05, 0, 0, 1));
    }

    @Test
    void doesNotBoostAfterPerClimbCapReached() {
        // 本轮已经补过 1 发（上限 1）→ 后面仰角再陡、速度再掉也不补
        assertFalse(Pitch40FlightLogic.shouldBoost(true, true, 230, 295, -0.9, -50f, -0.05, 0, 1, 1));
        // 上限调到 2 就还能补第二发
        assertTrue(Pitch40FlightLogic.shouldBoost(true, true, 230, 295, -0.9, -50f, -0.05, 0, 1, 2));
        assertFalse(Pitch40FlightLogic.shouldBoost(true, true, 230, 295, -0.9, -50f, -0.05, 0, 2, 2));
    }

    @Test
    void thresholdIsStrict() {
        assertFalse(Pitch40FlightLogic.shouldBoost(true, true, 280, 295, -0.05, -45f, -0.05, 0, 0, 1));
        assertTrue(Pitch40FlightLogic.shouldBoost(true, true, 280, 295, -0.0501, -45f, -0.05, 0, 0, 1));
    }

    // ---- 掉界兜底 ----

    @Test
    void resetsOnlyWhenFarBelowLowerBound() {
        assertFalse(Pitch40FlightLogic.shouldResetFallback(236, 235));
        assertFalse(Pitch40FlightLogic.shouldResetFallback(205.1, 235));
        assertTrue(Pitch40FlightLogic.shouldResetFallback(205, 235));
        assertTrue(Pitch40FlightLogic.shouldResetFallback(190, 235));
    }

    // ---- 重连续飞闸门 ----

    @Test
    void resumeGateRequiresOutOfQueueSurvival() {
        assertTrue(Pitch40FlightLogic.resumeGate(true, false, false, false));
        assertFalse(Pitch40FlightLogic.resumeGate(false, false, false, false));
        assertFalse(Pitch40FlightLogic.resumeGate(true, true, false, false));
        assertFalse(Pitch40FlightLogic.resumeGate(true, false, true, false));
        assertFalse(Pitch40FlightLogic.resumeGate(true, false, false, true));
    }

    // ---- 爬升阶段跟踪 ----

    @Test
    void climbStartsOnlyAtOrBelowLower() {
        ClimbTracker t = new ClimbTracker();
        assertFalse(t.tick(240, 235));
        assertFalse(t.isClimbing());
        assertFalse(t.tick(235, 235));
        assertTrue(t.isClimbing());
        assertFalse(t.isArmed());
    }

    @Test
    void initialDipDoesNotCountAsApex() {
        // 到 lower 后俯仰角还在从 +37.72 往 -54.77 转，惯性会让高度继续掉十几格
        ClimbTracker t = new ClimbTracker();
        t.tick(235, 235);
        for (int i = 0; i < 40; i++) {
            assertFalse(t.tick(235 - i * 0.5, 235));
        }
        assertFalse(t.isArmed());
    }

    @Test
    void armsOnlyAfterRisingFromPhaseLow() {
        ClimbTracker t = new ClimbTracker();
        t.tick(235, 235);
        t.tick(230, 235);
        t.tick(228, 235); // 阶段低点
        assertEquals(228.0, t.lowY(), 1e-9);
        assertFalse(t.tick(228.4, 235));
        assertFalse(t.isArmed());
        assertFalse(t.tick(228.5, 235)); // 武装这一刻还不算到顶
        assertTrue(t.isArmed());
        assertEquals(228.5, t.maxY(), 1e-9);
    }

    @Test
    void apexNeedsThreeTicksWithoutNewHigh() {
        ClimbTracker t = new ClimbTracker();
        t.tick(235, 235);
        t.tick(230, 235);
        t.tick(231, 235); // 武装 maxY=231
        assertTrue(t.isArmed());

        // 还在往上爬：不判到顶
        assertFalse(t.tick(233, 235));
        assertFalse(t.tick(235, 235));

        // 第一、二刻持平不算
        assertFalse(t.tick(235, 235));
        assertFalse(t.tick(235, 235));

        // 第三刻持平 → 到顶
        assertTrue(t.tick(235, 235));
    }

    @Test
    void newHighResetsApexCountdown() {
        ClimbTracker t = new ClimbTracker();
        t.tick(235, 235);
        t.tick(230, 235);
        t.tick(231, 235);
        assertFalse(t.tick(231.5, 235));
        assertFalse(t.tick(231.5, 235));
        // 补一发烟花又创新高，计数清零
        assertFalse(t.tick(236, 295));
        assertFalse(t.tick(236, 295));
        assertFalse(t.tick(236, 295));
        assertTrue(t.tick(236, 295));
    }

    @Test
    void tinyJitterBelowEpsilonDoesNotCountAsNewHigh() {
        ClimbTracker t = new ClimbTracker();
        t.tick(235, 235);
        t.tick(230, 235);
        t.tick(231, 235);
        assertFalse(t.tick(231 + Pitch40FlightLogic.NEW_HIGH_EPS * 0.5, 235));
        assertFalse(t.tick(231 + Pitch40FlightLogic.NEW_HIGH_EPS * 0.5, 235));
        assertTrue(t.tick(231 + Pitch40FlightLogic.NEW_HIGH_EPS * 0.5, 235));
    }

    @Test
    void afterApexNoClimbUntilBackToLower() {
        ClimbTracker t = new ClimbTracker();
        t.tick(235, 235);
        t.tick(230, 235);
        t.tick(231, 235);
        t.tick(240, 235); // 新高
        t.tick(240, 235); // 第 1 刻没新高
        t.tick(240, 235); // 第 2 刻没新高
        assertTrue(t.tick(240, 235)); // 第 3 刻 → 到顶
        t.finishClimb();
        assertFalse(t.isClimbing());

        // 俯冲段再怎么掉也不进爬升，直到跌回下界
        assertFalse(t.tick(236, 235));
        assertFalse(t.tick(235.1, 235));
        assertFalse(t.isClimbing());
        assertFalse(t.tick(235, 235));
        assertTrue(t.isClimbing());
    }

    @Test
    void fallbackBeginClimbReArmsFromNewLow() {
        ClimbTracker t = new ClimbTracker();
        t.tick(235, 235);
        t.tick(230, 235);
        t.tick(231, 235);
        assertTrue(t.isArmed());

        // 兜底：就地在当前高度重开一轮
        t.beginClimb(200);
        assertTrue(t.isClimbing());
        assertFalse(t.isArmed());
        assertEquals(200.0, t.lowY(), 1e-9);

        // 还在往下掉：不武装、不判到顶
        for (int i = 0; i < 10; i++) {
            assertFalse(t.tick(199 - i * 0.5, 160));
        }
        assertFalse(t.isArmed());

        // 回升 0.5 格才武装
        assertFalse(t.tick(194.5, 160));
        assertFalse(t.tick(195.0, 160));
        assertTrue(t.isArmed());
    }

    @Test
    void resetClearsEverything() {
        ClimbTracker t = new ClimbTracker();
        t.tick(235, 235);
        t.tick(230, 235);
        t.tick(231, 235);
        assertTrue(t.isArmed());
        t.reset();
        assertFalse(t.isClimbing());
        assertFalse(t.isArmed());
    }
}