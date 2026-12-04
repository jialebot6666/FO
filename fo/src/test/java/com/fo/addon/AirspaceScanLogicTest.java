package com.fo.addon;

import com.fo.addon.utils.AirspaceScanLogic;
import com.fo.addon.utils.FlightRoutePoint;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 空域扫描统计：层统计、最开阔层、安全距离、危险航段。 */
class AirspaceScanLogicTest {

    @Test
    void 层数组长度按上下界算() {
        assertEquals(51, AirspaceScanLogic.layers(-55, -5).length);
        assertEquals(0, AirspaceScanLogic.layers(-5, -55).length);
    }

    @Test
    void 最开阔层返回空气最多的那一层() {
        int[] air = {1, 5, 9, 3};
        assertEquals(-53, AirspaceScanLogic.bestLayer(air, -55));
    }

    @Test
    void 全空数组时最开阔层退回下界() {
        assertEquals(-55, AirspaceScanLogic.bestLayer(new int[0], -55));
        assertEquals(-55, AirspaceScanLogic.bestLayer(null, -55));
    }

    @Test
    void 可用空域是各层之和() {
        assertEquals(18, AirspaceScanLogic.openVolume(new int[]{1, 5, 9, 3}));
        assertEquals(0, AirspaceScanLogic.openVolume(null));
    }

    @Test
    void 安全距离按严格小于判定() {
        assertTrue(AirspaceScanLogic.withinSafeDistance(0, 0, 0, 9, 0, 0, 10));
        assertFalse(AirspaceScanLogic.withinSafeDistance(0, 0, 0, 10, 0, 0, 10));
        assertFalse(AirspaceScanLogic.withinSafeDistance(0, 0, 0, 11, 0, 0, 10));
    }

    @Test
    void 垂直方向也算安全距离() {
        assertFalse(AirspaceScanLogic.withinSafeDistance(0, -25, 0, 0, -51, 0, 10));
        assertTrue(AirspaceScanLogic.withinSafeDistance(0, -25, 0, 0, -30, 0, 10));
    }

    @Test
    void 连续危险点算一段() {
        List<FlightRoutePoint> points = new ArrayList<>();
        points.add(new FlightRoutePoint(0, 0, 0, 0, 0, 3, false));
        points.add(new FlightRoutePoint(5, 0, 0, 0, 0, 3, false));
        points.add(new FlightRoutePoint(50, 0, 0, 0, 0, 3, false));
        points.add(new FlightRoutePoint(100, 0, 0, 0, 0, 3, false));

        List<double[]> hazards = new ArrayList<>();
        hazards.add(new double[]{1, 0, 0});
        hazards.add(new double[]{101, 0, 0});

        assertEquals(2, AirspaceScanLogic.countDangerSegments(points, hazards, 10));
    }

    @Test
    void 没有危险源时零段() {
        List<FlightRoutePoint> points = new ArrayList<>();
        points.add(new FlightRoutePoint(0, 0, 0, 0, 0, 3, false));
        assertEquals(0, AirspaceScanLogic.countDangerSegments(points, new ArrayList<>(), 10));
        assertEquals(0, AirspaceScanLogic.countDangerSegments(points, null, 10));
    }

    @Test
    void 最近危险源距离() {
        List<double[]> hazards = new ArrayList<>();
        hazards.add(new double[]{0, 0, 0});
        hazards.add(new double[]{10, 0, 0});
        assertEquals(3.0, AirspaceScanLogic.nearestHazardDistance(3, 0, 0, hazards), 0.0001);
        assertEquals(Double.MAX_VALUE, AirspaceScanLogic.nearestHazardDistance(3, 0, 0, null), 0.0001);
    }
}
