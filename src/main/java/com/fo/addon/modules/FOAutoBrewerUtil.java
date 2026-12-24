package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.BrewPotionChain;
import com.fo.addon.utils.BrewPotionChain.Batch;
import com.fo.addon.utils.BrewPotionChain.Family;
import com.fo.addon.utils.BrewPotionChain.Variant;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.KeybindSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.BrewingStandScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public abstract class FOAutoBrewerUtil extends FOAutoBrewerConfig {
    protected FOAutoBrewerUtil(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ---------- 批次辅助 ----------

boolean splash() {
    return splashMode.get();
}

/** 当前批次要走的全部步骤材料（喷溅款最后多一步火药）。 */
List<Item> brewSteps() {
    return BrewPotionChain.steps(batch(), splash());
}

/** 当前阶段对应的材料；越界返回 null。 */
Item stepIngredient(int step) {
    List<Item> steps = brewSteps();
    return step >= 0 && step < steps.size() ? steps.get(step) : null;
}

/** 每个 tick 槽位操作上限：频率固定 Max（不可调、设置页隐藏），本 tick 能拿多少拿多少。 */
int actionLimit() {
    // 频率固定 Max（不可调、设置页隐藏）：每个 tick 能操作多少就操作多少
    return Integer.MAX_VALUE;
}

int countTarget(Item item) {
    return item == null ? countPlayer(BrewPotionChain::isWaterBottle) : countPlayerItem(item);
}

/** 找出前 max 个满足条件的玩家背包槽位（同一 tick 批量操作时避免重复点同一格）。 */
List<Integer> findPlayerIndices(Predicate<ItemStack> filter, int max) {
    List<Integer> result = new ArrayList<>();
    for (int i = 0; i < 36 && result.size() < max; i++) {
        ItemStack stack = mc.player.getInventory().getStack(i);
        if (!stack.isEmpty() && filter.test(stack)) result.add(i);
    }
    return result;
}

boolean isTargetPotion(ItemStack stack) {
    Batch b = batch();
    return BrewPotionChain.isTargetPotion(stack, b.family(), b.variant(), splash());
}

boolean isProducedPotion(ItemStack stack) {
    return isTargetPotion(stack);
}

// ---------- 手长判定 ----------

void warnReach(BlockPos pos, String what) {
    if (!reachWarned) {
        reachWarned = true;
    }
    if (++reachWarnTicks > 20 * 15) {
        fail("%s 一直不在手长范围内", what);
    }
}

boolean reachable(BlockPos pos) {
    if (mc.player == null || pos == null) return false;
    // 用「眼睛到方块包围盒最近点」的距离判定，阈值取 min(模块 4.5, 服务端同步来的实际交互距离)，
    // 再留 0.05 格余量：客户端放宽会出现「以为够得着、实际服务端拒绝交互」→ 容器永远打不开。
    double range = Math.min(REACH, BlockClicker.interactionRange());
    double r = Math.max(1.0, range - 0.05);
    Vec3d eye = mc.player.getEyePos();
    double dx = Math.max(Math.max(pos.getX() - eye.x, 0.0), eye.x - (pos.getX() + 1.0));
    double dy = Math.max(Math.max(pos.getY() - eye.y, 0.0), eye.y - (pos.getY() + 1.0));
    double dz = Math.max(Math.max(pos.getZ() - eye.z, 0.0), eye.z - (pos.getZ() + 1.0));
    return dx * dx + dy * dy + dz * dz <= r * r;
}

// ---------- 交互与点击 ----------

/**
 * 打开容器界面。
 *
 * <p>⚠️ 旧实现用 {@code Direction.getFacing(中心 - 眼睛)} 选面，选出来的是<b>背向玩家</b>的那面
 * （站在方块旁边时就是底面/命中点在地板里的那面），服务器/反作弊会判定无效交互 → 界面打不开。
 * 现在交给 {@link BlockClicker#clickBlockForContainer}：优先朝向玩家的水平面、避开被相邻方块挡住的面，
 * 重试时自动换下一个面（底面永不使用）。
 */
void openBlock(BlockPos pos) {
    if (mc.player == null || pos == null) return;
    BlockClicker.clickBlockForContainer(pos, openRetries, Hand.MAIN_HAND);
}

/** 兼容旧调用点：动作间隔固定 0（不可调、设置页隐藏），每 tick 都能操作。 */
void acted() {
}

ScreenHandler handler() {
    return mc.player == null ? null : mc.player.currentScreenHandler;
}

BrewingStandScreenHandler brewingHandler() {
    ScreenHandler handler = handler();
    return handler instanceof BrewingStandScreenHandler stand ? stand : null;
}

boolean isContainerOpen() {
    if (mc.player == null || mc.currentScreen == null) return false;
    if (!(mc.currentScreen instanceof HandledScreen<?>)) return false;
    ScreenHandler handler = handler();
    return handler != null && handler != mc.player.playerScreenHandler;
}

boolean isStorageOpen() {
    if (!isContainerOpen()) return false;
    return !(handler() instanceof BrewingStandScreenHandler);
}

boolean stateExpectsGui() {
    return switch (state) {
        case SUPPLY_OPEN, SUPPLY_TAKE, STAND_OPEN, STAND_STEP, DEPOSIT_OPEN, DEPOSIT_STEP,
             CLEAN_OPEN, CLEAN_STEP, JUNK_OPEN, JUNK_STEP -> true;
        default -> false;
    };
}

void closeScreen() {
    if (mc.player != null && mc.currentScreen != null) {
        mc.player.closeHandledScreen();
        closeWait = 3;
    }
}

void click(int slotId, int button, SlotActionType type) {
    ScreenHandler handler = handler();
    if (handler == null || mc.interactionManager == null || mc.player == null) return;
    mc.interactionManager.clickSlot(handler.syncId, slotId, button, type, mc.player);
}

void quickMove(int slotId) {
    click(slotId, 0, SlotActionType.QUICK_MOVE);
}

int playerSlotId(ScreenHandler handler, int playerIndex) {
    if (handler == null) return -1;
    int start = handler.slots.size() - 36;
    if (start < 0) return -1;
    return playerIndex < 9 ? start + 27 + playerIndex : start + playerIndex - 9;
}

void placeFromInventory(int playerIndex, int targetSlot, int count) {
    ScreenHandler handler = handler();
    if (handler == null) return;
    int from = playerSlotId(handler, playerIndex);
    if (from < 0) return;
    click(from, 0, SlotActionType.PICKUP);
    for (int i = 0; i < count; i++) {
        click(targetSlot, 1, SlotActionType.PICKUP);
    }
    click(from, 0, SlotActionType.PICKUP);
}

// ---------- 背包 ----------

int countPlayer(Predicate<ItemStack> filter) {
    int count = 0;
    for (int i = 0; i < 36; i++) {
        ItemStack stack = mc.player.getInventory().getStack(i);
        if (!stack.isEmpty() && filter.test(stack)) count += stack.getCount();
    }
    return count;
}

int countPlayerItem(Item item) {
    return countPlayer(stack -> stack.isOf(item));
}

/** 背包（0~35）里空格数量。 */
int freeSlots() {
    int empty = 0;
    for (int i = 0; i < 36; i++) {
        if (mc.player.getInventory().getStack(i).isEmpty()) empty++;
    }
    return empty;
}

int findPlayerIndex(Predicate<ItemStack> filter) {
    for (int i = 0; i < 36; i++) {
        ItemStack stack = mc.player.getInventory().getStack(i);
        if (!stack.isEmpty() && filter.test(stack)) return i;
    }
    return -1;
}
    abstract Batch batch();
    abstract void fail(String message, Object... args);
}
