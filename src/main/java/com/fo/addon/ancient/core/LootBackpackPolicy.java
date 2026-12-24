package com.fo.addon.ancient.core;

/**
 * 开箱取苹果时的背包决策（纯逻辑，可单测）。
 *
 * <p>附魔金 64 个只占 1 格，真正把背包塞满的是挖竖井捡的深板岩、圆石、凝灰岩。
 * 背包满时不能硬拿，也不能在井底干等：先升井、落地存盒，再飞回来取剩下的。
 */
public final class LootBackpackPolicy {

    private LootBackpackPolicy() {
    }

    /** 一次取物尝试的结果。 */
    public enum Outcome {
        /** 取走了一组，继续。 */
        TAKEN,
        /** 箱子里没有附魔金了，正常收尾。 */
        EMPTY,
        /** 还有苹果，但背包没空位了。 */
        NO_SPACE
    }

    /**
     * 判定这一 tick 的动作。
     *
     * @param appleFound    容器里是否还有附魔金苹果
     * @param hasEmptySlot  背包是否还有空位（36 格）
     */
    public static Outcome decide(boolean appleFound, boolean hasEmptySlot) {
        if (!appleFound) return Outcome.EMPTY;
        return hasEmptySlot ? Outcome.TAKEN : Outcome.NO_SPACE;
    }

    /** 满包后要不要自动升井存盒；关掉这个开关就原地暂停。 */
    public static boolean shouldAscendAndPack(boolean autoReturnWhenFull) {
        return autoReturnWhenFull;
    }
}
