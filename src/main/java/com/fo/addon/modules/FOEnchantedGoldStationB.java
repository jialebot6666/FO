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

public abstract class FOEnchantedGoldStationB extends FOEnchantedGoldStationA {
    protected FOEnchantedGoldStationB(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void onStation() {
    stationTicks++;
    if (stationTicks > 20 * 180) {
        pause("地表停靠超时，已暂停");
        return;
    }
    switch (stationStep) {
        case PLACE_EC -> stationPlaceEc();
        case OPEN_EC -> stationOpenEc();
        case TAKE_BOX -> stationTakeBox();
        case CLOSE_EC -> stationCloseEc();
        case PLACE_BOX -> stationPlaceBox();
        case OPEN_BOX -> stationOpenBox();
        case FILL_BOX -> stationFillBox();
        case CLOSE_BOX -> stationCloseBox();
        case MINE_BOX -> stationMineBox();
        case REOPEN_EC -> stationReopenEc();
        case STORE_BOX -> stationStoreBox();
        case TAKE_SUPPLIES -> stationTakeSupplies();
        case MINE_EC -> stationMineEc();
        case FINISH -> stationFinish();
        default -> {
        }
    }
}

void stationFillBox() {
    ScreenHandler sh = mc.player.currentScreenHandler;
    if (!(sh instanceof ShulkerBoxScreenHandler)) {
        setStationStep(StationStep.OPEN_BOX);
        return;
    }
    if (stationBoxTakeMode) {
        takeSuppliesFromBox(sh);
        return;
    }
    int rows = 3;
    int freeInBox = 0;
    for (int i = 0; i < rows * 9; i++) {
        if (sh.getSlot(i).getStack().isEmpty()) freeInBox++;
    }
    if (freeInBox == 0) {
        setStationStep(StationStep.CLOSE_BOX);
        return;
    }
    int playerFirst = rows * 9;
    int playerLast = playerFirst + 35;
    int target = -1;
    for (int i = playerFirst; i <= playerLast; i++) {
        ItemStack stack = sh.getSlot(i).getStack();
        if (stack.isEmpty() || stack.getItem() != Items.ENCHANTED_GOLDEN_APPLE) continue;
        target = i;
        break;
    }
    if (target == -1) {
        setStationStep(StationStep.CLOSE_BOX);
        return;
    }
    // 同一个槽连续 20 tick 还点得动 → 说明盒子满了，装不进去
    if (target == fillStuckSlot) {
        fillStuckTicks++;
    } else {
        fillStuckSlot = target;
        fillStuckTicks = 0;
    }
    if (fillStuckTicks >= 20) {
        warning("潜影盒装不进去，判定为已满。");
        setStationStep(StationStep.CLOSE_BOX);
        return;
    }
    mc.interactionManager.clickSlot(sh.syncId, target, 0, SlotActionType.QUICK_MOVE, mc.player);
    stationRetry++;
    if (stationRetry > 20 * 100) {
        pause("装入潜影盒超时");
    }
}

void stationCloseBox() {
    if (isContainerOpen()) {
        if (stationTicks == 1) mc.player.closeHandledScreen();
        if (stationTicks > 40) {
            pause("关闭潜影盒界面超时");
        }
        return;
    }
    if (stationTicks < 4) return;
    if (!stationBoxTakeMode) {
        int gained = Math.max(0, stationApplesBefore - countApples());
        packedTotal += gained;
        info("入盒 " + gained + " 个附魔金苹果，累计入盒 " + packedTotal + "。");
    }
    setStationStep(StationStep.MINE_BOX);
}

void stationMineBox() {
    if (stationBoxPos == null) {
        setStationStep(stationFromEc ? StationStep.REOPEN_EC : StationStep.FINISH);
        return;
    }
    BlockState st = mc.world.getBlockState(stationBoxPos);
    if (!(st.getBlock() instanceof ShulkerBoxBlock)) {
        int slot = stationBoxTakeMode ? findShulkerSlot() : findShulkerWithApples();
        if (slot != -1) {
            stationBoxSlot = slot;
            stationSupplyBoxPending = false;
            setStationStep(stationFromEc ? StationStep.REOPEN_EC : StationStep.FINISH);
            return;
        }
        // 方块没了就是掉落物阶段：等它落地，每 20 tick 走过去捡
        statusText = "等潜影盒掉落物";
        if (stationTicks % 20 == 0 && !PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(stationBoxPos, false);
        }
        if (stationTicks > 200) {
            pause("潜影盒挖掉后没有捡回来（需要精准采集镐）");
        }
        return;
    }
    int silk = findSilkTouchPickaxeSlot();
    if (silk == -1) {
        pause("没有精准采集镐，无法回收装了东西的潜影盒");
        return;
    }
    ItemStack silkStack = mc.player.getInventory().getStack(silk);
    if (GearRepairLogic.belowSafety(silkStack.getMaxDamage(), silkStack.getDamage(),
        minSafeDurabilitySetting.get() + 8)) {
        pause("精准采集镐耐久不足，停止回收潜影盒");
        return;
    }
    if (stationTicks % 4 == 0) {
        mineBlock(stationBoxPos, silk);
    }
    if (stationTicks > 20 * 20) {
        pause("回收潜影盒超时");
    }
}

void stationReopenEc() {
    if (!stationFromEc) {
        setStationStep(StationStep.FINISH);
        return;
    }
    if (isContainerOpen()) {
        if (stationTicks < 4) return;
        setStationStep(StationStep.STORE_BOX);
        return;
    }
    if (stationEcPos == null || mc.world.getBlockState(stationEcPos).getBlock() != Blocks.ENDER_CHEST) {
        pause("末影箱在停靠过程中消失");
        return;
    }
    if (stationTicks % 15 == 1) {
        BlockClicker.clickBlockFacingPlayer(stationEcPos, true, Hand.MAIN_HAND);
    }
    if (stationTicks > 20 * 10) {
        pause("重新打开末影箱失败");
    }
}

void stationStoreBox() {
    if (!(mc.player.currentScreenHandler instanceof GenericContainerScreenHandler)) {
        setStationStep(StationStep.REOPEN_EC);
        return;
    }
    ScreenHandler sh = mc.player.currentScreenHandler;
    int rows = containerRows(sh);
    if (rows <= 0) {
        setStationStep(StationStep.REOPEN_EC);
        return;
    }
    if (stationBoxSlot == -1) {
        stationBoxSlot = findEmptyShulkerSlot();
    }
    if (stationBoxSlot == -1) {
        pause("潜影盒不在背包里，无法存回末影箱");
        return;
    }
    int screenSlot = invSlotToScreen(rows, stationBoxSlot);
    if (stationRetry == 0) {
        mc.interactionManager.clickSlot(sh.syncId, screenSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
        stationRetry = 1;
        return;
    }
    // 等服务端把 QUICK_MOVE 处理完再关界面，避免「点了就关」导致盒子留在背包/丢失
    if (stationTicks < 5) return;
    stationBoxSlot = -1;
    mc.player.closeHandledScreen();
    if (stationBoxTakeMode) {
        stationSupplyBoxDone = true;
        stationBoxTakeMode = false;
    }
    setStationStep(StationStep.TAKE_SUPPLIES);
}

void stationTakeSupplies() {
    if (stationSupplyBoxDone) {
        if (isContainerOpen()) mc.player.closeHandledScreen();
        setStationStep(stationFromEc ? StationStep.MINE_EC : StationStep.FINISH);
        return;
    }
    if (!stationNeedSupply) {
        if (isContainerOpen()) {
            mc.player.closeHandledScreen();
        }
        setStationStep(stationFromEc ? StationStep.MINE_EC : StationStep.FINISH);
        return;
    }
    if (!(mc.player.currentScreenHandler instanceof GenericContainerScreenHandler)) {
        if (stationFromEc) {
            setStationStep(StationStep.OPEN_EC);
        } else {
            setStationStep(StationStep.FINISH);
        }
        return;
    }
    ScreenHandler sh = mc.player.currentScreenHandler;
    int rows = containerRows(sh);
    if (rows <= 0) {
        setStationStep(StationStep.OPEN_EC);
        return;
    }
    // 背包塞满时 QUICK_MOVE 会把东西丢地上，先腾一个格子
    if (isInventoryFull() && dropJunkForSpace(sh, rows)) {
        supplyEmptyTicks = 0;
        return;
    }
    boolean needBottles = countBottles() < targetBottlesSetting.get();
    boolean needFireworks = countFireworks() < minFireworksSetting.get() * 2;
    boolean needFood = !hasEnoughFood();
    boolean needTotems = countTotems() < minTotemsSetting.get();
    int target = -1;
    for (int i = 0; i < rows * 9; i++) {
        ItemStack stack = sh.getSlot(i).getStack();
        if (stack.isEmpty()) continue;
        boolean take = (needBottles && stack.getItem() == Items.EXPERIENCE_BOTTLE)
            || (needFireworks && stack.getItem() == Items.FIREWORK_ROCKET)
            || (needTotems && stack.getItem() == Items.TOTEM_OF_UNDYING)
            || (isFood(stack) && !hasEnoughFood());
        if (take) {
            target = i;
            break;
        }
    }
    if (target != -1) {
        mc.interactionManager.clickSlot(sh.syncId, target, 0, SlotActionType.QUICK_MOVE, mc.player);
        supplyEmptyTicks = 0;
        stationRetry++;
        if (stationRetry > 20 * 60) {
            pause("从末影箱补给超时");
        }
        return;
    }
    // 散放槽位没有需要的物资：尝试找一只装了经验瓶/烟花的补给潜影盒
    int supplyBox = findSupplyShulker(sh, rows, needBottles, needFireworks, needFood, needTotems);
    if (supplyBox != -1) {
        mc.interactionManager.clickSlot(sh.syncId, supplyBox, 0, SlotActionType.QUICK_MOVE, mc.player);
        stationSupplyBoxPending = true;
        stationBoxTakeMode = true;
        setStationStep(StationStep.CLOSE_EC);
        return;
    }
    supplyEmptyTicks++;
    if (supplyEmptyTicks >= 10) {
        mc.player.closeHandledScreen();
        setStationStep(stationFromEc ? StationStep.MINE_EC : StationStep.FINISH);
    }
}

/** 从背包丢一件杂物腾位；返回 true 表示丢了一件。 */
boolean dropJunkForSpace(ScreenHandler sh, int rows) {
    int playerFirst = rows * 9;
    for (int i = playerFirst; i < playerFirst + 36; i++) {
        ItemStack st = sh.getSlot(i).getStack();
        if (st.isEmpty()) continue;
        if (st.getItem() == Items.ENCHANTED_GOLDEN_APPLE) continue;
        if (st.getItem() == Items.FIREWORK_ROCKET) continue;
        if (st.getItem() == Items.EXPERIENCE_BOTTLE) continue;
        if (st.getItem() == Items.ENDER_CHEST) continue;
        if (st.getItem() == Items.ELYTRA) continue;
        if (st.getItem() == Items.TOTEM_OF_UNDYING) continue;
        if (isPickaxe(st.getItem())) continue;
        if (isShulkerBox(st)) continue;
        if (isFood(st)) continue;
        mc.interactionManager.clickSlot(sh.syncId, i, 0, SlotActionType.THROW, mc.player);
        return true;
    }
    return false;
}

/** 从补给潜影盒里取经验瓶/烟花/食物。 */
void takeSuppliesFromBox(ScreenHandler sh) {
    int targetBottles = Math.max(1, targetBottlesSetting.get());
    int targetFireworks = Math.max(1, minFireworksSetting.get() * 2);
    int targetTotems = Math.max(1, minTotemsSetting.get());
    int targetFood = 16;
    for (int i = 0; i < 27; i++) {
        ItemStack stack = sh.getSlot(i).getStack();
        if (stack.isEmpty()) continue;
        boolean want = (stack.getItem() == Items.EXPERIENCE_BOTTLE && countBottles() < targetBottles)
            || (stack.getItem() == Items.FIREWORK_ROCKET && countFireworks() < targetFireworks)
            || (stack.getItem() == Items.TOTEM_OF_UNDYING && countTotems() < targetTotems)
            || (isFood(stack) && countFood() < targetFood);
        if (!want) continue;
        mc.interactionManager.clickSlot(sh.syncId, i, 0, SlotActionType.QUICK_MOVE, mc.player);
        supplyTakenCount++;
        stationRetry++;
        if (stationRetry > 20 * 60) {
            pause("从补给潜影盒取物资超时");
        }
        return;
    }
    if (supplyTakenCount == 0) {
        warning("这只补给盒里没有需要的物资，收回背包，不白挖。");
    }
    setStationStep(StationStep.CLOSE_BOX);
}

/** 找一只含有当前缺口物资的潜影盒（只看物品，不打开）。 */
int findSupplyShulker(ScreenHandler sh, int rows, boolean needBottles,
                              boolean needFireworks, boolean needFood, boolean needTotems) {
    for (int i = 0; i < rows * 9; i++) {
        ItemStack stack = sh.getSlot(i).getStack();
        if (!isShulkerBox(stack)) continue;
        ContainerComponent c = stack.get(DataComponentTypes.CONTAINER);
        if (c == null) continue;
        for (ItemStack inside : c.streamNonEmpty().toList()) {
            if (needBottles && inside.getItem() == Items.EXPERIENCE_BOTTLE) return i;
            if (needFireworks && inside.getItem() == Items.FIREWORK_ROCKET) return i;
            if (needTotems && inside.getItem() == Items.TOTEM_OF_UNDYING) return i;
            if (needFood && isFood(inside)) return i;
        }
    }
    return -1;
}

void stationMineEc() {
    if (!stationEcOwned) {
        // 用的是周围原有的末影箱，不能拆别人的
        setStationStep(StationStep.FINISH);
        return;
    }
    if (stationEcPos == null || mc.world.getBlockState(stationEcPos).getBlock() != Blocks.ENDER_CHEST) {
        if (findItemSlot(Items.ENDER_CHEST) == -1) {
            statusText = "等末影箱掉落物";
            if (stationTicks % 20 == 0 && stationEcPos != null && !PathManagers.get().isPathing()) {
                PathManagers.get().moveTo(stationEcPos, false);
            }
            if (stationTicks > 200) {
                pause("末影箱挖掉后没有捡回来（需要精准采集镐）");
            }
            return;
        }
        setStationStep(StationStep.FINISH);
        return;
    }
    int silk = findSilkTouchPickaxeSlot();
    if (silk == -1) {
        warning("没有精准采集镐，末影箱将无法回收。");
        setStationStep(StationStep.FINISH);
        return;
    }
    ItemStack silkStack = mc.player.getInventory().getStack(silk);
    if (GearRepairLogic.belowSafety(silkStack.getMaxDamage(), silkStack.getDamage(),
        minSafeDurabilitySetting.get() + 8)) {
        pause("精准采集镐耐久不足，停止回收末影箱");
        return;
    }
    if (stationTicks % 4 == 0) {
        mineBlock(stationEcPos, silk);
    }
    if (stationTicks > 20 * 20) {
        pause("回收末影箱超时");
    }
}

void stationFinish() {
    // 收尾校验：盒子必须存回、自己放的末影箱必须挖回
    if (stationFinishChecks < 3) {
        if (stationFromEc && stationEcOwned
            && stationEcPos != null
            && mc.world.getBlockState(stationEcPos).getBlock() == Blocks.ENDER_CHEST) {
            stationFinishChecks++;
            warning("末影箱还没挖回，重新回收（第 " + stationFinishChecks + " 次）。");
            setStationStep(StationStep.MINE_EC);
            return;
        }
        if (stationFromEc && stationNeedPack) {
            int leftover = findShulkerWithApples();
            if (leftover != -1) {
                stationFinishChecks++;
                warning("还有装了苹果的盒子没存回，重新存（第 " + stationFinishChecks + " 次）。");
                stationBoxSlot = leftover;
                stationSupplyBoxPending = false;
                stationBoxTakeMode = false;
                setStationStep(StationStep.REOPEN_EC);
                return;
            }
        }
    } else {
        pause("存盒或末影箱连续 3 次没收回，已暂停");
        return;
    }
    stationStep = StationStep.NONE;
    if (stationNeedSupply && !totemSupplyUnavailable
        && countTotems() < minTotemsSetting.get()) {
        totemSupplyUnavailable = true;
        warning("这次补给没拿到图腾（末影箱里可能没有），本轮不再因为图腾停靠；重新开关模块可以再试。");
    }
    PathManagers.get().setAllowBreak(true);
    if (countFireworks() < 4) {
        pause("烟花不足 4 发，无法继续飞行");
        return;
    }
    // 补给完再检查一次：低耐久可能是本次停靠才发现的，不能只依赖 needRepairAfterAscent
    if (autoRepairSetting.get() && elytraNeedsRepairOrPickaxe()) {
        state = State.REPAIR;
        stateTicks = 0;
        statusText = "修复装备";
        return;
    }
    // 一个潜影盒可能装不下全部苹果（例如盒里已有杂物），再停靠一次把剩下的装完；
    // 但这次一个都没装进去就别再循环了，否则会无限「继续装盒」
    if (autoPackSetting.get() && PackGateLogic.shouldPack(countApples(), packThresholdSetting.get())
        && countApples() < stationPackBefore) {
        statusText = "继续装盒";
        startStation();
        return;
    }
    if (totalCollected >= targetApplesSetting.get()) {
        info("任务完成：共取到 " + totalCollected + " 个附魔金苹果。");
        state = State.DONE;
        stateTicks = 0;
        statusText = "完成";
        return;
    }
    state = State.NEXT_TARGET;
    stateTicks = 0;
    statusText = "下一个目标";
}
}
