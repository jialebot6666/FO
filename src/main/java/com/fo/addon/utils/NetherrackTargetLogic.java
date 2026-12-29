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

    /** 修镐兜底超时：照 AutoMining 残骸模式，1200 tick（60 秒）后先回采，不关模块 */
    public static final int REPAIR_TIMEOUT_TICKS = 1200;

    private NetherrackTargetLogic() {
    }

    /**
     * 玩家身体保护区：以脚所在方块为原点，脚、头、脚下一格（站立地面）都不能挖。
     *
     * <p>脚下一格必须保护：玩家脚所在方块的下方就是站立地面；只保护脚/头时，
     * 玩家站在 Y=6 的下界岩地面上会把脚底方块挖掉。
     */
    public static boolean isProtectedPlayerOffset(int dx, int dy, int dz) {
        return dx == 0 && dz == 0 && (dy == -1 || dy == 0 || dy == 1);
    }

    /** 修镐是否已到兜底超时（严格大于 1200，对齐 AutoMining 的边界） */
    public static boolean isRepairTimedOut(int elapsedTicks) {
        return elapsedTicks > REPAIR_TIMEOUT_TICKS;
    }

    /** 启动位置：只允许玩家脚所在方块 Y=6（用户口径：Y 不等于 6 不允许启动） */
    public static boolean isStartYAllowed(int feetBlockY) {
        return feetBlockY == MIN_Y;
    }

    /** 是否满一组：数量达到该物品的最大堆叠数才算（下界岩 64） */
    public static boolean isFullGroup(int count, int maxCount) {
        return maxCount > 0 && count >= maxCount;
    }

    /**
     * 核爆破坏节流：允许开始下一块/下一波时，距上次完成至少间隔 intervalTicks。
     *
     * <p>照 SlimefunHelper MineBot 的 breakCooldown=5；intervalTicks 最低按 1 处理，
     * 避免配置成 0 后一 tick 连发被服务器当刷包。
     */
    public static boolean canNukeBreak(int currentTick, int lastBreakTick, int intervalTicks) {
        return currentTick - lastBreakTick >= Math.max(1, intervalTicks);
    }

    /**
     * 本轮核爆是否还能继续连发瞬时方块。
     *
     * @param completed    本 tick 已完成的方块数
     * @param maxInstaMine 单 tick 连发上限
     */
    public static boolean canContinueNukeBurst(int completed, int maxInstaMine) {
        return completed < Math.max(1, maxInstaMine);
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
     * @param protectedBlock 属于玩家脚底/头顶/脚下一格等保护区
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
