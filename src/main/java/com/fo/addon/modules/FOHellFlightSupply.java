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
    if (debug.get()) info("补给状态：" + step.label());
}

void supplyTick() {
    SupplyStep beforeClicks = machine.supplyStep();
    tickClicks();
    if (machine.supplyStep() != beforeClicks) return;
    if (phaseTicks > 600) throw new IllegalStateException("补给步骤超时：" + machine.supplyStep().label());

    switch (machine.supplyStep()) {
        case CENTER -> {
            releaseKeys();
            if (!supplyActionStarted) {
                PathManagers.get().moveToPrecise(mc.player.getBlockPos());
                supplyActionStarted = true;
            }
            double distance = horizontalDistance(mc.player.getEntityPos(), Vec3d.ofCenter(mc.player.getBlockPos()));
            if (distance < 0.35 || phaseTicks >= 40) {
                PathManagers.get().stop();
                enterSupplyStep(SupplyStep.SORT);
            }
        }
        case SORT -> {
            needs = HellFlightLogic.needs(
                countItem(Items.FIREWORK_ROCKET),
                countItem(Items.EXPERIENCE_BOTTLE),
                countItem(foodItem()),
                countItem(Items.TOTEM_OF_UNDYING),
                fireworkStacks.get(), xpStacks.get(), foodStacks.get(), totemTarget.get()
            );
            if (!needs.any()) {
                enterSupplyStep(SupplyStep.DONE);
            } else {
                info("需要补给：烟花 " + needs.fireworks() + "，经验瓶 " + needs.xp() + "，食物 " + needs.food() + "，图腾 " + needs.totems());
                enterSupplyStep(SupplyStep.EXTINGUISH);
            }
        }
        case EXTINGUISH -> {
            BlockPos fire = findNearbyFire();
            if (fire != null && phaseTicks % 2 == 0) attackBlock(fire);
            if (fire == null && phaseTicks >= 2) enterSupplyStep(SupplyStep.FIND_ENDER_SPOT);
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
            if (!placementClicked && tick - supplyActionTick >= 3) {
                placeBlockAt(enderPos);
                placementClicked = true;
                supplyActionTick = tick;
            }
            if (placementClicked && tick - supplyActionTick >= 5 && mc.world.getBlockState(enderPos).isOf(Blocks.ENDER_CHEST)) {
                enterSupplyStep(SupplyStep.OPEN_ENDER);
            } else if (phaseTicks > 40) throw new IllegalStateException("末影箱放置失败");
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
        case PLACE_BOX -> {
            if (!placementPrepared) {
                prepareItemAt(boxPos, boxInventorySlot);
                placementPrepared = true;
            }
            if (!placementClicked && tick - supplyActionTick >= 3) {
                placeBlockAt(boxPos);
                placementClicked = true;
                supplyActionTick = tick;
            }
            if (placementClicked && tick - supplyActionTick >= 5 && mc.world.getBlockState(boxPos).getBlock() instanceof ShulkerBoxBlock) {
                enterSupplyStep(SupplyStep.OPEN_BOX);
            } else if (phaseTicks > 40) throw new IllegalStateException("补给盒放置失败");
        }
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
        case CLOSE_ENDER -> {
            mc.player.closeHandledScreen();
            enterSupplyStep(SupplyStep.MINE_ENDER);
        }
        case MINE_ENDER -> mineEnderChest();
        case PICKUP_ENDER -> pickupEnderChest();
        case DONE -> machine.supplyDone();
    }
}

void withdrawBox() {
    if (!isEnderOpen()) throw new IllegalStateException("末影箱界面已关闭");
    BoxSupply supply = supplyBoxes.get(boxIndex);
    if (!supplyActionStarted) {
        boxInventorySlot = findBoxHotbarSlot();
        if (boxInventorySlot < 0) throw new IllegalStateException("没有快捷栏空位取出补给盒");
        int rows = containerRows();
        int sourceSlot = supply.slot();
        int targetSlot = HellFlightLogic.hotbarScreenSlot(rows, boxInventorySlot);
        queueClick(sourceSlot, SlotActionType.PICKUP);
        queueClick(targetSlot, SlotActionType.PICKUP);
        queueClick(sourceSlot, SlotActionType.PICKUP);
        afterClicks = () -> {
            mc.player.closeHandledScreen();
            if (!mc.player.getInventory().getStack(boxInventorySlot).isEmpty()
                && mc.player.getInventory().getStack(boxInventorySlot).getItem() instanceof BlockItem blockItem
                && blockItem.getBlock() instanceof ShulkerBoxBlock) {
                boxPos = findPlaceSpot(enderPos);
                if (boxPos == null) throw new IllegalStateException("附近没有补给盒放置位置");
                enterSupplyStep(SupplyStep.PLACE_BOX);
            } else {
                throw new IllegalStateException("补给盒取出失败");
            }
        };
        supplyActionStarted = true;
    }
}

void transferSupplies() {
    if (!isBoxOpen()) throw new IllegalStateException("补给盒界面已关闭");
    if (!supplyActionStarted) {
        ScreenHandler handler = mc.player.currentScreenHandler;
        int rows = containerRows();
        for (int slot = 0; slot < rows * 9; slot++) {
            ItemStack stack = handler.getSlot(slot).getStack();
            if (isSupplyItem(stack.getItem())) queueClick(slot, SlotActionType.QUICK_MOVE);
        }
        afterClicks = () -> {
            mc.player.closeHandledScreen();
            if (!needsMet()) throw new IllegalStateException("背包空间不足或补给转移失败");
            enterSupplyStep(SupplyStep.MINE_BOX);
        };
        supplyActionStarted = true;
    }
}

void mineSupplyBox() {
    if (!supplyActionStarted) {
        Block block = mc.world.getBlockState(boxPos).getBlock();
        if (!(block instanceof ShulkerBoxBlock)) throw new IllegalStateException("补给盒方块已消失");
        boxPickupBaseline = countShulkers();
        shulkerSlotBaseline.clear();
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = mc.player.getInventory().getStack(slot);
            if (stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock) {
                shulkerSlotBaseline.put(slot, stack.getCount());
            }
        }
        pickedBoxSlot = -1;
        PathManagers.get().mine(block);
        supplyActionStarted = true;
    }
    if (mc.world.getBlockState(boxPos).isAir()) {
        PathManagers.get().stop();
        enterSupplyStep(SupplyStep.PICKUP_BOX);
    } else if (phaseTicks > 100) {
        throw new IllegalStateException("挖掘补给盒超时");
    }
}

void pickupSupplyBox() {
    if (phaseTicks > 30) throw new IllegalStateException("补给盒拾取超时");
    if (!supplyActionStarted) {
        Box search = new Box(boxPos).expand(3);
        ItemEntity item = mc.world.getEntitiesByClass(ItemEntity.class, search, entity -> isShulkerStack(entity.getStack()))
            .stream().min(java.util.Comparator.comparingDouble(entity -> entity.squaredDistanceTo(Vec3d.ofCenter(boxPos)))).orElse(null);
        if (item == null) return;
        PathManagers.get().moveTo(item.getBlockPos(), false);
        supplyActionStarted = true;
    }
    if (countShulkers() > boxPickupBaseline) {
        pickedBoxSlot = findNewShulkerSlot();
        if (pickedBoxSlot < 0) throw new IllegalStateException("补给盒拾取后未进入背包");
        PathManagers.get().stop();
        enterSupplyStep(SupplyStep.RETURN_BOX);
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
    queueClick(playerSlot, SlotActionType.PICKUP);
    afterClicks = () -> {
        mc.player.closeHandledScreen();
        boxIndex++;
        if (boxIndex < supplyBoxes.size() && !needsMet()) {
            enterSupplyStep(SupplyStep.WITHDRAW_BOX);
        } else {
            enterSupplyStep(SupplyStep.CLOSE_ENDER);
        }
    };
    clicksQueued = true;
}

void mineEnderChest() {
    if (!supplyActionStarted) {
        Block block = mc.world.getBlockState(enderPos).getBlock();
        if (block != Blocks.ENDER_CHEST) throw new IllegalStateException("末影箱方块已消失");
        enderPickupBaseline = countItem(Items.ENDER_CHEST);
        PathManagers.get().mine(block);
        supplyActionStarted = true;
    }
    if (mc.world.getBlockState(enderPos).isAir()) {
        PathManagers.get().stop();
        enterSupplyStep(SupplyStep.PICKUP_ENDER);
    } else if (phaseTicks > 100) {
        throw new IllegalStateException("挖掘末影箱超时");
    }
}

void pickupEnderChest() {
    if (phaseTicks > 30) throw new IllegalStateException("末影箱拾取超时");
    if (!supplyActionStarted) {
        Box search = new Box(enderPos).expand(3);
        ItemEntity item = mc.world.getEntitiesByClass(ItemEntity.class, search, entity -> entity.getStack().isOf(Items.ENDER_CHEST))
            .stream().min(java.util.Comparator.comparingDouble(entity -> entity.squaredDistanceTo(Vec3d.ofCenter(enderPos)))).orElse(null);
        if (item == null) return;
        PathManagers.get().moveTo(item.getBlockPos(), false);
        supplyActionStarted = true;
    }
    if (countItem(Items.ENDER_CHEST) > enderPickupBaseline) {
        PathManagers.get().stop();
        enderPos = null;
        enterSupplyStep(SupplyStep.DONE);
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
        throw new IllegalStateException("末影箱中的补给物品不足");
    }
}

boolean needsMet() {
    return countItem(Items.FIREWORK_ROCKET) >= fireworkStacks.get() * 64
        && countItem(Items.EXPERIENCE_BOTTLE) >= xpStacks.get() * 64
        && countItem(foodItem()) >= foodStacks.get() * 64
        && countItem(Items.TOTEM_OF_UNDYING) >= totemTarget.get();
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
    clickQueue.add(new ClickOp(slot, type));
}

void tickClicks() {
    if (clickQueue.isEmpty()) {
        if (afterClicks != null) {
            Runnable action = afterClicks;
            afterClicks = null;
            action.run();
        }
        return;
    }
    if (phaseTicks % 2 != 0) return;
    ClickOp click = clickQueue.removeFirst();
    mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, click.slot(), 0, click.type(), mc.player);
}
}
