package com.fo.addon.modules;

import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.Debug;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoodType;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.NearestBoxLogic;
import com.fo.addon.utils.NukerMoveLogic;
import com.fo.addon.utils.NukerSphericalLogic;
import com.fo.addon.utils.OpenBoxRetryLogic;
import com.fo.addon.utils.StandSpotLogic;
import com.fo.addon.utils.StoreOpenLogic;
import com.fo.addon.utils.StoreSlotLogic;
import com.fo.addon.utils.SupplyFingerprintLogic;
import meteordevelopment.meteorclient.events.entity.player.BlockBreakingCooldownEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.pathing.BaritoneUtils;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.*;

public abstract class AutoMineSandSupply extends AutoMineSandUtil {
    protected AutoMineSandSupply(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void goToSupply(String reason) {
    BlockPos supply = supplyBoxPos != null ? supplyBoxPos : findNamedShulker(supplyBoxName.get());
    if (supply == null) {
        error("未找到命名含\"" + supplyBoxName.get() + "\"的补给盒！");
        state = State.MINING;
        return;
    }
    info("前往补给盒: " + reason);
    PathManagers.get().stop();
    state = State.GOING_SUPPLY;
    // V4.16: 优先走到盒子旁的站立点（带 Y），Y 轴不再被忽略——
    // 旧 GoalXZ(ignoreY) 只给 xz，盒子在沙丘顶/坑里时 3D 到达判定永远不满足、开盒也够不到。
    // 找不到站立点（如盒子浮空）才退化为 GoalXZ。
    supplyGoal = findStandSpot(supply);
    supplyGoalIgnoreY = supplyGoal == null;
    PathManagers.get().moveTo(supplyGoal != null ? supplyGoal : supply, supplyGoalIgnoreY);
}

void tickGoingSupply() {
    BlockPos supply = supplyBoxPos != null ? supplyBoxPos : findNamedShulker(supplyBoxName.get());
    if (supply == null) { state = State.MINING; return; }
    // V4.19: 到达判定 = 玩家中心在站立点格 1 格内（紧贴盒子旁），不再用"盒子 3 格"——
    // 3 格判定让玩家停在盒子 2-3 格处够不到开盒，陷入抬头重试循环。
    if (supplyGoal == null || mc.player.getBlockPos().getSquaredDistance(supplyGoal) > 6 * 6) {
        // 站立点失效（到达过/被破坏/离太远）时重新计算，保证目标始终带 Y
        supplyGoal = findStandSpot(supply);
        supplyGoalIgnoreY = supplyGoal == null;
    }
    boolean atStand = supplyGoal != null
        ? mc.player.squaredDistanceTo(
            supplyGoal.getX() + 0.5, supplyGoal.getY() + 0.5, supplyGoal.getZ() + 0.5) <= 1.0
        : mc.player.getBlockPos().isWithinDistance(supply, 3); // 盒子浮空无站立点，退化3格判定
    if (atStand) {
        PathManagers.get().stop();
        state = State.OPEN_SUPPLY;
        waitingShulkerOpen = true;
        shulkerWaitTimer = 0;
        storeTickCounter = 0;   // V4.14: 每次开盒重置同步计数
        openRetryCount = 0;
        openShulker(supply);
    } else if (!PathManagers.get().isPathing()) {
        // 没在寻路才重新指路（被攻击打断后自动续上）；V4.19: 精确寻路到站立点格内
        if (supplyGoal != null) {
            PathManagers.get().moveToPrecise(supplyGoal);
        } else {
            PathManagers.get().moveTo(supply, true);
        }
    }
}

void tickOpenSupply() {
    // V4.14: 对齐 miku handleGettingTools——开盒超时原地重试，不回 MINING
    //（回 MINING 会因补给条件未满足立刻再触发 goToSupply→重新指路→转头，形成自转死循环）。
    // V4.19: 补给盒打不开连续 5 次（failLimit=5）直接报错停模块——
    // 旧 failLimit=1000000 意味着永远循环"转头→等→转头"，打不开就不停。
    boolean screenOpen = mc.currentScreen instanceof ShulkerBoxScreen;
    if (screenOpen) storeTickCounter++; else shulkerWaitTimer++;
    switch (StoreOpenLogic.decide(screenOpen, storeTickCounter, 3,
            waitingShulkerOpen, shulkerWaitTimer, 40, openRetryCount, 5)) {
        case SYNC_WAIT, WAIT_OPEN -> { }
        case PROCEED -> { openRetryCount = 0; doSupply(); }
        case RETRY_OPEN -> {
            openRetryCount++;
            shulkerWaitTimer = 0;
            waitingShulkerOpen = true;
            BlockPos supply = supplyBoxPos != null ? supplyBoxPos : findNamedShulker(supplyBoxName.get());
            if (supply != null) openShulker(supply);
        }
        case GIVE_UP -> {
            // V4.19: 连续 5 次打不开，报错停模块（不再无限循环重试）
            waitingShulkerOpen = false;
            closeScreen();
            error("补给盒连续 5 次打不开，模块停止（请检查补给盒位置/是否被方块盖住）");
            toggle();
        }
    }
}

void doSupply() {
    ScreenHandler handler = mc.player.currentScreenHandler;
    // 等上次点击的槽位同步完（等槽变空 = 物品移动完成）
    if (supplyStuckSlot >= 0) {
        // V4.26: 回写等待超时保护（60 tick ≈ 3 秒）——异常时不再无限等待卡死
        if (++supplyWaitTick > 60) {
            error("补给物品移动超时，模块停止");
            closeScreen();
            toggle();
            return;
        }
        int checkSlot = supplyStuckSlot;
        ItemStack s = handler.getSlot(checkSlot).getStack();
        if (supplyJob == SupplyJob.SHOVEL) {
            // === V4.29: 先放旧铲回盒(1) → 拿新铲(2) → 关盒完成（切主手交给 A=tickMining 自动切手） ===
            if (supplyPhase == 1 || supplyPhase == 2) {
                // 等上次移动的槽变空（phase1=旧铲槽放回盒；phase2=盒槽新铲拿进背包）
                if (!s.isEmpty()) return;
                supplyStuckSlot = -1;
                supplyWaitTick = 0;
                if (supplyPhase == 1) {
                    // 旧铲已放回盒 → 拿新铲
                    supplyPhase = 2;
                    int newSlot = findShulkerItem(handler, SHOVELS, shovelMinDurability.get());
                    if (newSlot == -1) {
                        error("补给盒里没有够耐久的铲子了，模块停止");
                        closeScreen();
                        toggle();
                        return;
                    }
                    quickMove(newSlot);
                    supplyStuckSlot = newSlot;
                    supplyWaitTick = 0;
                    return;
                }
                // 新铲已拿进背包 → 关盒完成（回 MINING 后 A 逻辑自动把新铲切到主手）
                supplyPhase = 0;
                supplyJob = SupplyJob.NONE;
                closeScreen();
                state = State.MINING;
                return;
            }
        }
        if (!s.isEmpty()) return;
        supplyStuckSlot = -1;
        supplyWaitTick = 0;
        if (supplyJob == SupplyJob.FOOD) {
            // 拿完一组食物 → 关盒（不重入找食物槽——盒槽已被拿空，重找会误报"没有食物"）
            supplyPhase = 0;
            supplyJob = SupplyJob.NONE;
            closeScreen();
            state = State.MINING;
            return;
        }
        // TOTEM：回写后重入下方分支，拿满 target 自动关盒
    }
    // V4.23: 一次补给流程只做一件事（tickMining 触发时锁定的 supplyJob），补完关盒回挖矿
    switch (supplyJob) {
        case SHOVEL -> {
            // V4.29: 先放旧铲回盒 → 再拿新铲 → 关盒（V4.26 切主手已删，切手由 A=tickMining 自动切手负责）
            int oldShovel = findWornOutShovelInPlayer(handler);
            if (oldShovel != -1) {
                // 盒子没空位时旧铲放不回去 → 明确报错停（防放不进去卡住，用户要求此提醒）
                if (!hasEmptyShulkerSlot(handler)) {
                    error("补给盒没位置了，补给铲子失败，模块停止");
                    closeScreen();
                    toggle();
                    return;
                }
                quickMove(oldShovel);
                supplyStuckSlot = oldShovel;
                supplyPhase = 1;
                supplyWaitTick = 0;
            } else {
                // 背包没有旧铲 → 直接拿新铲
                supplyPhase = 2;
                int newSlot = findShulkerItem(handler, SHOVELS, shovelMinDurability.get());
                if (newSlot == -1) {
                    error("补给盒里没有够耐久的铲子了，模块停止");
                    closeScreen();
                    toggle();
                    return;
                }
                quickMove(newSlot);
                supplyStuckSlot = newSlot;
                supplyWaitTick = 0;
            }
        }
        case FOOD -> {
            // 锁死一组：背包所选食物为 0 触发，shift 整组 64 恰好一组，无叠加超量
            Item food = foodItem();
            int slot = findShulkerItemExact(handler, food);
            if (slot == -1) {
                error("补给盒里没有所选食物（" + foodType.get().label + "）了，模块停止（请给补给盒补货）");
                closeScreen();
                toggle();
                return;
            }
            quickMove(slot);
            supplyStuckSlot = slot;
        }
        case TOTEM -> {
            // 图腾不可堆叠，逐个拿；拿满 target 后关盒
            if (totemCount() >= totemTarget.get()) {
                supplyPhase = 0;
                supplyJob = SupplyJob.NONE;
                closeScreen();
                state = State.MINING;
                return;
            }
            int slot = findShulkerItemExact(handler, Items.TOTEM_OF_UNDYING);
            if (slot == -1) {
                error("补给盒里没有图腾了，模块停止（请给补给盒补货）");
                closeScreen();
                toggle();
                return;
            }
            quickMove(slot);
            supplyStuckSlot = slot;
        }
        case NONE -> {
            supplyPhase = 0;
            closeScreen();
            state = State.MINING;
        }
    }
}

/** 在玩家背包(界面槽位27-62)找没耐久的铲子，返回界面槽位 */
int findWornOutShovelInPlayer(ScreenHandler handler) {
    int rows = 3;
    for (int s = rows * 9; s <= rows * 9 + 35; s++) {
        if (s >= handler.slots.size()) break;
        ItemStack stack = handler.getSlot(s).getStack();
        if (!stack.isEmpty() && SHOVELS.contains(stack.getItem())) {
            if (stack.isDamageable() && (stack.getMaxDamage() - stack.getDamage()) <= shovelMinDurability.get()) {
                return s;
            }
        }
    }
    return -1;
}

/** V4.28: 补给盒（界面槽位0-26）是否有空位——放回旧铲前检查，没位置直接报错停 */
boolean hasEmptyShulkerSlot(ScreenHandler handler) {
    for (int i = 0; i < 27; i++) {
        if (i >= handler.slots.size()) break;
        if (handler.getSlot(i).getStack().isEmpty()) return true;
    }
    return false;
}
}
