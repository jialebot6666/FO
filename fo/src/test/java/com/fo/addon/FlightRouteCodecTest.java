package com.fo.addon;

import com.fo.addon.utils.FlightLootSample;
import com.fo.addon.utils.FlightRoute;
import com.fo.addon.utils.FlightRoutePoint;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 航线文件：序列化往返、坏文件兜底、样本配对。 */
class FlightRouteCodecTest {

    private static FlightRoute sampleRoute() {
        FlightRoute route = new FlightRoute();
        route.anchorX = 100.5;
        route.anchorY = -25.0;
        route.anchorZ = -300.25;
        route.points.add(new FlightRoutePoint(101.0, -25.0, -300.0, 90.0f, 0.0f, 3, false));
        route.points.add(new FlightRoutePoint(120.0, -24.5, -300.0, 180.0f, -10.0f, 5, true));
        route.samples.add(new FlightLootSample(130, -30, -300, 130.5, -28.0, -300.5, 45.0f, 2));
        return route;
    }

    @Test
    void 序列化再解析内容一致() {
        FlightRoute route = sampleRoute();
        FlightRoute parsed = FlightRoute.fromJson(route.toJson());

        assertEquals(2, parsed.points.size());
        assertEquals(1, parsed.samples.size());
        assertEquals(100.5, parsed.anchorX, 0.001);
        assertEquals(-25.0, parsed.anchorY, 0.001);
        assertEquals(-300.25, parsed.anchorZ, 0.001);

        FlightRoutePoint first = parsed.points.get(0);
        assertEquals(101.0, first.x, 0.001);
        assertEquals(90.0f, first.yaw, 0.01);
        assertEquals(3, first.holdTicks);
        assertFalse(first.firework);

        FlightRoutePoint second = parsed.points.get(1);
        assertEquals(-10.0f, second.pitch, 0.01);
        assertEquals(5, second.holdTicks);
        assertTrue(second.firework);

        FlightLootSample sample = parsed.samples.get(0);
        assertEquals(130, sample.chestX);
        assertEquals(-30, sample.chestY);
        assertEquals(2, sample.dig);
        assertEquals(45.0f, sample.yaw, 0.01);
    }

    @Test
    void 空航线也能往返() {
        FlightRoute route = new FlightRoute();
        FlightRoute parsed = FlightRoute.fromJson(route.toJson());
        assertTrue(parsed.isEmpty());
        assertEquals(0, parsed.samples.size());
    }

    @Test
    void 不是对象就抛异常由调用方兜底() {
        assertThrows(IllegalArgumentException.class, () -> FlightRoute.fromJson("[1,2,3]"));
    }

    @Test
    void 括号不配对抛异常() {
        assertThrows(IllegalArgumentException.class, () -> FlightRoute.fromJson("{\"points\":["));
    }

    @Test
    void 缺字段按零处理不抛异常() {
        FlightRoute parsed = FlightRoute.fromJson("{\"points\":[{}],\"samples\":[{}]}");
        assertEquals(1, parsed.points.size());
        assertEquals(0.0, parsed.points.get(0).x, 0.0001);
        assertEquals(0, parsed.points.get(0).holdTicks);
        assertEquals(1, parsed.samples.size());
    }

    @Test
    void 距离计算按箱子中心() {
        FlightLootSample sample = new FlightLootSample(10, 20, 30, 10.5, 21.0, 30.5, 0f, 2);
        assertEquals(0.0, sample.distanceToChest(10.5, 20.5, 30.5), 0.0001);
        assertEquals(1.0, sample.distanceToChest(11.5, 20.5, 30.5), 0.0001);
    }

    @Test
    void 最近样本配对在范围内才返回() {
        FlightRoute route = sampleRoute();
        assertNotNull(route.nearestSample(130.5, -30.5, -300.5, 3.0));
        assertNull(route.nearestSample(200.0, -30.5, -300.5, 3.0));
    }

    @Test
    void 航点到坐标的距离() {
        FlightRoutePoint point = new FlightRoutePoint(0, 0, 0, 0, 0, 3, false);
        assertEquals(5.0, point.distanceTo(3, 4, 0), 0.0001);
    }
}
