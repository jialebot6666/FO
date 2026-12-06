package com.fo.addon.utils;

/**
 * FO 下界岩采集的纯逻辑判定（不依赖 MC 运行时，可单元测试）。
 *
 * <p>只负责「这个方块能不能挖」和「这把镐要不要修」，
 * 位置、岩浆、保护区由模块把布尔值算好后传进来。
 */
public final class NetherrackTargetLogic {

    /** 作业 Y 下限：防止挖穿基岩；不设上限（用户口径：Y 不固定） */
    public static final int MIN_Y = 6;
    /** 默认修镐阈值：照 AutoMining 的 200 点耐久 */
    public static final int DEFAULT_PICKAXE_THRESHOLD = 200;

    private NetherrackTargetLogic() {
    }

    /** Y 是否可作业：只限制最低 Y=6，不设上限 */
    public static boolean isYInRange(int y) {
        return y >= MIN_Y;
    }

    /**
     * 是否是合法下界岩目标（六面贴岩浆就跳过）。
     *
     * @param netherrack     方块是下界岩
     * @param y              方块绝对 Y
     * @param protectedBlock 属于玩家脚底/头顶等保护区
     * @param touchesLava    六个面任意一面贴岩浆
     */
    public static boolean isLegalTarget(boolean netherrack, int y, boolean protectedBlock, boolean touchesLava) {
        return netherrack && isYInRange(y) && !protectedBlock && !touchesLava;
    }

    /**
     * 是否是合法下界岩目标（带湖边缓冲）。
     *
     * @param nearLava 目标周围 1 格内有岩浆
     */
    public static boolean isLegalTarget(boolean netherrack, int y, boolean protectedBlock,
                                        boolean touchesLava, boolean nearLava) {
        return isLegalTarget(netherrack, y, protectedBlock, touchesLava) && !nearLava;
    }

    /**
     * 时运镐剩余耐久是否低于阈值（照 AutoMining：默认 200 点）。
     *
     * <p>用整数比较：剩余耐久 &lt; threshold 才触发；等于阈值不触发。
     */
    public static boolean isLowDurability(int maxDamage, int damage, int threshold) {
        if (maxDamage <= 0 || threshold <= 0) return false;
        return remainingDurability(maxDamage, damage) < threshold;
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
