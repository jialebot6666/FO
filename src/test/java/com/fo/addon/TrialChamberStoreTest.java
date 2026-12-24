package com.fo.addon;

import com.fo.addon.vault.TrialChamberRecord;
import com.fo.addon.vault.TrialChamberStore;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test
    void removeAtCanDeleteAnyNumberAndKeepsRemainingOrder() {
        TrialChamberStore store = new TrialChamberStore();
        store.add(SCOPE, 123L, record(1, 1));
        store.add(SCOPE, 123L, record(2, 2));
        store.add(SCOPE, 123L, record(3, 3));
        store.add(SCOPE, 123L, record(4, 4));
        store.add("other|overworld", 123L, record(9, 9));

        TrialChamberRecord removed = store.removeAt(SCOPE, 1);
        assertNotNull(removed);
        assertEquals(2, removed.startChunkX(), "删的是原 2 号，而不是只能删最后一号");
        assertEquals(List.of(1, 3, 4), store.chambers(SCOPE).stream().map(TrialChamberRecord::startChunkX).toList(),
            "剩余试炼之地保持原顺序，自动前移成新的1/2/3号");
        assertEquals(3, store.count(SCOPE));
        assertEquals(123L, store.seed(SCOPE), "没删空时种子保留");
        assertEquals(1, store.count("other|overworld"), "其他作用域不受影响");
        assertTrue(store.isDirty());

        // 中间删号后，新记录仍然追加在末尾，不会填回被删的旧位置。
        assertEquals(TrialChamberStore.AddResult.ADDED, store.add(SCOPE, 123L, record(5, 5)));
        assertEquals(List.of(1, 3, 4, 5), store.chambers(SCOPE).stream().map(TrialChamberRecord::startChunkX).toList());
    }

    @Test
    void removeAtRejectsOutOfRangeAndEmptyingClearsSeed() {
        TrialChamberStore store = new TrialChamberStore();
        store.add(SCOPE, 456L, record(1, 1));
        store.add(SCOPE, 456L, record(2, 2));
        assertNull(store.removeAt(SCOPE, -1));
        assertNull(store.removeAt(SCOPE, 2));
        assertNull(store.removeAt("missing", 0));
        assertEquals(2, store.count(SCOPE), "越界不能改列表");

        assertEquals(2, store.removeAt(SCOPE, 1).startChunkX());
        assertEquals(1, store.removeAt(SCOPE, 0).startChunkX(), "只剩一座时也能删掉任意（当前唯一的）号");
        assertEquals(0, store.count(SCOPE));
        assertNull(store.seed(SCOPE), "删空后同步清掉该作用域种子");
        assertNull(store.chambers(SCOPE).stream().findFirst().orElse(null));
    }

    @Test
    void replaceChambersPersistsActualScannedVaultsAndCanRemoveInvalidOnes() {
        TrialChamberStore store = new TrialChamberStore();
        TrialChamberRecord first = record(1, 1);
        TrialChamberRecord second = record(2, 2);
        TrialChamberRecord third = record(3, 3);
        store.add(SCOPE, 789L, first);
        store.add(SCOPE, 789L, second);
        store.add(SCOPE, 789L, third);
        store.add("other|overworld", 789L, record(9, 9));

        TrialChamberRecord repairedSecond = second.withActualVaults(
            List.of(new TrialChamberRecord.Vault(40, -25, 103066)));
        List<TrialChamberRecord> next = List.of(first, repairedSecond);
        assertTrue(store.replaceChambers(SCOPE, next));
        assertEquals(next, store.chambers(SCOPE), "无效第三座被移除，第二座只留下现场实扫真实坐标");
        assertEquals(789L, store.seed(SCOPE));
        assertEquals(1, store.count("other|overworld"));
        assertTrue(store.isDirty());
        assertFalse(store.replaceChambers(SCOPE, next), "内容相同不重复置脏");
        TrialChamberStore loaded = TrialChamberStore.fromJson(store.toJson());
        assertEquals(next, loaded.chambers(SCOPE), "纠正后的真实坐标表必须落盘可读回");

        assertTrue(store.replaceChambers(SCOPE, List.of()));
        assertEquals(0, store.count(SCOPE));
        assertNull(store.seed(SCOPE));
        assertEquals(1, store.count("other|overworld"));
        assertFalse(store.replaceChambers("missing", List.of()));
    }
}
