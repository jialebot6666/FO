package com.fo.addon;

import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorNetwork.Node;
import com.fo.addon.vault.CorridorNetwork.Step;
import com.fo.addon.vault.VaultCorridorCheckpointStore;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 冻结图纸与施工面深度往返：重开必须逐面一致，才能沿原路续挖。 */
public class VaultCorridorCheckpointStoreTest {

    @Test
    void frozenRoutesAndProgressRoundTripExactly() {
        CorridorGeometry.Route first = CorridorGeometry.planRoute(1, 64, 0, 10, 64, 0);
        CorridorGeometry.Route second = CorridorGeometry.planRoute(first.exitStand()[0], first.exitStand()[1],
            first.exitStand()[2], 30, 64, 0);
        assertNotNull(first);
        assertNotNull(second);
        // 实际冻结图纸来自 CorridorPlan：跨段边界若换向也会带拐角补格，读回重算必须一致。
        List<CorridorGeometry.Route> expectedRoutes =
            CorridorGeometry.attachCornersAcrossRoutes(List.of(first, second));
        first = expectedRoutes.get(0);
        second = expectedRoutes.get(1);
        List<Node> nodes = List.of(new Node(0, 64, 0), new Node(10, 64, 0), new Node(30, 64, 0));
        List<Step> steps = List.of(new Step(0, 1, -1), new Step(1, 2, -1));
        VaultCorridorCheckpointStore.Data data = new VaultCorridorCheckpointStore.Data(
            "mc.example|minecraft:overworld", -7346913998703726680L, "chamber-sig-v1",
            1, 64, 0, 0, 3, nodes, steps, List.of(first, second), List.of(1234567890123L, 42L),
            true, true, 1, first.faces().size() + 3, true, true);

        String json = VaultCorridorCheckpointStore.toJson(data);
        VaultCorridorCheckpointStore.Data parsed = VaultCorridorCheckpointStore.fromJson(json);
        assertNotNull(parsed);
        assertEquals(data.scope(), parsed.scope());
        assertEquals(data.seed(), parsed.seed());
        assertEquals(data.signature(), parsed.signature());
        assertEquals(1, parsed.anchorX());
        assertEquals(64, parsed.anchorY());
        assertEquals(0, parsed.anchorZ());
        assertEquals(0, parsed.rootIndex());
        assertEquals(3, parsed.planChambers());
        assertEquals(nodes, parsed.nodes());
        assertEquals(steps, parsed.steps());
        assertEquals(data.dockingKeys(), parsed.dockingKeys());
        assertTrue(parsed.startedOnce());
        assertTrue(parsed.rootMarked());
        assertEquals(1, parsed.stepIndex());
        assertEquals(first.faces().size() + 3, parsed.faceIndex());
        assertTrue(parsed.cleanedEdge());
        assertTrue(parsed.routeActive());
        assertEquals(2, parsed.routes().size());
        for (int i = 0; i < 2; i++) {
            CorridorGeometry.Route expected = i == 0 ? first : second;
            CorridorGeometry.Route actual = parsed.routes().get(i);
            assertEquals(expected.faces(), actual.faces(), "第 " + (i + 1) + " 段每一面都要原样恢复");
            assertEquals(expected.startX(), actual.startX());
            assertEquals(expected.startY(), actual.startY());
            assertEquals(expected.startZ(), actual.startZ());
            assertEquals(expected.vaultX(), actual.vaultX());
            assertEquals(expected.vaultY(), actual.vaultY());
            assertEquals(expected.vaultZ(), actual.vaultZ());
            assertEquals(expected.exitStand()[0], actual.exitStand()[0]);
            assertEquals(expected.exitStand()[1], actual.exitStand()[1]);
            assertEquals(expected.exitStand()[2], actual.exitStand()[2]);
        }
    }

    @Test
    void brokenOrInconsistentCheckpointIsRejectedNotTrusted() {
        assertNull(VaultCorridorCheckpointStore.fromJson(null));
        assertNull(VaultCorridorCheckpointStore.fromJson(""));
        assertNull(VaultCorridorCheckpointStore.fromJson("{broken"));
        assertNull(VaultCorridorCheckpointStore.fromJson("{\"version\":999}"));
        assertFalse(VaultCorridorCheckpointStore.toJson(new VaultCorridorCheckpointStore.Data(
            "s", 1, "sig", 0, 64, 0, 0, 1, List.of(new Node(0, 64, 0)),
            List.of(), List.of(), List.of(), false, false, 0, 0, false, false)).isEmpty());
        // routes 与 steps 数量不一致的坏快照必须整体拒绝，不能拿半份图纸开工。
        String bad = "{\"version\":1,\"scope\":\"s\",\"seed\":1,\"signature\":\"x\",\"anchor\":[0,64,0],"
            + "\"rootIndex\":0,\"planChambers\":1,\"dockingKeys\":[],\"progress\":{\"startedOnce\":false,"
            + "\"rootMarked\":false,\"stepIndex\":0,\"faceIndex\":0,\"cleanedEdge\":false,\"routeActive\":false},"
            + "\"nodes\":[[0,64,0]],\"steps\":[[0,1,-1]],\"routes\":[]}";
        assertNull(VaultCorridorCheckpointStore.fromJson(bad));
    }

    @Test
    void turnCornerFillSurvivesCheckpointRoundTrip() {
        CorridorGeometry.Route turn = CorridorGeometry.planRoute(0, 64, 0, 6, 64, 4);
        assertNotNull(turn);
        CorridorGeometry.Face turnFace = turn.faces().get(3);
        assertEquals(4, turnFace.corner().air().size(), "转弯面应有外侧两列 × 两层空气补格");
        assertEquals(1, turnFace.corner().floor().size(), "转弯面应补 (-1,63,4) 地板");

        VaultCorridorCheckpointStore.Data data = new VaultCorridorCheckpointStore.Data(
            "mc.example|minecraft:overworld", 1L, "sig",
            0, 64, 0, 0, 1,
            List.of(new Node(0, 64, 0), new Node(6, 64, 4)),
            List.of(new Step(0, 1, -1)),
            List.of(turn), List.of(), false, false, 0, 0, false, false);
        VaultCorridorCheckpointStore.Data parsed = VaultCorridorCheckpointStore.fromJson(
            VaultCorridorCheckpointStore.toJson(data));
        assertNotNull(parsed);
        assertEquals(turn.faces(), parsed.routes().get(0).faces(), "读回后拐角补格必须原样恢复");
        assertEquals(turnFace.corner(), parsed.routes().get(0).faces().get(3).corner());
    }
}
