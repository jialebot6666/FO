package com.fo.addon.utils;

/**
 * FO 下界岩采集的镐子模式（纯逻辑，可单测）。
 *
 * <p>普通模式：只用手持时运镐，不扫描镐盒、不自动换镐/修镐；低耐久提示并停止。
 * 多镐模式：扫描背包镐盒，低耐久自动 SWAP 换镐，盒内全低时逐把挖石英修复。
 */
public final class PickaxeModeLogic {

    public enum Mode {
        NORMAL("普通模式"),
        MULTI("多镐模式");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private PickaxeModeLogic() {
    }

    /** 只有多镐模式需要背包里带装时运镐的镐盒。 */
    public static boolean requiresPickaxeBox(Mode mode) {
        return mode == Mode.MULTI;
    }

    /** 普通模式低耐久不自动换镐，提示并停止；多镐模式走自动换镐/修镐。 */
    public static boolean shouldStopForLowDurability(Mode mode, boolean lowDurability) {
        return mode == Mode.NORMAL && lowDurability;
    }
}
