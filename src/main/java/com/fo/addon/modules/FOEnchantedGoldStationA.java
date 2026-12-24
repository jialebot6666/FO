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

public abstract class FOEnchantedGoldStationA extends FOEnchantedGoldUtil {
    protected FOEnchantedGoldStationA(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }
// ==================== 地表停靠：存盒 / 补给 ====================

void startStation() {
    stationFinishChecks = 0;
    supplyTakenCount = 0;
    stationStep = StationStep.PLACE_EC;
    stationTicks = 0;
    stationRetry = 0;
    stationPackBefore = countApples();
    stationEcPos = null;
    stationEcOwned = false;
    stationBoxTakeMode = false;
    stationSupplyBoxPending = false;
    stationSupplyBoxDone = false;
    stationBoxPos = null;
    stationBoxSlot = -1;
    stationFromEc = storageModeSetting.get() == StorageMode.ENDER_CHEST;
    forcePackOnce = false;
    state = State.STORAGE;
    stateTicks = 0;
    statusText = "地表停靠";
}

void setStationStep(StationStep step) {
    stationStep = step;
    stationTicks = 0;
    stationRetry = 0;
    statusText = switch (step) {
        case PLACE_EC -> "放置末影箱";
        case OPEN_EC -> "打开末影箱";
        case TAKE_BOX -> "取空潜影盒";
        case CLOSE_EC -> "关闭末影箱";
        case PLACE_BOX -> "放置潜影盒";
        case OPEN_BOX -> "打开潜影盒";
        case FILL_BOX -> "装入附魔金";
        case CLOSE_BOX -> "关闭潜影盒";
        case MINE_BOX -> "回收潜影盒";
        case REOPEN_EC -> "重新打开末影箱";
        case STORE_BOX -> "存回潜影盒";
        case TAKE_SUPPLIES -> "补給";
        case MINE_EC -> "回收末影箱";
        case FINISH -> "停靠完成";
        default -> "地表停靠";
    };
}

void stationPlaceEc() {
    if (stationNeedPack && findSilkTouchPickaxeSlot() == -1) {
        pause("没有精准采集镐，无法回收装了苹果的潜影盒");
        return;
    }
    if (!stationNeedPack && !stationNeedSupply) {
        setStationStep(StationStep.FINISH);
        return;
    }
    if (!stationFromEc) {
        // 随身潜影盒模式：直接找背包里的空盒
        if (!stationNeedPack && stationNeedSupply) {
            pause("随身潜影盒模式没有末影箱，无法补给经验瓶/烟花/食物");
            return;
        }
        if (stationNeedPack) {
            int slot = findEmptyShulkerSlot();
            if (slot == -1) {
                pause("没有空潜影盒，无法存盒");
                return;
            }
            stationBoxSlot = slot;
            setStationStep(StationStep.PLACE_BOX);
        } else {
            setStationStep(StationStep.FINISH);
        }
        return;
    }
    if (stationTicks == 1) {
        BlockPos existing = ecOpenFailCount == 0 ? findNearbyEnderChest(5) : null;
        if (existing != null) {
            stationEcPos = existing;
            stationEcOwned = false;
            setStationStep(StationStep.OPEN_EC);
            return;
        }
        int ecSlot = findItemSlot(Items.ENDER_CHEST);
        if (ecSlot == -1) {
            warning("背包里没有末影箱，改用随身潜影盒模式。");
            stationFromEc = false;
            stationNeedSupply = false;
            if (stationNeedPack) {
                int box = findEmptyShulkerSlot();
                if (box == -1) {
                    pause("没有末影箱也没有空潜影盒，无法存盒");
                    return;
                }
                stationBoxSlot = box;
                setStationStep(StationStep.PLACE_BOX);
            } else {
                pause("需要补给经验瓶/烟花/食物，但背包里没有末影箱");
            }
            return;
        }
        if (findSilkTouchPickaxeSlot() == -1) {
            pause("没有精准采集镐，无法回收自己放的末影箱");
            return;
        }
        selectItem(ecSlot);
        placeCandidates = findPlaceSpots(null, 8);
        if (placeCandidates.isEmpty()) {
            pause("附近找不到放置末影箱的位置");
            return;
        }
        placeIndex = 0;
        placeClickAttempts = 0;
        lastPlaceClick = -100;
        stationEcPos = null;
    }
    if (stationEcPos != null && mc.world.getBlockState(stationEcPos).getBlock() == Blocks.ENDER_CHEST) {
        PathManagers.get().stop();
        setStationStep(StationStep.OPEN_EC);
        return;
    }
    if (stationTicks >= 4 && stationTicks - lastPlaceClick >= 8) {
        if (placeIndex >= placeCandidates.size()) {
            pause("末影箱放置失败（所有候选位置都试过了）");
            return;
        }
        BlockPos spot = placeCandidates.get(placeIndex);
        if (mc.player.squaredDistanceTo(spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5) > 16.0) {
            if (!PathManagers.get().isPathing()) {
                PathManagers.get().moveTo(spot, false);
            }
            return;
        }
        if (mc.player.getInventory().getStack(mc.player.getInventory().getSelectedSlot()).getItem() != Items.ENDER_CHEST) {
            int ec = findItemSlot(Items.ENDER_CHEST);
            if (ec == -1) {
                pause("末影箱不在背包里");
                return;
            }
            selectItem(ec);
            return;
        }
        lastPlaceClick = stationTicks;
        placeClickAttempts++;
        stationEcPos = spot;
        InteractionUtils.interactBlockSafely(spot.down(), Direction.UP);
        if (placeClickAttempts >= 2) {
            placeIndex++;
            placeClickAttempts = 0;
        }
    }
    if (stationTicks > 80) {
        pause("末影箱放置失败（超时）");
    }
}

void stationOpenEc() {
    if (stationTicks == 1) {
        if (stationEcPos == null || mc.world.getBlockState(stationEcPos).getBlock() != Blocks.ENDER_CHEST) {
            setStationStep(StationStep.PLACE_EC);
            return;
        }
        standingMovedOff = false;
        stationRetry = 0;
    }
    if (!standingMovedOff && isStandingOnBlock(stationEcPos)) {
        BlockPos off = findStandOffSpot(stationEcPos);
        if (off != null && !PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(off, false);
        }
        if (isStandingOnBlock(stationEcPos)) {
            return;
        }
        standingMovedOff = true;
    }
    if (stationRetry < 5 && stationTicks == 1 + stationRetry * 20) {
        BlockClicker.clickBlockFacingPlayer(stationEcPos, true, Hand.MAIN_HAND);
        stationRetry++;
    }
    if (isContainerOpen()) {
        if (stationTicks < 3) return;
        ecOpenFailCount = 0;
        if (stationNeedPack) {
            setStationStep(StationStep.TAKE_BOX);
        } else {
            setStationStep(StationStep.TAKE_SUPPLIES);
        }
        return;
    }
    if (stationTicks > 93) {
        if (isStandingOnBlock(stationEcPos)) {
            standingMovedOff = true;
            stationTicks = 1;
            return;
        }
        warning("打开末影箱失败（已试 5 次），换地方重新放。");
        ecOpenFailCount++;
        stationEcPos = null;
        setStationStep(StationStep.PLACE_EC);
    }
}

void stationTakeBox() {
    if (stationTicks < 4) return;
    if (stationNeedPack && stationTicks == 4 && (mc.player.currentScreenHandler instanceof GenericContainerScreenHandler g)) {
        int inEc = countEmptyBoxesInContainer(mc.player.currentScreenHandler, g.getRows());
        if (countEmptyBoxes() + inEc < minEmptyBoxesSetting.get()) {
            pause("空潜影盒不足 " + minEmptyBoxesSetting.get() + " 个，无法继续存盒");
            return;
        }
    }
    if (stationBoxSlot != -1) {
        setStationStep(StationStep.CLOSE_EC);
        return;
    }
    // 上一 tick 的 QUICK_MOVE 可能已经把盒子送到背包，先认领再继续点，避免一次取好几个
    int already = findEmptyShulkerSlot();
    if (already != -1) {
        stationBoxSlot = already;
        setStationStep(StationStep.CLOSE_EC);
        return;
    }
    ScreenHandler sh = mc.player.currentScreenHandler;
    int rows = containerRows(sh);
    if (rows <= 0) {
        setStationStep(StationStep.OPEN_EC);
        return;
    }
    int ecSlot = findEmptyShulkerInContainer(sh, rows);
    if (ecSlot != -1) {
        mc.interactionManager.clickSlot(sh.syncId, ecSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
        stationRetry++;
        if (stationRetry > 40) {
            pause("从末影箱取潜影盒失败（背包可能已满）");
        }
        return;
    }
    int invSlot = findEmptyShulkerSlot();
    if (invSlot == -1) {
        pause("末影箱和背包里都没有空潜影盒");
        return;
    }
    stationBoxSlot = invSlot;
    setStationStep(StationStep.CLOSE_EC);
}

void stationCloseEc() {
    if (!isContainerOpen() && stationSupplyBoxPending) {
        if (stationBoxSlot == -1) stationBoxSlot = findShulkerSlot();
        if (stationBoxSlot == -1) {
            pause("补给潜影盒没有拿到背包里");
            return;
        }
        setStationStep(StationStep.PLACE_BOX);
        return;
    }
    if (isContainerOpen()) {
        if (stationTicks == 1) mc.player.closeHandledScreen();
        if (stationTicks > 40) {
            pause("关闭末影箱界面超时");
        }
        return;
    }
    if (stationTicks < 4) return;
    if (stationNeedPack) {
        if (stationBoxSlot == -1) {
            stationBoxSlot = findEmptyShulkerSlot();
        }
        if (stationBoxSlot == -1) {
            pause("潜影盒没有拿到背包里");
            return;
        }
        setStationStep(StationStep.PLACE_BOX);
    } else {
        setStationStep(StationStep.TAKE_SUPPLIES);
    }
}

void stationPlaceBox() {
    if (findSilkTouchPickaxeSlot() == -1) {
        pause("没有精准采集镐，不能放置会装苹果的潜影盒");
        return;
    }
    if (stationBoxSlot == -1 || stationBoxSlot >= 36) {
        pause("潜影盒槽位丢失");
        return;
    }
    if (stationTicks == 1) {
        selectItem(stationBoxSlot);
        // 盒子不能放在末影箱正上方，其它位置都可以试
        placeCandidates = findPlaceSpots(stationEcPos, 8);
        if (placeCandidates.isEmpty()) {
            pause("找不到放置潜影盒的位置");
            return;
        }
        placeIndex = 0;
        placeClickAttempts = 0;
        lastPlaceClick = -100;
        stationBoxPos = null;
    }
    if (stationBoxPos != null && mc.world.getBlockState(stationBoxPos).getBlock() instanceof ShulkerBoxBlock) {
        PathManagers.get().stop();
        setStationStep(StationStep.OPEN_BOX);
        return;
    }
    if (stationTicks >= 4 && stationTicks - lastPlaceClick >= 8) {
        if (placeIndex >= placeCandidates.size()) {
            pause("潜影盒放置失败（所有候选位置都试过了）");
            return;
        }
        BlockPos spot = placeCandidates.get(placeIndex);
        if (mc.player.squaredDistanceTo(spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5) > 16.0) {
            if (!PathManagers.get().isPathing()) {
                PathManagers.get().moveTo(spot, false);
            }
            return;
        }
        if (!isShulkerBox(mc.player.getInventory().getStack(mc.player.getInventory().getSelectedSlot()))) {
            int box = stationBoxTakeMode ? findShulkerSlot() : findEmptyShulkerSlot();
            if (box == -1) {
                pause(stationBoxTakeMode ? "补给潜影盒不在背包里" : "空潜影盒不在背包里");
                return;
            }
            selectItem(box);
            return;
        }
        lastPlaceClick = stationTicks;
        placeClickAttempts++;
        stationBoxPos = spot;
        InteractionUtils.interactBlockSafely(spot.down(), Direction.UP);
        if (placeClickAttempts >= 2) {
            placeIndex++;
            placeClickAttempts = 0;
        }
    }
    if (stationTicks > 80) {
        pause("潜影盒放置失败（超时）");
    }
}

void stationOpenBox() {
    if (stationTicks == 1) {
        if (stationBoxPos == null || !(mc.world.getBlockState(stationBoxPos).getBlock() instanceof ShulkerBoxBlock)) {
            setStationStep(StationStep.PLACE_BOX);
            return;
        }
        standingMovedOff = false;
        stationRetry = 0;
    }
    if (!standingMovedOff && isStandingOnBlock(stationBoxPos)) {
        BlockPos off = findStandOffSpot(stationBoxPos);
        if (off != null && !PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(off, false);
        }
        if (isStandingOnBlock(stationBoxPos)) {
            return;
        }
        standingMovedOff = true;
    }
    if (stationRetry < 5 && stationTicks == 1 + stationRetry * 20) {
        BlockClicker.clickBlockFacingPlayer(stationBoxPos, true, Hand.MAIN_HAND);
        stationRetry++;
    }
    if (isContainerOpen() && mc.player.currentScreenHandler instanceof ShulkerBoxScreenHandler) {
        if (stationTicks < 3) return;
        stationApplesBefore = countApples();
        supplyTakenCount = 0;
        setStationStep(StationStep.FILL_BOX);
        return;
    }
    if (stationTicks > 93) {
        if (isStandingOnBlock(stationBoxPos)) {
            standingMovedOff = true;
            stationTicks = 1;
            return;
        }
        setStationStep(StationStep.PLACE_BOX);
    }
}
}
