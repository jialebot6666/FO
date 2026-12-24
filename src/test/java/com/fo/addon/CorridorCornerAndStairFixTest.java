package com.fo.addon;

import com.fo.addon.utils.VaultPreviewLogic;
import com.fo.addon.vault.BaritoneBuildPlan;
import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorGeometry.CornerCell;
import com.fo.addon.vault.CorridorGeometry.Face;
import com.fo.addon.vault.CorridorGeometry.Route;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 8.2p12：
 * 1) 上台阶不再生成旧站位左右两格凸起，三列只保留同层新踏面；
 * 2) 直角转弯外侧两列（空气两层 + 缺失地板）补齐，且预演/男中音/自写回退共用同一套格。
 */
public class CorridorCornerAndStairFixTest {

    @Test
    void ascendingStraightStairsHaveNoProtrudingSideBackRow() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, -1, 68, 4);
        assertNotNull(route);
        int up = 0;
        for (Face face : route.faces()) {
            if (face.footY() > face.standY()) {
                up++;
                assertTrue(CorridorGeometry.backRowBlocks(face).isEmpty(), "上台阶旧站位背排必须为空");
                assertEquals(3, CorridorGeometry.floorBlocks(face).size(), "上台阶只有新面三列主地板");
            }
        }
        assertEquals(4, up, "该路线 4 个面全部是上台阶");

        Face first = route.faces().get(0);
        Set<String> floors = floorCells(first);
        assertFalse(floors.contains("-1,64,0"), "旧站位左列凸起不能出现在预演/施工地板里");
        assertFalse(floors.contains("1,64,0"), "旧站位右列凸起不能出现在预演/施工地板里");
        assertEquals(Set.of("-1,64,1", "0,64,1", "1,64,1"), floors, "只保留新面三列齐平踏面");
        assertPreviewEqualsBuild(route);
    }

    @Test
    void descendingStairsStillKeepThreeFlatBackRowBlocksAndMatchBuild() {
        Route route = CorridorGeometry.planRoute(0, 68, 0, -1, 64, 4);
        assertNotNull(route);
        int down = 0;
        for (Face face : route.faces()) {
            if (face.footY() < face.standY()) {
                down++;
                assertEquals(3, CorridorGeometry.backRowBlocks(face).size(), "下台阶三格背排保持齐平");
            }
        }
        assertEquals(4, down);
        assertPreviewEqualsBuild(route);
    }

    @Test
    void flatTurnFillsBothOuterCornerColumnsAndMissingFloor() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 6, 64, 4);
        assertNotNull(route);
        assertEquals(9, route.faces().size(), "补拐角不增加施工面数量");
        Face turn = route.faces().get(3);
        assertTrue(turn.corner().air().stream().map(CorridorCornerAndStairFixTest::key).collect(java.util.stream.Collectors.toSet())
            .equals(Set.of("-1,64,4", "-1,65,4", "0,64,4", "0,65,4")), "转弯面必须补外侧两列空气各两层");
        assertEquals(Set.of("-1,63,4"), turn.corner().floor().stream()
            .map(CorridorCornerAndStairFixTest::key).collect(java.util.stream.Collectors.toSet()),
            "(0,63,4) 已由新面背排覆盖，只需额外补 (-1,63,4)");

        Set<String> air = airCells(route);
        Set<String> floors = floorCells(route);
        for (String k : List.of("-1,64,4", "-1,65,4", "0,64,4", "0,65,4")) {
            assertTrue(air.contains(k), "补齐空气: " + k);
        }
        assertTrue(floors.contains("-1,63,4"), "外侧地板 (-1,63,4) 必须补");
        assertTrue(floors.contains("0,63,4"), "(0,63,4) 地板保留");
        assertPreviewEqualsBuild(route);
    }

    @Test
    void allFourFlatTurnDirectionsFillTheWholeCornerSquare() {
        // 路线与拐点/缺失格来自实际 planRoute 输出；每项 = {起点x,起点z,目标x,目标z, 拐点x,拐点z, 缺失x1,z1, 缺失x2,z2}
        int[][] cases = {
            {0, 0, 6, 4, 0, 3, -1, 4, 0, 4},
            {0, 0, -6, 4, -5, 0, -6, -1, -6, 0},
            {0, 0, 6, -4, 5, 0, 6, 0, 6, 1},
            {0, 0, -6, -4, 0, -3, 0, -4, 1, -4},
            {0, 0, 4, 6, 0, 5, -1, 6, 0, 6},
            {0, 0, -4, 6, -3, 0, -4, -1, -4, 0},
            {0, 0, 4, -6, 3, 0, 4, 0, 4, 1},
            {0, 0, -4, -6, 0, -5, 0, -6, 1, -6},
        };
        for (int[] c : cases) {
            Route route = CorridorGeometry.planRoute(c[0], 64, c[1], c[2], 64, c[3]);
            assertNotNull(route, "路线应可规划: " + java.util.Arrays.toString(c));
            Set<String> air = airCells(route);
            Set<String> floors = floorCells(route);
            // 拐点周围 3×3 共 9 个水平格全部应有通道空气（两层）。
            for (int x = c[4] - 1; x <= c[4] + 1; x++) {
                for (int z = c[5] - 1; z <= c[5] + 1; z++) {
                    assertTrue(air.contains(x + ",64," + z), "3×3 拐角空气 y64 缺 " + x + "," + z
                        + " 路线 " + java.util.Arrays.toString(c));
                    assertTrue(air.contains(x + ",65," + z), "3×3 拐角空气 y65 缺 " + x + "," + z
                        + " 路线 " + java.util.Arrays.toString(c));
                    assertTrue(floors.contains(x + ",63," + z), "3×3 拐角地板缺 " + x + "," + z
                        + " 路线 " + java.util.Arrays.toString(c));
                }
            }
            // 之前缺的两个外侧水平格也要在空气/地板集合里。
            for (int i = 6; i <= 8; i += 2) {
                int x = c[i];
                int z = c[i + 1];
                assertTrue(air.contains(x + ",64," + z) && air.contains(x + ",65," + z), "补齐空气列 " + x + "," + z);
                assertTrue(floors.contains(x + ",63," + z), "补齐地板列 " + x + "," + z);
            }
            assertPreviewEqualsBuild(route);
        }
    }

    @Test
    void stairTurnsAndTowersHaveNoAirFloorConflictAndPreviewMatchesBuild() {
        int[][] routes = {
            {0, 64, 0, -1, 68, 4},    // 纯上台阶
            {0, 68, 0, -1, 64, 4},    // 纯下台阶
            {0, 64, 0, 6, 68, 4},     // 上台阶中转弯
            {0, 68, 0, 6, 64, 4},     // 下台阶中转弯
            {0, 64, 0, 10, 81, 5},    // 高差大于水平：折返楼梯塔
            {0, 64, 0, 2, 70, 2},     // 短水平折返
            {0, 120, 0, 8, 70, 3},    // 深下降折返
            {0, 64, 0, 30, 90, 7},    // 连续上台阶 + 转弯
        };
        for (int[] c : routes) {
            Route route = CorridorGeometry.planRoute(c[0], c[1], c[2], c[3], c[4], c[5]);
            assertNotNull(route, "路线应可规划: " + java.util.Arrays.toString(c));
            for (Face face : route.faces()) {
                Set<String> air = new HashSet<>();
                for (int[] b : CorridorGeometry.faceBlocks(face)) air.add(b[0] + "," + b[1] + "," + b[2]);
                for (int[] b : CorridorGeometry.stepHeadroomBlocks(face)) air.add(b[0] + "," + b[1] + "," + b[2]);
                Set<String> solid = new HashSet<>();
                for (int[] b : CorridorGeometry.floorBlocks(face)) solid.add(b[0] + "," + b[1] + "," + b[2]);
                for (int[] b : CorridorGeometry.backRowBlocks(face)) solid.add(b[0] + "," + b[1] + "," + b[2]);
                air.retainAll(solid);
                assertTrue(air.isEmpty(), "同一面不能既要求空气又要求地板: " + air + " face=" + face);
            }
            assertPreviewEqualsBuild(route);
        }
    }

    @Test
    void routeBoundaryTurnGetsLeadingCornerFromPreviousRoute() {
        Route whole = CorridorGeometry.planRoute(0, 64, 0, 6, 64, 4);
        assertNotNull(whole);
        // 拆成两条分段路线（模拟 CorridorPlan 多段/断点：第二段读回时自身第一面没有前驱信息）。
        List<Face> rawFirst = whole.faces().subList(0, 3).stream()
            .map(f -> new Face(f.axis(), f.dir(), f.plane(), f.center(), f.footY(), f.standY())).toList();
        List<Face> rawSecond = whole.faces().subList(3, whole.faces().size()).stream()
            .map(f -> new Face(f.axis(), f.dir(), f.plane(), f.center(), f.footY(), f.standY())).toList();
        Route first = new Route(List.of(), rawFirst, 0, 0, 64, 6, 64, 4);
        int[] start = CorridorGeometry.exitStand(rawFirst.get(rawFirst.size() - 1));
        Route second = new Route(List.of(), rawSecond, start[0], start[2], start[1], 6, 64, 4);
        assertTrue(second.faces().get(0).corner().isEmpty(), "读回的原始面没有拐角字段");

        List<Route> joined = CorridorGeometry.attachCornersAcrossRoutes(List.of(first, second));
        assertEquals(whole.faces().subList(0, 3), joined.get(0).faces(), "第一段面序列与整图前缀一致");
        assertEquals(whole.faces().subList(3, whole.faces().size()), joined.get(1).faces(),
            "第二段第一面必须从上一段末面获得拐角补格，且与整图规划逐格一致");
        assertEquals(4, joined.get(1).faces().get(0).corner().air().size());
        assertEquals(1, joined.get(1).faces().get(0).corner().floor().size());
    }

    private static String key(CornerCell c) {
        return c.x() + "," + c.y() + "," + c.z();
    }

    private static Set<String> airCells(Route route) {
        Set<String> out = new HashSet<>();
        for (Face face : route.faces()) {
            for (int[] b : CorridorGeometry.faceBlocks(face)) out.add(b[0] + "," + b[1] + "," + b[2]);
            for (int[] b : CorridorGeometry.stepHeadroomBlocks(face)) out.add(b[0] + "," + b[1] + "," + b[2]);
        }
        return out;
    }

    private static Set<String> floorCells(Route route) {
        Set<String> out = new HashSet<>();
        for (Face face : route.faces()) {
            for (int[] b : CorridorGeometry.floorBlocks(face)) out.add(b[0] + "," + b[1] + "," + b[2]);
            for (int[] b : CorridorGeometry.backRowBlocks(face)) out.add(b[0] + "," + b[1] + "," + b[2]);
        }
        return out;
    }

    private static Set<String> floorCells(Face face) {
        Set<String> out = new HashSet<>();
        for (int[] b : CorridorGeometry.floorBlocks(face)) out.add(b[0] + "," + b[1] + "," + b[2]);
        for (int[] b : CorridorGeometry.backRowBlocks(face)) out.add(b[0] + "," + b[1] + "," + b[2]);
        return out;
    }

    /** 与 VaultPreviewMatchesBuildTest 同一口径：预演逐格展开后必须等于 BaritoneBuildPlan.faceCells。 */
    private static void assertPreviewEqualsBuild(Route route) {
        for (Face face : route.faces()) {
            Set<String> previewCells = new HashSet<>();
            Set<String> previewFloors = new HashSet<>();
            for (VaultPreviewLogic.Box box : VaultPreviewLogic.faceBoxes(face)) {
                for (int x = box.x1(); x < box.x2(); x++) {
                    for (int y = box.y1(); y < box.y2(); y++) {
                        for (int z = box.z1(); z < box.z2(); z++) {
                            String key = x + "," + y + "," + z;
                            previewCells.add(key);
                            if (box.floor()) previewFloors.add(key);
                        }
                    }
                }
            }
            Map<String, Boolean> buildCells = new LinkedHashMap<>();
            for (BaritoneBuildPlan.Cell cell : BaritoneBuildPlan.faceCells(face)) {
                buildCells.put(cell.x() + "," + cell.y() + "," + cell.z(), cell.floor());
            }
            assertEquals(buildCells.keySet(), previewCells, "预演格必须等于 Builder 施工格: " + face);
            Set<String> buildFloors = new HashSet<>();
            for (Map.Entry<String, Boolean> e : buildCells.entrySet()) {
                if (e.getValue()) buildFloors.add(e.getKey());
            }
            assertEquals(buildFloors, previewFloors, "预演地板/空气颜色必须等于 Builder 施工格: " + face);
        }
    }
}
