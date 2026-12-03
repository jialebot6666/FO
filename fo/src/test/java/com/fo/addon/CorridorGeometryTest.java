package com.fo.addon;

import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorGeometry.Axis;
import com.fo.addon.vault.CorridorGeometry.Face;
import com.fo.addon.vault.CorridorGeometry.Route;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 宝库连廊 v6 几何测试：3 宽右列、L 形、台阶、坡度硬约束。 */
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
    void rejectsHeightOverSixteen() {
        assertNull(CorridorGeometry.planRoute(0, 64, 0, 10, 81, 5));
    }

    @Test
    void rejectsSlopeTooSteep() {
        // 水平只有 4 格，却要抬 6 格，45° 爬不上去
        assertNull(CorridorGeometry.planRoute(0, 64, 0, 2, 70, 2));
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
