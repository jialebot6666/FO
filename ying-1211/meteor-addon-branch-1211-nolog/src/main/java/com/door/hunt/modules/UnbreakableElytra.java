package com.door.hunt.modules;

import com.door.hunt.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

/**
 * UnbreakableElytra — 无限耐久鞘翅。
 * 滑翔期间周期检查胸甲鞘翅耐久，低于阈值自动换上背包里的新鞘翅。
 * (从 ElytraExtra 提取的无限耐久部分，独立成新功能。)
 */
public class UnbreakableElytra extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> period = sgGeneral.add(new IntSetting.Builder()
        .name("unbreakable-period").description("无限耐久检查周期 (tick)。").defaultValue(16).range(1, 200).build());

    private final Setting<Integer> durabilityThreshold = sgGeneral.add(new IntSetting.Builder()
        .name("unbreakable-durability-threshold")
        .description("鞘翅耐久低于此值 (剩余耐久) 时切换。鞘翅总耐久 432。")
        .defaultValue(100)
        .range(1, 431)
        .build());

    private int glidingTicks = 0;

    public UnbreakableElytra() {
        super(AddonTemplate.CATEGORY, "unbreakable-elytra",
            "无限耐久鞘翅：滑翔期间周期检查胸甲鞘翅耐久，低于阈值自动换背包里的新鞘翅。");
    }

    @Override
    public void onActivate() {
        glidingTicks = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null) return;
        if (!mc.player.isFallFlying()) {
            glidingTicks = 0;
            return;
        }
        glidingTicks++;
        if (glidingTicks % period.get() != 0) return;

        ItemStack chest = mc.player.getEquippedStack(EquipmentSlot.CHEST);
        if (!chest.isOf(Items.ELYTRA)) return;

        int damage = chest.getDamage();
        int maxDamage = chest.getMaxDamage();
        if (maxDamage - damage >= durabilityThreshold.get()) return;

        int elytraSlot = findElytraInInventory();
        if (elytraSlot != -1) {
            InvUtils.move().from(elytraSlot).toArmor(2);
            info("无限耐久: 已换上背包里的新鞘翅 (槽 " + elytraSlot + ")。");
        }
    }

    private int findElytraInInventory() {
        FindItemResult result = InvUtils.find(Items.ELYTRA);
        if (result.found() && !result.isArmor()) {
            return result.slot();
        }
        return -1;
    }
}