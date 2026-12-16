package com.fo.addon;

import com.fo.addon.vault.TrialChamberRecord;
import com.fo.addon.vault.TrialChamberStore;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 手动选择试炼之地列表的存档/上限/去重/种子约束测试。 */
public class TrialChamberStoreTest {

    private static final String SCOPE = "3c3u.org|minecraft:overworld";

    private static TrialChamberRecord record(int startChunkX, int startChunkZ) {
        List<TrialChamberRecord.Vault> vaults = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            vaults.add(new TrialChamberRecord.Vault(startChunkX * 16 + i, 64, startChunkZ * 16 + i));
        }
        return new TrialChamberRecord(
            startChunkX, startChunkZ,
            0, 0, 0, 100, 100, 100,
            5, 64, 5,
            startChunkX * 16, 64, startChunkZ * 16,
            startChunkX * 16 + 1, 64, startChunkZ * 16,
            2, 3,
            vaults);
    }

    @Test
    void addTenThenFullAndRejectDuplicates() {
        TrialChamberStore store = new TrialChamberStore();
        for (int i = 0; i < TrialChamberStore.MAX_CHAMBERS; i++) {
            assertEquals(TrialChamberStore.AddResult.ADDED, store.add(SCOPE, 123L, record(i, 10)));
        }
        assertEquals(10, store.count(SCOPE));
        assertEquals(123L, store.seed(SCOPE));
        assertEquals(TrialChamberStore.AddResult.FULL, store.add(SCOPE, 123L, record(99, 99)));
        assertEquals(TrialChamberStore.AddResult.DUPLICATE, store.add(SCOPE, 123L, record(3, 10)));
        assertEquals(TrialChamberStore.AddResult.SEED_MISMATCH, store.add(SCOPE, 999L, record(99, 99)));
        assertEquals(10, store.count(SCOPE));
    }

    @Test
    void removeLastAndClearAreScoped() {
        TrialChamberStore store = new TrialChamberStore();
        store.add(SCOPE, 123L, record(1, 1));
        store.add(SCOPE, 123L, record(2, 2));
        store.add("other|overworld", 123L, record(3, 3));

        TrialChamberRecord removed = store.removeLast(SCOPE);
        assertNotNull(removed);
        assertEquals(2, removed.startChunkX());
        assertEquals(1, store.count(SCOPE));
        assertEquals(1, store.count("other|overworld"), "别的服务器+维度不受影响");

        assertEquals(1, store.clear(SCOPE));
        assertEquals(0, store.count(SCOPE));
        assertNull(store.seed(SCOPE), "删空后种子一并清掉");
        assertEquals(1, store.count("other|overworld"));
        assertNull(store.removeLast(SCOPE));
        assertEquals(0, store.clear(SCOPE));
    }

    @Test
    void jsonRoundTripKeepsAllFields() {
        TrialChamberStore store = new TrialChamberStore();
        store.add(SCOPE, -7346913998703726680L, record(3511, 6467));
        store.add(SCOPE, -7346913998703726680L, record(3523, 6442));

        TrialChamberStore loaded = TrialChamberStore.fromJson(store.toJson());
        assertEquals(-7346913998703726680L, loaded.seed(SCOPE));
        assertEquals(store.chambers(SCOPE), loaded.chambers(SCOPE));
        assertEquals(2, loaded.count(SCOPE));
    }

    @Test
    void badJsonBecomesEmpty() {
        assertTrue(TrialChamberStore.fromJson("not json").chambers(SCOPE).isEmpty());
        assertTrue(TrialChamberStore.fromJson("{\"scopes\":{\"x\":{\"chambers\":[{}]}}}")
            .chambers("x").isEmpty(), "缺字段的记录直接丢掉");
        assertTrue(TrialChamberStore.fromJson("").chambers(SCOPE).isEmpty());
    }
}
