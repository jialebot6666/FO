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

public abstract class FOAutoBrewerSupply extends FOAutoBrewerFlow {
    protected FOAutoBrewerSupply(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ---------- 调度 ----------

void plan() {
    if (jobs.isEmpty()) {
        fail("手长 %.1f 格内没找到酿造台", REACH);
        return;
    }

    // 1) 成品入箱：背包里攒够一批就去存（或全部做完后收尾）
    int potions = countPlayer(stack -> isProducedPotion(stack));
    boolean allDone = jobs.stream().allMatch(job -> job.done);
    boolean hasOutput = site != null && site.output() != null;
    if (potions > 0 && hasOutput && (potions >= 6 || allDone)) {
        beginDeposit();
        return;
    }
    if (allDone) {
        if (potions > 0 && hasOutput) {
            beginDeposit();
        } else if (potions > 0) {
            finishRun();
        } else if (runMode.get() == RunMode.FOREVER) {
            // 一直模式：正常情况下每台收完就立刻重启（不会走到这里）；
            // 走到这里说明所有台都被跳过了，等 10 秒后的重扫自动重试。
            state = State.WAIT;
        } else {
            finishRun();
        }
        return;
    }

    long now = System.currentTimeMillis();

    // 3) 还没开始过的台子：优先开酿
    for (StandJob job : jobs) {
        if (job.done || job.brewing) continue;
        beginStand(job, VisitKind.START);
        return;
    }

    // 4) 到点的台子：回去看结果 / 上下一道材料 / 收
    StandJob earliest = null;
    for (StandJob job : jobs) {
        if (job.done || !job.brewing) continue;
        if (job.dueMs <= now) {
            beginStand(job, VisitKind.ADVANCE);
            return;
        }
        if (earliest == null || job.dueMs < earliest.dueMs) earliest = job;
    }

    // 5) 都在等：睡到最早到期
    if (earliest != null) {
        state = State.WAIT;
        return;
    }

    // 理论上到不了这里
    finishRun();
}

void beginStand(StandJob job, VisitKind kind) {
    currentJob = job;
    visitKind = kind;
    visitPos = job.pos;
    state = State.STAND_GO;
    openRetries = 0;
    waitTicks = 0;
    reachWarnTicks = 0;
    reachWarned = false;
}

void beginSupply(BlockPos container, Item item, int need) {
    beginSupply(container, item, need, State.SCAN);
}

void beginSupply(BlockPos container, Item item, int need, State after) {
    afterSupplyState = after;
    supplyPos = container;
    supplyItem = item;
    supplyNeed = need;
    state = State.SUPPLY_GO;
    openRetries = 0;
    waitTicks = 0;
    reachWarnTicks = 0;
    reachWarned = false;
}

void beginDeposit() {
    state = State.DEPOSIT_GO;
    openRetries = 0;
    waitTicks = 0;
    reachWarnTicks = 0;
    reachWarned = false;
}

// ---------- 补给 ----------

/** 还差多少件这个材料（按未完成的步骤估算，只用于决定一次取多少）。 */
int pendingCount(Item item) {
    List<Item> steps = brewSteps();
    int index = steps.indexOf(item);
    if (index < 0) return 0;
    int n = 0;
    for (StandJob job : jobs) {
        if (job.done) continue;
        boolean started = job.phase > 0 || job.brewing || job.pendingNext;
        int next;
        if (!started) {
            next = 0;
        } else if (job.pendingNext) {
            next = job.phase;
        } else {
            next = job.phase + 1;
        }
        if (index >= next) n++;
    }
    return n;
}

/** 这一趟取多少：强化材料/火药补一组；可堆叠按剩余需求；不可堆叠按「2 台用量 × 倍数」。 */
int amountToFetch(Item item) {
    Batch batch = batch();
    int per = Math.max(1, BrewPotionChain.requirements(batch).getOrDefault(item, 1));
    int pending = Math.max(per, pendingCount(item));
    int maxStack = Math.max(1, new ItemStack(item).getMaxCount());
    if (item == BrewPotionChain.variantIngredient(batch.variant()) || item == Items.GUNPOWDER) {
        return maxStack;
    }
    if (maxStack > 1) {
        return Math.max(per, Math.min(pending, maxStack));
    }
    return Math.max(per, per * 2 * supplyMultiplier.get());
}

/**
 * 手里没有 / 快用完某个材料：关掉酿造台界面，去对应容器取一批，取完自动回到刚才那台继续。
 *
 * @param item null = 水瓶
 */
boolean fetchMissing(Item item) {
    if (item == null) {
        if (exhaustedWater) {
            warning("缺少材料：水瓶（请补充水瓶桶）");
            fail("水瓶不够了，请补充水瓶桶");
            return false;
        }
        BlockPos barrel = site == null ? null : site.waterBarrel();
        if (barrel == null) {
            warning("缺少材料：水瓶（没找到水瓶展示框对应的木桶）");
            fail("没找到水瓶展示框对应的木桶");
            return false;
        }
        closeScreen();
        beginSupply(barrel, null, BrewPotionChain.BOTTLES_PER_BATCH * 2 * supplyMultiplier.get(), State.STAND_GO);
        return true;
    }

    if (exhaustedItems.contains(item)) {
        warning("缺少材料：%s（容器里取不到了，请补充）", BrewPotionChain.name(item));
        fail("容器里没有「%s」了，请补充", BrewPotionChain.name(item));
        return false;
    }
    BlockPos container = site == null ? null : site.materialContainers().get(item);
    if (container == null) {
        warning("缺少材料：%s（没找到它的展示框对应的木桶/潜影盒）", BrewPotionChain.name(item));
        fail("没找到「%s」展示框对应的木桶/潜影盒", BrewPotionChain.name(item));
        return false;
    }
    closeScreen();
    beginSupply(container, item, amountToFetch(item), State.STAND_GO);
    return true;
}

void tickSupplyGo() {
    if (supplyPos == null) {
        state = State.SCAN;
        return;
    }
    if (!reachable(supplyPos)) {
        warnReach(supplyPos, "材料容器");
        return;
    }
    openBlock(supplyPos);
    state = State.SUPPLY_OPEN;
    waitTicks = 0;
    openRetries = 0;
}

void tickSupplyOpen() {
    if (isStorageOpen()) {
        state = State.SUPPLY_TAKE;
        return;
    }
    if (++waitTicks > 40) {
        if (++openRetries > 3 || supplyPos == null) {
            fail("打不开材料容器");
            return;
        }
        openBlock(supplyPos);
        waitTicks = 0;
    }
}

void tickSupplyTake() {
    if (!isStorageOpen()) {
        state = State.SCAN;
        return;
    }

    int actual = countTarget(supplyItem);
    // 上一 tick 已经点过：等服务器把槽位同步回客户端再点下一次，避免同一格重复点
    if (supplyPendingTarget > 0) {
        if (actual >= supplyPendingTarget || actual >= supplyNeed) {
            supplyPendingTarget = 0;
            supplyPendingTicks = 0;
        } else if (++supplyPendingTicks > 40) {
            supplyPendingTarget = 0;
            supplyPendingTicks = 0;
        } else {
            return;
        }
    }

    if (actual >= supplyNeed) {
        closeScreen();
        state = afterSupplyState;
        afterSupplyState = State.SCAN;
        return;
    }
    if (freeSlots() <= 0) {
        closeScreen();
        fail("背包没有空位，无法继续取料（请清理背包后重开）");
        return;
    }
    ScreenHandler handler = handler();
    if (handler == null) return;
    int containerSize = handler.slots.size() - 36;

    // 一次快照收集所有匹配槽位，本 tick 把所有缺的都点掉（频率固定 Max）
    List<Integer> candidates = new ArrayList<>();
    for (int i = 0; i < containerSize; i++) {
        ItemStack stack = handler.getSlot(i).getStack();
        if (supplyItem == null ? BrewPotionChain.isWaterBottle(stack) : stack.isOf(supplyItem)) {
            candidates.add(i);
        }
    }
    if (candidates.isEmpty()) {
        closeScreen();
        if (actual <= 0) {
            String missingName = supplyItem == null ? "水瓶" : BrewPotionChain.name(supplyItem);
            warning("缺少材料：%s（请补充）", missingName);
            fail("容器里没有「%s」了，请补充", missingName);
            return;
        }
        // 已经拿到一部分：先用手上的，标记耗尽，下次扫描（10 秒后）再试
        if (supplyItem == null) exhaustedWater = true;
        else exhaustedItems.add(supplyItem);
        state = afterSupplyState;
        afterSupplyState = State.SCAN;
        return;
    }

    int deficit = supplyNeed - actual;
    int limit = actionLimit();
    int clicks = 0;
    int gain = 0;
    for (int idx : candidates) {
        if (deficit <= 0 || clicks >= limit) break;
        int count = Math.max(1, handler.getSlot(idx).getStack().getCount());
        quickMove(idx);
        deficit -= count;
        gain += count;
        clicks++;
    }
    if (clicks > 0) {
        supplyPendingTarget = actual + gain;
        supplyPendingTicks = 0;
        acted();
    }
}
}
