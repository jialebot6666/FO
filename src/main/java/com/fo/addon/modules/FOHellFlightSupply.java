package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.FoStopKey;
import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.process.IElytraProcess;
import com.fo.addon.elytra.hell.HellFlightLogic;
import com.fo.addon.elytra.hell.HellFlightRuntime;
import com.fo.addon.elytra.hell.HellFlightStateMachine;
import com.fo.addon.elytra.hell.HellFlightStateMachine.Phase;
import com.fo.addon.elytra.hell.HellFlightStateMachine.RepairStep;
import com.fo.addon.elytra.hell.HellFlightStateMachine.SupplyStep;
import com.fo.addon.pathing.BaritonePathManager;
import com.fo.addon.pathing.PathManagers;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.world.biome.Biome;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public abstract class FOHellFlightSupply extends FOHellFlightUtil {
    protected FOHellFlightSupply(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void enterSupplyStep(SupplyStep step) {
    if (step != machine.supplyStep() && !machine.setSupplyStep(step)) {
        throw new IllegalStateException("补给状态转换无效");
    }
    phaseTicks = 0;
    supplyActionStarted = false;
    placementPrepared = false;
    placementClicked = false;
    supplyActionTick = 0;
    clicksQueued = false;
    clickQueue.clear();
    afterClicks = null;
    boxPlaceStage = 0;
    if (step == SupplyStep.CENTER) resetSupplyRoundState();
    if (step == SupplyStep.SORT || step == SupplyStep.CLOSE_ENDER) resetSortStep();
    if (debug.get()) info("补给状态：" + step.label());
}

int boxPlaceStage;
double boxJumpStartY;
boolean repairStarted;
boolean repairActive;
boolean repairSwapPending;
int repairCurrentIndex;
int repairWaitTicks;
int repairLastDamage = -1;
int repairThrows;
List<Integer> repairSpareSlots = new ArrayList<>();

void resetSupplyRoundState() {
    resetSortStep();
    supplyBoxes.clear();
    boxIndex = 0;
    boxInventorySlot = -1;
    pickedBoxSlot = -1;
    boxPos = null;
    boxPlaceStage = 0;
    boxJumpStartY = 0;
    repairStarted = false;
    repairActive = false;
    repairSwapPending = false;
    repairCurrentIndex = 0;
    repairWaitTicks = 0;
    repairLastDamage = -1;
    repairThrows = 0;
    repairSpareSlots.clear();
}

void supplyTick() {
    SupplyStep beforeClicks = machine.supplyStep();
    tickClicks();
    if (machine.supplyStep() != beforeClicks) return;
    long timeout = repairStarted ? 2000 : 600;
    if (phaseTicks > timeout) throw new IllegalStateException("补给步骤超时：" + machine.supplyStep().label());

    switch (machine.supplyStep()) {
        case CENTER -> {
            releaseKeys();
            PathManagers.get().stop();
            enterSupplyStep(SupplyStep.SORT);
        }
        case SORT -> sortAndStartSupply();
        case EXTINGUISH -> {
            BlockPos fire = findNearbyFire();
            if (fire != null) {
                attackBlock(fire);
                return;
            }
            if (phaseTicks >= 1) enterSupplyStep(SupplyStep.FIND_ENDER_SPOT);
        }
        case FIND_ENDER_SPOT -> {
            enderPos = findPlaceSpot(null);
            if (enderPos == null) throw new IllegalStateException("附近没有平坦的末影箱放置位置");
            enterSupplyStep(SupplyStep.PLACE_ENDER);
        }
        case PLACE_ENDER -> {
            int slot = findHotbar(Items.ENDER_CHEST);
            if (slot < 0) throw new IllegalStateException("快捷栏没有末影箱");
            if (!placementPrepared) {
                prepareItemAt(enderPos, slot);
                placementPrepared = true;
            }
            if (!placementClicked && tick - supplyActionTick >= 1) {
                placeBlockAt(enderPos);
                placementClicked = true;
                supplyActionTick = tick;
            }
            if (placementClicked && tick - supplyActionTick >= 1 && mc.world.getBlockState(enderPos).isOf(Blocks.ENDER_CHEST)) {
                enterSupplyStep(SupplyStep.OPEN_ENDER);
            } else if (phaseTicks > 40) {
                throw new IllegalStateException("末影箱放置失败");
            }
        }
        case OPEN_ENDER -> {
            if (!supplyActionStarted) {
                interactBlock(enderPos);
                supplyActionStarted = true;
            }
            if (isEnderOpen()) enterSupplyStep(SupplyStep.SELECT_BOXES);
            else if (phaseTicks > 40) throw new IllegalStateException("末影箱打开失败");
        }
        case SELECT_BOXES -> {
            selectSupplyBoxes();
            if (supplyBoxes.isEmpty()) throw new IllegalStateException("末影箱中没有足够补给");
            boxIndex = 0;
            enterSupplyStep(SupplyStep.WITHDRAW_BOX);
        }
        case WITHDRAW_BOX -> withdrawBox();
        case PLACE_BOX -> placeBoxAtFeet();
        case OPEN_BOX -> {
            if (!supplyActionStarted) {
                interactBlock(boxPos);
                supplyActionStarted = true;
            }
            if (isBoxOpen()) enterSupplyStep(SupplyStep.TRANSFER);
            else if (phaseTicks > 40) throw new IllegalStateException("补给盒打开失败");
        }
        case TRANSFER -> transferSupplies();
        case MINE_BOX -> mineSupplyBox();
        case PICKUP_BOX -> pickupSupplyBox();
        case RETURN_BOX -> returnSupplyBox();
        case CLOSE_ENDER -> closeAndRepairTick();
        case MINE_ENDER -> mineEnderChest();
        case PICKUP_ENDER -> pickupEnderChest();
        case DONE -> machine.supplyDone();
    }
}

void sortAndStartSupply() {
    if (!supplyActionStarted) {
        validateSupplySetup();
        supplyActionStarted = true;
    }
    if (!sortInventoryStep()) return;
    HellFlightLogic.Needs current = currentNeeds();
    needs = current;
    if (current.any()) {
        validateSupplySpace(current);
        info("需要补给：烟花 " + current.fireworks() + "，经验瓶 " + current.xp() + "，食物 " + current.food() + "，图腾 " + current.totems());
        enterSupplyStep(SupplyStep.EXTINGUISH);
        return;
    }
    if (!allElytrasNeedRepair()) {
        enterSupplyStep(SupplyStep.DONE);
        return;
    }
    if (!repairStarted) {
        repairStarted = true;
        startRepair();
    }
    if (!repairTickInSupply()) return;
    enterSupplyStep(SupplyStep.DONE);
}

void withdrawBox() {
    if (!isEnderOpen()) throw new IllegalStateException("末影箱界面已关闭");
    BoxSupply supply = supplyBoxes.get(boxIndex);
    if (!supplyActionStarted) {
        boxInventorySlot = HellFlightLogic.SUPPLY_SLOT;
        if (!mc.player.getInventory().getStack(boxInventorySlot).isEmpty()) {
            throw new IllegalStateException("快捷栏第 9 格不是空位，无法取出补给盒");
        }
        int rows = containerRows();
        int sourceSlot = supply.slot();
        int targetSlot = HellFlightLogic.hotbarScreenSlot(rows, boxInventorySlot);
        queueClick(sourceSlot, SlotActionType.PICKUP);
        queueClick(targetSlot, SlotActionType.PICKUP);
        queueClick(sourceSlot, SlotActionType.PICKUP);
        afterClicks = () -> {
            mc.player.closeHandledScreen();
            ItemStack held = mc.player.getInventory().getStack(boxInventorySlot);
            if (!held.isEmpty() && held.getItem() instanceof BlockItem blockItem
                && blockItem.getBlock() instanceof ShulkerBoxBlock) {
                boxPos = mc.player.getBlockPos();
                boxPlaceStage = 0;
                enterSupplyStep(SupplyStep.PLACE_BOX);
            } else {
                throw new IllegalStateException("补给盒取出失败");
            }
        };
        supplyActionStarted = true;
    }
}

/** 跳到最高点把烟花潜影盒放到脚下，落下后站在盒子上打开拿取。 */
void placeBoxAtFeet() {
    if (boxPlaceStage == 0) {
        if (!mc.player.isOnGround()) return;
        if (boxPos == null) boxPos = mc.player.getBlockPos();
        if (!mc.world.getBlockState(boxPos).isAir() && !mc.world.getBlockState(boxPos).isReplaceable()) {
            throw new IllegalStateException("脚下位置被占用，无法放置补给盒");
        }
        ItemStack held = mc.player.getInventory().getStack(boxInventorySlot);
        if (!isShulkerStack(held)) throw new IllegalStateException("快捷栏第 9 格没有补给盒");
        selectSlot(boxInventorySlot);
        boxJumpStartY = mc.player.getY();
        boxPlaceStage = 1;
        return;
    }
    if (boxPlaceStage == 1) {
        selectSlot(boxInventorySlot);
        mc.options.jumpKey.setPressed(true);
        if (mc.player.getY() >= boxJumpStartY + 1.10) {
            mc.options.jumpKey.setPressed(false);
            selectSlot(boxInventorySlot);
            placeBlockAt(boxPos);
            supplyActionTick = tick;
            boxPlaceStage = 2;
        } else if (phaseTicks > 60) {
            mc.options.jumpKey.setPressed(false);
            throw new IllegalStateException("起跳放置补给盒超时");
        }
        return;
    }
    mc.options.jumpKey.setPressed(false);
    if (boxPlaceStage == 2) {
        if (mc.world.getBlockState(boxPos).getBlock() instanceof ShulkerBoxBlock) {
            if (tick - supplyActionTick >= 1 && mc.player.isOnGround()) {
                enterSupplyStep(SupplyStep.OPEN_BOX);
            }
        } else if (phaseTicks > 80) {
            throw new IllegalStateException("补给盒没有放到脚下，请检查头顶空间");
        }
    }
}

void transferSupplies() {
    if (!isBoxOpen()) throw new IllegalStateException("补给盒界面已关闭");
    if (supplyActionStarted) return;
    ScreenHandler handler = mc.player.currentScreenHandler;
    int rows = containerRows();
    HellFlightLogic.Needs current = currentNeeds();
    int[] remaining = {current.fireworks(), current.xp(), current.food(), current.totems()};
    int[] invCounts = new int[36];
    Item[] invItems = new Item[36];
    for (int slot = 0; slot < 36; slot++) {
        ItemStack stack = mc.player.getInventory().getStack(slot);
        if (stack.isEmpty()) continue;
        invItems[slot] = stack.getItem();
        invCounts[slot] = stack.getCount();
    }
    int size = rows * 9;
    for (int slot = 0; slot < size; slot++) {
        ItemStack boxStack = handler.getSlot(slot).getStack();
        Item item = boxStack.getItem();
        int kind = supplyKind(item);
        if (kind < 0 || remaining[kind] <= 0) continue;
        int sourceCount = boxStack.getCount();
        int maxStack = supplyMaxStack(kind);
        while (sourceCount > 0 && remaining[kind] > 0) {
            int dest = findTransferDestination(kind, item, invItems, invCounts);
            if (dest < 0) throw new IllegalStateException("背包空间不足，无法拆分转移补给");
            int move = Math.min(sourceCount, Math.min(remaining[kind], maxStack - invCounts[dest]));
            if (move <= 0) throw new IllegalStateException("补给拆分转移计算异常");
            List<HellFlightLogic.TransferClick> clicks = HellFlightLogic.planExactTransfer(
                sourceCount, remaining[kind], invCounts[dest], maxStack
            );
            if (clicks.isEmpty()) throw new IllegalStateException("补给拆分转移规划为空");
            int destScreenSlot = HellFlightLogic.inventoryScreenSlot(rows, dest);
            for (HellFlightLogic.TransferClick click : clicks) {
                int screenSlot = click.endpoint() == HellFlightLogic.TransferEndpoint.SOURCE ? slot : destScreenSlot;
                queueClick(screenSlot, click.button(), SlotActionType.PICKUP);
            }
            sourceCount -= move;
            remaining[kind] -= move;
            invCounts[dest] += move;
            if (invItems[dest] == null) invItems[dest] = item;
        }
    }
    afterClicks = this::finishTransfer;
    supplyActionStarted = true;
}

int supplyMaxStack(int kind) {
    return kind == 3 ? 1 : 64;
}

/** 只往已有半组同物品、固定快捷栏对应槽或背包空格里补，绝不使用第 9 格补给位。 */
int findTransferDestination(int kind, Item item, Item[] invItems, int[] invCounts) {
    int maxStack = supplyMaxStack(kind);
    for (int slot = 0; slot < 36; slot++) {
        if (slot == HellFlightLogic.SUPPLY_SLOT) continue;
        if (invItems[slot] == item && invCounts[slot] > 0 && invCounts[slot] < maxStack) return slot;
    }
    int[] preferred = switch (kind) {
        case 1 -> new int[]{6, 7};
        case 2 -> new int[]{5};
        case 3 -> new int[]{3, 4};
        default -> new int[0];
    };
    for (int slot : preferred) {
        if (slot != HellFlightLogic.SUPPLY_SLOT && invCounts[slot] == 0) return slot;
    }
    for (int slot = 9; slot < 36; slot++) {
        if (invItems[slot] == null && invCounts[slot] == 0) return slot;
    }
    for (int slot = 0; slot < 8; slot++) {
        if (slot != HellFlightLogic.SUPPLY_SLOT && invItems[slot] == null && invCounts[slot] == 0) return slot;
    }
    return -1;
}

void validateSupplySpace(HellFlightLogic.Needs current) {
    int emptySlots = 0;
    for (int slot = 0; slot < 36; slot++) {
        if (slot == HellFlightLogic.SUPPLY_SLOT) continue;
        if (mc.player.getInventory().getStack(slot).isEmpty()) emptySlots++;
    }
    int requiredSlots = slotsNeededFor(Items.FIREWORK_ROCKET, current.fireworks(), 64)
        + slotsNeededFor(Items.EXPERIENCE_BOTTLE, current.xp(), 64)
        + slotsNeededFor(foodItem(), current.food(), 64)
        + slotsNeededFor(Items.TOTEM_OF_UNDYING, current.totems(), 1);
    if (requiredSlots > emptySlots) {
        throw new IllegalStateException("补给前预检未通过：背包空位不足，还缺 " + (requiredSlots - emptySlots) + " 格，请先清理背包杂物");
    }
}

int slotsNeededFor(Item item, int need, int maxStack) {
    if (need <= 0) return 0;
    int existingCapacity = 0;
    for (int slot = 0; slot < 36; slot++) {
        if (slot == HellFlightLogic.SUPPLY_SLOT) continue;
        ItemStack stack = mc.player.getInventory().getStack(slot);
        if (stack.isOf(item)) existingCapacity += Math.max(0, maxStack - stack.getCount());
    }
    return HellFlightLogic.additionalSlotsNeeded(need, existingCapacity, maxStack);
}

void finishTransfer() {
    if (!isBoxOpen()) throw new IllegalStateException("补给盒界面已关闭");
    int rows = containerRows();
    ItemStack slot8 = mc.player.getInventory().getStack(HellFlightLogic.SUPPLY_SLOT);
    if (!slot8.isEmpty()) {
        if (!isSupplyItem(slot8.getItem()) || !needsMetExcludingSlot8()) {
            throw new IllegalStateException("快捷栏第 9 格被占用，无法继续补给");
        }
        int empty = firstEmptyContainerSlot(rows * 9);
        if (empty < 0) throw new IllegalStateException("补给盒没有空位放回多余物资");
        queueClick(HellFlightLogic.inventoryScreenSlot(rows, HellFlightLogic.SUPPLY_SLOT), SlotActionType.PICKUP);
        queueClick(empty, SlotActionType.PICKUP);
        afterClicks = () -> {
            mc.player.closeHandledScreen();
            enterSupplyStep(SupplyStep.MINE_BOX);
        };
        return;
    }
    mc.player.closeHandledScreen();
    enterSupplyStep(SupplyStep.MINE_BOX);
}

boolean needsMetExcludingSlot8() {
    HellFlightLogic.Needs left = HellFlightLogic.needs(
        countItemExcludingSlot(Items.FIREWORK_ROCKET, HellFlightLogic.SUPPLY_SLOT),
        countItemExcludingSlot(Items.EXPERIENCE_BOTTLE, HellFlightLogic.SUPPLY_SLOT),
        countItemExcludingSlot(foodItem(), HellFlightLogic.SUPPLY_SLOT),
        countItemExcludingSlot(Items.TOTEM_OF_UNDYING, HellFlightLogic.SUPPLY_SLOT),
        effectiveFireworkStacks(), xpStacks.get(), foodStacks.get(), totemTarget.get()
    );
    return !left.any();
}

void mineSupplyBox() {
    if (!supplyActionStarted) {
        Block block = mc.world.getBlockState(boxPos).getBlock();
        if (!(block instanceof ShulkerBoxBlock)) throw new IllegalStateException("补给盒方块已消失");
        boxPickupBaseline = countShulkers();
        shulkerSlotBaseline.clear();
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = mc.player.getInventory().getStack(slot);
            if (isShulkerStack(stack)) shulkerSlotBaseline.put(slot, stack.getCount());
        }
        pickedBoxSlot = -1;
        selectSlot(1);
        supplyActionStarted = true;
    }
    if (!(mc.world.getBlockState(boxPos).getBlock() instanceof ShulkerBoxBlock)) {
        enterSupplyStep(SupplyStep.PICKUP_BOX);
        return;
    }
    if (mineBlockFixed(boxPos)) {
        enterSupplyStep(SupplyStep.PICKUP_BOX);
        return;
    }
    if (phaseTicks > 200) throw new IllegalStateException("挖掘补给盒超时");
}

void pickupSupplyBox() {
    if (countShulkers() > boxPickupBaseline) {
        pickedBoxSlot = findNewShulkerSlot();
        if (pickedBoxSlot < 0) throw new IllegalStateException("补给盒拾取后未进入背包");
        PathManagers.get().stop();
        enterSupplyStep(SupplyStep.RETURN_BOX);
        return;
    }
    if (phaseTicks > 200) throw new IllegalStateException("补给盒拾取超时");
    if (phaseTicks >= 5) {
        PathManagers.get().pickupItems(stack -> isShulkerStack(stack));
    }
}

void returnSupplyBox() {
    if (!supplyActionStarted) {
        interactBlock(enderPos);
        supplyActionStarted = true;
    }
    if (!isEnderOpen() || clicksQueued) return;
    int inventorySlot = pickedBoxSlot >= 0 ? pickedBoxSlot : findNewShulkerSlot();
    if (inventorySlot < 0) throw new IllegalStateException("没有找到挖回的补给盒");
    int rows = containerRows();
    int playerSlot = HellFlightLogic.inventoryScreenSlot(rows, inventorySlot);
    int sourceSlot = supplyBoxes.get(boxIndex).slot();
    if (!mc.player.currentScreenHandler.getSlot(sourceSlot).getStack().isEmpty()) {
        sourceSlot = firstEmptyContainerSlot(rows * 9);
    }
    if (sourceSlot < 0) throw new IllegalStateException("末影箱没有空位归还补给盒");
    queueClick(playerSlot, SlotActionType.PICKUP);
    queueClick(sourceSlot, SlotActionType.PICKUP);
    afterClicks = () -> {
        boxIndex++;
        if (boxIndex < supplyBoxes.size() && currentNeeds().any()) {
            // 还要拿下一个补给盒时保持末影箱打开；关闭会导致下一 tick 的 WITHDRAW_BOX 判定“界面已关闭”直接失败
            enterSupplyStep(SupplyStep.WITHDRAW_BOX);
        } else {
            mc.player.closeHandledScreen();
            enterSupplyStep(SupplyStep.CLOSE_ENDER);
        }
    };
    clicksQueued = true;
}

void closeAndRepairTick() {
    if (!supplyActionStarted) {
        if (mc.player.currentScreenHandler != mc.player.playerScreenHandler) mc.player.closeHandledScreen();
        supplyActionStarted = true;
    }
    if (!repairStarted) {
        if (!sortInventoryStep()) return;
        if (currentNeeds().any()) throw new IllegalStateException("补给后物资仍不足，请检查末影箱库存或背包空间");
        if (!allHotbarSlotsOk()) throw new IllegalStateException("补给后快捷栏未整理成 8 格固定布局");
        if (!allElytrasNeedRepair()) {
            enterSupplyStep(SupplyStep.MINE_ENDER);
            return;
        }
        repairStarted = true;
        startRepair();
    }
    if (!repairTickInSupply()) return;
    enterSupplyStep(SupplyStep.MINE_ENDER);
}

void startRepair() {
    ItemStack chest = mc.player.getEquippedStack(EquipmentSlot.CHEST);
    if (!chest.isOf(Items.ELYTRA)) throw new IllegalStateException("胸甲位没有鞘翅，无法修复");
    if (!hasEnchantment(chest, Enchantments.MENDING)) {
        throw new IllegalStateException("胸甲位鞘翅缺少经验修补附魔，无法用经验瓶修复");
    }
    repairSpareSlots.clear();
    for (int slot = 0; slot < 36 && repairSpareSlots.size() < HellFlightLogic.SPARE_ELYTRA_COUNT; slot++) {
        ItemStack stack = mc.player.getInventory().getStack(slot);
        if (!stack.isOf(Items.ELYTRA)) continue;
        if (!hasEnchantment(stack, Enchantments.MENDING)) {
            throw new IllegalStateException("备用鞘翅缺少经验修补附魔，无法用经验瓶修复");
        }
        repairSpareSlots.add(slot);
    }
    if (repairSpareSlots.size() < HellFlightLogic.SPARE_ELYTRA_COUNT) {
        throw new IllegalStateException("备用鞘翅不足 2 把，无法修复全部 3 把鞘翅");
    }
    repairCurrentIndex = 0;
    repairWaitTicks = 0;
    repairLastDamage = -1;
    repairThrows = 0;
    repairSwapPending = false;
    repairActive = true;
    info("开始用经验瓶修复全部 3 把鞘翅");
}

/** 3 把鞘翅依次换到胸甲位，用经验瓶修到接近满耐久；返回 true 表示全部修好。 */
boolean repairTickInSupply() {
    if (!repairActive) return true;
    if (repairSwapPending) {
        int slot = repairSpareSlots.get(repairCurrentIndex - 1);
        if (!mc.player.getInventory().getStack(slot).isOf(Items.ELYTRA)) {
            throw new IllegalStateException("备用鞘翅位置发生变化，无法继续修复");
        }
        InvUtils.move().from(slot).toArmor(2);
        repairSwapPending = false;
        repairLastDamage = -1;
        repairWaitTicks = 2;
        return false;
    }
    ItemStack chest = mc.player.getEquippedStack(EquipmentSlot.CHEST);
    if (!chest.isOf(Items.ELYTRA)) throw new IllegalStateException("胸甲位没有鞘翅，无法修复");
    if (HellFlightLogic.elytraRepairDone(chest.getDamage())) {
        repairCurrentIndex++;
        if (repairCurrentIndex >= HellFlightLogic.ELYTRA_COUNT) {
            if (!allElytrasRepaired()) throw new IllegalStateException("仍有鞘翅未修复完成");
            repairActive = false;
            info("3 把鞘翅已全部修复完成");
            return true;
        }
        repairSwapPending = true;
        return false;
    }
    if (repairWaitTicks > 0) {
        repairWaitTicks--;
        return false;
    }
    if (countItem(Items.EXPERIENCE_BOTTLE) <= 0) {
        throw new IllegalStateException("经验瓶不足，无法修复全部 3 把鞘翅");
    }
    int xpSlot = findHotbar(Items.EXPERIENCE_BOTTLE);
    if (xpSlot < 0) {
        FindItemResult found = InvUtils.find(Items.EXPERIENCE_BOTTLE);
        if (!found.found()) throw new IllegalStateException("没有可用经验瓶");
        InvUtils.move().from(found.slot()).toHotbar(6);
        return false;
    }
    int damage = chest.getDamage();
    if (repairLastDamage >= 0 && damage < repairLastDamage) {
        repairLastDamage = damage;
        repairWaitTicks = 3;
        return false;
    }
    selectSlot(xpSlot);
    mc.player.setPitch(90.0f);
    mc.player.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
        mc.player.getYaw(), 90.0f, mc.player.isOnGround(), mc.player.horizontalCollision));
    mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
    repairLastDamage = damage;
    repairWaitTicks = 4;
    repairThrows++;
    if (repairThrows > HellFlightLogic.REPAIR_MAX_THROWS) {
        throw new IllegalStateException("经验瓶修复鞘翅超时");
    }
    return false;
}

void mineEnderChest() {
    if (!supplyActionStarted) {
        Block block = mc.world.getBlockState(enderPos).getBlock();
        if (block != Blocks.ENDER_CHEST) throw new IllegalStateException("末影箱方块已消失");
        enderPickupBaseline = countItem(Items.ENDER_CHEST);
        selectSlot(1);
        supplyActionStarted = true;
    }
    if (!mc.world.getBlockState(enderPos).isOf(Blocks.ENDER_CHEST)) {
        enterSupplyStep(SupplyStep.PICKUP_ENDER);
        return;
    }
    if (mineBlockFixed(enderPos)) {
        enterSupplyStep(SupplyStep.PICKUP_ENDER);
        return;
    }
    if (phaseTicks > 200) throw new IllegalStateException("挖掘末影箱超时");
}

void pickupEnderChest() {
    if (countItem(Items.ENDER_CHEST) > enderPickupBaseline) {
        PathManagers.get().stop();
        enderPos = null;
        enterSupplyStep(SupplyStep.DONE);
        return;
    }
    if (phaseTicks > 200) throw new IllegalStateException("末影箱拾取超时");
    if (phaseTicks >= 5) {
        PathManagers.get().pickupItems(stack -> stack.isOf(Items.ENDER_CHEST));
    }
}

void selectSupplyBoxes() {
    supplyBoxes.clear();
    ScreenHandler handler = mc.player.currentScreenHandler;
    int size = containerRows() * 9;
    List<HellFlightLogic.BoxCounts> candidates = new ArrayList<>(size);
    for (int slot = 0; slot < size; slot++) {
        ItemStack stack = handler.getSlot(slot).getStack();
        if (!(stack.getItem() instanceof BlockItem blockItem) || !(blockItem.getBlock() instanceof ShulkerBoxBlock)) {
            candidates.add(null);
            continue;
        }
        candidates.add(new HellFlightLogic.BoxCounts(
            countInContainer(stack, Items.FIREWORK_ROCKET),
            countInContainer(stack, Items.EXPERIENCE_BOTTLE),
            countInContainer(stack, foodItem()),
            countInContainer(stack, Items.TOTEM_OF_UNDYING)
        ));
    }
    List<Integer> selected = HellFlightLogic.chooseSupplyBoxes(needs, candidates);
    int fireworks = 0;
    int xp = 0;
    int foodCount = 0;
    int totems = 0;
    for (int slot : selected) {
        HellFlightLogic.BoxCounts counts = candidates.get(slot);
        supplyBoxes.add(new BoxSupply(slot, counts.fireworks(), counts.xp(), counts.food(), counts.totems()));
        fireworks += counts.fireworks();
        xp += counts.xp();
        foodCount += counts.food();
        totems += counts.totems();
    }
    if (fireworks < needs.fireworks() || xp < needs.xp() || foodCount < needs.food() || totems < needs.totems()) {
        List<String> missing = new ArrayList<>();
        if (fireworks < needs.fireworks()) missing.add("烟花 " + (needs.fireworks() - fireworks));
        if (xp < needs.xp()) missing.add("经验瓶 " + (needs.xp() - xp));
        if (foodCount < needs.food()) missing.add("食物 " + (needs.food() - foodCount));
        if (totems < needs.totems()) missing.add("图腾 " + (needs.totems() - totems));
        throw new IllegalStateException("末影箱补给盒物资不足，还缺：" + String.join("、", missing));
    }
}

boolean needsMet() {
    return !currentNeeds().any();
}

boolean isSupplyItem(Item item) {
    return item == Items.FIREWORK_ROCKET || item == Items.EXPERIENCE_BOTTLE
        || item == foodItem() || item == Items.TOTEM_OF_UNDYING;
}

int countInContainer(ItemStack box, Item item) {
    ContainerComponent container = box.get(DataComponentTypes.CONTAINER);
    if (container == null) return 0;
    int count = 0;
    for (ItemStack stack : container.iterateNonEmpty()) {
        if (stack.getItem() == item) count += stack.getCount();
    }
    return count;
}

void queueClick(int slot, SlotActionType type) {
    queueClick(slot, 0, type);
}

void queueClick(int slot, int button, SlotActionType type) {
    clickQueue.add(new ClickOp(slot, button, type));
}

/** 每 tick 只处理一次点击，保证界面操作有 1 tick 节奏和动画。 */
void tickClicks() {
    if (clickQueue.isEmpty()) {
        if (afterClicks != null) {
            Runnable action = afterClicks;
            afterClicks = null;
            action.run();
        }
        return;
    }
    ClickOp click = clickQueue.removeFirst();
    mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, click.slot(), click.button(), click.type(), mc.player);
}
}
