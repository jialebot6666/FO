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

public abstract class StashMoverDual extends StashMoverEnder {
    protected StashMoverDual(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 双号搬运状态机 ====================

void tickDualMover() {
    if (moverState != MoverState.STUCK && tick - lastProgressTick > 2400) {
        enterStuck("长时间没有进展（2 分钟无有效动作）");
        return;
    }
    switch (moverState) {
        case ZONE_CHECK -> dualZoneCheck();
        case LOOT -> dualLoot();
        case ENDER_PUT -> dualEnderPut();
        case ENDER_TAKE -> dualEnderTake();
        case SEND -> dualSend();
        case WAIT_ACK -> dualWaitAck();
        case WAIT_TELEPORT -> dualWaitTeleport();
        case ARRIVE_WAIT -> dualArriveWait();
        case SETTLE -> dualSettle();
        case UNLOAD -> dualUnload();
        case TAKE_PEARL -> dualTakePearl();
        case THROW -> dualThrow();
        case PUT_BACK -> dualPutBack();
        case CONFIRM_PEARL -> dualConfirmPearl();
        case SUICIDE_PREP -> dualSuicidePrep();
        case SUICIDE_LAVA -> dualSuicideLava();
        case DEAD_WAIT -> dualDeadWait();
        case REFILL -> dualRefill();
        case STUCK -> tickStuck();
    }
}

// ==================== 双号：入口判区（V6.7p17） ====================

/**
 * 先判「我在哪一侧」，再决定从路线的哪一段进场。
 *
 * <p>不判区的后果很直接：站在存储区开模块，状态机从 {@code LOOT} 起步 ——
 * 自动搜索会在脚下把存储箱当待搬运箱搬走，单箱 / 框选则直接寻路去源区。
 *
 * <p>判据与三号同源：
 * <ul>
 *   <li><b>单箱 / 框选</b>本来就有源区坐标 → 直接用
 *       {@link StashMoveLogic#nearerZone} 双锚点取近；</li>
 *   <li><b>自动搜索</b>没有源区锚点（语义就是「在重生点脚下搜箱子」）→
 *       退化成「离存储侧任一锚点 ≤ 判定半径」。</li>
 * </ul>
 *
 * <p>⚠️ 日志里只打距离，不打坐标（无政府服防泄露，`NoCoordinatesInLogsTest` 会盯）。
 */
void dualZoneCheck() {
    BlockPos store = storeChest.get();
    if (store.equals(BlockPos.ORIGIN)) {
        enterStuck("请先设置存储箱位置");
        return;
    }
    BlockPos source = dualSourceAnchor();
    StashMoveLogic.Zone zone;
    if (source != null) {
        zone = StashMoveLogic.nearerZone(mc.player.getX(), mc.player.getZ(),
            source.getX() + 0.5, source.getZ() + 0.5,
            store.getX() + 0.5, store.getZ() + 0.5);
        debugMsg("[双号][判区] 双锚点取近：离源区 " + distText(source)
            + "，离存储区 " + distText(store));
    } else {
        double d = nearestStoreAnchorDistanceXZ();
        zone = StashMoveLogic.storeZoneByDistance(d, dualZoneRadius.get());
        debugMsg("[双号][判区] 自动搜索按半径兜底：离存储侧最近 "
            + (d == Double.MAX_VALUE ? "未配置锚点" : numberText(d) + " 格")
            + "，判定半径 " + dualZoneRadius.get() + " 格");
    }
    if (zone == StashMoveLogic.Zone.STORE) {
        info("判定在存储区：先卸货、补回程票，再自杀回待搬运箱区");
        dualArriveWaitStart = tick;
        dualSettleStart = 0;
        moverState = MoverState.ARRIVE_WAIT;
        cooldown = PACE_STEP;
    } else {
        debugMsg("[双号][判区] 判定在待搬运箱区，开始取货");
        moverState = MoverState.LOOT;
        cooldown = 0;
    }
    progress();
}

void dualLoot() {
    // 背包满优先：先试着塞进附近末影箱（V6.7p27），塞不了再去发请求
    if (inventoryFull()) {
        if (tryEnterEnderPut(() -> moverState = MoverState.ENDER_PUT)) return;
        closeScreen();
        moverState = MoverState.SEND;
        return;
    }
    if (containerOpen()) {
        StashMoveLogic.TakeOutcome outcome = takeFromContainer();
        if (outcome == StashMoveLogic.TakeOutcome.TAKEN) return;

        closeScreen();
        // V6.7p21：箱子里有东西、只是没有我们要的（例如「只拿潜影盒」遇到普通物资箱）。
        // 这种情况**不能**拉黑，否则整趟都不会再来看它；只跳过一小段时间。
        if (outcome == StashMoveLogic.TakeOutcome.NO_MATCH) {
            skipChest(openChest);
            openChest = null;
            cooldown = PACE_STEP;
            return;
        }

        // 当前箱子确实空了
        if (chestMode.get() == ChestMode.SINGLE && waitForFill.get() && !finalTrip) {
            refillStartTick = tick;
            moverState = MoverState.REFILL;
            info("待搬运箱已空，等待刷新…");
            return;
        }
        blacklistChest(openChest);
        openChest = null;
        return;
    }

    if (inventoryFull()) {
        if (tryEnterEnderPut(() -> moverState = MoverState.ENDER_PUT)) return;
        moverState = MoverState.SEND;
        return;
    }

    BlockPos chest = nextLootChest();
    if (chest == null) {
        if (filteredCount() > 0) {
            warnFiltered();
        } else {
            warnThrottled("箱子搜索半径内没有待搬运箱，请检查重生点是否在箱子旁边");
        }
        return;
    }
    if (!goOpenChest(chest)) return;
}

/** 双号：把货存进附近末影箱（V6.7p27）。 */
void dualEnderPut() {
    if (!enderPutTick()) {
        moverState = MoverState.LOOT;
        cooldown = PACE_STEP;
        debugMsg("[末影箱] 存货结束，回取货");
    }
}

/** 双号：到存储区后把末影箱里的货取出来（V6.7p27）。 */
void dualEnderTake() {
    if (!enderTakeTick()) {
        moverState = MoverState.UNLOAD;
        cooldown = PACE_STEP;
        debugMsg("[末影箱] 取货结束，回卸货");
    }
}

void dualSend() {
    if (targetPlayer.get().isBlank()) {
        enterStuck("请先填写搬运目标玩家 ID");
        return;
    }
    sendPullRequest(targetPlayer.get());
    if (waitAck.get()) {
        moverState = MoverState.WAIT_ACK;
    } else {
        startTeleportWait();
    }
}

/** 等确认/等落地超时后的「原样重发」：N 不递增，避免搭档按新数字再点一次门、多触一颗珍珠。 */
void resendPullRequest(String target) {
    if (target == null || target.isBlank() || mc.player == null) return;
    sendPrivate(target, PeerMessageLogic.buildRequest(keyword.get(), expectedN));
    debugMsg("原样重发「" + keyword.get() + expectedN + "」给 " + target);
    progress();
}

/** 进入「等被拉走」：先松键、停路 —— 绝不在源区就开始走向存储区的柱子。 */
void startTeleportWait() {
    releaseMovementKeys();
    PathManagers.get().stop();
    clearPathTarget();
    closeScreen();
    dualTeleportWaitStart = tick;
    dualTeleportResends = 0;
    moverState = MoverState.WAIT_TELEPORT;
    progress();
    debugMsg("[双号][拉我] 已发出请求，原地等被拉走（" + teleportWaitTimeout.get() + " tick 没走就重发）");
}

void dualWaitAck() {
    // 搭档可能先拉人再回「收到」：先看有没有已经被拉走，别错过落点
    if (dualTeleportJumpedNow()) {
        onDualArrived();
        return;
    }
    if (ackReceived) {
        startTeleportWait();
        return;
    }
    if (tick - lastSendTick > 300) {
        if (resendCount < 3) {
            resendCount++;
            sendPullRequest(targetPlayer.get());
            debugMsg("等确认超时，第 " + resendCount + " 次重发「拉我N」");
        } else {
            enterStuck("等待搭档确认超时（已重发 3 次）");
        }
    }
}

/** 这一 tick 是否刚被珍珠拉走（水平突跳 > 32 格）。 */
boolean dualTeleportJumpedNow() {
    if (lastPos == null || mc.player == null) return false;
    Vec3d now = mc.player.getEntityPos();
    return StashMoveLogic.teleportJumped(lastPos.x, lastPos.z, now.x, now.z, 32);
}

/** 落地统一收尾：清队列、停路、松键，进到达静默（对齐三号的 WAIT_TELEPORT 收尾）。 */
void onDualArrived() {
    closeScreen();
    releaseMovementKeys();
    PathManagers.get().stop();
    clearPathTarget();
    blacklist.clear();
    chestApproachCache.clear();
    chestNoSpot.clear();
    chestFailedSpots.clear();
    storageFullWaitStart = 0;
    skippedUntil.clear();
    chestQueue.clear();
    queueIndex = 0;
    openChest = null;
    openAttempts = 0;
    trapdoorClickAttempts = 0;
    throwSub = 0;
    throwRetries = 0;
    dualArriveWaitStart = tick;
    dualSettleStart = 0;
    moverState = MoverState.ARRIVE_WAIT;
    info("已到达存储区，先等 " + (ARRIVE_WAIT_TICKS / 20) + " 秒让区块加载");
    progress();
}

/**
 * 等被拉走（V6.7p14 新增，对应三号的 {@code trioWaitTeleport}）。
 *
 * <p>⚠️ 这一步<b>绝对不能走路</b>：此时人还在待搬运箱区，存储区区块没加载，
 * {@link #pearlStandSpot} 必然返回空，旧代码就会把活板门当归宿点开始跨图寻路；
 * 被珍珠拉过去之后 Baritone 那条旧路径还活着，人就会顺着它往回走 ——
 * 用户实机看到的「拉回来不储存、反而寻路回去」就是这里来的。
 */
void dualWaitTeleport() {
    releaseMovementKeys();
    if (PathManagers.get().isPathing()) PathManagers.get().stop();

    if (dualTeleportJumpedNow()) {
        onDualArrived();
        return;
    }

    if (tick - dualTeleportWaitStart > teleportWaitTimeout.get()) {
        if (dualTeleportResends < 3) {
            dualTeleportResends++;
            dualTeleportWaitStart = tick;
            warning("还没被拉过去（" + teleportWaitTimeout.get() + " tick 超时），第 "
                + dualTeleportResends + " 次重发「拉我" + expectedN + "」");
            resendPullRequest(targetPlayer.get());
        } else {
            enterStuck("等待被拉走超时（已重发 3 次）：检查搭档是否在线、珍珠点是否填对、腔室里有没有你的珍珠");
        }
    }
}

/** 到达静默（V6.7p14，对齐三号的 ARRIVE_WAIT）：落地后什么都不碰，等区块同步完。 */
void dualArriveWait() {
    releaseMovementKeys();
    if (PathManagers.get().isPathing()) PathManagers.get().stop();
    long waited = tick - dualArriveWaitStart;
    if (waited < ARRIVE_WAIT_TICKS) {
        if (debug.get() && waited % 20 == 0) {
            debugMsg("[双号][到达] 等待加载 " + (waited / 20) + "/" + (ARRIVE_WAIT_TICKS / 20) + " 秒");
        }
        return;
    }
    dualSettleStart = tick;
    moverState = MoverState.SETTLE;
    cooldown = PACE_STEP;
    debugMsg("[双号][到达] 加载完成，开始脱离气泡柱");
}

/**
 * 脱离气泡柱（V6.7p14）。
 *
 * <p>被珍珠拉过来时人是泡在水柱里/站在活板门上的，这时候直接开存储箱会因距离和视线都不对
 * 而点不开。这里只做「离开水柱」，<b>不把人硬拽到柱子旁</b>——卸货不需要站位，
 * 只有投珍珠才需要（那一步由 {@code tickThrowSequence} 的 settlePosition 负责）。
 */
/**
 * 脱离气泡柱（V6.7p19 与三号对齐）。
 *
 * <p>⚠️ 旧实现是双号自己写的一套：只 `pearlStandSpot` + `walkToPrecise`，**从来不去开活板门**。
 * 而实机里「搭档点完门，门是关着的」——人被拉到活板门<b>下面</b>时，气泡柱一直往上顶、
 * 头顶是关着的门，Baritone 又在水里来回作废路径，表现就是贴着门底反复浮沉、240 tick 后报警。
 *
 * <p>现在直接复用三号那套 {@link #settlePosition}：人在柱子里且门关着 → 先点开门；
 * 近距离用短按前进 + 跳（水里一直按），走不动再交给寻路。三号一直是这条链，实机没问题。
 */
void dualSettle() {
    BlockPos stand = trapdoor.get();
    if (stand.equals(BlockPos.ORIGIN)) {
        enterStuck("请先设置搬运活板门位置");
        return;
    }
    BlockPos feet = mc.player.getBlockPos();
    boolean inColumn = mc.player.isTouchingWater() || feet.equals(stand);
    if (!inColumn) {
        debugMsg("[双号][脱离] 已离开气泡柱，去卸货");
        dualSettleStart = 0;
        moverState = MoverState.UNLOAD;
        cooldown = PACE_SETTLE_DONE;
        return;
    }
    if (dualSettleStart == 0) dualSettleStart = tick;
    if (tick - dualSettleStart > 300) {
        enterStuck("被拉过来后卡在气泡柱里出不来（检查活板门能不能从里面点开）");
        return;
    }
    if (!settlePosition(stand)) return;   // 开门 / 短按走位都在里面
    debugMsg("[双号][脱离] 已离开气泡柱，去卸货");
    dualSettleStart = 0;
    moverState = MoverState.UNLOAD;
    cooldown = PACE_SETTLE_DONE;
}

void dualTakePearl() {
    // 气泡柱里已经有自己的珍珠就不用再投一颗（省珍珠、也避免重复投放触发）
    if (ownPearlInColumn(trapdoor.get().down(1))) {
        closeScreen();
        moverState = MoverState.PUT_BACK;
        return;
    }
    if (countPearls() > 0) {
        closeScreen();
        moverState = MoverState.THROW;
        return;
    }
    BlockPos chestPos = pearlChest.get();
    if (chestPos.equals(BlockPos.ORIGIN)) {
        enterStuck("请先设置珍珠箱位置");
        return;
    }
    if (containerOpen()) {
        int slot = findPearlSlotInContainer();
        if (slot < 0) {
            closeScreen();
            enterStuck("珍珠箱里没有珍珠");
            return;
        }
        clickSlot(slot, SlotActionType.QUICK_MOVE);
        cooldown = Math.max(1, clickDelay.get());
        return;
    }
    if (!goOpenChest(chestPos)) return;
}

void dualThrow() {
    BlockPos stand = trapdoor.get();
    if (stand.equals(BlockPos.ORIGIN)) {
        enterStuck("请先设置搬运活板门位置");
        return;
    }
    // V6.7p13：双号复用和 1号同一套投掷子流程（脱离→开活板门→站正前方→贴边→投→判定→后退）。
    // V6.7p18：投完**先确认腔室**再还余量 —— 用户口径「成功之后再放回珍珠」。
    // 旧顺序（投→还→确认）在确认失败时珍珠已经还回箱子，得再跑一趟珍珠箱才能重投。
    ThrowSeq r = tickThrowSequence(stand, () -> {
        releaseSneak();
        startPearlConfirm("投掷完成");
    });
    if (r == ThrowSeq.NO_PEARL) {
        moverState = MoverState.TAKE_PEARL;
    }
}

void dualPutBack() {
    if (countPearls() == 0) {
        closeScreen();
        afterPutBack();
        return;
    }
    if (containerOpen()) {
        // 珍珠箱塞满珍珠时放不回去，直接跳过（misaka 同款分支）
        if (containerIsFull()) {
            closeScreen();
            afterPutBack();
            return;
        }
        int slot = findPearlSlotInInventory();
        if (slot < 0) {
            closeScreen();
            afterPutBack();
            return;
        }
        clickSlot(slot, SlotActionType.QUICK_MOVE);
        cooldown = Math.max(1, clickDelay.get());
        return;
    }
    BlockPos chestPos = pearlChest.get();
    if (chestPos.equals(BlockPos.ORIGIN)) {
        enterStuck("请先设置珍珠箱位置");
        return;
    }
    if (!goOpenChest(chestPos)) return;
}

/**
 * 还完余量之后去哪（V6.7p18）。
 *
 * <p>新顺序是「投 → 确认 → 还」，所以正常走到这里 {@code pearlConfirmedTick > 0}，直接进自杀等待；
 * 只有“腔室里那颗珍珠其实是别人放的”这类极端情况才会没确认过，那就回去补确认 ——
 * 没票绝不自杀。
 */
void afterPutBack() {
    if (pearlConfirmedTick > 0) {
        moverState = MoverState.SUICIDE_PREP;
        cooldown = 20;
    } else {
        startPearlConfirm("余量已还，回程票未确认");
    }
}

/** 投掷与还珍珠都做完了 → 进入「确认回程票」（V6.7p14）。 */
void startPearlConfirm(String reason) {
    closeScreen();
    pearlConfirmStreak = 0;
    pearlConfirmStart = tick;
    moverState = MoverState.CONFIRM_PEARL;
    cooldown = PACE_STEP;
    debugMsg("[双号][回程票] " + reason + "，开始确认腔室里的珍珠");
}

/**
 * 确认回程票（V6.7p14，用户口径：和 3 号一样，确认腔室里真有珍珠才允许计时自杀）。
 *
 * <p>为什么要连续 {@link #PEARL_CONFIRM_TICKS} tick：珍珠实体是服务端同步过来的，
 * 投出去那一两 tick 客户端还看不到，看一帧就判「有」会误判。
 * 确认不到就重投（最多 3 次），绝不带着一张空票去死。
 */
void dualConfirmPearl() {
    BlockPos stand = trapdoor.get();
    if (stand.equals(BlockPos.ORIGIN)) {
        enterStuck("请先设置搬运活板门位置");
        return;
    }
    if (ownPearlInColumn(stand.down(1))) {
        pearlConfirmStreak++;
        if (StashMoveLogic.pearlConfirmed(pearlConfirmStreak, PEARL_CONFIRM_TICKS)) {
            pearlConfirmedTick = tick;
            int delay = suicideDelay.get();
            info("回程票已确认（腔室里检测到自己的珍珠），" + (delay / 20) + " 秒后自杀");
            // 确认成功之后才处理余量：还有珍珠就去还，没有就直接等自杀
            if (countPearls() > 0) {
                moverState = MoverState.PUT_BACK;
                cooldown = PACE_STEP;
            } else {
                moverState = MoverState.SUICIDE_PREP;
                cooldown = 20;
            }
        }
        return;
    }
    pearlConfirmStreak = 0;
    if (tick - pearlConfirmStart > PEARL_CONFIRM_TIMEOUT) {
        pearlConfirmRetries++;
        if (pearlConfirmRetries > 3) {
            enterStuck("投出去的珍珠一直不在腔室里（已重投 " + (pearlConfirmRetries - 1)
                + " 次），请手动检查活板门/水柱结构");
            return;
        }
        warning("腔室里没检测到自己的珍珠，先补一颗再重投（第 " + pearlConfirmRetries + " 次）");
        // 用户口径：检测到腔室没珍珠 → 先取珍珠，再投放；投不进就再取再投。
        // 背包里还有珍珠时 TAKE_PEARL 会自动跳过开箱、直接进 THROW。
        throwSub = 0;
        throwRetries = 0;
        moverState = MoverState.TAKE_PEARL;
        cooldown = PACE_STEP;
    }
}

void dualUnload() {
    BlockPos store = storeChest.get();
    if (store.equals(BlockPos.ORIGIN)) {
        enterStuck("请先设置存储箱位置");
        return;
    }
    if (!containerOpen()) {
        if (!hasItemsToUnload()) {
            finishDualUnload();
            return;
        }
        // V6.7p25：和取货/珍珠箱统一走 goOpenChest（走到箱子旁落脚点就停，不上箱子）。
        // 之前这里直连 openChestAt —— 它只在「已经够得着」时点击，不会走过去，
        // 被拉到存储区后只要离箱子 >3.5 格就会原地空转（双号专属漏洞）。
        if (!goOpenChest(store)) return;
        return;
    }
    // V6.7p35：1 tick 批量会把存储箱瞬间倒满，漏斗吸走需要时间 —— 等待而不是关模块/卡死
    if (containerIsFull()) {
        if (waitStorageDrain(store)) return;
        storageFullWaitStart = 0;
        closeScreen();
        if (closeWhenFull.get()) {
            info("存储箱已满超过 " + (STORAGE_FULL_WAIT_LIMIT / 20) + " 秒，自动关闭模块");
            toggle();
        } else {
            enterStuck("存储箱超过 " + (STORAGE_FULL_WAIT_LIMIT / 20) + " 秒仍满，请检查漏斗");
        }
        return;
    }
    storageFullWaitStart = 0;   // 有空位了：清等待计时，下次满仓重新计
    // V6.7p34：1 tick 瞬时存取 —— 全部可卸物品一次点完；没点过就按「卸完了」收尾
    if (oneTickTransfer.get()) {
        if (!unloadAllInOneTick()) {
            closeScreen();
            finishDualUnload();
            return;
        }
        return;   // cooldown 已在批量里压到 2 tick，等服务端确认后再看下一步
    }
    int slot = findInventorySlotToUnload();
    if (slot < 0) {
        closeScreen();
        // ⚠️ V6.7p31 修复：这是双号卸货的主出口（最后一格 QUICK_MOVE 后界面还开着，
        // 下一 tick 就会走到这里）。p27 只给「界面没开」的出口接了末影箱取货，
        // 这个出口直接 onUnloadDone() → 跳过取货 → 直接进投珍珠，还打出
        // 「附近没找到末影箱？」的误导报警。现在统一走 finishDualUnload()。
        finishDualUnload();
        return;
    }
    unloadedSomething = true;
    clickSlot(slot, SlotActionType.QUICK_MOVE);
    cooldown = Math.max(1, clickDelay.get());
    progress();
}

/**
 * 双号卸货收尾（V6.7p31）：dualUnload 的**所有**「卸完了」出口都走这里。
 *
 * <p>顺序固定：先问末影箱要不要取货（本趟存过且还没取）→ 取完回 UNLOAD 再卸一轮 →
 * 全部落袋才真正收尾进投珍珠。收尾只有一个实现，杜绝「改一处漏一处」。
 */
void finishDualUnload() {
    if (tryEnterEnderTake(() -> moverState = MoverState.ENDER_TAKE)) return;
    onUnloadDone();
}

void onUnloadDone() {
    if (unloadedSomething) StashStats.get().addTrip();
    unloadedSomething = false;
    if (enderPutDone && !enderTakeDone) {
        warning("本趟末影箱里的货没取出来（存储区附近没找到末影箱？可填「存储区末影箱位置」坐标指定），会留到下一趟");
    }
    resetEnderTrip();
    invalidateEnderCache();
    if (finalTrip) {
        info("最后一趟运输完成（" + StashStats.get().displayText() + "），关闭模块");
        toggle();
        return;
    }
    // V6.7p25：每趟卸完都把「趟数 + 盒数」报一次，方便实机核对统计
    info("本趟卸货完成：本次共 " + StashStats.get().displayText());
    // V6.7p14：卸完货才去投「回程票」——货先落袋，投掷链路再出问题也不会把货背死。
    pearlConfirmedTick = 0;
    pearlConfirmStreak = 0;
    pearlConfirmRetries = 0;
    throwSub = 0;
    throwRetries = 0;
    moverState = MoverState.TAKE_PEARL;
    cooldown = PACE_SETTLE_DONE;
    debugMsg("[双号][卸货] 完成，去珍珠箱取珍珠充回程票");
}

void dualSuicidePrep() {
    // V6.7p14：**没确认回程票就不许自杀**。确认不到时退回重投，不拿号去赌。
    if (pearlConfirmedTick <= 0) {
        warning("还没确认腔室里有自己的珍珠（回程票没生效），先不自杀，回去重投");
        pearlConfirmStart = tick;
        pearlConfirmStreak = 0;
        moverState = MoverState.CONFIRM_PEARL;
        return;
    }
    // 3C3U 的硬要求：确认之后还要等 ≥600 tick，否则那颗珍珠会被服务器吞掉。
    int delay = suicideDelay.get();
    if (!StashMoveLogic.canSuicide(tick, pearlConfirmedTick, delay)) {
        long waited = tick - pearlConfirmedTick;
        if (debug.get() && waited % 100 == 0) {
            info("【搬运】回程票确认后等待 " + (waited / 20) + "/" + (delay / 20) + " 秒");
        }
        return;
    }
    closeScreen();
    if (suicideMode.get() == SuicideMode.COMMAND) {
        runSuicideCommand();
        moverState = MoverState.DEAD_WAIT;
        cooldown = 40;
        return;
    }
    moverState = MoverState.SUICIDE_LAVA;
}

void dualSuicideLava() {
    if (mc.player.isDead()) {
        moverState = MoverState.DEAD_WAIT;
        return;
    }
    if (cachedLava == null || tick - lavaScanTick > 200) {
        lavaScanTick = tick;
        cachedLava = findNearestLava(mc.player.getBlockPos(), lavaRadius.get());
        if (cachedLava == null) {
            warning("附近没有找到岩浆，改用指令自杀");
            releaseForward();
            runSuicideCommand();
            moverState = MoverState.DEAD_WAIT;
            cooldown = 40;
            return;
        }
    }
    double distSq = mc.player.getBlockPos().getSquaredDistance(cachedLava);
    if (distSq <= 16) {
        faceBlock(cachedLava);
        forwardHeld = true;
        mc.options.forwardKey.setPressed(true);
        return;
    }
    if (!PathManagers.get().isPathing()) PathManagers.get().moveTo(cachedLava, true);
}

void dualDeadWait() {
    if (mc.player.isDead()) {
        mc.player.requestRespawn();
        releaseForward();
        // V6.7p14：重生后多等 2 秒——重生点的区块/箱子还没同步就开始搜箱会白跑一趟
        pearlConfirmedTick = 0;
        pearlConfirmStreak = 0;
        pearlConfirmRetries = 0;
        lastPearlThrowTick = 0;
        clearPathTarget();
        moverState = MoverState.LOOT;
        cooldown = 40;
        debugMsg("[双号][重生] 已重生，等区块加载后继续取货");
    }
}

void dualRefill() {
    BlockPos chestPos = targetChest.get();
    if (chestPos.equals(BlockPos.ORIGIN)) {
        enterStuck("单箱子模式请先设置目标箱子位置");
        return;
    }
    if (!(mc.world.getBlockState(chestPos).getBlock() instanceof ChestBlock)) {
        enterStuck("目标箱子不存在");
        return;
    }
    if (!containerOpen()) {
        if (!goOpenChest(chestPos)) return;
        return;
    }
    if (!containerEmpty()) {
        closeScreen();
        info("箱子有物品了，继续搬运");
        moverState = MoverState.LOOT;
        return;
    }
    if ((tick - refillStartTick) / 20 >= waitTimeout.get()) {
        closeScreen();
        if (inventoryEmpty()) {
            info("背包已空，关闭模块");
            toggle();
        } else {
            finalTrip = true;
            moverState = MoverState.SEND;
        }
        return;
    }
    progress();   // 等刷新是有意义的动作，防 2 分钟看门狗（等待超时可调大于 120 秒）
    closeScreen();
    cooldown = 20;
}

void tickStuck() {
    if (tick >= nextAlarmTick) {
        warning("自动搬运卡住：" + stuckReason + "（已暂停，等手动处理）");
        nextAlarmTick = tick + 200;
    }
}
}
