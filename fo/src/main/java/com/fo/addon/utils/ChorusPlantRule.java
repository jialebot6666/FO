package com.fo.addon.utils;

/**
 * 紫颂花「能不能种这一格」的判定，纯逻辑，方便单测。
 *
 * <p>判定顺序：冷却 → 上方占没占 → 上方是不是水（开关） → 下方是不是末地石 → 距离。
 * 前面任一条不过就不再往后判，交给模块跳过这一格。
 */
public final class ChorusPlantRule {

    private ChorusPlantRule() {
    }

    /** 判定结果。 */
    public enum Result {
        PLANT("可种"),
        LOCKED("冷却中"),
        ABOVE_OCCUPIED("上方已被占用"),
        ABOVE_WATER_DISABLED("上方是水但没开水中也种"),
        BELOW_NOT_END_STONE("下方不是末地石"),
        OUT_OF_RANGE("超出种植范围");

        public final String label;

        Result(String label) {
            this.label = label;
        }
    }

    /**
     * @param locked           这格是否还在冷却锁里
     * @param aboveReplaceable 上方那格是否可替换（空气、水都算）
     * @param aboveIsFluid     上方那格是否有流体（水/流动水）
     * @param waterAllowed     设置项「水中也种」是否打开
     * @param belowIsEndStone  下方那格是不是末地石
     * @param inRange          是否在种植范围内
     */
    public static Result decide(boolean locked,
                                boolean aboveReplaceable,
                                boolean aboveIsFluid,
                                boolean waterAllowed,
                                boolean belowIsEndStone,
                                boolean inRange) {
        if (locked) return Result.LOCKED;
        if (!aboveReplaceable) return Result.ABOVE_OCCUPIED;
        if (aboveIsFluid && !waterAllowed) return Result.ABOVE_WATER_DISABLED;
        if (!belowIsEndStone) return Result.BELOW_NOT_END_STONE;
        if (!inRange) return Result.OUT_OF_RANGE;
        return Result.PLANT;
    }
}
