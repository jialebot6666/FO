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

public abstract class FOAutoBrewerStand extends FOAutoBrewerSupply {
    protected FOAutoBrewerStand(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ---------- 酿造台 ----------

void tickStandGo() {
    if (visitPos == null) {
        state = State.SCAN;
        return;
    }
    if (!reachable(visitPos)) {
        warnReach(visitPos, "酿造台");
        return;
    }
    openBlock(visitPos);
    state = State.STAND_OPEN;
    waitTicks = 0;
    openRetries = 0;
}

void tickStandOpen() {
    if (handler() instanceof BrewingStandScreenHandler) {
        state = State.STAND_STEP;
        waitTicks = 0;
        openRetries = 0;
        return;
    }
    if (++waitTicks > 40) {
        if (++openRetries > 3 || visitPos == null) {
            fail("打不开酿造台");
            return;
        }
        openBlock(visitPos);
        waitTicks = 0;
    }
}

void tickStandStep() {
    BrewingStandScreenHandler stand = brewingHandler();
    if (stand == null || currentJob == null) {
        finishVisit();
        return;
    }
switch (visitKind) {
        case START -> stepStart(stand);
        case ADVANCE -> stepAdvance(stand);
    }
}

/**
 * 第一次装料 / 中断后恢复：先看 3 个药水槽里已经有什么，再决定从哪一步接着酿。
 * <p>不把半成品（粗制药水等）搬回背包——那会把背包塞满、模块卡住（用户实机报的 bug）。
 */
void stepStart(BrewingStandScreenHandler stand) {
    Batch batch = batch();
    List<Item> steps = brewSteps();

    int empty = 0;
    int water = 0;
    int awkward = 0;
    int preSplash = 0;
    int target = 0;
    int baseOnly = 0;
    int other = 0;
    for (int i = 0; i < 3; i++) {
        ItemStack s = stand.getSlot(i).getStack();
        if (s.isEmpty()) {
            empty++;
        } else if (BrewPotionChain.isWaterBottle(s)) {
            water++;
        } else if (BrewPotionChain.isAwkward(s)) {
            awkward++;
        } else if (isTargetPotion(s)) {
            target++;
        } else if (splash() && BrewPotionChain.isNormalPotionOf(s, batch.family(), batch.variant())) {
            preSplash++;
        } else if (BrewPotionChain.isFamilyPotion(s, batch.family(), false)) {
            baseOnly++;
        } else {
            other++;
        }
    }

    // 不认识的药水：什么都不动，跳过这台（请用户自己清理），绝不搬回背包
    if (other > 0) {
        currentJob.done = true;
        currentJob.skipped = true;
        if (!currentJob.skipWarned) {
            currentJob.skipWarned = true;
        }
        finishVisit();
        return;
    }

    int nonEmpty = 3 - empty;
    // 有药水且全是成品：直接收（频率 Max，一次收完）
    if (nonEmpty > 0 && target == nonEmpty) {
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            if (isTargetPotion(stand.getSlot(i).getStack())) slots.add(i);
        }
        if (slots.isEmpty()) {
            currentJob.done = true;
            finishVisit();
            return;
        }
        int limit = Math.min(actionLimit(), slots.size());
        for (int k = 0; k < limit; k++) {
            quickMove(slots.get(k));
        }
        acted();
        return;
    }

    // 从哪一步接着酿
    int startStep;
    if (water > 0 || empty == 3) {
        startStep = 0;
    } else if (awkward > 0) {
        startStep = 1;
    } else if (preSplash > 0) {
        startStep = steps.size() - 1;                                   // 药水已到目标，只差火药
    } else if (baseOnly > 0) {
        int variantIndex = steps.indexOf(BrewPotionChain.variantIngredient(batch.variant()));
        startStep = variantIndex >= 0 ? variantIndex : steps.size() - 1;
    } else {
        startStep = 0;
    }

    // 阶段 0 才需要补水瓶（频率 Max，一次放完，用不同的玩家槽位避免重复点）
    if (startStep == 0) {
        List<Integer> emptySlots = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            if (stand.getSlot(i).getStack().isEmpty()) emptySlots.add(i);
        }
        if (!emptySlots.isEmpty()) {
            List<Integer> bottleSlots = findPlayerIndices(BrewPotionChain::isWaterBottle, emptySlots.size());
            if (bottleSlots.isEmpty()) {
                fetchMissing(null);
                return;
            }
            int ops = Math.min(Math.min(actionLimit(), emptySlots.size()), bottleSlots.size());
            for (int k = 0; k < ops; k++) {
                placeFromInventory(bottleSlots.get(k), emptySlots.get(k), 1);
            }
            acted();
            return;
        }
    }

    // 等漏斗燃料
    if (stand.getFuel() <= 0) {
        if (++currentJob.fuelWaitTicks > 20 * 15) {
            warning("缺少燃料：烈焰粉（漏斗没有送进酿造台，请检查漏斗）");
            fail("等待燃料超时：酿造台燃料槽一直没有烈焰粉，请检查漏斗");
            return;
        }
        if (!currentJob.fuelWarned && currentJob.fuelWaitTicks > 20 * 5) {
            currentJob.fuelWarned = true;
            warning("缺少燃料：烈焰粉（酿造台燃料槽是空的，等待漏斗供料）");
        }
        return;
    }

    // 槽里已经有材料 = 上次刚投完料就被中断，直接当已开始
    if (!stand.getSlot(SLOT_INGREDIENT).getStack().isEmpty()) {
        currentJob.phase = startStep;
        finishBrewStart();
        return;
    }

    Item ingredient = startStep >= 0 && startStep < steps.size() ? steps.get(startStep) : null;
    if (ingredient == null) {
        currentJob.done = true;
        finishVisit();
        return;
    }
    // 强化材料 / 火药：少于 10 个先补一组
    if ((ingredient == BrewPotionChain.variantIngredient(batch.variant()) || ingredient == Items.GUNPOWDER)
        && countPlayerItem(ingredient) < 10) {
        fetchMissing(ingredient);
        return;
    }
    int playerIndex = findPlayerIndex(stack -> stack.isOf(ingredient));
    if (playerIndex < 0) {
        fetchMissing(ingredient);
        return;
    }
    placeFromInventory(playerIndex, SLOT_INGREDIENT, 1);
    acted();
    currentJob.phase = startStep;
    finishBrewStart();
}

/** 回来查看：还在咕嘟→更新计时；已完成→上下一道材料，或收成品。 */
void stepAdvance(BrewingStandScreenHandler stand) {
    StandJob job = currentJob;
    int brewTime = stand.getBrewTime();
    long now = System.currentTimeMillis();

    if (brewTime > 0) {
        // 用两次观测的 brewTime 差值实测「每刻多少毫秒」，掉刻也能自适应
        if (job.lastBrewTime > 0 && job.lastBrewTime > brewTime) {
            double measured = (now - job.lastCheckMs) / (double) (job.lastBrewTime - brewTime);
            if (measured >= 20 && measured <= 500) {
                tickMsEma = tickMsEma * 0.7 + measured * 0.3;
            }
        }
        job.lastBrewTime = brewTime;
        job.lastCheckMs = now;
        job.dueMs = now + (long) (brewTime * tickMsEma * 1.05);
        closeScreen();
        state = State.SCAN;
        return;
    }

    // brewTime == 0
    List<Item> steps = brewSteps();

    // 已经判定本阶段完成、只差放下一道材料（可能在等漏斗燃料）
    if (job.pendingNext) {
        Item ingredient = stepIngredient(job.phase);
        if (ingredient == null) {
            fail("内部错误：阶段 %d 材料为空", job.phase);
            return;
        }
        if (stand.getFuel() <= 0) {
            if (++job.fuelWaitTicks > 20 * 15) {
                warning("缺少燃料：烈焰粉（漏斗没有送进酿造台，请检查漏斗）");
                fail("等待燃料超时：酿造台燃料槽一直没有烈焰粉，请检查漏斗");
                return;
            }
            if (!job.fuelWarned && job.fuelWaitTicks > 20 * 5) {
                job.fuelWarned = true;
                warning("缺少燃料：烈焰粉（酿造台燃料槽是空的，等待漏斗供料）");
            }
            return;
        }
        if (!stand.getSlot(SLOT_INGREDIENT).getStack().isEmpty()) return;
        if ((ingredient == BrewPotionChain.variantIngredient(batch().variant()) || ingredient == Items.GUNPOWDER)
            && countPlayerItem(ingredient) < 10) {
            if (fetchMissing(ingredient)) return;
            return;
        }
        int playerIndex = findPlayerIndex(stack -> stack.isOf(ingredient));
        if (playerIndex < 0) {
            if (fetchMissing(ingredient)) return;
            return;
        }
        placeFromInventory(playerIndex, SLOT_INGREDIENT, 1);
        acted();
        job.pendingNext = false;
        finishBrewStart();
        return;
    }

    if (!stand.getSlot(SLOT_INGREDIENT).getStack().isEmpty()) {
        // 材料还在槽里 = 还没开始（多半在等漏斗燃料，或服务器下一 tick 才拉满 brewTime）
        if (stand.getFuel() <= 0) {
            if (++job.fuelWaitTicks > 20 * 15) {
                warning("缺少燃料：烈焰粉（漏斗没有送进酿造台，请检查漏斗）");
            fail("等待燃料超时：酿造台燃料槽一直没有烈焰粉，请检查漏斗");
                return;
            }
            if (!job.fuelWarned && job.fuelWaitTicks > 20 * 5) {
                job.fuelWarned = true;
                warning("缺少燃料：烈焰粉（酿造台燃料槽是空的，等待漏斗供料）");
            }
            return;
        }
        // 有燃料：等 brewTime 起来（掉刻时可能 1 秒才一 tick，给足 10 秒）
        if (++waitTicks > 20 * 10) {
            fail("酿造没有开始，请检查材料配方/燃料");
        }
        return;
    }

    // 材料被消耗、brewTime 归零 = 这一阶段完成
    job.totalBrewMs += Math.max(0, now - job.brewStartMs);
    job.lastBrewTime = -1;
    job.fuelWaitTicks = 0;
    job.fuelWarned = false;

    if (job.phase < steps.size() - 1) {
        job.phase++;
        job.pendingNext = true;
        // 下一 tick 走 pendingNext 分支（先等燃料再放料）
        return;
    }

    // 最后一道也完成：收成品（频率 Max，一次收完）
    List<Integer> filled = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
        if (!stand.getSlot(i).getStack().isEmpty()) filled.add(i);
    }
    if (!filled.isEmpty()) {
        int limit = Math.min(actionLimit(), filled.size());
        for (int k = 0; k < limit; k++) {
            quickMove(filled.get(k));
        }
        acted();
        return;
    }
    job.done = true;
    job.brewing = false;
    if (runMode.get() == RunMode.FOREVER) {
        // 流水线：这台收完立刻清空状态，下一 tick 就能重新装水开酿，不等其它台
        resetJob(job);
    }
    finishVisit();
}

void finishBrewStart() {
    StandJob job = currentJob;
    long now = System.currentTimeMillis();
    job.brewing = true;
    job.pendingNext = false;
    job.brewStartMs = now;
    job.lastCheckMs = now;
    job.lastBrewTime = -1;
    job.dueMs = now + (long) (BREW_TICKS * tickMsEma * 1.05);
    job.fuelWaitTicks = 0;
    job.fuelWarned = false;
    closeScreen();
    state = State.SCAN;
}

void finishVisit() {
    closeScreen();
    currentJob = null;
    visitKind = null;
    visitPos = null;
    state = State.SCAN;
}
}
