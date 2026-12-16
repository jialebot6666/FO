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


/**
 * FO 炼药大管家（可管理多个酿造台，手长版 / 多台并行）。
 *
 * <p>只做 <b>神龟</b> 或 <b>力量</b>（二选一），变体三选一：普通 / 强化 / 延长。
 *
 * <p><b>手长操作</b>（用户口径）：所有目标（酿造台、材料容器、水瓶桶、成品箱、展示框）
 * 都必须在「手长 <b>4.5 格（固定，不可调）</b>」以内；模块<b>不寻路、不走路</b>，
 * 只在你站的位置手能够得到的地方操作。超出距离会提示站近一点。
 *
 * <p><b>多台同时炼药 + 计时</b>：半径内的<b>所有</b>酿造台都纳入任务列表，
 * 逐台开界面装料后离开；每台独立计时（读界面 brewTime 倒计时 + 实测每刻耗时自适应），
 * 到点再回去收/上下一道材料，所以多台可以同时咕嘟。
 *
 * <p><b>燃料</b>：烈焰粉由漏斗自动送进酿造台，模块只等待、不自己放；烈焰粉在材料侧只作为力量的主材料。
 *
 * <p>展示框自动配置：材料（地狱疣 / 烈焰粉 / 萤石粉 / 红石 / 海龟壳）→ 离框最近的木桶或潜影盒；
 * 水瓶 → 离框最近的木桶；成品 → 离玩家最近的箱子或潜影盒（单点位）。
 */
public class FOAutoBrewer extends FOAutoBrewerDeposit {

public FOAutoBrewer() {
    super(AddonTemplate.CATEGORY, "FO 炼药大管家",
        "可管理多个酿造台，酿造神龟、力量和抗火的大部分款式。");
}

// ---------- 生命周期 ----------

@Override
public void onActivate() {
    state = State.SCAN;
    lastState = State.SCAN;
    stateTicks = 0;
    pendingStart = true;
    site = null;
    jobs.clear();
    currentJob = null;
    visitKind = null;
    visitPos = null;
    supplyPos = null;
    supplyItem = null;
    supplyNeed = 0;
    scanCooldown = 0;
    closeWait = 0;
    waitTicks = 0;
    openRetries = 0;
    reachWarnTicks = 0;
    reachWarned = false;
    tickMsEma = 50.0;
    exhaustedItems.clear();
    exhaustedWater = false;
    afterSupplyState = State.SCAN;
    supplyPendingTarget = 0;
    supplyPendingTicks = 0;
    round = 1;
    cleanupActive = false;
    cleanupStands.clear();
    cleanupIndex = 0;
    cleanupStandsSinceDump = 0;
    junkSamples.clear();
    junkChest = null;
}

// ---------- 主循环 ----------

@EventHandler
void onTick(TickEvent.Post event) {
    if (mc.player == null || mc.world == null) return;

    if (mc.player.isDead() || mc.player.getHealth() <= 0) {
        fail("玩家死亡，停止自动炼药");
        return;
    }

    if (scanCooldown > 0) scanCooldown--;

    if (pendingStart) {
        startRun();
        if (state == State.FAILED) return;
    }

    // 一次性清空模式：勾上就执行，做完自动关掉
    if (cleanup.get()) {
        if (!cleanupActive) startCleanup();
    } else if (cleanupActive) {
        abortCleanup();
    }

    if (closeWait > 0) {
        closeWait--;
        return;
    }

    if (isContainerOpen() && !stateExpectsGui()) {
        closeScreen();
        return;
    }

    if (state != lastState) {
        lastState = state;
        stateTicks = 0;
    } else if (state != State.WAIT && state != State.SCAN && state != State.CLEAN_WAIT
            && state != State.DONE && state != State.FAILED) {
        if (++stateTicks > 20 * 20) {
            fail("卡在状态 %s 超过 20 秒", state.name());
            return;
        }
    }

    if (scanCooldown <= 0) {
        scan();
        scanCooldown = state == State.WAIT_SCAN ? 20 : SCAN_INTERVAL_TICKS;
    }

    // 清空模式期间接管全部动作（做完/中止后再回到正常炼药）
    if (cleanupActive) {
        tickCleanup();
        return;
    }

    switch (state) {
        case WAIT_SCAN -> tickWaitScan();
        case SCAN, WAIT -> plan();
        case SUPPLY_GO -> tickSupplyGo();
        case SUPPLY_OPEN -> tickSupplyOpen();
        case SUPPLY_TAKE -> tickSupplyTake();
        case STAND_GO -> tickStandGo();
        case STAND_OPEN -> tickStandOpen();
        case STAND_STEP -> tickStandStep();
        case DEPOSIT_GO -> tickDepositGo();
        case DEPOSIT_OPEN -> tickDepositOpen();
        case DEPOSIT_STEP -> tickDepositStep();
        case DONE, FAILED -> {
        }
    }
}
}
