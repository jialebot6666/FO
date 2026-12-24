package com.fo.addon;

import com.fo.addon.utils.MinecartAimLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 自动上矿车的瞄准、距离、尝试判定。 */
class MinecartAimLogicTest {

    private static final float EPS = 0.01f;

    @Test
    void 朝正南的yaw是零() {
        assertEquals(0f, MinecartAimLogic.yawTo(0, 0, 0, 5), EPS);
    }

    @Test
    void 朝正西的yaw是九十() {
        assertEquals(90f, MinecartAimLogic.yawTo(0, 0, -5, 0), EPS);
    }

    @Test
    void 朝正东的yaw是负九十() {
        assertEquals(-90f, MinecartAimLogic.yawTo(0, 0, 5, 0), EPS);
    }

    @Test
    void 朝正北的yaw是正负一百八() {
        assertEquals(180f, Math.abs(MinecartAimLogic.yawTo(0, 0, 0, -5)), EPS);
    }

    @Test
    void 抬头pitch是负九十() {
        assertEquals(-90f, MinecartAimLogic.pitchTo(0, 0, 0, 0, 5, 0), EPS);
    }

    @Test
    void 低头pitch是正九十() {
        assertEquals(90f, MinecartAimLogic.pitchTo(0, 0, 0, 0, -5, 0), EPS);
    }

    @Test
    void 平视pitch是零() {
        assertEquals(0f, MinecartAimLogic.pitchTo(0, 0, 0, 5, 0, 0), EPS);
    }

    @Test
    void 方向向量按mc约定() {
        double[] south = MinecartAimLogic.direction(0f, 0f);
        assertEquals(0.0, south[0], 0.001);
        assertEquals(0.0, south[1], 0.001);
        assertEquals(1.0, south[2], 0.001);

        double[] west = MinecartAimLogic.direction(90f, 0f);
        assertEquals(-1.0, west[0], 0.001);
        assertEquals(0.0, west[1], 0.001);

        double[] down = MinecartAimLogic.direction(0f, 90f);
        assertEquals(-1.0, down[1], 0.001);
    }

    @Test
    void 点在碰撞箱内距离为零() {
        assertEquals(0.0, MinecartAimLogic.distanceToBox(0, 0, 0, -1, -1, -1, 1, 1, 1), 0.001);
    }

    @Test
    void 点在箱顶正上方距离等于高度差() {
        assertEquals(1.0, MinecartAimLogic.distanceToBox(0, 2, 0, -1, -1, -1, 1, 1, 1), 0.001);
    }

    @Test
    void 斜角距离按三轴平方和() {
        assertEquals(Math.sqrt(3.0),
            MinecartAimLogic.distanceToBox(2, 2, 2, -1, -1, -1, 1, 1, 1), 0.001);
    }

    @Test
    void 在车上时不再尝试() {
        assertFalse(MinecartAimLogic.canAttempt(true, true, true, true, true, true));
    }

    @Test
    void 没找到车或超范围不尝试() {
        assertFalse(MinecartAimLogic.canAttempt(false, false, true, true, true, true));
        assertFalse(MinecartAimLogic.canAttempt(false, true, false, true, true, true));
    }

    @Test
    void 冷却没到不尝试() {
        assertFalse(MinecartAimLogic.canAttempt(false, true, true, true, true, false));
    }

    @Test
    void 要求站定时没站定不尝试() {
        assertFalse(MinecartAimLogic.canAttempt(false, true, true, false, true, true));
    }

    @Test
    void 不要求站定时移动中也尝试() {
        assertTrue(MinecartAimLogic.canAttempt(false, true, true, false, false, true));
    }

    @Test
    void 全部满足才尝试() {
        assertTrue(MinecartAimLogic.canAttempt(false, true, true, true, true, true));
    }
}
