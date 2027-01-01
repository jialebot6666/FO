package com.fo.addon;

import com.fo.addon.utils.VaultPreviewLogic;
import com.fo.addon.vault.BaritoneBuildPlan;
import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorGeometry.Axis;
import com.fo.addon.vault.CorridorGeometry.Face;
import com.fo.addon.vault.CorridorGeometry.Route;
import com.fo.addon.vault.CorridorGeometry.Spec;
import com.fo.addon.vault.CorridorNetwork;
import com.fo.addon.vault.CorridorPlan;
import com.fo.addon.vault.TrialChainPlan;
import com.fo.addon.vault.VaultConnectionEvidence;
import com.fo.addon.vault.VaultConnectionEvidence.Cell;
import com.fo.addon.vault.VaultConnectionEvidence.Evidence;
import com.fo.addon.vault.VaultCorridorCheckpointStore;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 可调通道宽高：2 宽 3 高路线、台阶 5 格净空、拐角、预览=施工、断点与现场证据。 */
public class CorridorSizeTest {
    private static final Spec S23 = Spec.of(2, 3);

    @Test
    void twoWideColumnsKeepVaultOnRight() {
        Face xp = new Face(Axis.X, 1, 10, 5, 64, 64, 2, 3);
        assertArrayEquals(new int[]{5, 6}, xp.columns());
        assertTrue(xp.hasVaultOnRight(10, 6));

        Face xn = new Face(Axis.X, -1, 10, 5, 64, 64, 2, 3);
        assertArrayEquals(new int[]{4, 5}, xn.columns());
        assertTrue(xn.hasVaultOnRight(10, 4));

        Face zp = new Face(Axis.Z, 1, 10, 5, 64, 64, 2, 3);
        assertArrayEquals(new int[]{4, 5}, zp.columns());
        assertTrue(zp.hasVaultOnRight(4, 10));

        Face zn = new Face(Axis.Z, -1, 10, 5, 64, 64, 2, 3);
        assertArrayEquals(new int[]{5, 6}, zn.columns());
        assertTrue(zn.hasVaultOnRight(6, 10));
    }

    @Test
    void twoByThreeRouteCarriesSizeAndVaultRight() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 10, 66, 5, S23);
        assertNotNull(route);
        assertFalse(route.faces().isEmpty());
        for (Face face : route.faces()) {
            assertEquals(2, face.width());
            assertEquals(3, face.height());
        }
        Face last = route.lastFace();
        assertEquals(66, last.footY());
        assertEquals(4, last.center());
        assertTrue(last.hasVaultOnRight(10, 5), "2 宽时宝库仍在最右列");
        assertArrayEquals(new int[]{4, 5}, last.columns());
    }

    @Test
    void twoByThreeBlockCountsAndStepHeadroomFiveHigh() {
        Face flat = new Face(Axis.X, 1, 10, 5, 64, 64, 2, 3);
        assertEquals(6, CorridorGeometry.faceBlocks(flat).size(), "2 宽×3 高 = 6 格通道空气");
        assertEquals(2, CorridorGeometry.floorBlocks(flat).size());
        assertEquals(2, CorridorGeometry.backRowBlocks(flat).size());
        assertEquals(0, CorridorGeometry.stepHeadroomBlocks(flat).size());

        Face up = new Face(Axis.X, 1, 11, 5, 65, 64, 2, 3);
        List<int[]> air = CorridorGeometry.faceBlocks(up);
        List<int[]> head = CorridorGeometry.stepHeadroomBlocks(up);
        assertEquals(6, air.size());
        assertEquals(8, head.size(), "3 高台阶：新面 2 列×2 层 + 旧站位 2 列×2 层 = 8 格");
        Set<Integer> levels = new HashSet<>();
        for (int[] b : air) levels.add(b[1]);
        for (int[] b : head) {
            if (b[0] == 11) levels.add(b[1]);
        }
        assertEquals(Set.of(65, 66, 67, 68, 69), levels, "3 高通道的台阶净空应为脚层起 5 格");
    }

    @Test
    void previewMatchesBuildForTwoByThree() {
        assertPreviewMatches(new Face(Axis.X, 1, 10, 5, 64, 64, 2, 3));
        assertPreviewMatches(new Face(Axis.Z, -1, 30, -2, 70, 70, 2, 3));
        assertPreviewMatches(new Face(Axis.X, 1, 10, 5, 65, 64, 2, 3));
        assertPreviewMatches(new Face(Axis.Z, 1, 30, -2, 63, 64, 2, 3));
        Route route = CorridorGeometry.planRoute(0, 64, 0, 8, 64, 4, S23);
        assertNotNull(route);
        int corners = 0;
        for (Face face : route.faces()) {
            assertPreviewMatches(face);
            if (!face.corner().isEmpty()) corners++;
        }
        assertTrue(corners > 0, "L 形转弯面应带 2 宽版本的拐角补格");
    }

    @Test
    void manualLanternCentersOnTwoWideRoute() {
        Route route = CorridorGeometry.planRouteToLantern(0, 64, 0, 8, 64, 4, S23);
        assertNotNull(route);
        Face last = route.lastFace();
        assertEquals(2, last.width());
        assertEquals(3, last.height());
        assertEquals(4, last.center(), "P1 仍在中心列（玩家走的那一列）");
        assertEquals(65, last.footY());
        boolean p1OnFloor = CorridorGeometry.floorBlocks(last).stream()
            .anyMatch(b -> b[0] == 8 && b[1] == 64 && b[2] == 4);
        assertTrue(p1OnFloor, "P1 地板格必须保留在原地板目标里");
    }

    @Test
    void planAndTrialChainCarryTwoByThreeSpec() {
        CorridorNetwork.Node root = new CorridorNetwork.Node(0, 64, 0);
        CorridorNetwork.Node vault = new CorridorNetwork.Node(10, 66, 5);
        List<CorridorNetwork.Node> nodes = List.of(root, vault);
        List<CorridorNetwork.Step> steps = List.of(new CorridorNetwork.Step(0, 1, -1));
        CorridorPlan.Plan plan = CorridorPlan.plan(nodes, steps, 0, 0, 64, 0, List.of(), S23);
        assertTrue(plan.frozen());
        assertEquals(2, plan.route(0).lastFace().width());
        assertEquals(3, plan.route(0).lastFace().height());

        CorridorNetwork.Node vault2 = new CorridorNetwork.Node(2, 64, 20);
        TrialChainPlan.ChamberInput input = new TrialChainPlan.ChamberInput(
            1, List.of(vault, vault2), 0, 64, 0, vault, 0, 64, 0, false);
        TrialChainPlan.Plan chain = TrialChainPlan.build(List.of(input), List.of(), null, null, S23);
        assertFalse(chain.isEmpty());
        CorridorPlan.Plan routed = CorridorPlan.plan(chain.nodes(), chain.steps(), chain.rootIndex(),
            chain.anchorX(), chain.anchorY(), chain.anchorZ(), List.of(), S23);
        assertTrue(routed.frozen());
        for (CorridorGeometry.Route r : routed.routes()) {
            assertEquals(2, r.lastFace().width());
            assertEquals(3, r.lastFace().height());
        }
    }

    @Test
    void checkpointRoundTripKeepsSizeAndOldSixFieldJsonDefaults() {
        Route route = CorridorGeometry.planRoute(0, 64, 0, 10, 64, 5, S23);
        VaultCorridorCheckpointStore.Data data = new VaultCorridorCheckpointStore.Data(
            "s", 1L, "sig", 0, 64, 0, 0, 1,
            List.of(new CorridorNetwork.Node(0, 64, 0), new CorridorNetwork.Node(10, 64, 5)),
            List.of(new CorridorNetwork.Step(0, 1, -1)), List.of(route), List.of(),
            false, false, 0, 0, false, true);
        VaultCorridorCheckpointStore.Data back = VaultCorridorCheckpointStore.fromJson(
            VaultCorridorCheckpointStore.toJson(data));
        assertNotNull(back);
        Face restored = back.routes().get(0).lastFace();
        assertEquals(2, restored.width());
        assertEquals(3, restored.height());

        String legacy = VaultCorridorCheckpointStore.toJson(data).replace(",2,3]", "]");
        VaultCorridorCheckpointStore.Data oldBack = VaultCorridorCheckpointStore.fromJson(legacy);
        assertNotNull(oldBack, "旧 6 字段面记录必须还能读");
        Face oldFace = oldBack.routes().get(0).lastFace();
        assertEquals(CorridorGeometry.WIDTH, oldFace.width());
        assertEquals(CorridorGeometry.HEIGHT, oldFace.height());
    }

    @Test
    void evidenceRecognizesTwoByThreeArrival() {
        int vx = 10, vy = 64, vz = 5;
        Face face = new Face(Axis.X, 1, vx, CorridorGeometry.rightCenter(Axis.X, 1, vz), vy, vy, 2, 3);
        Set<String> air = new HashSet<>();
        Set<String> floor = new HashSet<>();
        for (int[] b : CorridorGeometry.faceBlocks(face)) {
            if (b[0] == vx && b[1] == vy && b[2] == vz) continue;
            air.add(b[0] + "," + b[1] + "," + b[2]);
        }
        for (int[] b : CorridorGeometry.floorBlocks(face)) floor.add(b[0] + "," + b[1] + "," + b[2]);
        for (int[] b : CorridorGeometry.backRowBlocks(face)) floor.add(b[0] + "," + b[1] + "," + b[2]);
        VaultConnectionEvidence.Probe probe = (x, y, z) -> {
            String k = x + "," + y + "," + z;
            if (air.contains(k)) return Cell.AIR;
            if (floor.contains(k)) return Cell.FLOOR;
            return Cell.OTHER;
        };
        assertEquals(Evidence.PRESENT, VaultConnectionEvidence.arrival(vx, vy, vz, probe, S23));
    }

    private static void assertPreviewMatches(Face face) {
        Set<String> fromPreview = new HashSet<>();
        for (VaultPreviewLogic.Box box : VaultPreviewLogic.faceBoxes(face)) {
            for (int x = box.x1(); x < box.x2(); x++) {
                for (int y = box.y1(); y < box.y2(); y++) {
                    for (int z = box.z1(); z < box.z2(); z++) {
                        fromPreview.add(x + "," + y + "," + z);
                    }
                }
            }
        }
        List<String> fromBuild = new ArrayList<>();
        for (BaritoneBuildPlan.Cell c : BaritoneBuildPlan.faceCells(face)) {
            fromBuild.add(c.x() + "," + c.y() + "," + c.z());
        }
        assertEquals(new HashSet<>(fromBuild), fromPreview, "预演格子必须等于 Builder 施工格");
        assertEquals(fromBuild.size(), new HashSet<>(fromBuild).size(), "施工格不能重复");
    }
}
