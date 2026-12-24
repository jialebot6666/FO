package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.PeerMessageLogic;
import com.fo.addon.utils.StashMoveLogic;
import com.fo.addon.utils.StashMoveLogic.BoxSide;
import com.fo.addon.utils.StashChestSpotLogic;
import com.fo.addon.utils.StashPearlLogic;
import com.fo.addon.utils.StashStats;
import com.fo.addon.utils.FoSectionSetting;
import com.fo.addon.utils.StashStatsSetting;
import com.fo.addon.utils.StringMapSetting;
import com.fo.addon.utils.TeleportFloodDetector;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.entity.player.SendMovementPacketsEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BlockPosSetting;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringListSetting;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.AbstractSignBlock;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.registry.Registries;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

public abstract class StashMoverInteract extends StashMoverMsg {
    protected StashMoverInteract(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/**
 * 当前打开的容器（V6.7p3：同时支持箱子类与<b>放下的潜影盒</b>）。
 *
 * <p>放下的潜影盒界面是 {@link ShulkerBoxScreenHandler}，旧实现只认
 * {@link GenericContainerScreenHandler}，导致「珍珠箱 = 潜影盒」时永远判定“没打开箱子”、
 * 补货逻辑一直不执行。这里统一返回容器 handler，拿不到返回 null。
 */
ScreenHandler containerHandler() {
    if (mc.player == null) return null;
    ScreenHandler handler = mc.player.currentScreenHandler;
    if (handler == null || handler == mc.player.playerScreenHandler) return null;
    if (StashMoveLogic.isSupportedContainer(handler instanceof GenericContainerScreenHandler,
        handler instanceof ShulkerBoxScreenHandler)) return handler;
    return null;
}

boolean containerOpen() {
    return containerHandler() != null;
}

void closeScreen() {
    if (mc.player != null && mc.currentScreen != null) mc.player.closeHandledScreen();
}

/** 光标上是否没有东西（V6.7p12：关界面前必须为空）。 */
boolean cursorEmpty() {
    if (mc.player == null) return true;
    ScreenHandler h = mc.player.currentScreenHandler;
    return h == null || h.getCursorStack().isEmpty();
}

/** 光标上拿着几颗珍珠。 */
int cursorPearlCount() {
    if (mc.player == null) return 0;
    ScreenHandler h = mc.player.currentScreenHandler;
    if (h == null) return 0;
    ItemStack st = h.getCursorStack();
    return st.isOf(Items.ENDER_PEARL) ? st.getCount() : 0;
}

/** 余量该放回哪个槽位：优先原槽，其次任意空容器槽，都没有返回 -1。 */
int putbackSlot() {
    ScreenHandler h = containerHandler();
    if (h == null) return -1;
    if (restockChestSlot >= 0 && restockChestSlot < h.slots.size()) {
        ItemStack st = h.getSlot(restockChestSlot).getStack();
        if (st.isEmpty() || st.isOf(Items.ENDER_PEARL)) return restockChestSlot;
    }
    int size = h.slots.size();
    for (int i = 0; i < size - 36; i++) {
        if (h.getSlot(i).getStack().isEmpty()) return i;
    }
    return -1;
}

void clickSlot(int slot, SlotActionType type) {
    clickSlot(slot, type, 0);
}

void clickSlot(int slot, SlotActionType type, int button) {
    ScreenHandler handler = containerHandler();
    if (handler == null) return;
    mc.interactionManager.clickSlot(handler.syncId, slot, button, type, mc.player);
}

/**
 * 容器区（非玩家背包）拿物品：拿一摞算 {@code TAKEN}。
 *
 * <p>V6.7p21：返回值从 boolean 改成三态 —— 「箱空」与「箱里有东西但全被过滤」必须分开，
 * 否则「只拿潜影盒」会把普通物资箱当空箱拉黑（见 {@link StashMoveLogic#takeOutcome}）。
 */
StashMoveLogic.TakeOutcome takeFromContainer() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return StashMoveLogic.TakeOutcome.EMPTY;
    // V6.7p34：1 tick 瞬时存取 —— 容器里所有符合条件的物品一次点完
    if (oneTickTransfer.get()) return takeAllInOneTick();
    int size = handler.slots.size();
    boolean anyItem = false;
    for (int i = 0; i < size - 36; i++) {
        ItemStack stack = handler.getSlot(i).getStack();
        if (stack.isEmpty()) continue;
        anyItem = true;
        if (onlyShulker.get() && !StashPearlLogic.isShulkerBoxId(Registries.ITEM.getId(stack.getItem()).toString())) continue;
        clickSlot(i, SlotActionType.QUICK_MOVE);
        if (StashPearlLogic.isShulkerBoxId(Registries.ITEM.getId(stack.getItem()).toString())) {
            StashStats.get().addShulkers(stack.getCount());
        }
        cooldown = Math.max(1, clickDelay.get());
        progress();
        return StashMoveLogic.takeOutcome(anyItem, true);
    }
    return StashMoveLogic.takeOutcome(anyItem, false);
}

boolean inventoryFull() {
    var inv = mc.player.getInventory();
    for (int i = 0; i < 36; i++) {
        if (inv.getStack(i).isEmpty()) return false;
    }
    return true;
}

boolean inventoryEmpty() {
    var inv = mc.player.getInventory();
    for (int i = 0; i < 36; i++) {
        if (!inv.getStack(i).isEmpty()) return false;
    }
    return true;
}

boolean containerIsFull() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return false;
    int size = handler.slots.size();
    for (int i = 0; i < size - 36; i++) {
        if (handler.getSlot(i).getStack().isEmpty()) return false;
    }
    return true;
}

boolean containerEmpty() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return false;
    int size = handler.slots.size();
    for (int i = 0; i < size - 36; i++) {
        if (!handler.getSlot(i).getStack().isEmpty()) return false;
    }
    return true;
}

// ==================== 1 tick 瞬时存取（V6.7p34，测试开关） ====================

/**
 * 1 tick 全量取货：把容器里所有（符合「只拿潜影盒」过滤的）物品一次点完。
 * 三态口径与 {@link #takeFromContainer} 一致。
 *
 * <p>按索引单遍、每格最多点一次：1.17+ 容器点击没有客户端预测，本 tick 内槽位内容不变，
 * 不会「同一格点两次搬回去」；服务端确认晚到时最多多几个空点击（无副作用），所以批量后
 * 冷却压到 2 tick 等确认，而不是沿用 clickDelay。
 */
StashMoveLogic.TakeOutcome takeAllInOneTick() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return StashMoveLogic.TakeOutcome.EMPTY;
    int size = handler.slots.size();
    boolean anyItem = false;
    boolean clicked = false;
    for (int i = 0; i < size - 36; i++) {
        ItemStack stack = handler.getSlot(i).getStack();
        if (stack.isEmpty()) continue;
        anyItem = true;
        String itemId = Registries.ITEM.getId(stack.getItem()).toString();
        if (onlyShulker.get() && !StashPearlLogic.isShulkerBoxId(itemId)) continue;
        if (StashPearlLogic.isShulkerBoxId(itemId)) {
            StashStats.get().addShulkers(stack.getCount());
        }
        clickSlot(i, SlotActionType.QUICK_MOVE);
        clicked = true;
    }
    if (clicked) {
        cooldown = 2;
        progress();
    }
    return StashMoveLogic.takeOutcome(anyItem, clicked);
}

/**
 * 1 tick 全量存货：把背包里所有可卸物品（珍珠/只拿潜影盒的非潜影盒排除）一次点完。
 * @return 是否点过（点了就视为本趟卸了东西，统计口径与单格版一致）
 */
boolean unloadAllInOneTick() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return false;
    int size = handler.slots.size();
    boolean clicked = false;
    for (int i = size - 36; i < size; i++) {
        if (!isUnloadCandidate(handler.getSlot(i).getStack())) continue;
        clickSlot(i, SlotActionType.QUICK_MOVE);
        clicked = true;
    }
    if (clicked) {
        unloadedSomething = true;
        cooldown = 2;
        progress();
    }
    return clicked;
}

/** 1 tick 全量存末影箱：背包里所有可存物品（珍珠除外）一次点完。@return 是否点过。 */
boolean depositAllInOneTick() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return false;
    int size = handler.slots.size();
    boolean clicked = false;
    for (int i = size - 36; i < size; i++) {
        ItemStack stack = handler.getSlot(i).getStack();
        if (stack.isEmpty()) continue;
        if (!StashMoveLogic.shouldStoreInEnder(Registries.ITEM.getId(stack.getItem()).toString())) continue;
        clickSlot(i, SlotActionType.QUICK_MOVE);
        clicked = true;
    }
    return clicked;
}

/** 1 tick 全量取末影箱：容器里所有非空槽位一次点完。@return 是否点过。 */
boolean withdrawAllInOneTick() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return false;
    int size = handler.slots.size();
    boolean clicked = false;
    for (int i = 0; i < size - 36; i++) {
        if (handler.getSlot(i).getStack().isEmpty()) continue;
        clickSlot(i, SlotActionType.QUICK_MOVE);
        clicked = true;
    }
    return clicked;
}

int findInventorySlotToUnload() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return -1;
    int size = handler.slots.size();
    for (int i = size - 36; i < size; i++) {
        ItemStack stack = handler.getSlot(i).getStack();
        if (isUnloadCandidate(stack)) return i;
    }
    return -1;
}

/** 背包里是否还有“可以存进存储箱”的东西（珍珠、只拿潜影盒时的非潜影盒都排除）。 */
boolean hasItemsToUnload() {
    var inv = mc.player.getInventory();
    for (int i = 0; i < 36; i++) {
        if (isUnloadCandidate(inv.getStack(i))) return true;
    }
    return false;
}

/**
 * 卸货过滤（V6.7p1 修复）：
 * ① 末影珍珠任何时候都不入库（三号模式的回程票 / 双号还珍珠失败时的保命珍珠）；
 * ② 开了「只拿潜影盒」时只存潜影盒，非潜影盒留在背包。
 */
boolean isUnloadCandidate(ItemStack stack) {
    if (stack == null || stack.isEmpty()) return false;
    String id = Registries.ITEM.getId(stack.getItem()).toString();
    return StashMoveLogic.shouldUnload(id, onlyShulker.get());
}

int findPearlSlotInContainer() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return -1;
    int size = handler.slots.size();
    for (int i = 0; i < size - 36; i++) {
        if (handler.getSlot(i).getStack().isOf(Items.ENDER_PEARL)) return i;
    }
    return -1;
}

int findPearlSlotInInventory() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return -1;
    int size = handler.slots.size();
    for (int i = size - 36; i < size; i++) {
        if (handler.getSlot(i).getStack().isOf(Items.ENDER_PEARL)) return i;
    }
    return -1;
}

int findEmptyInventorySlot() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return -1;
    int size = handler.slots.size();
    for (int i = size - 36; i < size; i++) {
        if (handler.getSlot(i).getStack().isEmpty()) return i;
    }
    return -1;
}

int countPearls() {
    var inv = mc.player.getInventory();
    int n = 0;
    for (int i = 0; i < 36; i++) {
        ItemStack s = inv.getStack(i);
        if (s.isOf(Items.ENDER_PEARL)) n += s.getCount();
    }
    return n;
}

/** 主背包（9~35 格）里第一处珍珠的背包下标，没有返回 -1。 */
int findPearlIndexMainInventory() {
    var inv = mc.player.getInventory();
    for (int i = 9; i < 36; i++) {
        if (inv.getStack(i).isOf(Items.ENDER_PEARL)) return i;
    }
    return -1;
}

int findPearlHotbarSlot() {
    var inv = mc.player.getInventory();
    for (int i = 0; i < 9; i++) {
        if (inv.getStack(i).isOf(Items.ENDER_PEARL)) return i;
    }
    return -1;
}
}
