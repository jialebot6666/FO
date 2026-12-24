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
 * 8.2p2 路线走向测试：
 * 平地/高差不超过水平长度的路只走直达 L 形，台阶集中在起点侧；
 * 高差超过水平长度时在起点附近用 3 宽折返楼梯塔，不再向远处绕行。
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
    void directClimbPutsStairsAtTheStartThenFlat() {
        // 水平 31 >= 高差 24：直达 L 形；离开起点平走 2 格后连续 24 级台阶，其余平直
        Route route = CorridorGeometry.planRoute(0, 64, 0, 30, 88, 2);
        assertNotNull(route);
        assertEquals(2, route.legs().size(), "直达路线只应有两段 L 形");
        assertNoUTurn(route.legs());
        assertStepAtMostOne(route);
        assertEquals(88, route.lastFace().footY());
        assertEquals(88, route.lastFace().standY(), "高差在起点侧爬完，终点前是平段");
        int upSteps = 0;
        for (Face face : route.faces()) {
            if (face.footY() > face.standY()) {
                upSteps++;
            }
        }
        assertEquals(24, upSteps, "全部 24 级台阶都必须是连续上台阶");
        // 前两面平直（离开上一段），之后紧接台阶
        assertEquals(route.faces().get(0).footY(), route.faces().get(0).standY());
        assertEquals(route.faces().get(1).footY(), route.faces().get(1).standY());
        assertTrue(route.faces().get(2).footY() > route.faces().get(2).standY());
    }

    @Test
    void steepClimbUsesSwitchbackTowerAtTheStart() {
        // 水平 7 < 高差 24：起点附近 3 宽折返楼梯塔，不再拉 24 格水平长绕行
        Route route = CorridorGeometry.planRoute(0, 64, 0, 6, 88, 2);
        assertNotNull(route);
        assertStepAtMostOne(route);
        assertEquals(88, route.lastFace().footY());
        assertTrue(route.lastFace().hasVaultOnRight(6, 2), "塔后宝库仍在右列");
        assertEquals(route.lastFace().footY(), route.lastFace().standY(), "塔把高差吃完，最后一面是平段");
        assertTrue(route.legs().size() >= 5, "应有起点平走 + 两段梯段 + 折返平台 + 尾巴");
        assertHasParallelOppositeFlights(route.legs());
    }

    @Test
    void verticalOnlyRouteUsesSwitchbackTowerInsteadOfLongLoop() {
        Route route = CorridorGeometry.planRoute(10, 64, 10, 10, 96, 10);
        assertNotNull(route);
        assertStepAtMostOne(route);
        assertEquals(96, route.lastFace().footY());
        assertTrue(route.lastFace().hasVaultOnRight(10, 10));
        assertHasParallelOppositeFlights(route.legs());
    }

    @Test
    void deepDescentUsesTowerAndEndsAtTargetHeight() {
        Route route = CorridorGeometry.planRoute(0, 120, 0, 8, 70, 3);
        assertNotNull(route);
        assertStepAtMostOne(route);
        assertEquals(70, route.lastFace().footY());
        assertTrue(route.lastFace().hasVaultOnRight(8, 3));
        assertHasParallelOppositeFlights(route.legs());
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

    /** 楼梯塔必须包含两条平行的 3 宽梯段：同轴、反向、横向错开 4 格（中间 1 格墙）。 */
    private void assertHasParallelOppositeFlights(List<Leg> legs) {
        boolean found = false;
        for (Leg a : legs) {
            for (Leg b : legs) {
                if (a == b) continue;
                if (a.axis() == b.axis() && a.dir() == -b.dir()
                    && Math.abs(a.fixed() - b.fixed()) == 4) {
                    found = true;
                }
            }
        }
        assertTrue(found, "必须有两条 3 宽平行梯段 + 4 格折返平台");
    }
}
