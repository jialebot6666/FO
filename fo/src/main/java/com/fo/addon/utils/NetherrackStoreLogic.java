package com.fo.addon.utils;

/**
 * FO 下界岩采集的存盒时机（纯逻辑，可单测）。
 */
public final class NetherrackStoreLogic {

    private NetherrackStoreLogic() {
    }

    /**
     * 是否该存盒。
     *
     * @param emptySlots     主背包空格数
     * @param threshold      提前存盒空槽阈值
     * @param pointCleared   当前固定点是否已清完
     * @param netherrackCount 背包里下界岩总数
     */
    public static boolean shouldStore(int emptySlots, int threshold, boolean pointCleared, int netherrackCount) {
        if (netherrackCount <= 0) return false;
        if (pointCleared) return true;
        return emptySlots <= threshold;
    }
}
