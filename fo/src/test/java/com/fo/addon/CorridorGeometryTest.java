package com.fo.addon;

import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorGeometry.Axis;
import com.fo.addon.vault.CorridorGeometry.Face;
import com.fo.addon.vault.CorridorGeometry.Route;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
        // 水平足够摊开高差：直达 L 形 + 起点侧连续台阶，没有长距离绕行/180° 折返
        Route route = CorridorGeometry.planRoute(0, 64, 0, 30, 90, 7);
        assertNotNull(route);
        assertEquals(2, route.legs().size(), "直达路线只应有两段 L 形");
        for (int i = 1; i < route.legs().size(); i++) {
            var prev = route.legs().get(i - 1);
            var cur = route.legs().get(i);
            assertTrue(prev.axis() != cur.axis(), "相邻两段必须是 90 度转弯");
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
        Face up = null;
        for (Face face : route.faces()) {
            if (face.footY() > face.standY()) {
                up = face;
                break;
            }
        }
        assertNotNull(up, "应有连续上台阶面");
        assertEquals(65, up.footY());
        assertEquals(64, up.standY());
        assertEquals(12, CorridorGeometry.stepHeadroomBlocks(up).size(),
            "上台阶四面净空：新面 footY+2/3 和旧站位 standY+2/3，各 3 列共 12 格");
        Set<String> upHead = new HashSet<>();
        for (int[] b : CorridorGeometry.stepHeadroomBlocks(up)) {
            upHead.add(b[0] + "," + b[1] + "," + b[2]);
        }
        int upStandPlane = up.plane() - up.dir();
        for (int col : up.columns()) {
            int fx = up.axis() == Axis.X ? up.plane() : col;
            int fz = up.axis() == Axis.X ? col : up.plane();
            int sx = up.axis() == Axis.X ? upStandPlane : col;
            int sz = up.axis() == Axis.X ? col : upStandPlane;
            assertTrue(upHead.contains(fx + "," + (up.footY() + 2) + "," + fz), "新面原净空层");
            assertTrue(upHead.contains(fx + "," + (up.footY() + 3) + "," + fz), "新面再抬高一格");
            assertTrue(upHead.contains(sx + "," + (up.standY() + 2) + "," + sz), "旧站位原净空层");
            assertTrue(upHead.contains(sx + "," + (up.standY() + 3) + "," + sz), "旧站位再抬高一格");
        }
        Face last = route.lastFace();
        assertEquals(70, last.footY());
        assertEquals(70, last.standY(), "高差已在起点侧爬完，最后一面应是平段");
        Face flat = CorridorGeometry.planRoute(0, 64, 0, 10, 64, 5).lastFace();
        assertEquals(flat.footY(), flat.standY());
        assertEquals(0, CorridorGeometry.stepHeadroomBlocks(flat).size());
    }

    @Test
    void downStepNeedsTopClearance() {
        // 下台阶：新面原净空层（footY+2=65）保留，再向上抬高一格（footY+3=66）
        CorridorGeometry.Face down = new CorridorGeometry.Face(
            CorridorGeometry.Axis.X, 1, 10, 5, 63, 64);
        List<int[]> head = CorridorGeometry.stepHeadroomBlocks(down);
        assertEquals(6, head.size(), "下台阶新面上方保留原净空层并再抬高一格：2 层 × 3 格");
        Set<String> keys = new HashSet<>();
        for (int[] b : head) {
            keys.add(b[0] + "," + b[1] + "," + b[2]);
            assertEquals(10, b[0]);
            assertTrue(b[1] == 65 || b[1] == 66, "必须是 footY+2（原层）或 footY+3（新增层）");
            assertTrue(b[2] >= 4 && b[2] <= 6, "三列都要清");
        }
        assertEquals(6, keys.size());
        for (int z = 4; z <= 6; z++) {
            assertTrue(keys.contains("10,65," + z), "下台阶原净空层保留");
            assertTrue(keys.contains("10,66," + z), "下台阶再抬高一格");
        }
    }

    @Test
    void descendingRouteLastFaceGetsDownStepHeadroom() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 10, 60, 5);
        assertNotNull(route);
        boolean sawDown = false;
        for (Face face : route.faces()) {
            if (face.footY() < face.standY()) {
                sawDown = true;
                assertEquals(6, CorridorGeometry.stepHeadroomBlocks(face).size(),
                    "每个下台阶面都要补两层 3 宽净空（原层 + 抬高一格）");
            }
        }
        assertTrue(sawDown, "净下降路线必然会出现下台阶面");
    }

    @Test
    void upStepHasNoProtrudingBackRowWhileFlatAndDownKeepThree() {
        CorridorGeometry.Face up = new CorridorGeometry.Face(
            CorridorGeometry.Axis.X, 1, 10, 5, 65, 64);
        List<int[]> upBack = CorridorGeometry.backRowBlocks(up);
        assertTrue(upBack.isEmpty(), "8.2p12：上台阶不再生成旧站位背排，左右两格凸起必须消失");

        CorridorGeometry.Face flat = new CorridorGeometry.Face(
            CorridorGeometry.Axis.X, 1, 10, 5, 64, 64);
        assertEquals(3, CorridorGeometry.backRowBlocks(flat).size(), "平地三格都要");
        CorridorGeometry.Face down = new CorridorGeometry.Face(
            CorridorGeometry.Axis.X, 1, 10, 5, 63, 64);
        assertEquals(3, CorridorGeometry.backRowBlocks(down).size(), "下台阶不在玩家脚底，三格都要");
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

    @Test
    void everyFaceIsThreeWideTwoHighWithWalkableCenterAndFloor() {
        int[][] cases = {
            {0, 64, 0, 10, 64, 5},
            {0, 64, 0, 12, 70, 5},
            {0, 64, 0, 30, 88, 2},
            {0, 64, 0, 6, 88, 2},
            {0, 120, 0, 8, 70, 3},
            {10, 64, 10, 10, 96, 10},
        };
        for (int[] c : cases) {
            Route route = CorridorGeometry.planRoute(c[0], c[1], c[2], c[3], c[4], c[5]);
            assertNotNull(route, java.util.Arrays.toString(c));
            int previousFoot = c[1];
            for (Face face : route.faces()) {
                assertEquals(previousFoot, face.standY(),
                    "连续行走时下一面的站高必须等于上一面脚高：" + face);
                assertTrue(Math.abs(face.footY() - face.standY()) <= 1);
                List<int[]> air = CorridorGeometry.faceBlocks(face);
                assertTrue(air.size() >= 6, "每面至少有基础 3 宽 2 高，转弯面再追加外侧拐角补格");
                // 中列两格都是要挖开的空气（宝库右列除外），保证玩家能过
                boolean centerLow = false;
                boolean centerHigh = false;
                for (int[] b : air) {
                    int lateral = face.axis() == Axis.X ? b[2] : b[0];
                    if (lateral == face.center() && b[1] == face.footY()) centerLow = true;
                    if (lateral == face.center() && b[1] == face.footY() + 1) centerHigh = true;
                }
                assertTrue(centerLow && centerHigh, "中列两格都必须在通道里");
                assertTrue(CorridorGeometry.floorBlocks(face).size() >= 3, "每面至少 3 格主地板，转弯面可追加缺失地板块");
                if (face.footY() != face.standY()) {
                    assertFalse(CorridorGeometry.stepHeadroomBlocks(face).isEmpty(),
                        "上下台阶面必须补头顶净空");
                }
                previousFoot = face.footY();
            }
            assertEquals(c[4], previousFoot, "最后脚高必须到达宝库层");
            assertTrue(route.lastFace().hasVaultOnRight(c[3], c[5]));
        }
    }

    @Test
    void blockedOldRouteKeepsBuiltPrefixAndSplicesDetourSuffixAtSameExit() {
        // 复现现场旧第7段：从 (55621,-26,103084) 平着走向 (55606,-18,103052)，全程46面；
        // 第41面脚底右列 (55611,-19,103052) 下方压着一座未登记在预测表里的真实宝库，旧路在此被挡住。
        CorridorGeometry.Route old = CorridorGeometry.planRoute(55621, -26, 103084, 55606, -18, 103052);
        assertNotNull(old);
        assertEquals(46, old.faces().size());
        List<int[]> blockedFloor = CorridorGeometry.floorBlocks(old.faces().get(40));
        assertTrue(blockedFloor.stream().anyMatch(b -> b[0] == 55611 && b[1] == -19 && b[2] == 103052),
            "旧路第41面地板正好要替换阻挡宝库的位置");
        int[] originalExit = old.exitStand();

        // 已完成的第1..40面作为旧路不动产；从第40面出口重新规划到同一目标，并把阻挡宝库当实体障碍。
        CorridorGeometry.Route prefix = new CorridorGeometry.Route(List.of(), old.faces().subList(0, 40),
            old.startX(), old.startZ(), old.startY(), old.vaultX(), old.vaultY(), old.vaultZ());
        Set<Long> protectedVaults = Set.of(CorridorGeometry.vaultKey(55611, -19, 103052));
        CorridorGeometry.Route suffix = CorridorGeometry.planRoute(55612, -18, 103053, 55606, -18, 103052,
            List.of(CorridorGeometry.footprint(prefix)), protectedVaults, prefix.lastFace());
        assertNotNull(suffix, "从已施工前沿应能绕过阻挡宝库");
        assertTrue(suffix.faces().size() > 6, "绕障尾段比原来直走6面更长");
        assertTrue(suffix.lastFace().hasVaultOnRight(55606, 103052));

        CorridorGeometry.Route repaired = CorridorGeometry.spliceSuffix(old, 40, suffix);
        assertNotNull(repaired);
        assertEquals(old.faces().subList(0, 40), repaired.faces().subList(0, 40), "已施工前40面一格都不能改");
        assertEquals(40 + suffix.faces().size(), repaired.faces().size());
        boolean vaultReusedOnlyAsCornerFloor = false;
        for (int i = 40; i < repaired.faces().size(); i++) {
            CorridorGeometry.Face face = repaired.faces().get(i);
            for (List<int[]> cells : List.of(CorridorGeometry.faceBlocks(face), CorridorGeometry.stepHeadroomBlocks(face),
                CorridorGeometry.backRowBlocks(face))) {
                for (int[] b : cells) {
                    assertFalse(b[0] == 55611 && b[1] == -19 && b[2] == 103052,
                        "新尾段的空气/净空/背排不能把阻挡宝库当目标挖掉或替换");
                }
            }
            for (int[] b : CorridorGeometry.floorBlocks(face)) {
                if (b[0] == 55611 && b[1] == -19 && b[2] == 103052) {
                    assertTrue(CorridorGeometry.isCornerFloorCell(face, b[0], b[1], b[2]),
                        "阻挡宝库只能作为拐角外侧补地板位被原样保留，不能当主地板/背排替换");
                    vaultReusedOnlyAsCornerFloor = true;
                }
            }
        }
        assertTrue(vaultReusedOnlyAsCornerFloor, "该现场里阻挡宝库正好位于拐角外侧地板位，应被保留作支撑");
        assertArrayEquals(originalExit, repaired.exitStand(), "新尾段出口必须是旧出口，后续段锚点才不变");
        assertEquals(old.vaultX(), repaired.vaultX());
        assertEquals(old.vaultY(), repaired.vaultY());
        assertEquals(old.vaultZ(), repaired.vaultZ());

        // 切口不在真实工作面时拒绝拼接；空尾段/越界也不能拼。
        assertNull(CorridorGeometry.spliceSuffix(old, 41, suffix), "尾段起点对不上切口出口");
        assertNull(CorridorGeometry.spliceSuffix(old, 40, null));
        assertNull(CorridorGeometry.spliceSuffix(old, 47, suffix));
    }
}
