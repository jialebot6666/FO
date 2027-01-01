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

    /**
     * 输入箱里这次要拿的槽位：箱里的纯风爆书（I / II / III 都算）按槽位顺序<b>全部拿走</b>，把盒子清空
     * （空盒后喷盒机会喷出装满风爆 I 的新潜影盒）。背包空位不够时只拿能装下的前 room 本，
     * 合完腾出空格后再回来接着拿。
     *
     * @param slotLevels 输入箱每个槽位的纯风爆等级（不是书为 0）
     * @param room       背包还能放几本书（空格数）
     */
    public static List<Integer> pickAllBooks(int[] slotLevels, int room) {
        List<Integer> out = new ArrayList<>();
        if (slotLevels == null || room <= 0) return out;
        for (int i = 0; i < slotLevels.length && out.size() < room; i++) {
            int level = slotLevels[i];
            if (level >= 1 && level <= MAX_LEVEL) out.add(i);
        }
        return out;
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