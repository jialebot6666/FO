package com.fo.addon;

import com.fo.addon.utils.StructurePlacementPure;
import com.fo.addon.vault.TrialChamberVaultPredictor;
import com.seedfinding.mccore.util.pos.CPos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrialChamberVaultPredictorTest {

    @Test
    void predictsStartVaultForKnownSeed() {
        long seed = -7346913998703726680L;
        StructurePlacementPure.Config config = new StructurePlacementPure.Config(
            TrialChamberVaultPredictor.SPACING,
            TrialChamberVaultPredictor.SEPARATION,
            TrialChamberVaultPredictor.SALT,
            false);
        CPos start = StructurePlacementPure.getInRegion(seed, 0, 0, config);
        TrialChamberVaultPredictor.PredictedVault vault = TrialChamberVaultPredictor.predictAt(
            seed, start.getX(), start.getZ(),
            TrialChamberVaultPredictor.structures(),
            TrialChamberVaultPredictor.pools());
        System.out.println("trial start chunk=" + start + " vault=" + vault);
        assertNotNull(vault, "26.1 起点模板应该能推出不详宝库");
        assertTrue(vault.y() >= -80 && vault.y() <= 40, "宝库 Y 应在合理范围");
    }

    @Test
    void fullSimulationContainsStartVault() {
        long seed = -7346913998703726680L;
        StructurePlacementPure.Config config = new StructurePlacementPure.Config(
            TrialChamberVaultPredictor.SPACING,
            TrialChamberVaultPredictor.SEPARATION,
            TrialChamberVaultPredictor.SALT,
            false);
        CPos start = StructurePlacementPure.getInRegion(seed, 0, 0, config);
        TrialChamberVaultPredictor.PredictedVault single = TrialChamberVaultPredictor.predictAt(
            seed, start.getX(), start.getZ(),
            TrialChamberVaultPredictor.structures(),
            TrialChamberVaultPredictor.pools());
        long t0 = System.currentTimeMillis();
        List<TrialChamberVaultPredictor.PredictedVault> all = TrialChamberVaultPredictor.predictAllAt(
            seed, start.getX(), start.getZ(),
            TrialChamberVaultPredictor.structures(),
            TrialChamberVaultPredictor.pools());
        System.out.println("full trial vaults=" + all.size() + " in "
            + (System.currentTimeMillis() - t0) + "ms; start vault=" + single);
        assertFalse(all.isEmpty(), "全量模拟至少应包含起点宝库");
        assertTrue(all.stream().anyMatch(v -> v.x() == single.x()
            && v.y() == single.y() && v.z() == single.z()),
            "全量模拟必须包含单点推演的起点宝库 " + single);
    }

    @Test
    void startWithinRadiusUsesChunkCenter() {
        assertTrue(TrialChamberVaultPredictor.startWithinRadius(0, 0, 8, 8, 1),
            "起点区块中心 (8,8) 与圆心重合，属于范围内");
        assertFalse(TrialChamberVaultPredictor.startWithinRadius(1, 0, 8, 8, 1),
            "相邻区块中心 (24,8) 超出半径 1");
        assertTrue(TrialChamberVaultPredictor.startWithinRadius(0, 0, 0, 0, 16),
            "中心到 (8,8) 约 11.3 格，半径 16 内");
        assertFalse(TrialChamberVaultPredictor.startWithinRadius(1, 0, 0, 0, 16),
            "中心到 (24,8) 约 25.3 格，半径 16 外");
    }

    @Test
    void predictAllRespectsScanRadius() {
        // 玩家在 (224,-512)：起点区块 (14,-32) 中心离这里约 11 格；
        // 相邻区域 (0,-2) 的起点 (18,-59) 中心离这里约 430 格，不能因为区域重叠就算进来。
        long seed = -7346913998703726680L;
        int centerX = 224;
        int centerZ = -512;
        int radius = 128;
        List<TrialChamberVaultPredictor.PredictedVault> all =
            TrialChamberVaultPredictor.predictAll(seed, centerX, centerZ, radius);
        assertFalse(all.isEmpty(), "起点在半径内的试炼之地应该能推演出来");
        for (TrialChamberVaultPredictor.PredictedVault v : all) {
            assertTrue(TrialChamberVaultPredictor.startWithinRadius(
                    v.startChunkX(), v.startChunkZ(), centerX, centerZ, radius),
                "结果里的结构起点必须在扫描半径内：" + v);
        }
    }

    @Test
    void chambersAroundExposeBoundsAndVaults() {
        long seed = -7346913998703726680L;
        List<TrialChamberVaultPredictor.Chamber> chambers =
            TrialChamberVaultPredictor.chambersAround(seed, 56150, 103490, 128);
        TrialChamberVaultPredictor.Chamber chamber = chambers.stream()
            .filter(c -> c.startChunkX() == 3511 && c.startChunkZ() == 6467)
            .findFirst().orElse(null);
        assertNotNull(chamber, "附近应能算出起点区块 (3511,6467) 的试炼之地");
        assertEquals(6, chamber.vaults().size());
        assertTrue(chamber.contains(56141, -34, 103492), "包围盒应包含日志里的宝库位置");
        assertEquals(0.0, chamber.distanceSq(56141, -34, 103492));
    }

    @Test
    void findChamberAtFindsChamberContainingPlayer() {
        long seed = -7346913998703726680L;
        TrialChamberVaultPredictor.Chamber chamber =
            TrialChamberVaultPredictor.findChamberAt(seed, 56150, -20, 103490, 64);
        assertNotNull(chamber);
        assertEquals(3511, chamber.startChunkX());
        assertEquals(6467, chamber.startChunkZ());
        assertTrue(chamber.contains(56150, -20, 103490));
    }
}
