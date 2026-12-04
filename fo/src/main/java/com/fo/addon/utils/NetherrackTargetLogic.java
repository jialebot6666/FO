package com.fo.addon.utils;

/**
 * FO 下界岩采集的纯逻辑判定（不依赖 MC 运行时，可单元测试）。
 *
 * <p>只负责「这个方块能不能挖」和「这把镐要不要换/修」，
 * 位置、岩浆、保护区由模块把布尔值算好后传进来。
 */
public final class NetherrackTargetLogic {

    /** 作业 Y 下限（交接单固定 40） */
    public static final int MIN_Y = 40;
    /** 作业 Y 上限（交接单固定 100） */
    public static final int MAX_Y = 100;
    /** 时运镐低耐久阈值（剩余耐久低于 4%） */
    public static final int LOW_DURABILITY_PERCENT = 4;

    private NetherrackTargetLogic() {
    }

    /** Y 是否在 40~100（含边界） */
    public static boolean isYInRange(int y) {
        return y >= MIN_Y && y <= MAX_Y;
    }

    /**
     * 是否是合法下界岩目标。
     *
     * @param netherrack     方块是下界岩
     * @param y              方块绝对 Y
     * @param protectedBlock 属于玩家脚底/头顶/安全点支撑等保护区
     * @param touchesLava    六个面任意一面贴岩浆
     */
    public static boolean isLegalTarget(boolean netherrack, int y, boolean protectedBlock, boolean touchesLava) {
        return netherrack && isYInRange(y) && !protectedBlock && !touchesLava;
    }

    /**
     * 时运镐剩余耐久是否低于 4%。
     *
     * <p>用整数算，避免浮点误差：剩余 × 100 < 最大耐久 × 4。
     * 4.00% 不算触发，3.99% 才触发。
     */
    public static boolean isLowDurability(int maxDamage, int damage) {
        if (maxDamage <= 0) return false;
        long remaining = (long) maxDamage - damage;
        return remaining * 100L < (long) maxDamage * LOW_DURABILITY_PERCENT;
    }

    /** 剩余耐久（不小于 0） */
    public static int remainingDurability(int maxDamage, int damage) {
        return Math.max(0, maxDamage - damage);
    }

    /** 是否已修到满耐久 */
    public static boolean isFullyRepaired(int damage) {
        return damage == 0;
    }
}
