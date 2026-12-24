package com.fo.addon;

import com.fo.addon.vault.TrialChamberFieldScan;
import com.fo.addon.vault.TrialChamberFieldScan.Action;
import com.fo.addon.vault.TrialChamberFieldScan.Box;
import com.fo.addon.vault.TrialChamberRecord;
import com.fo.addon.vault.TrialChamberVaultPredictor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 8.2p10：旧记录只命中部分推演时，必须按现场实扫真实宝库纠正，不能再拿推演表出假路线。 */
public class TrialChamberFieldScanTest {

    private static TrialChamberRecord record(int verifiedCount, List<TrialChamberRecord.Vault> vaults) {
        return new TrialChamberRecord(3553, 6444,
            56790, -45, 103023, 56896, -5, 103115,
            56811, -23, 103108,
            vaults.get(0).x(), vaults.get(0).y(), vaults.get(0).z(),
            56811, -23, 103108,
            verifiedCount, 7, vaults);
    }

    @Test
    void partialPredictionIsRepairedWithActualPositionsOrRemovedWhenEmpty() {
        List<TrialChamberRecord.Vault> predicted = new ArrayList<>();
        for (int i = 0; i < 7; i++) predicted.add(new TrialChamberRecord.Vault(56800 + i, -23, 103050 + i));
        TrialChamberRecord legacyPartial = record(1, predicted);

        assertEquals(Action.REPLACE_WITH_ACTUAL, TrialChamberFieldScan.decide(legacyPartial, true, 2),
            "加载完整且实扫有真实宝库：不能用原来的7个推演点，只能替换成真实坐标");
        assertEquals(Action.REMOVE_INVALID, TrialChamberFieldScan.decide(legacyPartial, true, 0),
            "加载完整但一个真实宝库都没有：移除失效记录");
        assertEquals(Action.WAIT_FOR_CHUNKS, TrialChamberFieldScan.decide(legacyPartial, false, 0),
            "范围未加载完不能武断删除，也不能把未核实推演点拿去规划");
        assertEquals(Action.WAIT_FOR_CHUNKS, TrialChamberFieldScan.decide(legacyPartial, false, 2));
    }

    @Test
    void fullyVerifiedRecordStaysTrustedWhenChunksAreUnloaded() {
        List<TrialChamberRecord.Vault> actual = List.of(
            new TrialChamberRecord.Vault(56805, -29, 103099),
            new TrialChamberRecord.Vault(56842, -18, 103076));
        TrialChamberRecord verified = record(2, actual);
        assertTrue(verified.fullyFieldVerified());
        assertEquals(Action.TRUST_STORED, TrialChamberFieldScan.decide(verified, false, 0));
        assertEquals(Action.TRUST_STORED, TrialChamberFieldScan.decide(verified, true, 0));
    }

    @Test
    void repairKeepsRecordIdentityButReplacesVaultsAndVerificationCount() {
        List<TrialChamberRecord.Vault> predicted = List.of(
            new TrialChamberRecord.Vault(56801, -23, 103101),
            new TrialChamberRecord.Vault(56802, -23, 103102));
        TrialChamberRecord old = record(1, predicted);
        List<TrialChamberRecord.Vault> actual = List.of(new TrialChamberRecord.Vault(56820, -18, 103080));
        TrialChamberRecord fixed = old.withActualVaults(actual);
        assertEquals(actual, fixed.vaults());
        assertEquals(1, fixed.vaultCount());
        assertEquals(1, fixed.verifiedCount(), "修复后的 verified 必须等于真实扫描数量，才能被之后信任");
        assertEquals(1, fixed.loadedCount());
        assertTrue(fixed.fullyFieldVerified());
        assertEquals(3553, fixed.startChunkX());
        assertEquals(6444, fixed.startChunkZ());
        assertEquals(old.minX(), fixed.minX());
        assertEquals(old.maxX(), fixed.maxX());
        assertEquals(old.confirmX(), fixed.confirmX());
        assertEquals(old.entryX(), fixed.entryX());
        assertEquals(old.anchorX(), fixed.anchorX());
        assertFalse(old.fullyFieldVerified(), "旧记录本身不能因调用修复被悄悄当成已验证");
    }

    @Test
    void scanBoxCoversHorizontalMarginAndChunkBounds() {
        Box box = TrialChamberFieldScan.box(56896, 103115, 56790, 103023);
        assertEquals(56774, box.minX());
        assertEquals(103007, box.minZ());
        assertEquals(56912, box.maxX());
        assertEquals(103131, box.maxZ());
        assertTrue(box.contains(56843, 103069));
        assertTrue(box.contains(56774, 103007));
        assertTrue(box.contains(56912, 103131));
        assertFalse(box.contains(56773, 103069));
        assertFalse(box.contains(56843, 103132));
        assertEquals(box.minX() >> 4, box.minChunkX());
        assertEquals(box.maxX() >> 4, box.maxChunkX());
        assertEquals(box.minZ() >> 4, box.minChunkZ());
        assertEquals(box.maxZ() >> 4, box.maxChunkZ());
    }

    @Test
    void actualVaultsAreDeduplicatedAndSortedDeterministically() {
        TrialChamberRecord.Vault a = new TrialChamberRecord.Vault(56820, -18, 103080);
        TrialChamberRecord.Vault b = new TrialChamberRecord.Vault(56805, -29, 103099);
        TrialChamberRecord.Vault c = new TrialChamberRecord.Vault(56805, -29, 103090);
        List<TrialChamberRecord.Vault> sorted = TrialChamberFieldScan.sortedDistinct(List.of(a, b, a, c, b));
        assertEquals(List.of(c, b, a), sorted, "按 x、再 y、再 z 升序：同 x/y 时 z=103090 在 z=103099 前");
    }

    @Test
    void predictionHitsAreCountedAgainstActualVaultsNotStoredList() {
        List<TrialChamberVaultPredictor.PredictedVault> predicted = List.of(
            new TrialChamberVaultPredictor.PredictedVault(56805, -29, 103099, 3553, 6444),
            new TrialChamberVaultPredictor.PredictedVault(56810, -23, 103090, 3553, 6444),
            new TrialChamberVaultPredictor.PredictedVault(56820, -18, 103080, 3553, 6444),
            new TrialChamberVaultPredictor.PredictedVault(56830, -18, 103070, 3553, 6444));
        List<TrialChamberRecord.Vault> actual = List.of(
            new TrialChamberRecord.Vault(56820, -18, 103080),
            new TrialChamberRecord.Vault(56805, -29, 103099),
            new TrialChamberRecord.Vault(56890, -10, 103030));
        assertEquals(2, TrialChamberFieldScan.countPredictedMatches(predicted, actual),
            "现场3个真实宝库中只有2个与推演坐标重合；必须记录现场3个而不是推演4个");
    }
}
