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

public abstract class AutoMineSandMining extends AutoMineSandStore {
    protected AutoMineSandMining(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** 收集附近所有潜影盒位置 */
void collectNearbyShulkers(java.util.List<BlockPos> out) {
    BlockPos c = mc.player.getBlockPos();
    int r = searchRadius.get();
    for (int x = -r; x <= r; x++)
        for (int y = -r; y <= r; y++)
            for (int z = -r; z <= r; z++) {
                BlockPos p = c.add(x, y, z);
                if (mc.world.getBlockState(p).getBlock() instanceof ShulkerBoxBlock) {
                    out.add(p.toImmutable());
                }
            }
}

/** INIT_SCAN：逐个打开附近潜影盒同步名字，开完后识别补给盒和存沙盒 */
void tickInitScan() {
    // 开着潜影盒 → 等3tick（V4.17，原10tick）让服务器同步潜影盒名字，然后立即关闭
    if (mc.currentScreen instanceof ShulkerBoxScreen) {
        shulkerWaitTimer++;
        if (shulkerWaitTimer >= 3) { // V4.17: 3tick足够服务器同步潜影盒数据（认名字不需要等0.5秒）
            // V4.23: 顺手读盒内内容——含钻石/合金铲 → 记为内容指纹候选
            //（服务器清掉盒子名字后，按内容兜底识别补给盒）
            if (containsFingerprintShovel(mc.player.currentScreenHandler)) {
                if (initScanIndex < initScanBoxes.size()) {
                    supplyLikeBoxes.add(initScanBoxes.get(initScanIndex).toImmutable());
                }
            }
            closeScreen();
            // V4.14: 记录"成功打开过=数据已同步"的盒子，存沙候选只从这里选，
            // 防止扫描时被 SKIP 的盒子（名字未知，可能是补给盒）被误当存沙盒
            if (initScanIndex < initScanBoxes.size()) {
                nameSyncedBoxes.add(initScanBoxes.get(initScanIndex).toImmutable());
            }
            initScanIndex++;
            shulkerWaitTimer = 0;
            justClosed = true;   // V4.17: 关屏后只等1tick就处理下一个盒子
            openFailCount = 0;
        }
        return;
    }
    // V4.17: 刚关屏，只等1tick就直接推进（原在 waitingShulkerOpen 里固定等5tick，太慢）
    if (justClosed) {
        justClosed = false;
        return;
    }
    if (waitingShulkerOpen) {
        shulkerWaitTimer++;
        if (shulkerWaitTimer >= 5) { // 开盒交互后等界面打开/重试，保持5tick防误判打不开
            waitingShulkerOpen = false;
            shulkerWaitTimer = 0;
        }
        return;
    }
    // 扫完了所有盒子，开始识别
    if (initScanIndex >= initScanBoxes.size()) {
        finishInitScan();
        return;
    }
    BlockPos box = initScanBoxes.get(initScanIndex);
    // V4.19: 每个盒子都先寻路到它"面前"的紧邻站立点（水平±1，同层/上一层，绝不到盒子
    // 正下方）再打开——玩家与盒子一格空间都不留，六面检测自然选正对的侧面开盒。
    // 站立点每盒缓存一次，到达判定 = 玩家中心在站立点格 1 格内（原 2 格太松，
    // GoalGetToBlock 停点距站立点 1 格就满足，等于没寻路就开）。
    if (!box.equals(initScanStandBox)) {
        initScanStand = findStandSpot(box);
        initScanStandBox = box;
    }
    boolean atStand = initScanStand != null
        ? mc.player.squaredDistanceTo(
            initScanStand.getX() + 0.5, initScanStand.getY() + 0.5, initScanStand.getZ() + 0.5) <= 1.0
        : mc.player.getBlockPos().isWithinDistance(box, 3); // 盒子悬空无站立点，退化原3格判定
    switch (OpenBoxRetryLogic.decide(atStand, openFailCount, 3)) {
        case TRY_OPEN -> {
            // 已站在盒子紧邻格 → 六面检测开盒（玩家正对的侧面，不会从下面开）
            openShulker(box);
            shulkerWaitTimer = 0;
            waitingShulkerOpen = true;
            openFailCount++;
        }
        case SKIP_BOX -> {
            info("打不开潜影盒，跳过该盒继续扫描");
            openFailCount = 0;
            initScanIndex++;
        }
        case MOVE_TO -> {
            // V4.19: 精确寻路到盒子面前的紧邻站立点（GoalNear 0.5，玩家中心进入格内，
            // 一格空间都不留）；站立点找不到（盒子浮空）才退化为 GoalXZ。
            if (!PathManagers.get().isPathing()) {
                if (initScanStand != null) {
                    PathManagers.get().moveToPrecise(initScanStand);
                } else {
                    PathManagers.get().moveTo(box, true);
                }
            }
        }
    }
}

/** 扫描完所有盒子，识别补给盒和存沙盒 */
void finishInitScan() {
    PathManagers.get().stop();
    supplyBoxPos = findNamedShulker(supplyBoxName.get());
    if (supplyBoxPos == null) {
        // V4.23: 服务器清除长时间放置盒子名字时，用内容指纹兜底（盒内含钻石/合金铲）
        supplyBoxPos = findNearestSupplyLikeBox();
        if (supplyBoxPos != null) {
            info("补给盒名字丢失，已按盒内钻石/合金铲内容识别");  // V4.24: 不显示坐标（无政府服禁止暴露坐标，防录屏泄露）
        } else {
            error("扫描后仍未找到命名「" + supplyBoxName.get() + "」的补给盒，模块停止");
            toggle();
            return;
        }
    }
    info("补给盒已识别");  // V4.24: 不显示坐标（无政府服禁止暴露坐标）
    BlockPos store = findNearestStoreBox();
    if (store == null) {
        error("未找到存沙潜影盒，模块停止");
        toggle();
        return;
    }
    info("FO 自动挖沙已启动");
    state = State.MINING;
}

void tickMining() {
    // V4.25(A): 挖掘前自动切铲子到主手——手持不是铲子时，从背包/快捷栏找够耐久的铲子切到选中槽。
    // 不依赖补给流程的落点：任何来源的铲子都自动上手（AutoTree 同款 InvUtils.swap 用法）。
    if (!SHOVELS.contains(mc.player.getMainHandStack().getItem())) {
        FindItemResult r = InvUtils.find(itemStack ->
            SHOVELS.contains(itemStack.getItem()) &&
            (!itemStack.isDamageable() ||
                (itemStack.getMaxDamage() - itemStack.getDamage()) > shovelMinDurability.get()));
        if (r.found()) InvUtils.swap(r.slot(), false);
    }
    // V4.23: 触发时锁定本次补给任务（一次补给流程只做一件事，补完关盒回挖矿）
    if (needNewShovel()) { supplyJob = SupplyJob.SHOVEL; goToSupply("铲子耐久不足"); return; }
    if (foodCount(foodItem()) < 1) { supplyJob = SupplyJob.FOOD; goToSupply(foodType.get().label + "不足"); return; }
    if (totemCount() < totemTarget.get()) { supplyJob = SupplyJob.TOTEM; goToSupply("图腾不足"); return; }
    // V4.23: 存沙触发需"背包有整组沙"——只有零头（不满一组）时不开盒，
    // 否则开盒→搬不动→关盒→又触发，死循环。零头沙留背包，挖沙时自动合并攒满一组。
    if (autoStore.get() && emptySlots() <= storeEmptySlots.get() && hasFullSandStack()) { goToStore(); return; }

    if (nukerMode.get()) {
        nukerTick();
    } else {
        PathManagers.get().mine(Blocks.SAND, Blocks.RED_SAND);
    }
}

/**
 * Nuker 模式：移植 SlimefunHelper MineBot（核爆挖掘）
 * - SPHERICAL 球型范围找最近沙块（偏移表按距离升序）
 * - 瞬时破坏（一 tick 能挖完，如效率铲挖沙）时每 tick 循环发包，直到服务器确认在挖或达到发包上限
 * - 非瞬时方块只发一次 START，交给原版慢慢挖
 * - 冷却由 onBlockBreakingCooldown 清零（等价 SlimefunHelper setMiningCooldown(0)）
 * - reach 内没沙：优先 pickup 走去捡沙掉落物（边走边核爆，捡完即止不停下等），没掉落物就走最近沙块
 */
void nukerTick() {
    // SlimefunHelper MineBot onMineCommon 挖掘循环
    // 原则：核爆全程开启；掉落物用 Baritone pickup 收集，但不进入"等捡完"状态（V4.11 卡死根因）。
    int tryMine = 0;
    do {
        if (nukerTarget == null || !checkMineCondition(nukerTarget)) {
            nukerTarget = findNextMinePosSpherical();
        }
        if (nukerTarget == null) {
            // 核爆没沙：优先走去捡沙掉落物（边走边核爆，捡完即止不停下等），
            // 没掉落物就走最近沙块；全程不进入"等捡完"状态，避免卡死
            switch (NukerMoveLogic.decide(hasSandDropsInRadius(), findNearestSand(searchRadius.get()) != null, PathManagers.get().isPathing())) {
                case PICKUP -> {
                    PathManagers.get().pickupItems(AutoMineSand::isSandItem);
                }
                case MOVE_TO_SAND -> {
                    BlockPos nearest = findNearestSand(searchRadius.get());
                    // GoalGetToBlock：沙是普通可站方块（非潜影盒那种实体方块），可直达不绕圈
                    PathManagers.get().moveTo(nearest, false);
                }
                case WAIT -> {
                    // 正在寻路或确实没目标，等（不掉队）
                }
            }
            return;
        }

        // 朝向目标方块（SlimefunHelper: Direction.getFacing(shouldFacing).getOpposite()）
        Vec3d shouldFacing = nukerTarget.toCenterPos().subtract(mc.player.getEyePos());
        Direction dir = Direction.getFacing(shouldFacing).getOpposite();

        // 自动转头（可选项，默认关 = SlimefunHelper NO_BYPASS 防踢）
        if (nukerRotate.get()) {
            Vec3d targetCenter = Vec3d.ofCenter(nukerTarget);
            Vec3d eye = mc.player.getEyePos();
            double dx = targetCenter.x - eye.x;
            double dy = targetCenter.y - eye.y;
            double dz = targetCenter.z - eye.z;
            double distXZ = Math.sqrt(dx * dx + dz * dz);
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float pitch = (float) -Math.toDegrees(Math.atan2(dy, distXZ));
            mc.player.setYaw(yaw);
            mc.player.setPitch(pitch);
        }

        // 发包（冷却已被 onBlockBreakingCooldown 清零，等价 SlimefunHelper setMiningCooldown(0)）
        mc.interactionManager.updateBlockBreakingProgress(nukerTarget, dir);

        // 非瞬时破坏：只发一次 START，交给原版逐步挖
        if (!isInstantBreak(nukerTarget)) break;

        tryMine++;
    } while (!mc.interactionManager.isBreakingBlock() && tryMine < nukerMaxInstaMine.get());
}

/** SlimefunHelper checkDistanceAndCondition：距离内 + 是沙（跳过 double-break 检查） */
boolean checkMineCondition(BlockPos pos) {
    return isWithinReach(pos) && isSand(mc.world.getBlockState(pos).getBlock());
}

/** SlimefunHelper findNextMinePosSpherical：球型范围（偏移表按距离升序）找最近合法沙块 */
BlockPos findNextMinePosSpherical() {
    int range = nukerRange.get();
    ensureNukerOffsets(range);
    BlockPos center = mc.player.getSteppingPos().add(0, 1, 0);
    int lowest = nukerMinDy.get();
    int highest = nukerMaxDy.get();
    for (int[] v : nukerOffsets) {
        int y = v[1];
        if (y < lowest || y > highest) continue;
        BlockPos p = center.add(v[0], y, v[2]);
        if (checkMineCondition(p)) return p;
    }
    return null;
}
}
