package com.fo.addon;

import com.fo.addon.utils.WindBurstMergeLogic;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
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

    // ---------- pickAllBooks ----------

    @Test
    void 箱里不足四本一级也要全部拿走清空盒子() {
        // 3 本一级（不足 4 本、凑不成两对）、2 本一样拿完
        assertEquals(List.of(0, 1, 2), WindBurstMergeLogic.pickAllBooks(new int[]{1, 1, 1}, 10));
        assertEquals(List.of(0, 1), WindBurstMergeLogic.pickAllBooks(new int[]{1, 1}, 10));
        assertEquals(List.of(0), WindBurstMergeLogic.pickAllBooks(new int[]{1}, 10));
    }

    @Test
    void 箱里一二三级风爆书混着也全部拿走() {
        int[] slots = {1, 0, 2, 1, 3, 1, 0, 2};
        // 所有非 0 的槽位（含风爆 III）全拿，按槽位顺序
        assertEquals(List.of(0, 2, 3, 4, 5, 7), WindBurstMergeLogic.pickAllBooks(slots, 27));
    }

    @Test
    void 背包空位不够时只拿装得下的前几本() {
        int[] slots = {1, 0, 2, 1, 3};
        assertEquals(List.of(0, 2), WindBurstMergeLogic.pickAllBooks(slots, 2));
        assertEquals(List.of(0, 2, 3, 4), WindBurstMergeLogic.pickAllBooks(slots, 99));
    }

    @Test
    void 非法等级忽略_空箱空位不足返回空() {
        int[] slots = {1, 4, -1, 0, 2};
        assertEquals(List.of(0, 4), WindBurstMergeLogic.pickAllBooks(slots, 10));
        assertTrue(WindBurstMergeLogic.pickAllBooks(slots, 0).isEmpty());
        assertTrue(WindBurstMergeLogic.pickAllBooks(slots, -1).isEmpty());
        assertTrue(WindBurstMergeLogic.pickAllBooks(new int[]{0, 0, 0}, 10).isEmpty());
        assertTrue(WindBurstMergeLogic.pickAllBooks(new int[0], 10).isEmpty());
        assertTrue(WindBurstMergeLogic.pickAllBooks(null, 10).isEmpty());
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