package com.fo.addon;

import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorGeometry.Axis;
import com.fo.addon.vault.CorridorGeometry.Face;
import com.fo.addon.vault.CorridorGeometry.Route;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 宝库连廊几何测试：3 宽右列、L 形、台阶、任意高差折返。 */
public class CorridorGeometryTest {

    @Test
    void rightCenterPutsVaultInRightColumn() {
        assertEquals(4, CorridorGeometry.rightCenter(Axis.X, 1, 5));
        assertEquals(6, CorridorGeometry.rightCenter(Axis.X, -1, 5));
        assertEquals(11, CorridorGeometry.rightCenter(Axis.Z, 1, 10));
        assertEquals(9, CorridorGeometry.rightCenter(Axis.Z, -1, 10));
    }

    @Test
    void lastFaceHasVaultOnRight() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 10, 64, 5);
        assertNotNull(route);
        Face last = route.lastFace();
        assertEquals(10, last.plane());
        assertEquals(4, last.center());
        assertTrue(last.hasVaultOnRight(10, 5), "宝库必须在右列");
        assertEquals(3, last.columns().length);
        assertEquals(3, last.columns()[0]);
        assertEquals(5, last.columns()[2]);
    }

    @Test
    void routeIsLShapeAndLengthMatches() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 10, 64, 5);
        assertNotNull(route);
        assertEquals(2, route.legs().size());
        assertEquals(14, route.length());
        assertEquals(Axis.X, route.legs().get(1).axis());
        // 第一段只负责把横向对到 z=4，长度 4
        assertEquals(4, route.legs().get(0).length());
    }

    @Test
    void stairsClimbOneBlockPerFace() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 12, 70, 5);
        assertNotNull(route);
        // 水平 16 格、高差 6，允许
        assertEquals(70, route.lastFace().footY());
        int prev = 64;
        for (Face face : route.faces()) {
            assertTrue(Math.abs(face.footY() - prev) <= 1, "一级只能抬 1 格");
            prev = face.footY();
        }
    }

    @Test
    void highDifferenceGetsRampInsteadOfNull() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 10, 81, 5);
        assertNotNull(route, "17 格高差必须用折返坡，不再拒绝");
        assertEquals(81, route.lastFace().footY());
        assertOneStepPerFace(route);
        assertTrue(route.lastFace().hasVaultOnRight(10, 5), "折返后宝库仍必须在右列");
    }

    @Test
    void shortHorizontalGetsRampInsteadOfNull() {
        // 水平只有 4 格，却要抬 6 格：必须靠折返补长度
        Route route = CorridorGeometry.planRoute(0, 64, 0, 2, 70, 2);
        assertNotNull(route, "坡度不够必须凑折返，不再拒绝");
        assertEquals(70, route.lastFace().footY());
        assertOneStepPerFace(route);
        assertTrue(route.lastFace().hasVaultOnRight(2, 2), "折返后宝库仍必须在右列");
    }

    @Test
    void height100AlsoWorks() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 10, 164, 5);
        assertNotNull(route, "100 格高差也不能拒绝");
        assertEquals(164, route.lastFace().footY());
        assertOneStepPerFace(route);
        assertTrue(route.lastFace().hasVaultOnRight(10, 5));
    }

    @Test
    void allFourDirectionsPutVaultOnRight() {
        int[][] ends = {
            {10, 5},   // +X
            {-10, 5},  // -X
            {5, 10},   // +Z
            {5, -10}   // -Z
        };
        for (int[] end : ends) {
            Route route = CorridorGeometry.planRoute(0, 64, 0, end[0], 70, end[1]);
            assertNotNull(route, "方向 " + end[0] + "," + end[1]);
            assertOneStepPerFace(route);
            assertTrue(route.lastFace().hasVaultOnRight(end[0], end[1]),
                "方向 " + end[0] + "," + end[1] + " 宝库必须在右列");
        }
    }

    @Test
    void rampLegsAreRightAnglesAndDoNotBacktrack() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 10, 164, 5);
        assertNotNull(route);
        for (int i = 1; i < route.legs().size(); i++) {
            var prev = route.legs().get(i - 1);
            var cur = route.legs().get(i);
            assertTrue(prev.axis() != cur.axis(), "相邻两段必须是 90 度转弯");
            assertFalse(prev.axis() == cur.axis() && prev.fixed() == cur.fixed()
                && prev.dir() == -cur.dir(), "不允许沿同一条中心线原路折返");
        }
        for (int i = 1; i < route.faces().size(); i++) {
            Face prev = route.faces().get(i - 1);
            Face cur = route.faces().get(i);
            int[] stand = CorridorGeometry.standPos(cur);
            int prevX = prev.axis() == Axis.X ? prev.plane() : prev.center();
            int prevZ = prev.axis() == Axis.X ? prev.center() : prev.plane();
            assertEquals(prevX, stand[0], "相邻面 X 必须连续，不能跳格");
            assertEquals(prevZ, stand[2], "相邻面 Z 必须连续，不能跳格");
        }
    }

    private static void assertOneStepPerFace(Route route) {
        int prev = route.startY();
        for (Face face : route.faces()) {
            assertTrue(Math.abs(face.footY() - prev) <= 1, "一级只能升降 1 格");
            prev = face.footY();
        }
        assertEquals(route.lastFace().footY(), route.faces().get(route.faces().size() - 1).footY());
    }

    @Test
    void sameXZVerticalGetsLoopInsteadOfNull() {
        Route route = CorridorGeometry.planRoute(10, 64, 5, 10, 94, 5);
        assertNotNull(route, "同一 XZ 的 30 格垂差也不能拒绝");
        assertEquals(94, route.lastFace().footY());
        assertTrue(route.lastFace().hasVaultOnRight(10, 5), "回环最后一面仍要把宝库放右列");
        assertOneStepPerFace(route);
    }

    @Test
    void zeroRouteWhenAlreadyAtVault() {
        Route route = CorridorGeometry.planRoute(10, 64, 5, 10, 64, 5);
        assertNotNull(route);
        assertEquals(0, route.length());
    }

    @Test
    void upStepStandIsOneBelowFootAndNeedsHeadroom() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 10, 70, 5);
        assertNotNull(route);
        Face last = route.lastFace();
        assertEquals(70, last.footY());
        assertEquals(69, last.standY());
        assertEquals(6, CorridorGeometry.stepHeadroomBlocks(last).size());
        Face flat = CorridorGeometry.planRoute(0, 64, 0, 10, 64, 5).lastFace();
        assertEquals(flat.footY(), flat.standY());
        assertEquals(0, CorridorGeometry.stepHeadroomBlocks(flat).size());
    }

    @Test
    void faceBlocksAreThreeWideTwoHigh() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 10, 64, 5);
        assertNotNull(route);
        Face last = route.lastFace();
        List<int[]> blocks = CorridorGeometry.faceBlocks(last);
        assertEquals(6, blocks.size());
        for (int[] b : blocks) {
            assertEquals(10, b[0]);
            assertTrue(b[2] >= 3 && b[2] <= 5);
            assertTrue(b[1] == 64 || b[1] == 65);
        }
        assertEquals(3, CorridorGeometry.floorBlocks(last).size());
    }
}
