package com.fo.addon;

import com.fo.addon.utils.StructurePlacementPure;
import com.fo.addon.vault.TrialChamberVaultPredictor;
import com.seedfinding.mccore.util.pos.CPos;
import org.junit.jupiter.api.Test;

import java.util.List;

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
}
