package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.List;

/**
 * 风爆附魔书合成的纯判定逻辑（不依赖 Minecraft 运行时，便于单元测试）。
 *
 * <p>规则同原版铁砧：两本<b>同等级</b>的风爆附魔书合成一本高一级的：
 * 风爆 I + 风爆 I → 风爆 II，风爆 II + 风爆 II → 风爆 III；风爆 III 已满级不再合成。
 * 只认「纯风爆」附魔书（带其它附魔的由调用方判为 0，不参与）。
 *
 * <p>计数数组统一约定：下标 0 不用，下标 1/2/3 分别代表风爆 I / II / III 的本数。
 */
public final class WindBurstMergeLogic {
    /** 风爆满级（风爆 III）。 */
    public static final int MAX_LEVEL = 3;
    /** 从输入箱一次最多补几本书（够凑一对就行）。 */
    public static final int MAX_PULL = 2;

    private WindBurstMergeLogic() {
    }

    private static int count(int[] counts, int level) {
        if (counts == null || level < 1 || level >= counts.length) return 0;
        return Math.max(0, counts[level]);
    }

    /** 两本同级风爆书的合成结果：1+1→2，2+2→3，其余（不同级、满级、非法）→ 0。 */
    public static int mergeResult(int levelA, int levelB) {
        if (levelA < 1 || levelA >= MAX_LEVEL) return 0;
        if (levelA != levelB) return 0;
        return levelA + 1;
    }

    /**
     * 背包里当前能合的那一对的等级（优先高等级：先合 II，再合 I）。
     *
     * @param inv 背包计数（下标 1..3）
     * @return 可合成的等级（1 或 2）；没有成对的返回 0
     */
    public static int pairToMerge(int[] inv) {
        if (inv == null) return 0;
        for (int level = MAX_LEVEL - 1; level >= 1; level--) {
            if (count(inv, level) >= 2) return level;
        }
        return 0;
    }

    /** 从输入箱补书的一次计划：补哪一级、补几本。 */
    public record Pull(int level, int count) {
        public static final Pull NONE = new Pull(0, 0);

        public boolean has() {
            return level > 0 && count > 0;
        }
    }

    /**
     * 背包里凑不出一对时，决定从输入箱补哪一级、补几本。
     *
     * <p>顺序：① 背包有 1 本 II → 先补 1 本 II 凑一对；② 背包没有 II 但箱里够 2 本 II → 直接补 2 本 II；
     * ③ 背包有 1 本 I → 补 1 本 I；④ 背包没有 I/II 或只剩 1 本 II 时，箱里够 2 本 I → 补 2 本 I
     * （合出 II 去配已有的 II）。都不满足就返回 {@link Pull#NONE}。
     *
     * @param inv 背包里的计数（下标 1..3）
     * @param box 输入箱里的计数（下标 1..3，只看 1 和 2）
     */
    public static Pull planPull(int[] inv, int[] box) {
        if (inv == null || box == null) return Pull.NONE;
        if (pairToMerge(inv) != 0) return Pull.NONE;
        int have1 = count(inv, 1);
        int have2 = count(inv, 2);
        int box1 = count(box, 1);
        int box2 = count(box, 2);
        if (have2 == 1 && box2 >= 1) return new Pull(2, 1);
        if (have2 == 0 && box2 >= MAX_PULL) return new Pull(2, MAX_PULL);
        if (have1 == 1 && box1 >= 1) return new Pull(1, 1);
        if (have1 == 0 && box1 >= MAX_PULL) return new Pull(1, MAX_PULL);
        return Pull.NONE;
    }

    /** 统计每个等级有几本书（下标 1..3；其它值忽略）。 */
    public static int[] countLevels(int[] slotLevels) {
        int[] counts = new int[MAX_LEVEL + 1];
        if (slotLevels == null) return counts;
        for (int level : slotLevels) {
            if (level >= 1 && level <= MAX_LEVEL) counts[level]++;
        }
        return counts;
    }

    /** 从槽位等级数组里挑出前 count 个等于 level 的槽位下标（按槽位顺序）。 */
    public static List<Integer> pickSlots(int[] slotLevels, int level, int count) {
        List<Integer> out = new ArrayList<>();
        if (slotLevels == null || count <= 0 || level < 1 || level > MAX_LEVEL) return out;
        for (int i = 0; i < slotLevels.length && out.size() < count; i++) {
            if (slotLevels[i] == level) out.add(i);
        }
        return out;
    }

    /**
     * 模拟「背包里只有风爆书」时按本模块策略一路合下去的结果：反复取 {@link #pairToMerge}
     * 给出的最高等级成对合成，直到凑不出一对。
     *
     * @param inv 初始计数（下标 1..3）
     * @return 合成后的计数（下标 1..3）
     */
    public static int[] simulateMergeAll(int[] inv) {
        int[] cur = new int[MAX_LEVEL + 1];
        if (inv != null) {
            System.arraycopy(inv, 0, cur, 0, Math.min(inv.length, cur.length));
        }
        while (true) {
            int level = pairToMerge(cur);
            if (level == 0) break;
            int result = mergeResult(level, level);
            cur[level] -= 2;
            cur[result]++;
        }
        return cur;
    }
}