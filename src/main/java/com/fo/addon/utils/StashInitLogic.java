package com.fo.addon.utils;

import java.util.Locale;

/**
 * 自动搬运「扫描初始化 + 腔室自动加载」的纯逻辑（8.7p1，可单测，不碰 MC 运行时）。
 *
 * <p>四块判定：
 * <ul>
 *   <li>{@link #roleOfMarker}：展示框里的标记物品 → 箱子角色（红石块=存储、红石粉=取货、珍珠=珍珠箱）；</li>
 *   <li>{@link #chamberDownSteps} / {@link #chamberAnnounce}：腔室告示牌往下数几格
 *       （下方 1 格是活板门 → 1 格；否则活塞腔室 → 2 格）与对应播报；</li>
 *   <li>{@link #pearlZone}：珍珠箱按离取货/存储锚点哪个近分区；</li>
 *   <li>{@link #signContainsName}：告示牌文字是否含搬运端名字（忽略大小写）。</li>
 * </ul>
 */
public final class StashInitLogic {

    private StashInitLogic() {
    }

    /** 展示框标记对应的箱子角色。 */
    public enum MarkRole {
        /** 红石块 → 存储箱。 */
        STORE,
        /** 红石粉 → 取货箱（待搬运箱）。 */
        LOOT,
        /** 末影珍珠 → 珍珠箱。 */
        PEARL,
        /** 不是搬运标记。 */
        NONE
    }

    /** 标记物品注册名 → 角色；不认识返回 {@link MarkRole#NONE}。 */
    public static MarkRole roleOfMarker(String itemId) {
        if ("minecraft:redstone_block".equals(itemId)) return MarkRole.STORE;
        if ("minecraft:redstone".equals(itemId)) return MarkRole.LOOT;
        if ("minecraft:ender_pearl".equals(itemId)) return MarkRole.PEARL;
        return MarkRole.NONE;
    }

    /**
     * 腔室坐标 = 告示牌往下数几格。
     *
     * @param trapdoorAtDown1 告示牌下方 1 格是不是活板门
     * @return 有活板门 → 1；没有（活塞腔室）→ 2
     */
    public static int chamberDownSteps(boolean trapdoorAtDown1) {
        return trapdoorAtDown1 ? 1 : 2;
    }

    /** 腔室识别结果的聊天播报（不含坐标，坐标由调用方拼）。 */
    public static String chamberAnnounce(boolean trapdoorAtDown1) {
        return trapdoorAtDown1
            ? "检测到活板门，认告示牌下方一格"
            : "未检测到活板门，认告示牌下方两格";
    }

    /**
     * 珍珠箱该归哪个区：离取货锚点近 → 待搬运箱区，离存储锚点近 → 存储箱区。
     * 只有一个锚点时归那个区；两个都没有 → {@link StashMoveLogic.Zone#UNKNOWN}（不写）。
     *
     * @param distToSource 到取货锚点水平距离
     * @param distToStore  到存储锚点水平距离
     * @param hasSource    取货锚点是否已设置
     * @param hasStore     存储锚点是否已设置
     */
    public static StashMoveLogic.Zone pearlZone(double distToSource, double distToStore,
                                                boolean hasSource, boolean hasStore) {
        if (!hasSource && !hasStore) return StashMoveLogic.Zone.UNKNOWN;
        if (!hasSource) return StashMoveLogic.Zone.STORE;
        if (!hasStore) return StashMoveLogic.Zone.SOURCE;
        return distToSource <= distToStore ? StashMoveLogic.Zone.SOURCE : StashMoveLogic.Zone.STORE;
    }

    /** 告示牌文字是否含搬运端名字（忽略大小写，名字为空一律不认）。 */
    public static boolean signContainsName(String signText, String name) {
        if (signText == null || name == null || name.isEmpty()) return false;
        return signText.toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT));
    }
}