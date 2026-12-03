package com.fo.addon.utils;

/** 盾构机预先渲染的纯判定：已完成的格子不再画。 */
public final class VaultPreviewLogic {

    private VaultPreviewLogic() {
    }

    /** 目标地板格已经是配置的地板方块时，隐藏该格预览。 */
    public static boolean hidePlacedFloor(String expectedBlockId, String actualBlockId) {
        return expectedBlockId != null && expectedBlockId.equals(actualBlockId);
    }

    /** 脚位和头位都已经是空气，说明这一柱 2 格高通道已经挖通。 */
    public static boolean hideFinishedColumn(boolean feetAir, boolean headAir) {
        return feetAir && headAir;
    }
}
