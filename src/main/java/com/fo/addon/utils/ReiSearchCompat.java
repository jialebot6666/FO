package com.fo.addon.utils;

import me.shedaniel.rei.api.common.util.EntryStacks;
import me.shedaniel.rei.impl.client.REIRuntimeImpl;
import me.shedaniel.rei.impl.client.gui.widget.entrylist.EntryListSearchManager;
import me.shedaniel.rei.impl.client.gui.widget.search.OverlaySearchField;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.ItemStack;

/**
 * REI 搜索联动的隔离层：只有玩家装了 REI 才会真正加载 REI 的类，没装 REI 时所有方法安全返回空值。
 * 所有 REI 调用都包了 Throwable，REI 升级/内部类变动也不会把 FO 带崩。
 */
public final class ReiSearchCompat {

    private static final boolean AVAILABLE = FabricLoader.getInstance().isModLoaded("roughlyenoughitems");

    private ReiSearchCompat() {}

    public static boolean isAvailable() {
        return AVAILABLE;
    }

    /** REI 搜索栏是否处于「双击开启的高亮」状态。 */
    public static boolean isHighlighting() {
        if (!AVAILABLE) return false;
        try {
            return OverlaySearchField.isHighlighting;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** REI 搜索框当前文字；没装 REI 或取不到时返回空串。 */
    public static String getSearchText() {
        if (!AVAILABLE) return "";
        try {
            OverlaySearchField field = REIRuntimeImpl.getSearchField();
            if (field == null) return "";
            String text = field.getText();
            return text == null ? "" : text;
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** 物品是否匹配 REI 当前搜索（支持中文名/ID/@mod/#tag 等 REI 搜索语法）。 */
    public static boolean matches(ItemStack stack) {
        if (!AVAILABLE || stack == null || stack.isEmpty()) return false;
        try {
            return EntryListSearchManager.INSTANCE.matches(EntryStacks.of(stack));
        } catch (Throwable ignored) {
            return false;
        }
    }
}