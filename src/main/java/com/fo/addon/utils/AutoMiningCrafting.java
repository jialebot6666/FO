package com.fo.addon.utils;

import net.minecraft.client.gui.screen.recipebook.RecipeResultCollection;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.RecipeDisplayEntry;
import net.minecraft.recipe.display.SlotDisplay;
import net.minecraft.recipe.display.SlotDisplayContexts;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.util.context.ContextParameterMap;

import java.util.HashMap;
import java.util.Map;

import static meteordevelopment.meteorclient.MeteorClient.mc;

/**
 * 配方书合成：不手动摆合成格，直接让服务端按配方书铺料。
 *
 * <p>配方必须已在服务端解锁（客户端配方书能查到）；查不到时返回 null，
 * 由调用方降级为「先存储现有物品」。
 */
public final class AutoMiningCrafting {
    private static final Map<Item, RecipeDisplayEntry> CACHE = new HashMap<>();

    private AutoMiningCrafting() {
    }

    /** 切换模块 / 重连后清缓存，防配方书重新同步后旧 id 失效 */
    public static void invalidateCache() {
        CACHE.clear();
    }

    /** 找产物为 output 的配方书条目，找不到返回 null */
    public static RecipeDisplayEntry findRecipe(Item output) {
        RecipeDisplayEntry cached = CACHE.get(output);
        if (cached != null) return cached;
        if (mc.player == null || mc.world == null) return null;

        ContextParameterMap context = SlotDisplayContexts.createParameters(mc.world);
        for (RecipeResultCollection collection : mc.player.getRecipeBook().getOrderedResults()) {
            for (RecipeDisplayEntry entry : collection.filter(RecipeResultCollection.RecipeFilterMode.ANY)) {
                SlotDisplay result = entry.display().result();
                ItemStack stack = result.getFirst(context);
                if (!stack.isEmpty() && stack.isOf(output)) {
                    CACHE.put(output, entry);
                    return entry;
                }
            }
        }
        return null;
    }

    /** 请求服务端按配方书把材料铺进合成格；placeAll=true 一次铺满 */
    public static boolean placeRecipe(ScreenHandler menu, RecipeDisplayEntry recipe, boolean placeAll) {
        if (mc.interactionManager == null || menu == null || recipe == null) return false;
        mc.interactionManager.clickRecipe(menu.syncId, recipe.id(), placeAll);
        return true;
    }
}
