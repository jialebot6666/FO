package com.fo.addon;

import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorGeometry.Axis;
import com.fo.addon.vault.CorridorGeometry.Face;
import com.fo.addon.vault.VaultConnectionEvidence;
import com.fo.addon.vault.VaultConnectionEvidence.Cell;
import com.fo.addon.vault.VaultConnectionEvidence.Evidence;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** “已连”看现场到达面，不再只看本地白名单。 */
public class VaultConnectionEvidenceTest {

    private static String key(int[] b) {
        return b[0] + "," + b[1] + "," + b[2];
    }

    private static String key(int x, int y, int z) {
        return x + "," + y + "," + z;
    }

    /** 模拟盾构机完成一面后的世界：除宝库本体外通道是空气，地板和背排是海晶灯，其余实心。 */
    private static final class FakeWorld implements VaultConnectionEvidence.Probe {
        final Set<String> air = new HashSet<>();
        final Set<String> floor = new HashSet<>();
        final Set<String> unknown = new HashSet<>();

        void addCompletedFace(int vx, int vy, int vz) {
            Face face = new Face(Axis.X, 1, vx, CorridorGeometry.rightCenter(Axis.X, 1, vz), vy, vy);
            for (int[] b : CorridorGeometry.faceBlocks(face)) {
                if (b[0] == vx && b[1] == vy && b[2] == vz) continue;
                air.add(key(b));
            }
            for (int[] b : CorridorGeometry.floorBlocks(face)) floor.add(key(b));
            for (int[] b : CorridorGeometry.backRowBlocks(face)) floor.add(key(b));
        }

        @Override
        public Cell cell(int x, int y, int z) {
            String k = key(x, y, z);
            if (unknown.contains(k)) return Cell.UNKNOWN;
            if (air.contains(k)) return Cell.AIR;
            if (floor.contains(k)) return Cell.FLOOR;
            return Cell.OTHER;
        }
    }

    @Test
    void completedArrivalFaceIsPhysicalEvidence() {
        FakeWorld world = new FakeWorld();
        world.addCompletedFace(10, 64, 5);
        assertEquals(Evidence.PRESENT, VaultConnectionEvidence.arrival(10, 64, 5, world));
    }

    @Test
    void missingFloorOrBlockedTunnelIsNotEvidence() {
        FakeWorld noFloor = new FakeWorld();
        noFloor.addCompletedFace(10, 64, 5);
        noFloor.floor.remove(key(10, 63, 4));
        assertEquals(Evidence.ABSENT, VaultConnectionEvidence.arrival(10, 64, 5, noFloor),
            "只挖了空间没铺完海晶灯地板不算已连");

        FakeWorld blocked = new FakeWorld();
        blocked.addCompletedFace(10, 64, 5);
        blocked.air.remove(key(10, 65, 4));
        assertEquals(Evidence.ABSENT, VaultConnectionEvidence.arrival(10, 64, 5, blocked),
            "头顶通道仍被实心方块挡住不算已连");
    }

    @Test
    void unloadedRequiredCellMakesEvidenceUnknown() {
        FakeWorld world = new FakeWorld();
        world.addCompletedFace(10, 64, 5);
        world.air.remove(key(10, 65, 4));
        world.unknown.add(key(10, 65, 4));
        assertEquals(Evidence.UNKNOWN, VaultConnectionEvidence.arrival(10, 64, 5, world),
            "区块没加载完不能武断当作没有施工痕迹");
    }

    @Test
    void chamberWithAllButOneArrivalFacesIsCompleteWithRootInferred() {
        int[][] vaults = {{0, 64, 0}, {30, 64, 0}, {60, 64, 0}};
        FakeWorld world = new FakeWorld();
        world.addCompletedFace(30, 64, 0);
        world.addCompletedFace(60, 64, 0);
        VaultConnectionEvidence.ChamberEvidence r = VaultConnectionEvidence.inspect(
            List.of(vaults[0], vaults[1], vaults[2]), world);
        assertTrue(r.complete(), "三座宝库有两处到达面，剩下那座就是没有到达面的根宝库");
        assertEquals(0, r.inferredRoot());
        assertEquals(List.of(Evidence.ABSENT, Evidence.PRESENT, Evidence.PRESENT), r.arrivals());
        assertEquals(List.of(true, true, true), r.connected());
    }

    @Test
    void partialInternalChainOnlyMarksVaultsWithRealEvidence() {
        int[][] vaults = {{0, 64, 0}, {30, 64, 0}, {60, 64, 0}};
        FakeWorld world = new FakeWorld();
        world.addCompletedFace(30, 64, 0);
        VaultConnectionEvidence.ChamberEvidence r = VaultConnectionEvidence.inspect(
            List.of(vaults[0], vaults[1], vaults[2]), world);
        assertFalse(r.complete());
        assertEquals(-1, r.inferredRoot());
        assertEquals(List.of(false, true, false), r.connected());
    }

    @Test
    void allArrivalFacesMeansCompleteWithoutRootException() {
        int[][] vaults = {{0, 64, 0}, {30, 64, 0}};
        FakeWorld world = new FakeWorld();
        world.addCompletedFace(0, 64, 0);
        world.addCompletedFace(30, 64, 0);
        VaultConnectionEvidence.ChamberEvidence r = VaultConnectionEvidence.inspect(
            List.of(vaults[0], vaults[1]), world);
        assertTrue(r.complete());
        assertEquals(-1, r.inferredRoot());
        assertEquals(List.of(true, true), r.connected());
    }

    @Test
    void unknownRootStillAllowsInferenceWhenEveryOtherVaultHasArrivalEvidence() {
        int[][] vaults = {{0, 64, 0}, {30, 64, 0}, {60, 64, 0}};
        FakeWorld world = new FakeWorld();
        world.addCompletedFace(30, 64, 0);
        world.addCompletedFace(60, 64, 0);
        world.addCompletedFace(0, 64, 0);
        world.air.remove(key(0, 65, 0));
        world.unknown.add(key(0, 65, 0));
        VaultConnectionEvidence.ChamberEvidence r = VaultConnectionEvidence.inspect(
            List.of(vaults[0], vaults[1], vaults[2]), world);
        assertTrue(r.complete(), "另外两座都已留下到达面，未加载的第三座只能是无到达面的根宝库");
        assertEquals(0, r.inferredRoot());
        assertEquals(Evidence.UNKNOWN, r.arrivals().get(0));
        assertEquals(List.of(true, true, true), r.connected());
    }

    @Test
    void unknownVaultWithOnlyPartialEvidenceDoesNotCompleteChamber() {
        int[][] vaults = {{0, 64, 0}, {30, 64, 0}, {60, 64, 0}};
        FakeWorld world = new FakeWorld();
        world.addCompletedFace(30, 64, 0);
        world.addCompletedFace(0, 64, 0);
        world.air.remove(key(0, 65, 0));
        world.unknown.add(key(0, 65, 0));
        VaultConnectionEvidence.ChamberEvidence r = VaultConnectionEvidence.inspect(
            List.of(vaults[0], vaults[1], vaults[2]), world);
        assertFalse(r.complete(), "只有一片到达面且另一个未知，不能推断整座完工");
        assertEquals(Evidence.UNKNOWN, r.arrivals().get(0));
        assertEquals(List.of(false, true, false), r.connected());
    }
}
