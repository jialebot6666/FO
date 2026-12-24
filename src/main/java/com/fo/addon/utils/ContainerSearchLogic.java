package com.fo.addon.utils;

/**
 * FO 搜索高亮的判定与刷新逻辑（纯逻辑，不依赖 Minecraft 运行时，可单测）。
 */
public final class ContainerSearchLogic {

    /** 默认高亮/搜索距离（格）。 */
    public static final int DEFAULT_RADIUS = 64;

    /** 高亮开着时，每隔多少 tick 重新扫描一遍附近展示框（客户端实体可能移入/移出加载范围）。 */
    public static final int RESCAN_INTERVAL_TICKS = 10;

    /** 朝向编码：对应 Minecraft Direction 的四个水平朝向。 */
    public static final int FACING_NORTH = 0;
    public static final int FACING_SOUTH = 1;
    public static final int FACING_WEST = 2;
    public static final int FACING_EAST = 3;

    /** 箱子类型编码：对应 ChestType.LEFT / ChestType.RIGHT。 */
    public static final int CHEST_LEFT = 0;
    public static final int CHEST_RIGHT = 1;

    private ContainerSearchLogic() {}

    /**
     * 是否处于「REI 高亮搜索」激活状态：REI 搜索栏双击打开高亮，且搜索框有非空白文字。
     */
    public static boolean isActive(boolean reiHighlighting, String query) {
        return reiHighlighting && query != null && !query.isBlank();
    }

    /**
     * 是否需要重新扫描：刚激活、搜索词变了、或者到了定时重扫间隔。
     */
    public static boolean needsRescan(boolean wasActive, String lastQuery, String query,
                                      long nowTick, long lastScanTick, int intervalTicks) {
        if (!wasActive) return true;
        if (query == null) query = "";
        if (lastQuery == null) lastQuery = "";
        if (!query.equals(lastQuery)) return true;
        return nowTick - lastScanTick >= Math.max(1, intervalTicks);
    }

    /**
     * 双箱另一半相对当前半的偏移。
     *
     * @param facing 箱子朝向（FACING_NORTH / SOUTH / WEST / EAST）
     * @param chestType 当前半是左半还是右半（CHEST_LEFT / CHEST_RIGHT）
     * @return {dx, dy, dz}；朝向非法返回 null
     */
    public static int[] otherChestOffset(int facing, int chestType) {
        boolean left = chestType == CHEST_LEFT;
        return switch (facing) {
            case FACING_NORTH -> new int[]{left ? 1 : -1, 0, 0};
            case FACING_SOUTH -> new int[]{left ? -1 : 1, 0, 0};
            case FACING_WEST -> new int[]{0, 0, left ? -1 : 1};
            case FACING_EAST -> new int[]{0, 0, left ? 1 : -1};
            default -> null;
        };
    }
}