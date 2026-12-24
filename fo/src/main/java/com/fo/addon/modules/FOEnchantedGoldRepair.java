package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.ancient.core.AncientChestStore;
import com.fo.addon.ancient.core.ChestTimeBudgetLogic;
import com.fo.addon.ancient.core.EnchantedGoldCityLogic;
import com.fo.addon.ancient.core.EnchantedGoldStore;
import com.fo.addon.ancient.core.FatFilterLogic;
import com.fo.addon.ancient.core.FireworkPolicyLogic;
import com.fo.addon.ancient.core.FlightHysteresisLogic;
import com.fo.addon.ancient.core.LandingPitchLogic;
import com.fo.addon.ancient.core.LandingAttemptLogic;
import com.fo.addon.ancient.core.LandingSpotLogic;
import com.fo.addon.ancient.core.LootBackpackPolicy;
import com.fo.addon.ancient.core.PackGateLogic;
import com.fo.addon.ancient.core.TakeoffClearanceLogic;
import com.fo.addon.ancient.core.FatChestLogic;
import com.fo.addon.ancient.core.FluidColumnLogic;
import com.fo.addon.ancient.core.GearRepairLogic;
import com.fo.addon.ancient.core.GearSupplyLogic;
import com.fo.addon.ancient.core.RepairSessionLogic;
import com.fo.addon.ancient.core.ResupplyGateLogic;
import com.fo.addon.ancient.core.ShaftColumnLogic;
import com.fo.addon.ancient.core.ShaftFluidLogic;
import com.fo.addon.ancient.core.ShaftPrecheckLogic;
import com.fo.addon.ancient.core.SurfaceStopLogic;
import com.fo.addon.ancient.modules.FOAncientCitySearch;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.StashChestSpotLogic;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.AmethystClusterBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public abstract class FOEnchantedGoldRepair extends FOEnchantedGoldFlow {
    protected FOEnchantedGoldRepair(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 修复 ====================

void onRepair() {
    if (!autoRepairSetting.get()) {
        state = State.NEXT_TARGET;
        stateTicks = 0;
        return;
    }
    if (stateTicks == 1) {
        if (!mc.player.isOnGround()) {
            pause("修复必须站在安全地面进行");
            return;
        }
        if (countBottles() < minBottlesSetting.get()) {
            pause("经验瓶不足 " + minBottlesSetting.get() + " 个，无法修复");
            return;
        }
        equipElytra();
        ItemStack elytra = elytraStack();
        ItemStack pick = pickaxeStack();
        if (elytra.getItem() != Items.ELYTRA) {
            pause("鞘翅不在身上，无法修复");
            return;
        }
        if (elytra.getItem() == Items.ELYTRA
            && GearRepairLogic.belowSafety(elytra.getMaxDamage(), elytra.getDamage(),
            minSafeDurabilitySetting.get())) {
            pause("鞘翅低于最低安全耐久，请换备用鞘翅");
            return;
        }
        if (pick.getItem() != Items.AIR
            && GearRepairLogic.belowSafety(pick.getMaxDamage(), pick.getDamage(),
            minSafeDurabilitySetting.get())) {
            pause("镐子低于最低安全耐久，请换备用镐");
            return;
        }
        repairUsed = 0;
        repairAttempts = 0;
        repairModeB = !mainHandPickaxeSetting.get();
        repairTriedFallback = false;
        stationOriginalOffhand = mc.player.getOffHandStack().copy();
        if (!selectRepairSetup()) {
            pause("修复装备摆放失败（缺少经验瓶、镐子或鞘翅）");
            return;
        }
        mc.player.setPitch(90.0f);
        statusText = repairModeB ? "修复（主手投瓶）" : "修复（副手投瓶）";
        return;
    }
    if (stateTicks % 5 != 0) return;

    mc.player.setPitch(90.0f);
    int before = countBottles();
    Hand hand = repairModeB ? Hand.MAIN_HAND : Hand.OFF_HAND;
    mc.interactionManager.interactItem(mc.player, hand);
    int after = countBottles();
    if (after >= before) {
        repairAttempts++;
        if (!repairModeB && !repairTriedFallback && repairAttempts >= 3) {
            warning("服务器不认副手投瓶，自动回退主手投瓶 + 副手镐。");
            repairTriedFallback = true;
            repairModeB = true;
            repairAttempts = 0;
            selectRepairSetup();
        } else if (repairAttempts > 8) {
            pause("投瓶没有消耗，可能服务器拒绝使用经验瓶");
        }
        return;
    }
    repairUsed++;
    repairAttempts = 0;
    refillRepairBottle();

    if (stateTicks % 20 == 0) {
        boolean elytraDone = GearRepairLogic.repairDone(
            elytraStack().getMaxDamage(), elytraStack().getDamage(), repairTargetSetting.get());
        boolean pickDone = GearRepairLogic.repairDone(
            pickaxeStack().getMaxDamage(), pickaxeStack().getDamage(), repairTargetSetting.get());
        boolean elytraSafe = !GearRepairLogic.belowSafety(
            elytraStack().getMaxDamage(), elytraStack().getDamage(), minSafeDurabilitySetting.get());
        boolean pickSafe = !GearRepairLogic.belowSafety(
            pickaxeStack().getMaxDamage(), pickaxeStack().getDamage(), minSafeDurabilitySetting.get());
        RepairSessionLogic.Next next = RepairSessionLogic.decide(
            elytraDone, pickDone, repairUsed, maxBottlesPerRepairSetting.get(),
            countBottles(), elytraSafe, pickSafe);
        if (next != RepairSessionLogic.Next.CONTINUE) {
            finishRepair(next);
        }
    }
}

boolean selectRepairSetup() {
    if (!ensureBottleInInventory()) return false;
    if (findRepairPickaxeSlot() == -1) return false;
    if (repairModeB) {
        int bottleSlot = findItemSlot(Items.EXPERIENCE_BOTTLE);
        selectItem(bottleSlot);
        int pick = findRepairPickaxeSlot();
        if (pick == -1) return false;
        setOffhand(pick);
    } else {
        int pickSlot = findRepairPickaxeSlot();
        selectItem(pickSlot);
        int bottle = findItemSlot(Items.EXPERIENCE_BOTTLE);
        if (bottle == -1) return false;
        setOffhand(bottle);
    }
    return true;
}

/** 手里那组瓶子投完后自动换下一组，否则从第 65 瓶开始就是空投。 */
void refillRepairBottle() {
    if (repairModeB) {
        ItemStack main = mc.player.getInventory().getStack(mc.player.getInventory().getSelectedSlot());
        if (main.getItem() == Items.EXPERIENCE_BOTTLE) return;
        int bottle = findItemSlot(Items.EXPERIENCE_BOTTLE);
        if (bottle != -1) selectItem(bottle);
    } else {
        if (mc.player.getOffHandStack().getItem() == Items.EXPERIENCE_BOTTLE) return;
        int bottle = findItemSlot(Items.EXPERIENCE_BOTTLE);
        if (bottle != -1) setOffhand(bottle);
    }
}

/** 副手可能已经在上一轮模式 A 里放了瓶子；要切模式 B 时先把它换回背包。 */
boolean ensureBottleInInventory() {
    if (findItemSlot(Items.EXPERIENCE_BOTTLE) != -1) return true;
    if (mc.player.getOffHandStack().getItem() != Items.EXPERIENCE_BOTTLE) return false;
    int empty = findEmptyInventorySlot();
    if (empty == -1) return false;
    setOffhand(empty);
    return findItemSlot(Items.EXPERIENCE_BOTTLE) != -1;
}

void finishRepair(RepairSessionLogic.Next next) {
    restoreOffhand();
    needRepairAfterAscent = false;
    if (next == RepairSessionLogic.Next.STOP_SAFETY) {
        pause("修复中装备低于最低安全耐久，已停止");
        return;
    }
    if (next == RepairSessionLogic.Next.STOP_NO_BOTTLES) {
        if (pauseWithoutBottlesSetting.get()) {
            pause("经验瓶用完，无法继续修复");
            return;
        }
    }
    repairCount++;
    if (repairThenSelect) {
        repairThenSelect = false;
        info("起飞前修复完成，投瓶 " + repairUsed + " 个。");
        // 这时还没选目标，不能直接进 NEXT_TARGET，否则会判定「没城了」直接收工
        state = State.CHECK;
        stateTicks = 0;
        statusText = "选目标";
        return;
    }
    String result = switch (next) {
        case DONE -> "已达标";
        case STOP_LIMIT -> "达到本次瓶数上限";
        case STOP_NO_BOTTLES -> "经验瓶用完";
        case STOP_SAFETY -> "低于安全耐久";
        case CONTINUE -> "继续";
    };
    info("本次修复投瓶 " + repairUsed + " 个（" + result + "）。");
    state = State.NEXT_TARGET;
    stateTicks = 0;
    statusText = "下一个目标";
}
}
