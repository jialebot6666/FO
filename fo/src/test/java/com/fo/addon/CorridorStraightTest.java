package com.fo.addon;

import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorGeometry.Face;
import com.fo.addon.vault.CorridorGeometry.Leg;
import com.fo.addon.vault.CorridorGeometry.Route;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 路线走向测试：尽量走直线、可 90° 拐弯，不允许 180° 掉头、蛇形折返和螺旋。
 * 段数上限 4、拐弯上限 3。
 */
public class CorridorStraightTest {

    @Test
    void shortFlatRouteIsOneOrTwoLegs() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 20, 64, 5);
        assertNotNull(route);
        assertTrue(route.legs().size() <= 2, "平地直线最多一个 90° 弯");
        assertNoUTurn(route.legs());
    }

    @Test
    void longClimbStaysOnTwoLongStraights() {
        // 水平只有 6 格、高差 24 格：以前会每 4 格折一次绕成螺旋
        Route route = CorridorGeometry.planRoute(0, 64, 0, 6, 88, 2);
        assertNotNull(route);
        assertTrue(route.legs().size() <= 4, "最多 4 段，不是每 4 格折一次");
        assertNoUTurn(route.legs());
        assertStepAtMostOne(route);
        assertEquals(24, route.lastFace().footY() - route.faces().get(0).standY());
    }

    @Test
    void climbUsesLongStraightsNotSpiral() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 4, 94, 0);
        assertNotNull(route);
        assertTrue(route.legs().size() <= 4);
        // 爬升必须集中在长度 >= 8 的长直段上，不能每 4 格折一次
        int climbOnLongLegs = 0;
        for (Leg leg : route.legs()) {
            if (leg.length() >= 8) {
                climbOnLongLegs += Math.abs(leg.endFootY() - leg.footY());
            }
        }
        assertTrue(climbOnLongLegs >= 20, "主要爬升应该在长直道上，实际 " + climbOnLongLegs);
    }

    @Test
    void verticalOnlyRouteIsFlatU() {
        Route route = CorridorGeometry.planRoute(10, 64, 10, 10, 96, 10);
        assertNotNull(route);
        assertTrue(route.legs().size() <= 4, "同点垂差也只用 4 段扁 U，不是绕圈");
        assertNoUTurn(route.legs());
        assertStepAtMostOne(route);
        assertEquals(32, route.lastFace().footY() - route.faces().get(0).standY());
    }

    @Test
    void deepDescentAlsoStaysStraight() {
        Route route = CorridorGeometry.planRoute(0, 120, 0, 8, 70, 3);
        assertNotNull(route);
        assertTrue(route.legs().size() <= 4);
        assertNoUTurn(route.legs());
        assertStepAtMostOne(route);
        assertEquals(70, route.lastFace().footY());
    }

    @Test
    void everyLegAdvancesOnItsAxis() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 30, 90, 7);
        assertNotNull(route);
        for (Leg leg : route.legs()) {
            assertTrue(leg.length() > 0, "不允许零长度段");
            assertEquals(leg.axis() == CorridorGeometry.Axis.X ? Math.abs(leg.to() - leg.from()) : 0,
                leg.axis() == CorridorGeometry.Axis.X ? leg.length() : 0);
        }
    }

    @Test
    void routeStillPutsVaultOnRightForManyShapes() {
        int[][] cases = {
            {0, 64, 0, 10, 64, 5},
            {0, 64, 0, 12, 70, 5},
            {3, 80, -4, -20, 60, 9},
            {0, 64, 0, 0, 90, 0},
            {0, 64, 0, 2, 100, 2},
            {5, 70, 5, 5, 40, 5},
        };
        for (int[] c : cases) {
            Route route = CorridorGeometry.planRoute(c[0], c[1], c[2], c[3], c[4], c[5]);
            assertNotNull(route, "路线不该为空");
            Face last = route.lastFace();
            assertTrue(last != null && last.hasVaultOnRight(c[3], c[5]),
                "宝库必须落在右列：" + java.util.Arrays.toString(c));
            assertNoUTurn(route.legs());
            assertStepAtMostOne(route);
        }
    }

    private void assertStepAtMostOne(Route route) {
        List<Face> faces = route.faces();
        for (Face face : faces) {
            assertTrue(Math.abs(face.footY() - face.standY()) <= 1, "每面最多升降 1 格");
        }
        for (int i = 1; i < faces.size(); i++) {
            assertTrue(Math.abs(faces.get(i).footY() - faces.get(i - 1).footY()) <= 1,
                "相邻两面高度不能跳变");
        }
    }

    /** 相邻两段不能在同一条中心线上反着走（那就是 180° 掉头）。 */
    private void assertNoUTurn(List<Leg> legs) {
        for (int i = 1; i < legs.size(); i++) {
            Leg prev = legs.get(i - 1);
            Leg next = legs.get(i);
            boolean uturn = prev.axis() == next.axis()
                && prev.fixed() == next.fixed()
                && prev.dir() == -next.dir();
            assertTrue(!uturn, "第 " + i + " 段是 180° 掉头");
        }
    }
}