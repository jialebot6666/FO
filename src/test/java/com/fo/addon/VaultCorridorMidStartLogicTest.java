package com.fo.addon;

import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorGeometry.Route;
import com.fo.addon.vault.VaultCorridorMidStartLogic;
import com.fo.addon.vault.VaultCorridorMidStartLogic.Snap;
import com.fo.addon.vault.CorridorNetwork;
import com.fo.addon.vault.VaultCorridorCheckpointStore;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 中途任意点启动的纯逻辑：吸附最近路线面、进度、边界校验。 */
public class VaultCorridorMidStartLogicTest {
    private static List<Route> sampleRoutes() {
        Route a = CorridorGeometry.planRoute(0, 64, 0, 10, 64, 0); // +X 10 面
        assertNotNull(a);
        Route b = CorridorGeometry.planRoute(10, 64, 0, 10, 64, 8); // +Z 8 面
        assertNotNull(b);
        return List.of(a, b);
    }

    @Test
    void snapsToNearestFaceStandPosition() {
        List<Route> routes = sampleRoutes();
        int nA = routes.get(0).faces().size();
        int nB = routes.get(1).faces().size();
        int total = nA + nB;
        // 站在第一段第 4 面（0 基 3）的站位上 → 精确命中该面
        int[] stand = VaultCorridorMidStartLogic.standOf(routes, 0, 3);
        assertNotNull(stand);
        Snap snap = VaultCorridorMidStartLogic.snap(routes, stand[0], stand[1], stand[2], 16);
        assertNotNull(snap);
        assertEquals(0, snap.step());
        assertEquals(3, snap.face());
        assertEquals(0, snap.distance());
        assertEquals(3, snap.facesBefore());
        assertEquals(total, snap.totalFaces());
        assertEquals(total - 3, snap.facesRemaining());
    }

    @Test
    void snapsInLaterRouteAndComputesProgress() {
        List<Route> routes = sampleRoutes();
        int nA = routes.get(0).faces().size();
        int nB = routes.get(1).faces().size();
        int total = nA + nB;
        int[] stand = VaultCorridorMidStartLogic.standOf(routes, 1, 2);
        assertNotNull(stand);
        // 偏移 1 格仍能吸附到同一面
        Snap snap = VaultCorridorMidStartLogic.snap(routes, stand[0] + 1, stand[1], stand[2], 16);
        assertNotNull(snap);
        assertEquals(1, snap.step());
        assertEquals(2, snap.face());
        assertEquals(1, snap.distance());
        assertEquals(nA + 2, snap.facesBefore(), "第一段全部面 + 本段前 2 面");
        assertEquals(total, snap.totalFaces());
        assertEquals(Math.round((nA + 2) * 100.0 / total), snap.percentBefore());
    }

    @Test
    void tooFarOrInvalidReturnsNull() {
        List<Route> routes = sampleRoutes();
        assertNull(VaultCorridorMidStartLogic.snap(routes, 1000, 64, 1000, 16));
        assertNull(VaultCorridorMidStartLogic.snap(List.of(), 0, 64, 0, 16));
        assertNull(VaultCorridorMidStartLogic.snap(null, 0, 64, 0, 16));
    }

    @Test
    void nullRoutesAreSkippedButKeepIndexes() {
        Route a = CorridorGeometry.planRoute(0, 64, 0, 10, 64, 0);
        Route c = CorridorGeometry.planRoute(10, 64, 0, 10, 64, 8);
        List<Route> routes = Arrays.asList(a, null, c);
        assertNotNull(a);
        assertNotNull(c);
        int nA = a.faces().size();
        int nC = c.faces().size();
        int[] stand = VaultCorridorMidStartLogic.standOf(routes, 2, 0);
        assertNotNull(stand);
        Snap snap = VaultCorridorMidStartLogic.snap(routes, stand[0], stand[1], stand[2], 16);
        assertNotNull(snap);
        assertEquals(2, snap.step());
        assertEquals(0, snap.face());
        assertEquals(nA, snap.facesBefore());
        assertEquals(nA + nC, snap.totalFaces());
    }

    @Test
    void boundsValidation() {
        List<Route> routes = sampleRoutes();
        int nA = routes.get(0).faces().size();
        int nB = routes.get(1).faces().size();
        assertTrue(VaultCorridorMidStartLogic.validFace(routes, 0, 0));
        assertTrue(VaultCorridorMidStartLogic.validFace(routes, 1, nB - 1));
        assertNull(VaultCorridorMidStartLogic.standOf(routes, 1, nB));
        assertNull(VaultCorridorMidStartLogic.standOf(routes, 2, 0));
        assertNull(VaultCorridorMidStartLogic.standOf(routes, -1, 0));
        assertEquals(0, VaultCorridorMidStartLogic.totalFaces(null));
        assertEquals(nA + nB, VaultCorridorMidStartLogic.totalFaces(routes));
    }
    @Test
    void checkpointRoundTripKeepsMidStartAndRejectsOutOfRange() {
        Route a = CorridorGeometry.planRoute(0, 64, 0, 10, 64, 0);
        assertNotNull(a);
        VaultCorridorCheckpointStore.Data data = new VaultCorridorCheckpointStore.Data(
            "s", 1L, "sig", 0, 64, 0, 0, 1,
            List.of(new CorridorNetwork.Node(0, 64, 0), new CorridorNetwork.Node(10, 64, 0)),
            List.of(new CorridorNetwork.Step(0, 1, -1)), List.of(a), List.of(),
            false, false, 0, 0, false, false, true, 0, 2);
        String json = VaultCorridorCheckpointStore.toJson(data);
        VaultCorridorCheckpointStore.Data parsed = VaultCorridorCheckpointStore.fromJson(json);
        assertNotNull(parsed);
        assertTrue(parsed.midStartActive());
        assertEquals(0, parsed.midStartStep());
        assertEquals(2, parsed.midStartFace());
        // 面下标越界的中途点属于坏快照，整体拒绝
        String bad = json.replace("\"midStart\":[0,2]", "\"midStart\":[0,999]");
        assertNull(VaultCorridorCheckpointStore.fromJson(bad));
        // 旧 18 参构造器写入的不带 midStart，读回默认未启用
        VaultCorridorCheckpointStore.Data legacy = new VaultCorridorCheckpointStore.Data(
            "s", 1L, "sig", 0, 64, 0, 0, 1,
            List.of(new CorridorNetwork.Node(0, 64, 0), new CorridorNetwork.Node(10, 64, 0)),
            List.of(new CorridorNetwork.Step(0, 1, -1)), List.of(a), List.of(),
            false, false, 0, 0, false, false);
        VaultCorridorCheckpointStore.Data legacyBack = VaultCorridorCheckpointStore.fromJson(
            VaultCorridorCheckpointStore.toJson(legacy));
        assertNotNull(legacyBack);
        assertTrue(!legacyBack.midStartActive());
        assertEquals(-1, legacyBack.midStartStep());
    }

}
