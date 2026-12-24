package com.fo.addon.ancient.core;

/**
 * 地表补给落点判定（纯逻辑，可单测）。
 *
 * <p>落点必须同时满足：区块已加载、脚下是实心方块、脚和头两格是空气、不碰液体、
 * 离本次下降井至少 8 格。任意一条不满足就换下一个候选，换满「落点重选次数」还不行才暂停。
 */
public final class LandingSpotLogic {

    /** 离井最小距离：8 格，平方值。 */
    public static final double MIN_SHAFT_DISTANCE_SQ = 64.0;

    private LandingSpotLogic() {
    }

    /** 单列判定结果。 */
    public enum Verdict {
        OK, UNLOADED, FLUID, FLOATING, TOO_CLOSE
    }

    /**
     * 判定一列能不能落。
     *
     * @param loaded      区块是否已加载
     * @param solidBelow  脚下是否实心
     * @param feetAir     脚所在格是否空气
     * @param headAir     头所在格是否空气
     * @param fluid       脚或脚下是否有液体
     * @param distSq      到井中心的水平距离平方
     */
    public static Verdict check(boolean loaded, boolean solidBelow, boolean feetAir,
                                boolean headAir, boolean fluid, double distSq) {
        if (!loaded) return Verdict.UNLOADED;
        if (fluid) return Verdict.FLUID;
        if (!solidBelow || !feetAir || !headAir) return Verdict.FLOATING;
        if (distSq < MIN_SHAFT_DISTANCE_SQ) return Verdict.TOO_CLOSE;
        return Verdict.OK;
    }

    /** 按顺序取第一个可落点；全废返回 -1。 */
    public static int firstUsable(Verdict[] verdicts) {
        if (verdicts == null) return -1;
        for (int i = 0; i < verdicts.length; i++) {
            if (verdicts[i] == Verdict.OK) return i;
        }
        return -1;
    }
}
