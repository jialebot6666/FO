package com.fo.addon;

import com.fo.addon.utils.WindBurstMergeLogic;
import com.fo.addon.utils.WindBurstMergeLogic.Pull;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 风爆附魔书合成纯逻辑（{@link WindBurstMergeLogic}）的单元测试。 */
class WindBurstMergeLogicTest {

    // ---------- mergeResult ----------

    @Test
    void 同级一阶升二阶_二级升三级() {
        assertEquals(2, WindBurstMergeLogic.mergeResult(1, 1));
        assertEquals(3, WindBurstMergeLogic.mergeResult(2, 2));
    }

    @Test
    void 不同级_满级_非法等级都不能合() {
        assertEquals(0, WindBurstMergeLogic.mergeResult(1, 2));
        assertEquals(0, WindBurstMergeLogic.mergeResult(2, 1));
        assertEquals(0, WindBurstMergeLogic.mergeResult(3, 3));
        assertEquals(0, WindBurstMergeLogic.mergeResult(3, 1));
        assertEquals(0, WindBurstMergeLogic.mergeResult(0, 0));
        assertEquals(0, WindBurstMergeLogic.mergeResult(-1, -1));
        assertEquals(0, WindBurstMergeLogic.mergeResult(4, 4));
    }

    // ---------- pairToMerge ----------

    @Test
    void 背包优先合高等级的一对() {
        // 只有 1 对 I
        assertEquals(1, WindBurstMergeLogic.pairToMerge(new int[]{0, 2, 0, 0}));
        // 2 本 I + 2 本 II：先合 II
        assertEquals(2, WindBurstMergeLogic.pairToMerge(new int[]{0, 2, 2, 0}));
        // 只有 1 本 II + 2 本 I：只能合 I
        assertEquals(1, WindBurstMergeLogic.pairToMerge(new int[]{0, 2, 1, 0}));
        // 都不成对
        assertEquals(0, WindBurstMergeLogic.pairToMerge(new int[]{0, 1, 1, 0}));
        assertEquals(0, WindBurstMergeLogic.pairToMerge(new int[]{0, 1, 0, 0}));
        // 只有 III 不参与合成
        assertEquals(0, WindBurstMergeLogic.pairToMerge(new int[]{0, 0, 0, 5}));
        assertEquals(0, WindBurstMergeLogic.pairToMerge(null));
    }

    // ---------- planPull ----------

    @Test
    void 空背包时从箱里补两本一级() {
        Pull pull = WindBurstMergeLogic.planPull(new int[4], new int[]{0, 3, 0, 0});
        assertTrue(pull.has());
        assertEquals(1, pull.level());
        assertEquals(2, pull.count());
    }

    @Test
    void 背包有一本二级时优先补一本二级() {
        Pull pull = WindBurstMergeLogic.planPull(new int[]{0, 0, 1, 0}, new int[]{0, 2, 1, 0});
        assertTrue(pull.has());
        assertEquals(2, pull.level());
        assertEquals(1, pull.count());
    }

    @Test
    void 箱里没有二级时背包的一本一级补成一对() {
        Pull pull = WindBurstMergeLogic.planPull(new int[]{0, 1, 0, 0}, new int[]{0, 1, 0, 0});
        assertEquals(1, pull.level());
        assertEquals(1, pull.count());
    }

    @Test
    void 背包只有一本二级但箱里够两本一级时补两本一级凑第二本二级() {
        Pull pull = WindBurstMergeLogic.planPull(new int[]{0, 0, 1, 0}, new int[]{0, 2, 0, 0});
        assertEquals(1, pull.level());
        assertEquals(2, pull.count());
    }

    @Test
    void 背包没有书但箱里够两本二级时直接补两本二级() {
        Pull pull = WindBurstMergeLogic.planPull(new int[4], new int[]{0, 1, 2, 0});
        assertEquals(2, pull.level());
        assertEquals(2, pull.count());
    }

    @Test
    void 背包已有能合的一对时不再补书() {
        Pull pull = WindBurstMergeLogic.planPull(new int[]{0, 2, 0, 0}, new int[]{0, 2, 0, 0});
        assertFalse(pull.has());
    }

    @Test
    void 箱里的书凑不成对时返回空计划() {
        assertFalse(WindBurstMergeLogic.planPull(new int[4], new int[]{0, 1, 0, 0}).has());
        assertFalse(WindBurstMergeLogic.planPull(new int[4], new int[]{0, 0, 1, 0}).has());
        // 有 1 本 II 且有 3 本 I：补两本 I 合出第二本 II → 可成对，应返回 Pull(1,2)
        Pull pull = WindBurstMergeLogic.planPull(new int[]{0, 0, 1, 0}, new int[]{0, 3, 0, 0});
        assertEquals(1, pull.level());
        assertEquals(2, pull.count());
        // 箱子里只有一本 II + 一本 I 时凑不出任何一对
        assertFalse(WindBurstMergeLogic.planPull(new int[4], new int[]{0, 1, 1, 0}).has());
        assertFalse(WindBurstMergeLogic.planPull(null, new int[4]).has());
        assertFalse(WindBurstMergeLogic.planPull(new int[4], null).has());
    }

    // ---------- countLevels / pickSlots ----------

    @Test
    void 统计槽位里的书本数量并挑出槽位下标() {
        int[] slots = {1, 0, 2, 1, 3, 1, 0, 2};
        int[] counts = WindBurstMergeLogic.countLevels(slots);
        assertArrayEquals(new int[]{0, 3, 2, 1}, counts);

        assertEquals(List.of(0, 3), WindBurstMergeLogic.pickSlots(slots, 1, 2));
        assertEquals(List.of(2, 7), WindBurstMergeLogic.pickSlots(slots, 2, 5));
        assertEquals(List.of(4), WindBurstMergeLogic.pickSlots(slots, 3, 1));
        assertTrue(WindBurstMergeLogic.pickSlots(slots, 1, 0).isEmpty());
        assertTrue(WindBurstMergeLogic.pickSlots(slots, 1, -1).isEmpty());
        assertTrue(WindBurstMergeLogic.pickSlots(slots, 4, 1).isEmpty());
        assertArrayEquals(new int[]{0, 0, 0, 0}, WindBurstMergeLogic.countLevels(null));
    }

    // ---------- simulateMergeAll ----------

    @Test
    void 四本一级合成两本二级再合成一本三级() {
        int[] result = WindBurstMergeLogic.simulateMergeAll(new int[]{0, 4, 0, 0});
        assertArrayEquals(new int[]{0, 0, 0, 1}, result);
    }

    @Test
    void 两本二级合成一本三级() {
        assertArrayEquals(new int[]{0, 0, 0, 1}, WindBurstMergeLogic.simulateMergeAll(new int[]{0, 0, 2, 0}));
    }

    @Test
    void 两本一级加两本二级合成一本三级剩一本二级() {
        assertArrayEquals(new int[]{0, 0, 1, 1}, WindBurstMergeLogic.simulateMergeAll(new int[]{0, 2, 2, 0}));
    }

    @Test
    void 六本一级最终剩一本二级和一本三级() {
        assertArrayEquals(new int[]{0, 0, 1, 1}, WindBurstMergeLogic.simulateMergeAll(new int[]{0, 6, 0, 0}));
    }

    @Test
    void 一本一级加一本二级凑不成对() {
        assertArrayEquals(new int[]{0, 1, 1, 0}, WindBurstMergeLogic.simulateMergeAll(new int[]{0, 1, 1, 0}));
    }

    @Test
    void 八本一级合成两本三级() {
        assertArrayEquals(new int[]{0, 0, 0, 2}, WindBurstMergeLogic.simulateMergeAll(new int[]{0, 8, 0, 0}));
    }

    @Test
    void 四本二级合成两本三级() {
        assertArrayEquals(new int[]{0, 0, 0, 2}, WindBurstMergeLogic.simulateMergeAll(new int[]{0, 0, 4, 0}));
    }
}