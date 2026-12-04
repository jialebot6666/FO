package com.fo.addon;

import com.fo.addon.utils.WaypointFollowLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 航点跟随：朝向换算、限速转向、到点判定、卡住判定。 */
class WaypointFollowLogicTest {

    private static final float EPS = 0.01f;

    @Test
    void 正南偏航为零() {
        assertEquals(0.0f, WaypointFollowLogic.yawTo(0, 1), EPS);
    }

    @Test
    void 正北偏航为一百八十度() {
        assertEquals(180.0f, Math.abs(WaypointFollowLogic.yawTo(0, -1)), EPS);
    }

    @Test
    void 正东偏航为负九十度() {
        assertEquals(-90.0f, WaypointFollowLogic.yawTo(1, 0), EPS);
    }

    @Test
    void 正西偏航为九十度() {
        assertEquals(90.0f, WaypointFollowLogic.yawTo(-1, 0), EPS);
    }

    @Test
    void 角度归一化落在半开区间() {
        assertEquals(0.0f, WaypointFollowLogic.wrapDegrees(360.0f), EPS);
        assertEquals(-179.0f, WaypointFollowLogic.wrapDegrees(181.0f), EPS);
        assertEquals(179.0f, WaypointFollowLogic.wrapDegrees(-181.0f), EPS);
    }

    @Test
    void 转向每刻不超过限速() {
        assertEquals(15.0f, WaypointFollowLogic.stepYaw(0.0f, 90.0f, 15.0f), EPS);
        assertEquals(-15.0f, WaypointFollowLogic.stepYaw(0.0f, -90.0f, 15.0f), EPS);
    }

    @Test
    void 转向会走最短一侧跨过正负一百八十度() {
        // 从 179 度转向 -179 度，应该 +2 度，而不是 -358 度
        assertEquals(-179.0f, WaypointFollowLogic.stepYaw(179.0f, -179.0f, 15.0f), EPS);
    }

    @Test
    void 已经对准就不动() {
        assertEquals(30.0f, WaypointFollowLogic.stepYaw(30.0f, 30.0f, 15.0f), EPS);
    }

    @Test
    void 到点判定按三维距离算容差() {
        assertTrue(WaypointFollowLogic.reached(0.0, 0.0, 0.39, 0.4));
        assertFalse(WaypointFollowLogic.reached(0.0, 0.0, 0.41, 0.4));
        // 三个方向各 0.3 格，合成 0.52 格，超出 0.4
        assertFalse(WaypointFollowLogic.reached(0.3, 0.3, 0.3, 0.4));
    }

    @Test
    void 容差为零时只有完全重合才算到达() {
        assertTrue(WaypointFollowLogic.reached(0.0, 0.0, 0.0, 0.0));
        assertFalse(WaypointFollowLogic.reached(0.01, 0.0, 0.0, 0.0));
    }

    @Test
    void 卡住判定看连续刻数() {
        assertFalse(WaypointFollowLogic.stuck(39, 40));
        assertTrue(WaypointFollowLogic.stuck(40, 40));
        assertTrue(WaypointFollowLogic.stuck(41, 40));
    }

    @Test
    void 卡住判定上限为零时永不触发() {
        assertFalse(WaypointFollowLogic.stuck(1000, 0));
    }

    @Test
    void 位移小于阈值算没动() {
        assertTrue(WaypointFollowLogic.barelyMoved(0.009, 0.01));
        assertFalse(WaypointFollowLogic.barelyMoved(0.02, 0.01));
    }
}
