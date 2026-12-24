package com.fo.addon;

import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorGeometry.Face;
import com.fo.addon.vault.CorridorGeometry.Route;
import com.fo.addon.vault.CorridorGeometry.TargetMode;
import com.fo.addon.vault.CorridorNetwork.Node;
import com.fo.addon.vault.CorridorNetwork.NodeKind;
import com.fo.addon.vault.CorridorNetwork.Step;
import com.fo.addon.vault.CorridorPlan;
import com.fo.addon.vault.ManualDockStore;
import com.fo.addon.vault.TrialChainPlan;
import com.fo.addon.vault.VaultCorridorCheckpointStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 8.2p13：手动出发点 P0 / 手动接入点 P1（脚下地板方块）的纯逻辑与断点往返。 */
public class ManualDockTest {

    private static final Node A = new Node(12, 64, 0);
    private static final Node B = new Node(24, 64, 0);
    private static final Node P0 = new Node(2, 63, -1, NodeKind.MANUAL_START);
    private static final Node P1 = new Node(36, 63, -1, NodeKind.MANUAL_END);

    // ==================== 几何：手动接入点 ====================

    @Test
    void manualLanternTargetIsCenteredOnFloorBlockForAllApproaches() {
        int[][] targets = {
            {6, 63, 0}, {-6, 63, 0}, {0, 63, 6}, {0, 63, -6}, {6, 63, 4}, {-7, 64, 5},
        };
        for (int[] t : targets) {
            int px = t[0], py = t[1], pz = t[2];
            Route route = CorridorGeometry.planRouteToLantern(0, 64, 0, px, py, pz);
            assertNotNull(route, "手动点路线应可规划: " + px + "," + py + "," + pz);
            assertTrue(route.targetsManualLantern());
            assertEquals(TargetMode.MANUAL_LANTERN, route.targetMode());
            assertEquals(px, route.vaultX());
            assertEquals(py + 1, route.vaultY(), "手动目标记录的是落脚脚高 P.y+1");
            assertEquals(pz, route.vaultZ());
            assertArrayEquals(new int[]{px, py + 1, pz}, route.exitStand(), "终点正好站在 P 上方");
            Face last = route.lastFace();
            assertNotNull(last);
            assertEquals(py + 1, last.footY());
            int expectedCenter = last.axis() == CorridorGeometry.Axis.X ? pz : px;
            assertEquals(expectedCenter, last.center(), "最后一面中心柱必须正对 P，而不是让出右列");
            boolean hasLanternFloor = false;
            for (int[] b : CorridorGeometry.floorBlocks(last)) {
                if (b[0] == px && b[1] == py && b[2] == pz) hasLanternFloor = true;
            }
            assertTrue(hasLanternFloor, "P 本身必须在最后一面中心地板格里（已有海晶灯直接复用）");
            boolean airAbove = false;
            for (int[] b : CorridorGeometry.faceBlocks(last)) {
                if (b[0] == px && b[2] == pz && b[1] == py + 1) airAbove = true;
            }
            assertTrue(airAbove, "P 上方一层必须是通道空气");
        }
    }

    @Test
    void manualLanternTargetDoesNotGetVaultRightColumnExemption() {
        // 旧宝库目标规则会豁免最后一面右列脚格；手动接入点不允许占用任何宝库本体，即使它在最后一面里。
        Route route = CorridorGeometry.planRouteToLantern(0, 64, 0, 6, 63, 0,
            List.of(), Set.of(CorridorGeometry.vaultKey(6, 64, 1)), null);
        if (route != null) {
            for (Face face : route.faces()) {
                for (List<int[]> cells : List.of(CorridorGeometry.faceBlocks(face),
                    CorridorGeometry.stepHeadroomBlocks(face), CorridorGeometry.floorBlocks(face),
                    CorridorGeometry.backRowBlocks(face))) {
                    for (int[] b : cells) {
                        assertFalse(b[0] == 6 && b[1] == 64 && b[2] == 1,
                            "手动接入不能沿用宝库右列豁免去占 (6,64,1) 的宝库");
                    }
                }
            }
        }
        // 宝库挡在最终中心柱上方时所有接近方向都躲不开，必须拒绝，不能因为“到站”就穿进宝库。
        assertNull(CorridorGeometry.planRouteToLantern(0, 64, 0, 6, 63, 0,
            List.of(), Set.of(CorridorGeometry.vaultKey(6, 64, 0)), null));
    }

    @Test
    void manualTargetRouteUsesExistingStairAndCornerRules() {
        Route down = CorridorGeometry.planRouteToLantern(0, 68, 0, 6, 63, 4);
        assertNotNull(down);
        assertTrue(down.targetsManualLantern());
        assertArrayEquals(new int[]{6, 64, 4}, down.exitStand());
        for (Face face : down.faces()) {
            assertTrue(face.footY() == 68 || face.footY() <= 68);
            // p12 规则：下台阶三格背排仍齐平；转弯面可带 CornerFill。
            if (face.footY() < face.standY()) {
                assertEquals(3, CorridorGeometry.backRowBlocks(face).size());
            }
        }
        assertTrue(down.faces().stream().anyMatch(f -> !f.corner().isEmpty()), "含转弯的手动路线也应自动补拐角");
    }

    // ==================== 规划：四种组合 ====================

    private static TrialChainPlan.ChamberInput chamber() {
        return new TrialChainPlan.ChamberInput(1, List.of(A, B), 0, 64, 0, A, 2, 64, -1);
    }

    @Test
    void manualStartOnlyRoutesToFirstEntryAndAllVaults() {
        TrialChainPlan.Plan plan = TrialChainPlan.build(List.of(chamber()), List.of(A, B), P0, null);
        assertEquals(List.of(P0, A, B), plan.nodes());
        assertEquals(2, plan.steps().size());
        assertEquals(0, plan.rootIndex());
        assertEquals(2, plan.anchorX());
        assertEquals(64, plan.anchorY(), "出发点锚点是站在灯上的脚高 P0.y+1");
        assertEquals(-1, plan.anchorZ());
        assertEquals(1, plan.entries().size());
        assertEquals(1, plan.entries().get(0).nodeIndex(), "手动出发点占节点0，第一座入口宝库是节点1的正常目标");

        CorridorPlan.Plan routes = CorridorPlan.plan(plan.nodes(), plan.steps(), plan.rootIndex(),
            plan.anchorX(), plan.anchorY(), plan.anchorZ(), List.of(A, B));
        assertTrue(routes.frozen());
        assertEquals(2, routes.routes().size());
        assertEquals(A.x(), routes.route(0).vaultX(), "第一段必须真的接到原入口宝库 A，而不是跳过根宝库");
        assertEquals(B.x(), routes.route(1).vaultX());
        assertEquals(2, routes.route(0).startX());
        assertEquals(64, routes.route(0).startY());
        assertEquals(-1, routes.route(0).startZ());
        assertTrue(routes.routes().stream().allMatch(r -> r.targetMode() == TargetMode.VAULT));
    }

    @Test
    void manualEndOnlyKeepsAutomaticStartAndStopsAtLantern() {
        TrialChainPlan.Plan plan = TrialChainPlan.build(List.of(chamber()), List.of(A, B), null, P1);
        assertEquals(List.of(A, B, P1), plan.nodes());
        assertEquals(2, plan.steps().size());
        assertEquals(64, plan.anchorY());

        CorridorPlan.Plan routes = CorridorPlan.plan(plan.nodes(), plan.steps(), plan.rootIndex(),
            plan.anchorX(), plan.anchorY(), plan.anchorZ(), List.of(A, B));
        assertTrue(routes.frozen());
        assertEquals(B.x(), routes.route(0).vaultX(), "只选接入点时保持旧语义：根宝库 A 作为起点不另挖，第一段仍去 B");
        assertEquals(TargetMode.MANUAL_LANTERN, routes.route(1).targetMode());
        assertEquals(P1.x(), routes.route(1).vaultX());
        assertEquals(P1.y() + 1, routes.route(1).vaultY());
        assertEquals(P1.z(), routes.route(1).vaultZ());
        assertArrayEquals(new int[]{P1.x(), P1.y() + 1, P1.z()}, routes.route(1).exitStand());
    }

    @Test
    void bothManualAnchorsRunFromStartThroughVaultsToEnd() {
        TrialChainPlan.Plan plan = TrialChainPlan.build(List.of(chamber()), List.of(A, B), P0, P1);
        assertEquals(List.of(P0, A, B, P1), plan.nodes());
        assertEquals(3, plan.steps().size());
        assertEquals(2, plan.anchorX());
        assertEquals(64, plan.anchorY());
        CorridorPlan.Plan routes = CorridorPlan.plan(plan.nodes(), plan.steps(), plan.rootIndex(),
            plan.anchorX(), plan.anchorY(), plan.anchorZ(), List.of(A, B));
        assertTrue(routes.frozen());
        assertEquals(A.x(), routes.route(0).vaultX());
        assertEquals(B.x(), routes.route(1).vaultX());
        Route last = routes.route(2);
        assertEquals(TargetMode.MANUAL_LANTERN, last.targetMode());
        assertArrayEquals(new int[]{P1.x(), P1.y() + 1, P1.z()}, last.exitStand());
        assertTrue(routes.routes().stream().allMatch(r -> !r.faces().isEmpty()));
    }

    @Test
    void bothManualAnchorsWithoutVaultsConnectDirectly() {
        TrialChainPlan.Plan plan = TrialChainPlan.build(List.of(), List.of(), P0, P1);
        assertEquals(List.of(P0, P1), plan.nodes());
        assertEquals(List.of(new Step(0, 1, -1)), plan.steps());
        assertEquals(0, plan.chamberCount());
        assertEquals(2, plan.anchorX());
        assertEquals(64, plan.anchorY());
        assertEquals(-1, plan.anchorZ());
        CorridorPlan.Plan routes = CorridorPlan.plan(plan.nodes(), plan.steps(), plan.rootIndex(),
            plan.anchorX(), plan.anchorY(), plan.anchorZ(), List.of());
        assertTrue(routes.frozen());
        assertEquals(1, routes.routes().size());
        Route direct = routes.route(0);
        assertEquals(TargetMode.MANUAL_LANTERN, direct.targetMode());
        assertEquals(2, direct.startX());
        assertEquals(64, direct.startY());
        assertEquals(-1, direct.startZ());
        assertArrayEquals(new int[]{36, 64, -1}, direct.exitStand());
        assertFalse(direct.faces().isEmpty());
    }

    @Test
    void incompleteOrSameManualAnchorsDoNotFakeRoutes() {
        assertTrue(TrialChainPlan.build(List.of(), List.of(), P0, null).isEmpty(), "只有出发点没有目标");
        assertTrue(TrialChainPlan.build(List.of(), List.of(), null, P1).isEmpty(), "只有接入点没有起点");
        Node sameEnd = new Node(P0.x(), P0.y(), P0.z(), NodeKind.MANUAL_END);
        assertTrue(TrialChainPlan.build(List.of(), List.of(), P0, sameEnd).isEmpty(), "两个点落在同一盏灯");
    }

    @Test
    void manualEndReplacesAutoDockingStationWhenNoVaultTargetNeeded() {
        Node station = new Node(60, 64, 0);
        TrialChainPlan.ChamberInput dockOnly = new TrialChainPlan.ChamberInput(2, List.of(station),
            60, 64, 0, station, 60, 64, 0, true);
        TrialChainPlan.Plan plan = TrialChainPlan.build(List.of(dockOnly), List.of(station), P0, P1);
        assertEquals(List.of(P0, P1), plan.nodes(), "手动接入点生效时不再自动选内部已连完宝库另接一次");
        assertEquals(1, plan.steps().size());
    }

    // ==================== 持久化 ====================

    @Test
    void manualDockStoreKeepsStartAndEndPerScope() {
        ManualDockStore store = new ManualDockStore();
        assertTrue(store.anchors("s1").isEmpty());
        assertTrue(store.setStart("s1", 10, 63, 20));
        assertTrue(store.setEnd("s1", 30, 64, -5));
        assertTrue(store.anchors("s1").hasStart());
        assertTrue(store.anchors("s1").hasEnd());
        assertFalse(store.anchors("s1").samePoint());
        assertTrue(store.anchors("s2").isEmpty(), "作用域隔离");
        assertEquals(NodeKind.MANUAL_START, store.anchors("s1").startNode().kind());
        assertEquals(NodeKind.MANUAL_END, store.anchors("s1").endNode().kind());

        ManualDockStore parsed = ManualDockStore.fromJson(store.toJson());
        assertEquals(store.anchors("s1"), parsed.anchors("s1"));
        assertTrue(parsed.anchors("s2").isEmpty());
        assertTrue(parsed.setStart("s1", 10, 63, 20) == false, "同坐标重复记录不算改动");
        assertTrue(parsed.clearStart("s1"));
        assertFalse(parsed.anchors("s1").hasStart());
        assertTrue(parsed.anchors("s1").hasEnd(), "清除出发点不能顺带清掉接入点");
        assertTrue(parsed.clearEnd("s1"));
        assertTrue(parsed.anchors("s1").isEmpty());
        assertTrue(ManualDockStore.fromJson("{broken").anchors("s1").isEmpty());
        assertTrue(ManualDockStore.fromJson("{\"version\":1,\"scopes\":{\"s\":{\"start\":[1,2]}}}").anchors("s").isEmpty());
    }

    @Test
    void manualNodesAndRouteTargetModeSurviveCheckpointRoundTrip() {
        TrialChainPlan.Plan plan = TrialChainPlan.build(List.of(), List.of(), P0, P1);
        CorridorPlan.Plan routes = CorridorPlan.plan(plan.nodes(), plan.steps(), plan.rootIndex(),
            plan.anchorX(), plan.anchorY(), plan.anchorZ(), List.of());
        assertTrue(routes.frozen());
        VaultCorridorCheckpointStore.Data data = new VaultCorridorCheckpointStore.Data(
            "mc.example|minecraft:the_end", 123L, "sig|manualStart:2,63,-1|manualEnd:36,63,-1",
            plan.anchorX(), plan.anchorY(), plan.anchorZ(), plan.rootIndex(), 0,
            plan.nodes(), plan.steps(), routes.routes(), List.of(), false, false, 0, 0, false, false);
        VaultCorridorCheckpointStore.Data parsed = VaultCorridorCheckpointStore.fromJson(
            VaultCorridorCheckpointStore.toJson(data));
        assertNotNull(parsed, "含手动锚点的断点必须可读回");
        assertEquals(plan.nodes(), parsed.nodes(), "MANUAL_START / MANUAL_END 节点类型不能丢");
        assertEquals(plan.steps(), parsed.steps());
        assertEquals(1, parsed.routes().size());
        Route expected = routes.route(0);
        Route actual = parsed.routes().get(0);
        assertEquals(TargetMode.MANUAL_LANTERN, actual.targetMode());
        assertEquals(expected.faces(), actual.faces());
        assertEquals(expected.vaultX(), actual.vaultX());
        assertEquals(expected.vaultY(), actual.vaultY());
        assertEquals(expected.vaultZ(), actual.vaultZ());
        assertArrayEquals(expected.exitStand(), actual.exitStand());
        // 仍兼容没有 kind/target 字段的旧 v1 存档。
        String oldJson = "{\"version\":1,\"scope\":\"s\",\"seed\":1,\"signature\":\"x\",\"anchor\":[0,64,0],"
            + "\"rootIndex\":0,\"planChambers\":1,\"dockingKeys\":[],\"progress\":{\"startedOnce\":false,"
            + "\"rootMarked\":false,\"stepIndex\":0,\"faceIndex\":0,\"cleanedEdge\":false,\"routeActive\":false},"
            + "\"nodes\":[[0,64,0],[6,64,4]],\"steps\":[[0,1,-1]],\"routes\":[{\"start\":[0,64,0],"
            + "\"vault\":[6,64,4],\"faces\":[[\"X\",1,1,3,64,64]]}]}";
        VaultCorridorCheckpointStore.Data legacy = VaultCorridorCheckpointStore.fromJson(oldJson);
        assertNotNull(legacy);
        assertEquals(NodeKind.VAULT, legacy.nodes().get(0).kind());
        assertEquals(TargetMode.VAULT, legacy.routes().get(0).targetMode());
    }

}
