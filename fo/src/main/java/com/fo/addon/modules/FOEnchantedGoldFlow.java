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

public abstract class FOEnchantedGoldFlow extends FOEnchantedGoldLoot {
    protected FOEnchantedGoldFlow(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 主流程 ====================

/** 开启后只做一次装备体检，过了就直接起飞，不再在地面等搜索。 */
void onCheck() {
    if (mc.world.getRegistryKey() != World.OVERWORLD) {
        pause("请在主世界使用附魔金采集（古城只生成在主世界）");
        return;
    }
    if (searchModule == null) {
        pause("未找到「FO 古城战利品搜索」模块，请先安装/启用");
        return;
    }
    if (!searchModule.isActive()) {
        pause("请先启用「FO 古城战利品搜索」模块");
        return;
    }
    if (!linkSearchSetting.get()) {
        pause("请开启「联动古城搜索」，否则没有目标数据");
        return;
    }
    if (searchModule.isAutoStealEnabled()) {
        pause("请先关闭古城搜索的「自动偷取」，避免两个模块抢同一个箱子");
        return;
    }
    if (PathManagers.get() instanceof com.fo.addon.pathing.NopPathManager) {
        pause("未检测到 Baritone，无法走到井口/箱子旁；请安装 Baritone 后再启用");
        return;
    }
    if (!hasElytraEquipped() && findElytraSlot() == -1) {
        pause("背包里没有鞘翅，无法飞行");
        return;
    }
    if (findPickaxeSlot() == -1) {
        if (!isPickaxe(mc.player.getOffHandStack().getItem())) {
            pause("背包里没有镐子");
            return;
        }
        int empty = findEmptyInventorySlot();
        if (empty == -1) {
            pause("背包已满，无法把副手镐移到背包");
            return;
        }
        InvUtils.move().fromOffhand().to(empty);
    }
    if (countFireworks() < minFireworksSetting.get()) {
        pause("烟花不足 " + minFireworksSetting.get() + " 发，拒绝起飞");
        return;
    }
    if (autoPackSetting.get() && countEmptyBoxes() < minEmptyBoxesSetting.get()) {
        warning("背包里只有 " + countEmptyBoxes() + " 个空潜影盒（设置最少 "
            + minEmptyBoxesSetting.get() + " 个），满 64 时会先尝试从末影箱取。");
    }
    if (autoRepairSetting.get() && countBottles() < minBottlesSetting.get()) {
        warning("经验瓶只有 " + countBottles() + " 个，低于最低值；停靠时会先尝试补给。");
    }
    if (!hasEnoughFood()) {
        warning("食物少于 8 个，长时间作业可能饿；建议先补给。");
    }
    if (autoRepairSetting.get() && elytraNeedsRepairOrPickaxe()) {
        if (countBottles() < minBottlesSetting.get()) {
            warning("装备低于修复阈值，但经验瓶不足 " + minBottlesSetting.get() + " 个；先继续，停靠时会补给。");
        } else {
            info("起飞前先修复装备。");
            repairThenSelect = true;
            state = State.REPAIR;
            stateTicks = 0;
            statusText = "起飞前修复";
            return;
        }
    }
    if (currentChest == null && !resolveTarget()) return;
    info("装备检查通过，直接起飞。");
    beginTakeoff();
}

/**
 * 挑一个当前目标箱：优先本城肥箱，其次换城，最后重读标记。
 *
 * @return true 表示 currentChest 已就绪，可以起飞
 */
boolean resolveTarget() {
    if (searchModule.isSearching() || searchModule.hasPendingResults()) {
        statusText = "等待古城搜索";
        return false;
    }
    String scope = scope();
    if (scope == null) {
        pause("当前没有世界作用域");
        return false;
    }
    List<AncientChestStore.Mark> marks = searchModule.currentMarks();
    List<AncientChestStore.Mark> targets = EnchantedGoldCityLogic.filterTargets(marks, m ->
        !searchModule.isChestOpened(m.x(), m.z())
            && !store.isChestBlacklisted(scope, m.x(), m.y(), m.z())
            && !store.isCityBlacklisted(scope, m.x(), m.z()));

    if (targets.isEmpty()) {
        if (linkSearchSetting.get() && autoSearchSetting.get() && !autoSearchRequested) {
            autoSearchRequested = true;
            searchWaitTicks = 0;
            info("没有可用附魔金标记，触发一次古城搜索。");
            searchModule.startAutoSearch();
            statusText = "等待古城搜索";
            return false;
        }
        if (autoSearchRequested) {
            searchWaitTicks++;
            if (searchWaitTicks > 20 * 15) {
                pause("自动搜索完成但仍没有可用目标");
            } else {
                statusText = "等待古城搜索";
            }
            return false;
        }
        info("没有可处理的附魔金标记，任务结束。");
        state = State.DONE;
        statusText = "完成";
        return false;
    }

    if (cities.isEmpty()) {
        cities = EnchantedGoldCityLogic.sortedByDistance(
            EnchantedGoldCityLogic.groupCities(EnchantedGoldCityLogic.distinct(targets), 128),
            mc.player.getX(), mc.player.getZ());
        if (cities.isEmpty()) {
            pause("目标聚类为空");
            return false;
        }
        cityIndex = 0;
        currentCity = cities.get(0);
        openedInCity = 0;
        fakeCityFailures = 0;
    }
    if (pickChestInCity()) return true;
    return advanceCity();
}

/** 在当前城里挑离玩家最近、未开、未拉黑的箱子。 */
boolean pickChestInCity() {
    if (currentCity == null) return false;
    String scope = scope();
    if (scope == null) return false;
    boolean onlyFat = searchModule.isOnlyFatChest();
    int fatThreshold = Math.max(1, searchModule.getFatChestThreshold());
    List<AncientChestStore.Mark> usable = EnchantedGoldCityLogic.filterTargets(currentCity.marks(), m ->
        FatFilterLogic.keep(m.goldCount(), onlyFat, fatThreshold)
            && !searchModule.isChestOpened(m.x(), m.z())
            && !store.isChestBlacklisted(scope, m.x(), m.y(), m.z()));
    // 肥箱优先：已知附魔金个数多的先飞，数量未知的排最后；同档按距离
    usable.sort(Comparator
        .comparingInt(AncientChestStore.Mark::goldCount).reversed()
        .thenComparingDouble(m -> {
            double dx = m.x() + 0.5 - mc.player.getX();
            double dz = m.z() + 0.5 - mc.player.getZ();
            return dx * dx + dz * dz;
        }));
    if (usable.isEmpty()) return false;
    currentChest = usable.get(0);
    return true;
}

/** 换下一座城；返回 true 表示已经选好箱子。 */
boolean advanceCity() {
    if (cities == null || cities.isEmpty()) {
        state = State.DONE;
        statusText = "完成";
        return false;
    }
    // 用循环而不是递归：搜索半径大时城市可能有上百座，
    // 全是没有可用箱子的城时递归会一路压栈。
    while (true) {
        cityIndex++;
        if (cityIndex >= cities.size()) {
            if (rescanAttempts < 3 && linkSearchSetting.get() && autoSearchSetting.get()) {
                rescanAttempts++;
                autoSearchRequested = false;
                searchWaitTicks = 0;
                cities = List.of();
                currentCity = null;
                currentChest = null;
                info("首批城市跑完，重读标记重新聚类（第 " + rescanAttempts + "/3 次）。");
                statusText = "重新搜城";
                state = State.CHECK;
                stateTicks = 0;
                return false;
            }
            info("所有城市都处理完了，任务结束。");
            state = State.DONE;
            statusText = "完成";
            return false;
        }
        currentCity = cities.get(cityIndex);
        openedInCity = 0;
        fakeCityFailures = 0;
        fakeCityBlacklistPending = false;
        if (pickChestInCity()) return true;
    }
}
}
