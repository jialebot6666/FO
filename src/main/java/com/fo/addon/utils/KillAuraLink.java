package com.fo.addon.utils;

import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.item.Items;

import java.util.Set;

/**
 * 彗星端（Meteor Client）原版杀戮光环（Kill Aura）的联动小工具。
 *
 * <p>只读它的设置、不改它：默认 entities 只勾了玩家、attack-when-holding 默认 Weapons（主手必须拿武器才打）。
 * 「FO 自动修复」和「FO 风暴三合成」补经验前共用这一套开前检查。
 */
public final class KillAuraLink {

    private KillAuraLink() {
    }

    /** 实体列表（entities）里有没有勾敌对怪物（默认只有玩家）。读不到设置时不拦（返回 true）。 */
    public static boolean hasMonsterTarget(KillAura ka) {
        if (ka == null) return false;
        Setting<?> s = ka.settings.get("entities");
        if (s == null) return true;
        Object v = s.get();
        if (!(v instanceof Set<?> set)) return true;
        for (Object o : set) {
            if (o instanceof EntityType<?> type && type.getSpawnGroup() == SpawnGroup.MONSTER) return true;
        }
        return false;
    }

    /** attack-when-holding = Weapons（主手必须拿武器才会打）。读不到设置时返回 false（不拦）。 */
    public static boolean requiresWeaponInHand(KillAura ka) {
        if (ka == null) return false;
        Setting<?> s = ka.settings.get("attack-when-holding");
        if (s == null) return false;
        Object v = s.get();
        return v instanceof Enum<?> e && "Weapons".equals(e.name());
    }

    /** 彗星杀戮光环认的武器：剑、斧、重锤、三叉戟。 */
    public static boolean isWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return stack.isIn(ItemTags.SWORDS) || stack.isIn(ItemTags.AXES)
            || stack.isOf(Items.MACE) || stack.isOf(Items.TRIDENT);
    }

    /** 快捷栏（0~8）里第一把武器的槽位；没有返回 -1。 */
    public static int findHotbarWeapon(MinecraftClient mc) {
        if (mc == null || mc.player == null) return -1;
        for (int i = 0; i < 9; i++) {
            if (isWeapon(mc.player.getInventory().getStack(i))) return i;
        }
        return -1;
    }
}