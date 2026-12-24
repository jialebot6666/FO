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

public abstract class FOAutoBrewerDeposit extends FOAutoBrewerStand {
    protected FOAutoBrewerDeposit(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ---------- 成品存放 ----------

void tickDepositGo() {
    if (site == null || site.output() == null) {
        fail("没有可用的成品箱");
        return;
    }
    if (!reachable(site.output())) {
        warnReach(site.output(), "成品箱");
        return;
    }
    openBlock(site.output());
    state = State.DEPOSIT_OPEN;
    waitTicks = 0;
    openRetries = 0;
}

void tickDepositOpen() {
    if (isStorageOpen()) {
        state = State.DEPOSIT_STEP;
        return;
    }
    if (++waitTicks > 40) {
        if (++openRetries > 3 || site == null || site.output() == null) {
            fail("打不开成品箱");
            return;
        }
        openBlock(site.output());
        waitTicks = 0;
    }
}

void tickDepositStep() {
    if (!isStorageOpen()) {
        state = State.SCAN;
        return;
    }
ScreenHandler handler = handler();
    if (handler == null) return;

    List<Integer> potionSlots = new ArrayList<>();
    for (int i = 0; i < 36; i++) {
        if (isProducedPotion(mc.player.getInventory().getStack(i))) potionSlots.add(i);
    }
    if (potionSlots.isEmpty()) {
        closeScreen();
        state = State.SCAN;
        return;
    }
    int limit = Math.min(actionLimit(), potionSlots.size());
    for (int k = 0; k < limit; k++) {
        quickMove(playerSlotId(handler, potionSlots.get(k)));
    }
    acted();
}

// ---------- 一次性清空模式（废品箱） ----------

void startCleanup() {
    cleanupActive = true;
    cleanupIndex = 0;
    cleanupStandsSinceDump = 0;
    cleanupStands.clear();
    junkSamples.clear();
    currentJob = null;
    visitKind = null;
    visitPos = null;
    closeScreen();
    // 清空后让正常流程从「按现有内容续酿」重新判断，避免旧任务状态错乱
    for (StandJob job : jobs) resetJob(job);
    state = State.CLEAN_WAIT;
    waitTicks = 0;
}

void abortCleanup() {
    cleanupActive = false;
    cleanupStands.clear();
    junkSamples.clear();
    closeScreen();
    state = State.SCAN;
}

void finishCleanup() {
    int cleaned = cleanupIndex;
    cleanupActive = false;
    cleanupStands.clear();
    junkSamples.clear();
    closeScreen();
    state = State.SCAN;
    cleanup.set(false);
}

void tickCleanup() {
    switch (state) {
        case CLEAN_WAIT -> tickCleanWait();
        case CLEAN_GO -> tickCleanGo();
        case CLEAN_OPEN -> tickCleanOpen();
        case CLEAN_STEP -> tickCleanStep();
        case JUNK_GO -> tickJunkGo();
        case JUNK_OPEN -> tickJunkOpen();
        case JUNK_STEP -> tickJunkStep();
        default -> finishCleanup();
    }
}

void tickCleanWait() {
    boolean hasStands = !jobs.isEmpty();
    if (hasStands && junkChest != null) {
        cleanupStands.clear();
        for (StandJob job : jobs) cleanupStands.add(job.pos);
        state = State.CLEAN_GO;
        waitTicks = 0;
        return;
    }
    if (++waitTicks % 100 == 1) {
        List<String> missing = new ArrayList<>();
        if (!hasStands) missing.add("手长内的酿造台");
        if (junkChest == null) missing.add("「腐肉」展示框最近的箱子（废品箱）");
    }
}

void tickCleanGo() {
    if (cleanupStandsSinceDump >= CLEANUP_BATCH && !junkSamples.isEmpty()) {
        beginJunkDump();
        return;
    }
    if (cleanupIndex >= cleanupStands.size()) {
        beginJunkDump();
        return;
    }
    BlockPos pos = cleanupStands.get(cleanupIndex);
    if (!reachable(pos)) {
        cleanupIndex++;
        cleanupStandsSinceDump++;
        return;
    }
    openBlock(pos);
    state = State.CLEAN_OPEN;
    waitTicks = 0;
    openRetries = 0;
}

void tickCleanOpen() {
    if (handler() instanceof BrewingStandScreenHandler) {
        state = State.CLEAN_STEP;
        waitTicks = 0;
        openRetries = 0;
        return;
    }
    if (++waitTicks > 40) {
        cleanupIndex++;
        cleanupStandsSinceDump++;
        state = State.CLEAN_GO;
        waitTicks = 0;
        openRetries = 0;
    }
}

void tickCleanStep() {
    BrewingStandScreenHandler stand = brewingHandler();
    if (stand == null) {
        closeScreen();
        cleanupIndex++;
        cleanupStandsSinceDump++;
        state = State.CLEAN_GO;
        return;
    }

    // 背包满了先把垃圾倒进废品箱腾地方
    if (freeSlots() <= 0 && !junkSamples.isEmpty()) {
        closeScreen();
        beginJunkDump();
        return;
    }

    // 频率固定 Max（不可调、设置页隐藏）：本 tick 把这台能清的全清掉
    boolean cleared = false;
    // 1) 材料槽：全部清出
    ItemStack ingredient = stand.getSlot(SLOT_INGREDIENT).getStack();
    if (!ingredient.isEmpty()) {
        addJunk(ingredient);
        quickMove(SLOT_INGREDIENT);
        cleared = true;
    }
    // 2) 药水槽：全部清出（不管水瓶/粗制/成品的什么药水都丢，燃料槽不动）
    for (int i = 0; i < 3; i++) {
        ItemStack stack = stand.getSlot(i).getStack();
        if (stack.isEmpty()) continue;
        addJunk(stack);
        quickMove(i);
        cleared = true;
    }
    if (cleared) {
        acted();
        return;
    }

    // 这台清完了
    closeScreen();
    cleanupIndex++;
    cleanupStandsSinceDump++;
    state = State.CLEAN_GO;
}

void beginJunkDump() {
    if (junkSamples.isEmpty()) {
        afterDump();
        return;
    }
    if (junkChest == null) {
        junkSamples.clear();
        afterDump();
        return;
    }
    state = State.JUNK_GO;
    waitTicks = 0;
    openRetries = 0;
}

void afterDump() {
    cleanupStandsSinceDump = 0;
    if (cleanupIndex >= cleanupStands.size()) {
        finishCleanup();
    } else {
        state = State.CLEAN_GO;
    }
}

void tickJunkGo() {
    if (junkChest == null) {
        junkSamples.clear();
        afterDump();
        return;
    }
    if (!reachable(junkChest)) {
        junkSamples.clear();
        afterDump();
        return;
    }
    openBlock(junkChest);
    state = State.JUNK_OPEN;
    waitTicks = 0;
    openRetries = 0;
}

void tickJunkOpen() {
    if (isStorageOpen()) {
        state = State.JUNK_STEP;
        waitTicks = 0;
        openRetries = 0;
        return;
    }
    if (++waitTicks > 40) {
        if (++openRetries > 3) {
            junkSamples.clear();
            afterDump();
            return;
        }
        openBlock(junkChest);
        waitTicks = 0;
    }
}

void tickJunkStep() {
    if (!isStorageOpen()) {
        junkSamples.clear();
        afterDump();
        return;
    }
    ScreenHandler handler = handler();
    if (handler == null) return;

    // 频率固定 Max：本 tick 把所有垃圾堆都点到
    List<Integer> slots = new ArrayList<>();
    for (int i = 0; i < 36; i++) {
        ItemStack stack = mc.player.getInventory().getStack(i);
        if (stack.isEmpty()) continue;
        if (findJunkSample(stack) != null) slots.add(i);
    }
    if (slots.isEmpty()) {
        closeScreen();
        junkSamples.clear();
        afterDump();
        return;
    }
    for (int slot : slots) {
        ItemStack stack = mc.player.getInventory().getStack(slot);
        ItemStack sample = findJunkSample(stack);
        if (sample == null) continue;
        int count = stack.getCount();
        quickMove(playerSlotId(handler, slot));
        sample.setCount(Math.max(0, sample.getCount() - count));
        if (sample.getCount() <= 0) junkSamples.remove(sample);
    }
    acted();
}

void addJunk(ItemStack stack) {
    if (stack == null || stack.isEmpty()) return;
    for (ItemStack sample : junkSamples) {
        if (ItemStack.areItemsAndComponentsEqual(sample, stack)) {
            sample.setCount(sample.getCount() + stack.getCount());
            return;
        }
    }
    junkSamples.add(stack.copy());
}

ItemStack findJunkSample(ItemStack stack) {
    for (ItemStack sample : junkSamples) {
        if (sample.getCount() <= 0) continue;
        if (ItemStack.areItemsAndComponentsEqual(sample, stack)) return sample;
    }
    return null;
}
}
