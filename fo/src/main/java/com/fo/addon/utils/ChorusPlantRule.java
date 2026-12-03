package com.fo.addon.utils;

/**
 * 紫颂花「能不能种这一格」的判定，纯逻辑，方便单测。
 *
 * <p>判定顺序：冷却 → 上方是不是空气/水（硬白名单） → 上方是不是水（开关） → 下方是不是末地石 → 距离。
 * <p>上方只认「空气」或「水」两种状态：紫颂植株、紫颂花、草、雪等一律不种，避免植株长成后又被补种。
 * 前面任一条不过就不再往后判，交给模块跳过这一格。
 */
public final class ChorusPlantRule {

    private ChorusPlantRule() {
    }

    /** 判定结果。 */
    public enum Result {
        PLANT("可种"),
        LOCKED("冷却中"),
        ABOVE_OCCUPIED("上方不是空气或水"),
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
     * @param aboveAirOrWater  上方那格是不是空气或水（硬白名单，其它方块一律不算）
     * @param aboveIsWater     上方那格是不是水方块（水源或流动水）
     * @param waterAllowed     设置项「水中也种」是否打开
     * @param belowIsEndStone  下方那格是不是末地石
     * @param inRange          是否在种植范围内
     */
    public static Result decide(boolean locked,
                                boolean aboveAirOrWater,
                                boolean aboveIsWater,
                                boolean waterAllowed,
                                boolean belowIsEndStone,
                                boolean inRange) {
        if (locked) return Result.LOCKED;
        if (!aboveAirOrWater) return Result.ABOVE_OCCUPIED;
        if (aboveIsWater && !waterAllowed) return Result.ABOVE_WATER_DISABLED;
        if (!belowIsEndStone) return Result.BELOW_NOT_END_STONE;
        if (!inRange) return Result.OUT_OF_RANGE;
        return Result.PLANT;
    }
}
