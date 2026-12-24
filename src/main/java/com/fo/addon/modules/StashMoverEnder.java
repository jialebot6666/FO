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

public abstract class StashMoverEnder extends StashMoverPearl {
    protected StashMoverEnder(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 末影箱中转（V6.7p27，双号 + 三号共用） ====================

/**
 * 末影箱功能当前是否可用：开关打开 + 本号是搬运端（拉珍珠端不参与）+ 世界/玩家就绪。
 */
boolean enderUsable() {
    return enderEnabled.get() && isMoverRole() && mc.player != null && mc.world != null;
}

/**
 * 当前打开的是不是**我们要用的那台末影箱**（V6.7p27 引入，V6.7p29 修判定）。
 *
 * <p>⚠️ 不能再用 {@code getInventory() instanceof EnderChestInventory} 判断。客户端收到的
 * 只有 {@code OpenScreenS2CPacket(GENERIC_9X3)}，{@code HandledScreens} 会用
 * {@code GenericContainerScreenHandler.createGeneric9x3(syncId, inv)} 建界面，而那个工厂
 * 内部是 {@code new SimpleInventory(9 * 3)} —— <b>客户端永远看不到 {@code EnderChestInventory}</b>
 * （它只存在于服务端那一侧）。
 *
 * <p>旧判定因此恒为 false，实机表现为：打开末影箱 → 被判成「不是末影箱」→ 关掉 →
 * 下一 tick 再打开 → 再关掉 …… 一直循环到 15 秒超时。
 *
 * <p>现在按「界面形态 + 点击位置 + 方块类型」三重认定：9x3 通用容器（63 槽）、
 * 我们最后一次点击的就是 {@link #enderTarget}、而且那一格现在仍然是末影箱。
 * 这样既不会把普通箱子误认成末影箱（位置对不上），也不会被客户端背包类型骗到。
 */
boolean enderChestOpen() {
    if (enderTarget == null || !containerOpen()) return false;
    ScreenHandler handler = containerHandler();
    if (!StashMoveLogic.isEnderScreenShape(handler instanceof GenericContainerScreenHandler,
        handler == null ? 0 : handler.slots.size())) return false;
    if (!enderTarget.equals(openChest)) return false;  // 我们点的就是这一台
    return mc.world != null && mc.world.getBlockState(enderTarget).getBlock() == Blocks.ENDER_CHEST;
}

/**
 * 选出本次要用的末影箱（V6.7p30 混合模式：坐标优先 + 校验 + 自动扫描兜底）。
 *
 * <p>分区坐标填了就强制用那一台，但**必须校验那一格真的是末影箱**——
 * 被挪走 / 填错坐标时绝不能把货倒进普通箱子，报警一次并回退自动扫描。
 * 坐标留空（0,0,0）= 维持 p27 的自动扫描（就近找一台）。
 *
 * @param storageZone true = 存储区的末影箱（取货用）；false = 待取货箱区的（存货用）
 */
BlockPos resolveEnderTarget(boolean storageZone) {
    BlockPos coord = storageZone
        ? (mode.get() == Mode.TRIO ? trioEnderStoreChest.get() : enderStoreChest.get())
        : (mode.get() == Mode.TRIO ? trioEnderLootChest.get() : enderLootChest.get());
    boolean coordSet = coord != null && StashMoveLogic.isCoordSet(coord.getX(), coord.getY(), coord.getZ());
    if (coordSet) {
        boolean ok = mc.world != null && mc.world.getBlockState(coord).getBlock() == Blocks.ENDER_CHEST;
        if (ok) {
            debugMsg("[末影箱] 使用分区坐标指定的那台（" + (storageZone ? "存储区" : "取货区") + "）");
            return coord;
        }
        warnThrottled("末影箱分区坐标处不是末影箱（被挪走或填错？），本趟改用自动扫描");
    }
    return findNearbyEnderChest();
}

/**
 * 在玩家周围找最近的末影箱（V6.7p27）。
 *
 * <p>检测方式：以玩家脚所在格为中心、{@code 末影箱搜索半径}（默认 6 格）为半边长扫一个立方体，
 * 取欧氏距离最近的一台。用户场地是「预先放好、就在箱子旁边」，所以正常情况都在 1~2 格内。
 *
 * <p>结果带缓存：命中就复用（每 tick 校验方块还在）；**没命中也会缓存
 * {@link #ENDER_SCAN_TTL} tick**，避免每 tick 扫 13³ 个方块。
 */
BlockPos findNearbyEnderChest() {
    if (!enderUsable()) return null;
    if (enderChestCache != null) {
        if (mc.world.getBlockState(enderChestCache).getBlock() == Blocks.ENDER_CHEST) return enderChestCache;
        enderChestCache = null;   // 被拆了/换地方了
    }
    if (tick - enderChestCacheTick < ENDER_SCAN_TTL) return null;

    enderChestCacheTick = tick;
    int r = Math.max(2, enderSearchRadius.get());
    BlockPos base = mc.player.getBlockPos();
    BlockPos best = null;
    double bestD = Double.MAX_VALUE;
    for (int dx = -r; dx <= r; dx++) {
        for (int dy = -r; dy <= r; dy++) {
            for (int dz = -r; dz <= r; dz++) {
                BlockPos p = base.add(dx, dy, dz);
                if (mc.world.getBlockState(p).getBlock() != Blocks.ENDER_CHEST) continue;
                double d = base.getSquaredDistance(p);
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
        }
    }
    enderChestCache = best;
    if (best != null) {
        debugMsg("[末影箱] 附近找到一台，格距 " + String.format(Locale.ROOT, "%.1f", Math.sqrt(bestD))
            + "，眼→箱体 " + String.format(Locale.ROOT, "%.2f", eyeBoxDistance(best))
            + " 格（开箱距离 " + String.format(Locale.ROOT, "%.1f", openReach.get()) + "）");
    }
    return best;
}

void invalidateEnderCache() {
    enderChestCache = null;
    enderChestCacheTick = 0;
}

/** 背包里还有没有「该存进末影箱」的东西（珍珠永远不存）。 */
boolean hasLootToDeposit() {
    if (mc.player == null) return false;
    var inv = mc.player.getInventory();
    for (int i = 0; i < 36; i++) {
        ItemStack stack = inv.getStack(i);
        if (stack.isEmpty()) continue;
        if (StashMoveLogic.shouldStoreInEnder(Registries.ITEM.getId(stack.getItem()).toString())) return true;
    }
    return false;
}

/**
 * 背包满时：如果开着末影箱、附近有末影箱、本趟还没存过 → 切到「存末影箱」。
 *
 * @return true = 本 tick 已经切状态，调用方不要再往下走
 */
boolean tryEnterEnderPut(Runnable enterState) {
    if (!enderUsable() || enderPutDone) return false;
    if (!hasLootToDeposit()) return false;
    BlockPos ender = resolveEnderTarget(false);
    if (ender == null) return false;
    enderTarget = ender;
    enderStateStart = tick;
    enderCloseCount = 0;
    enderOpenLogged = false;
    closeScreen();
    enterState.run();
    debugMsg("[末影箱] 背包满 → 先把货存进附近末影箱（眼→箱体 "
        + String.format(Locale.ROOT, "%.2f", eyeBoxDistance(ender)) + " 格 / 开箱距离 "
        + String.format(Locale.ROOT, "%.1f", openReach.get()) + "，"
        + (eyeBoxDistance(ender) <= openReach.get() ? "够得着" : "需要走近") + "）");
    return true;
}

/**
 * 到存储区、背包已经卸空时：如果本趟存过末影箱、还没取过 → 切到「取末影箱」。
 *
 * <p>注意：末影箱内容只有服务端知道（客户端方块实体里没有），所以「取」必须打开一次才知道空不空，
 * 空箱会多一次开箱动作，这是可接受的。
 *
 * @return true = 本 tick 已经切状态
 */
boolean tryEnterEnderTake(Runnable enterState) {
    if (!enderUsable() || !enderPutDone || enderTakeDone) return false;
    BlockPos ender = resolveEnderTarget(true);
    if (ender == null) return false;
    enderTarget = ender;
    enderStateStart = tick;
    enderCloseCount = 0;
    enderOpenLogged = false;
    enterState.run();
    debugMsg("[末影箱] 背包卸空 → 去把末影箱里的货取出来（眼→箱体 "
        + String.format(Locale.ROOT, "%.2f", eyeBoxDistance(ender)) + " 格 / 开箱距离 "
        + String.format(Locale.ROOT, "%.1f", openReach.get()) + "）");
    return true;
}

/** 存末影箱的一 tick：返回 false = 结束（调用方切回原状态）。 */
boolean enderPutTick() {
    if (enderTarget == null || mc.world.getBlockState(enderTarget).getBlock() != Blocks.ENDER_CHEST) {
        enderPutDone = true;
        return false;
    }
    if (tick - enderStateStart > ENDER_STATE_TIMEOUT) {
        closeScreen();
        enderPutDone = true;
        warning("末影箱存货超时（" + (ENDER_STATE_TIMEOUT / 20) + " 秒），本趟不再存");
        return false;
    }
    if (!enderChestOpen()) {
        if (containerOpen()) {
            // 上一个容器还没关干净（或手动开了别的箱子）：关掉重开，但不允许无限循环
            if (++enderCloseCount > ENDER_CLOSE_LIMIT) {
                closeScreen();
                enderPutDone = true;
                warning("末影箱界面识别异常（连续关掉 " + enderCloseCount
                    + " 次非末影箱界面），本趟跳过中转；请确认末影箱位置没有被别的箱子挡住");
                return false;
            }
            debugMsg("[末影箱] 当前界面不是那台末影箱，先关掉（第 " + enderCloseCount + " 次）");
            closeScreen();
            cooldown = 5;
            return true;
        }
        if (!hasLootToDeposit()) {
            enderPutDone = true;
            return false;
        }
        goOpenChest(enderTarget, false);
        // 四周确实没有「站过去够得着」的格子：立即降级，不要干等超时
        if (chestNoSpot.contains(enderTarget)) {
            closeScreen();
            enderPutDone = true;
            warning("末影箱四周没有可站的格子（或都超出开箱距离 "
                + String.format(Locale.ROOT, "%.1f", openReach.get()) + " 格），本趟跳过中转");
            return false;
        }
        // 末影箱打不开就降级（不能让它触发 openChestAt 的「连续 8 次」硬停）
        if (openAttempts >= 5) {
            closeScreen();
            enderPutDone = true;
            warning("末影箱打不开（已点 5 次），本趟跳过中转");
            return false;
        }
        return true;
    }
    if (!enderOpenLogged) {
        enderOpenLogged = true;
        enderCloseCount = 0;
        debugMsg("[末影箱] 界面已就绪（9x3 / 63 槽），开始存货");
    }
    // V6.7p34：1 tick 瞬时存取 —— 全部可存物品一次点完，随即结束本状态；
    // 末影箱中途装满时多出的点击会被服务端拒收（无副作用），剩余货物由正常卸货流程处理。
    if (oneTickTransfer.get()) {
        boolean full = containerIsFull();
        if (!full) depositAllInOneTick();
        closeScreen();
        enderPutDone = true;
        progress();
        if (full) warning("末影箱已满（27 格），剩下的货继续背着走");
        return false;
    }
    // 容量上限：27 格全满就停手，剩下的继续背着走（到存储区照常卸）
    if (containerIsFull()) {
        closeScreen();
        enderPutDone = true;
        warning("末影箱已满（27 格），剩下的货继续背着走");
        return false;
    }
    int slot = findEnderDepositSlot();
    if (slot < 0) {
        closeScreen();
        enderPutDone = true;
        return false;
    }
    clickSlot(slot, SlotActionType.QUICK_MOVE);
    cooldown = Math.max(1, clickDelay.get());
    progress();
    return true;
}

/** 取末影箱的一 tick：返回 false = 结束（调用方切回卸货）。 */
boolean enderTakeTick() {
    if (enderTarget == null || mc.world.getBlockState(enderTarget).getBlock() != Blocks.ENDER_CHEST) {
        enderTakeDone = true;
        return false;
    }
    if (tick - enderStateStart > ENDER_STATE_TIMEOUT) {
        closeScreen();
        enderTakeDone = true;
        warning("末影箱取货超时（" + (ENDER_STATE_TIMEOUT / 20) + " 秒），剩余货物留在箱里");
        return false;
    }
    if (!enderChestOpen()) {
        if (containerOpen()) {
            if (++enderCloseCount > ENDER_CLOSE_LIMIT) {
                closeScreen();
                enderTakeDone = true;
                warning("末影箱界面识别异常（连续关掉 " + enderCloseCount
                    + " 次非末影箱界面），剩余货物留在箱里；请确认存储区末影箱位置");
                return false;
            }
            debugMsg("[末影箱] 当前界面不是那台末影箱，先关掉（第 " + enderCloseCount + " 次）");
            closeScreen();
            cooldown = 5;
            return true;
        }
        goOpenChest(enderTarget, false);
        if (chestNoSpot.contains(enderTarget)) {
            closeScreen();
            enderTakeDone = true;
            warning("末影箱四周没有可站的格子（或都超出开箱距离 "
                + String.format(Locale.ROOT, "%.1f", openReach.get()) + " 格），剩余货物留在箱里");
            return false;
        }
        if (openAttempts >= 5) {
            closeScreen();
            enderTakeDone = true;
            warning("末影箱打不开（已点 5 次），剩余货物留在箱里");
            return false;
        }
        return true;
    }
    if (!enderOpenLogged) {
        enderOpenLogged = true;
        enderCloseCount = 0;
        debugMsg("[末影箱] 界面已就绪（9x3 / 63 槽），开始取货");
    }
    // V6.7p34：1 tick 瞬时存取 —— 全部非空槽位一次点完，随即结束本状态回卸货。
    // 背包中途装满时多出的点击会被服务端拒收（无副作用），取剩的货留在末影箱下一趟继续。
    if (oneTickTransfer.get()) {
        boolean room = findEmptyPlayerSlotInHandler() >= 0;
        boolean any = room && withdrawAllInOneTick();
        closeScreen();
        enderTakeDone = true;
        progress();
        if (!room) warning("背包已满，取不了末影箱（请检查存储箱是否够空）");
        else if (!any) debugMsg("[末影箱] 是空的（本趟没存进去？），跳过");
        return false;
    }
    if (containerEmpty()) {
        closeScreen();
        enderTakeDone = true;
        debugMsg("[末影箱] 是空的（本趟没存进去？），跳过");
        return false;
    }
    // 背包放不下就先停（正常流程：卸空后才来取，36 格 ≥ 末影箱 27 格）
    if (findEmptyPlayerSlotInHandler() < 0) {
        closeScreen();
        enderTakeDone = true;
        warning("背包已满，取不了末影箱（请检查存储箱是否够空）");
        return false;
    }
    int slot = findEnderWithdrawSlot();
    if (slot < 0) {
        closeScreen();
        enderTakeDone = true;
        return false;
    }
    clickSlot(slot, SlotActionType.QUICK_MOVE);
    cooldown = Math.max(1, clickDelay.get());
    progress();
    return true;
}

/** 末影箱界面里，背包部分第一个「可存入」的槽位（珍珠除外）。 */
int findEnderDepositSlot() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return -1;
    int size = handler.slots.size();
    for (int i = size - 36; i < size; i++) {
        ItemStack stack = handler.getSlot(i).getStack();
        if (stack.isEmpty()) continue;
        if (StashMoveLogic.shouldStoreInEnder(Registries.ITEM.getId(stack.getItem()).toString())) return i;
    }
    return -1;
}

/** 末影箱容器部分第一个非空槽位（逐格 QUICK_MOVE 到背包）。 */
int findEnderWithdrawSlot() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return -1;
    int size = handler.slots.size();
    for (int i = 0; i < size - 36; i++) {
        if (!handler.getSlot(i).getStack().isEmpty()) return i;
    }
    return -1;
}

/** 末影箱界面里还有没有空的背包槽位。 */
int findEmptyPlayerSlotInHandler() {
    ScreenHandler handler = containerHandler();
    if (handler == null) return -1;
    int size = handler.slots.size();
    for (int i = size - 36; i < size; i++) {
        if (handler.getSlot(i).getStack().isEmpty()) return i;
    }
    return -1;
}

/** 本趟结束（卸货完成）时清掉末影箱标记，下一趟重新来。 */
void resetEnderTrip() {
    enderPutDone = false;
    enderTakeDone = false;
    enderTarget = null;
    enderStateStart = 0;
    enderCloseCount = 0;
    enderOpenLogged = false;
}
}
