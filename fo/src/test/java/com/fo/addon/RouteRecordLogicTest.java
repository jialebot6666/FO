package com.fo.addon;

import com.fo.addon.utils.FlightRoutePoint;
import com.fo.addon.utils.RouteRecordLogic;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 航线录制压缩：切点条件、停留刻数、自动分段开关。 */
class RouteRecordLogicTest {

    private static RouteRecordLogic.Tick tick(double x, double z, float yaw, boolean forward) {
        return new RouteRecordLogic.Tick(x, 0, z, yaw, 0, forward, false, false, false);
    }

    @Test
    void 第一个采样立刻成为航点() {
        RouteRecordLogic logic = new RouteRecordLogic();
        logic.accept(tick(0, 0, 0, true));
        assertEquals(1, logic.pointCount());
    }

    @Test
    void 原地不动且朝向不变不切点() {
        RouteRecordLogic logic = new RouteRecordLogic();
        for (int i = 0; i < 30; i++) {
            logic.accept(tick(0, 0, 0, true));
        }
        assertEquals(1, logic.pointCount());
    }

    @Test
    void 位移超过四格切新点() {
        RouteRecordLogic logic = new RouteRecordLogic();
        logic.accept(tick(0, 0, 0, true));
        logic.accept(tick(1, 0, 0, true));
        logic.accept(tick(2, 0, 0, true));
        logic.accept(tick(5, 0, 0, true));
        assertEquals(2, logic.pointCount());
    }

    @Test
    void 转向超过二十度切新点() {
        RouteRecordLogic logic = new RouteRecordLogic();
        logic.accept(tick(0, 0, 0, true));
        logic.accept(tick(0, 0, 10, true));
        logic.accept(tick(0, 0, 25, true));
        assertEquals(2, logic.pointCount());
    }

    @Test
    void 关掉自动分段后只看位移() {
        RouteRecordLogic logic = new RouteRecordLogic();
        logic.setAutoSegment(false);
        logic.accept(tick(0, 0, 0, true));
        logic.accept(tick(0, 0, 30, true));
        logic.accept(tick(0, 0, 60, false));
        assertEquals(1, logic.pointCount());
    }

    @Test
    void 按键状态变化切新点() {
        RouteRecordLogic logic = new RouteRecordLogic();
        logic.accept(tick(0, 0, 0, true));
        logic.accept(tick(0.01, 0, 0, true));
        logic.accept(tick(0.02, 0, 0, false));
        assertEquals(2, logic.pointCount());
    }

    @Test
    void 两个切点之间至少隔两刻() {
        RouteRecordLogic logic = new RouteRecordLogic();
        logic.accept(tick(0, 0, 0, true));
        logic.accept(tick(10, 0, 0, true)); // 这一刻不切，间隔不足
        logic.accept(tick(20, 0, 0, true));
        assertEquals(2, logic.pointCount());
    }

    @Test
    void 停顿刻数按连续不动算并夹在下限() {
        RouteRecordLogic logic = new RouteRecordLogic();
        logic.accept(tick(0, 0, 0, true));
        logic.accept(tick(0.01, 0, 0, true));
        logic.accept(tick(0.01, 0, 0, true));
        List<FlightRoutePoint> points = logic.finish();
        assertEquals(1, points.size());
        assertEquals(RouteRecordLogic.MIN_HOLD, points.get(0).holdTicks);
    }

    @Test
    void 停顿刻数不会超过上限() {
        RouteRecordLogic logic = new RouteRecordLogic();
        logic.accept(tick(0, 0, 0, true));
        for (int i = 0; i < 100; i++) {
            logic.accept(tick(0, 0, 0, true));
        }
        List<FlightRoutePoint> points = logic.finish();
        assertEquals(1, points.size());
        assertEquals(RouteRecordLogic.MAX_HOLD, points.get(0).holdTicks);
    }

    @Test
    void 航点带上采样里的偏航俯仰与烟花标记() {
        RouteRecordLogic logic = new RouteRecordLogic();
        logic.accept(new RouteRecordLogic.Tick(1.5, 2.5, 3.5, 45, -10, true, false, false, true));
        List<FlightRoutePoint> points = logic.finish();
        assertEquals(1.5, points.get(0).x, 0.0001);
        assertEquals(2.5, points.get(0).y, 0.0001);
        assertEquals(3.5, points.get(0).z, 0.0001);
        assertEquals(45.0f, points.get(0).yaw, 0.001);
        assertEquals(-10.0f, points.get(0).pitch, 0.001);
        assertTrue(points.get(0).firework);
    }

    @Test
    void 航点数量有上限() {
        RouteRecordLogic logic = new RouteRecordLogic();
        for (int i = 0; i < RouteRecordLogic.MAX_POINTS * 3; i++) {
            logic.accept(tick(i * 10, 0, 0, true));
        }
        assertTrue(logic.pointCount() <= RouteRecordLogic.MAX_POINTS);
    }

    @Test
    void 清空后重新开始() {
        RouteRecordLogic logic = new RouteRecordLogic();
        logic.accept(tick(0, 0, 0, true));
        logic.accept(tick(10, 0, 0, true));
        logic.clear();
        assertEquals(0, logic.pointCount());
        logic.accept(tick(0, 0, 0, true));
        assertEquals(1, logic.pointCount());
    }
}
