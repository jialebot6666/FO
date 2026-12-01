package com.door.hunt.utils;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.AxeItem;
import net.minecraft.item.ElytraItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.MaceItem;
import net.minecraft.item.MiningToolItem;
import net.minecraft.item.ShieldItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.TridentItem;
import net.minecraft.registry.tag.ItemTags;

/**
 * 物品判定 (从 SlimefunHelper-1.21.1 versioned/api/VItem 移植，1.21.1 无 GLIDER/矛物品，已适配)。
 */
public class VItem {
    private static final VItem INSTANCE = new VItem();

    public static VItem getInstance() {
        return INSTANCE;
    }

    /** 1.21.1 无 GLIDER 组件：用鞘翅本体判定 */
    public boolean canGlide(ItemStack stack) {
        return stack.isOf(Items.ELYTRA) && ElytraItem.isUsable(stack);
    }

    /**
     * 矛判定 (1.21.11 内容，1.21.1 需自定义)：
     * 前提是剑；命中自定义 NBT 标记 ying_spear 或自定义名含 "Spear"/"矛"。
     */
    public boolean isSpear(ItemStack stack) {
        if (stack.isEmpty() || !stack.isIn(ItemTags.SWORDS)) return false;
        var nbt = stack.get(DataComponentTypes.CUSTOM_DATA);
        if (nbt != null && nbt.copyNbt().contains("ying_spear")) return true;
        String name = stack.getName().getString();
        return name.contains("Spear") || name.contains("矛");
    }

    public boolean isWeapon(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof MaceItem) return true;
        return stack.contains(DataComponentTypes.TOOL)
                && (stack.getItem() instanceof AxeItem || !(stack.getItem() instanceof MiningToolItem));
    }

    public boolean isTool(ItemStack stack) {
        return !stack.isEmpty() && stack.contains(DataComponentTypes.TOOL);
    }

    public boolean isNotAttackingTool(ItemStack stack) {
        return !isTool(stack) || !isWeapon(stack);
    }

    public boolean isShield(ItemStack stack) {
        return stack.getItem() instanceof ShieldItem;
    }

    public boolean isAxe(ItemStack stack) {
        return stack.getItem() instanceof AxeItem;
    }

    public boolean isEatable(ItemStack stack) {
        // 1.21.1 无 CONSUMABLE 组件，用 FOOD 组件判定
        return !stack.isEmpty() && stack.contains(DataComponentTypes.FOOD);
    }

    /** 攻击消耗耐久：挖掘工具 2，剑/锤/三叉戟 1，其它 null */
    public Integer getAttackDurabilityCost(ItemStack stack) {
        Item item = stack.getItem();
        if (item instanceof MiningToolItem) return 2;
        if (item instanceof SwordItem || item instanceof MaceItem || item instanceof TridentItem) return 1;
        return null;
    }
}
