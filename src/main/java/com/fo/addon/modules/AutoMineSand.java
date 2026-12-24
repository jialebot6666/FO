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


/**
 * FO 自动挖沙
 * - Baritone 模式：调 Baritone mineProcess 自动寻路挖沙（默认）
 * - Nuker 模式：范围极速包挖（独立开关）
 * - FO补给盒：命名潜影盒，自动补铲子/金萝卜/图腾
 * - 存沙：背包满自动存到附近其他潜影盒
 */
public class AutoMineSand extends AutoMineSandMining {

public AutoMineSand() {
    super(com.fo.addon.AddonTemplate.CATEGORY, "FO 自动挖沙", "自动寻路挖沙 + FO补给盒自动补铲/食物/图腾 + 存沙");
}

@Override
public void onActivate() {
    if (!BaritoneUtils.IS_AVAILABLE) {
        error("Baritone 不可用！");
        toggle();
        return;
    }
    // V4.22: 联动开启自动扔垃圾（强制白名单+确保沙在保留列表）。
    // 注意顺序：Baritone 检查通过后才开——若上方已 toggle() 关闭，
    // onDeactivate 会触发 disableForMineSandLink，此时标记未设=无操作，不会误关。
    AutoTrash trash = Modules.get().get(AutoTrash.class);
    if (trash != null) trash.enableForMineSandLink();
    // FO 杀戮光环联动（成对：开→开）
    if (autoKillAura.get()) {
        FOKillAura ka = Modules.get().get(FOKillAura.class);
        if (ka != null && !ka.isActive()) ka.toggle();
    }
    state = State.INIT_SCAN;
    tickTimer = 0;
    shulkerWaitTimer = 0;
    waitingShulkerOpen = false;
    justClosed = false;
    initScanStand = null;
    initScanStandBox = null;
    storeBoxPos = null;
    supplyBoxPos = null;
    fullStoreBoxes.clear();
    storeTickCounter = 0;
    storeStuckSlot = -1;
    storeStuckTicks = 0;
    supplyStuckSlot = -1;
    initScanBoxes.clear();
    initScanIndex = 0;
    nameSyncedBoxes.clear();
    unopenableBoxes.clear();
    supplyLikeBoxes.clear();
    supplyJob = SupplyJob.NONE;
    supplyPhase = 0;
    supplyWaitTick = 0;
    openRetryCount = 0;
    nukerTarget = null;
    PathManagers.get().protectShulkerBoxes(true);

    // 收集附近所有潜影盒，准备逐个打开同步名字
    collectNearbyShulkers(initScanBoxes);
    if (initScanBoxes.isEmpty()) {
        error("附近 32 格内没有潜影盒，模块停止");
        toggle();
        return;
    }
    info("FO 自动挖沙启动：正在扫描附近 " + initScanBoxes.size() + " 个潜影盒...");
}

@Override
public void onDeactivate() {
    // V4.22: 挖沙停止（手动关/模块自停/被禁用都走这里）→ 关闭挖沙联动开启的自动扔垃圾；
    // 用户手动开的自动扔垃圾不受影响（联动来源标记为空则不关）。
    AutoTrash trash = Modules.get().get(AutoTrash.class);
    if (trash != null) trash.disableForMineSandLink();
    // FO 杀戮光环联动（成对：关→关）
    if (autoKillAura.get()) {
        FOKillAura ka = Modules.get().get(FOKillAura.class);
        if (ka != null && ka.isActive()) ka.toggle();
    }
    PathManagers.get().stop();
    PathManagers.get().protectShulkerBoxes(false);
    nukerTarget = null;
    info("FO 自动挖沙已停止");
}

@EventHandler
void onTick(TickEvent.Pre event) {
    if (mc.player == null || mc.world == null) return;
    if (mc.player.isUsingItem()) return;

    // 开着潜影盒时跳过 delay，每 tick 都处理存取
    boolean inShulker = mc.currentScreen instanceof ShulkerBoxScreen;
    // V4.19: INIT_SCAN/GOING_*/OPEN_* 状态跳过操作延迟——寻路到达、开盒重试必须
    // 立即响应（delay=5 时 40 tick 超时被放大成 10 秒，卡顿感来自这里）；
    // 只有 MINING 保留节流（挖沙发包本身不需要每 tick 决策）。
    boolean fastState = state == State.INIT_SCAN || state == State.GOING_SUPPLY
        || state == State.OPEN_SUPPLY || state == State.GOING_STORE || state == State.OPEN_STORE;

    if (!inShulker && !fastState && tickTimer > 0) { tickTimer--; return; }

    switch (state) {
        case MINING -> tickMining();
        case INIT_SCAN -> tickInitScan();
        case GOING_SUPPLY -> tickGoingSupply();
        case OPEN_SUPPLY -> tickOpenSupply();
        case GOING_STORE -> tickGoingStore();
        case OPEN_STORE -> tickOpenStore();
    }

    if (!inShulker && !fastState) tickTimer = delay.get();
}

@EventHandler
void onRender(Render3DEvent event) {
    if (!highlightBoxes.get() || mc.player == null || mc.world == null) return;
    BlockPos c = mc.player.getBlockPos();
    int r = searchRadius.get();
    for (int x = -r; x <= r; x++)
        for (int y = -r; y <= r; y++)
            for (int z = -r; z <= r; z++) {
                BlockPos p = c.add(x, y, z);
                BlockState s = mc.world.getBlockState(p);
                if (!(s.getBlock() instanceof ShulkerBoxBlock)) continue;
                boolean isSupply = supplyBoxPos != null && p.equals(supplyBoxPos); // V4.24: 内容指纹识别的补给盒（名字丢失）也亮绿色
                if (!isSupply && mc.world.getBlockEntity(p) instanceof ShulkerBoxBlockEntity be) {
                    var n = be.getCustomName();
                    if (n != null && n.getString().contains(supplyBoxName.get())) {
                        isSupply = true;
                    }
                }
                if (isSupply) {
                    // 补给盒绿色高亮
                    event.renderer.box(p, supplyBoxColor.get(), supplyBoxColor.get(), ShapeMode.Both, 0);
                } else if (!fullStoreBoxes.contains(p)) {
                    // 存沙盒黄色高亮（满了的不亮）
                    event.renderer.box(p, storeBoxColor.get(), storeBoxColor.get(), ShapeMode.Both, 0);
                }
            }
}

@EventHandler(priority = EventPriority.HIGHEST)
void onBlockBreakingCooldown(BlockBreakingCooldownEvent event) {
    if (nukerMode.get()) event.cooldown = 0;
}
}
