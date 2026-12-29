package com.fo.addon.utils;

/**
 * FO 自动修复 的纯逻辑判定（不依赖 MC 运行时，可单元测试）。
 *
 * <p>只做「这件装备能不能修 / 修到没修到目标」的判定，不碰任何 MC 运行时。
 */
public final class AutoRepairLogic {

    private AutoRepairLogic() {
    }

    /**
     * 可修装备：有耐久条（最大耐久 &gt; 0）、掉了耐久（damage &gt; 0）、带经验修补。
     *
     * <p>附魔书等没耐久条的物品 maxDamage 是 0，会被这一条挡掉。
     */
    public static boolean isRepairable(int maxDamage, int damage, boolean hasMending) {
        return maxDamage > 0 && damage > 0 && hasMending;
    }

    /** 输入箱取货条件：带经验修补、有耐久条（满没满耐久都先拿，拿回背包再判断；没经验修补的不拿）。 */
    public static boolean isCandidate(int maxDamage, boolean hasMending) {
        return maxDamage > 0 && hasMending;
    }

    /** 剩余耐久百分比（0~100）；最大耐久 &lt;= 0 的不可损坏物品返回 0。 */
    public static double remainingPercent(int maxDamage, int damage) {
        if (maxDamage <= 0) return 0.0;
        int d = Math.max(0, Math.min(damage, maxDamage));
        return (maxDamage - d) * 100.0 / maxDamage;
    }

    /**
     * 是否已经修到目标百分比。
     *
     * <p>100 必须严格 damage == 0（修满）才算；其它百分比按「剩余 &ge; 目标」用整数比较，避免浮点误差。
     * 最大耐久 &lt;= 0 视为不用修（返回 true）。
     */
    public static boolean reachedTarget(int maxDamage, int damage, int targetPercent) {
        if (maxDamage <= 0) return true;
        if (damage <= 0) return true;
        if (targetPercent >= 100) return false;
        long remaining = (long) maxDamage - damage;
        return remaining * 100L >= (long) maxDamage * targetPercent;
    }

    /** 从一组「可修与否」标记里挑第一个可修的槽位；没有返回 -1。 */
    public static int firstRepairable(boolean[] repairable) {
        if (repairable == null) return -1;
        for (int i = 0; i < repairable.length; i++) {
            if (repairable[i]) return i;
        }
        return -1;
    }
}