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

public abstract class StashMoverPearl extends StashMoverChest {
    protected StashMoverPearl(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** 三人模式 1 号的投掷入口（具体步骤在 {@link #tickThrowSequence}）。 */
void trioThrow() {
    BlockPos stand = trioTrapdoor();
    if (stand == null || stand.equals(BlockPos.ORIGIN)) {
        enterStuck("请先设置" + zoneName() + "的活板门位置");
        return;
    }
    ThrowSeq r = tickThrowSequence(stand, this::finishTrioThrow);
    if (r == ThrowSeq.NO_PEARL) {
        // V6.7p18：投掷把珍珠用光时不再直接卡死，回本区珍珠箱补货再来（补不到由 RESTOCK 报警）
        restockPhase = 0;
        setTrioState(TrioState.RESTOCK, "没有末影珍珠了，先回珍珠箱补货");
    }
}

/**
 * 投掷子流程（V6.7p3 建立，V6.7p7 按用户口径重排节奏）：
 * 检珍珠 → 校正站位 → <b>确认脱离</b> → <b>开活板门（大部分时候是关的，必须自己点开并确认）</b>
 * → 按住 Shift 走近 → 投掷 → 退回安全格 → 校验（失败重试 3 次）。
 *
 * <p>V6.7p7 改动：每个子步骤之间留 6 tick（原来 2 tick）、点完活板门等 14 tick 让服务端同步方块状态、
 * 校验超时 60 → 80 tick；每 tick 都调用 {@link #faceColumn()} 把视角锁在气泡柱上（全程转头）。
 */
ThrowSeq tickThrowSequence(BlockPos stand, Runnable onSuccess) {
    BlockPos water = stand.down(1);
    // 每 tick 都把视角对准气泡柱（用户口径：全程都要转头）。
    // 唯独「正在投掷」这一 tick 不叠加：doThrowPearl 已经算好精确瞄准角，
    // 这里再转一次会把镜头拽回柱心，投掷就偏了。
    if (throwSub != 4) faceColumnAt(stand);

    switch (throwSub) {
        case 0 -> {
            if (ownPearlInColumn(water)) {
                debugMsg("[投掷] 气泡柱里已有自己的珍珠，跳过投掷");
                onSuccess.run();
                return ThrowSeq.DONE;
            }
            throwRetries = 0;
            frontAlignTries = 0;
            frontWalkStart = 0;
            setThrowSub(1, "柱里没珍珠，准备投一颗（先脱离气泡柱再开活板门）");
        }
        case 1 -> {
            if (settlePosition(stand)) {
                debugMsg("[投掷] 站位已确认");
                setThrowSub(2, "脱离完成，开始检查活板门");
                cooldown = PACE_STEP;
            }
        }
        case 2 -> {
            if (trapdoorIsOpenOrAbsent(stand)) {
                if (trapdoorClickAttempts > 0) {
                    debugMsg("[活板门] 已确认打开（点了 " + trapdoorClickAttempts + " 次）");
                }
                trapdoorClickAttempts = 0;
                trapdoorRetreats = 0;
                // V6.7p18：门开着才读得出门板占哪侧 —— 到这里才把站位纠到「正前方」。
                // V6.7p22：这里必须用 THROW 口径（只认正对面），且站不了时不再退侧面。
                if (!settlePosition(stand, SettlePurpose.THROW)) {
                    if (frontWalkStart == 0) {
                        frontWalkStart = tick;
                    } else if (tick - frontWalkStart > FRONT_ALIGN_TIMEOUT) {
                        frontAlignTries++;
                        frontWalkStart = tick;
                        PathManagers.get().stop();
                        if (frontAlignTries > FRONT_ALIGN_MAX_TRIES) {
                            // V6.7p24：三来源（告示牌/朝向/门板）任一能读出就给具体方向
                            Direction frontNow = throwFrontSide(stand);
                            enterStuck(frontNow == null
                                ? "活板门已开，但告示牌/朝向/门板三处都读不出投掷侧，拒绝投掷"
                                : "投掷侧（" + frontNow.asString()
                                    + " 侧）那一格站不了，已重走 " + FRONT_ALIGN_MAX_TRIES
                                    + " 次；本模块只在正对面投掷，不会退到侧面");
                            return ThrowSeq.FAILED;
                        }
                        warnThrottled("还没站到活板门正前方，重走（第 " + frontAlignTries + " 次）");
                    }
                    return ThrowSeq.RUNNING;
                }
                frontAlignTries = 0;
                frontWalkStart = 0;
                debugMsg("[投掷] 已站到活板门正前方");
                setThrowSub(3, "已站到正前方，潜行贴到边缘");
                edgeTicks = 0;
                edgeStuckTicks = 0;
                edgeCentered = 0;
                edgePhase = 0;
                edgeLastX = mc.player.getX();
                edgeLastZ = mc.player.getZ();
                cooldown = PACE_STEP;
                return ThrowSeq.RUNNING;
            }
            // 关着 → 必须先自己打开（用户口径：大部分时间都是关的）
            // ⚠️ V6.7p11 刻意偏离：PearlDrop 反编译源码里是**反过来**的
            //   （`closeOpenTrapdoor=true`：投之前把开着的活板门关掉）。
            //   但用户明确指出「门关着珍珠就进不去柱子」，且其实机做法是**开着投**。
            //   别为了"对齐参考实现"把这里改成关闭——那是另一种腔体结构。
            // V6.7p12（用户口径）：连点 6 次还打不开 → **先离开当前位置再回来重试**。
            // 有时人贴得太近/站位太偏，准星被门框或自己挡住，退开一米换个角度就好了。
            if (trapdoorClickAttempts >= 6) {
                if (trapdoorRetreats < 2) {
                    trapdoorRetreats++;
                    trapdoorClickAttempts = 0;
                    info("活板门连点 6 次没开，先退开重来（第 " + trapdoorRetreats + " 轮）");
                    // 面朝柱子按 S 退 25 tick（faceColumn 已经把朝向摆好），然后回第 1 步重新站位
                    backoffTicks = 25;
                    setThrowSub(1, "退开换角度重开活板门");
                    cooldown = 30;
                    return ThrowSeq.RUNNING;
                }
                enterStuck("连续 " + (6 * (trapdoorRetreats + 1)) + " 次都打不开活板门"
                    + "（眼睛距=" + String.format(Locale.ROOT, "%.2f", mc.player.getEyePos().distanceTo(Vec3d.ofCenter(stand)))
                    + "，请手动确认活板门是否填对、有没有被方块挡住）");
                return ThrowSeq.FAILED;
            }
            if (!approachForOpen(stand)) {
                debugMsg("[活板门] 离得还远，先走近");
                return ThrowSeq.RUNNING;
            }
            trapdoorClickAttempts++;
            debugMsg("[活板门] 关着 → 点击打开（第 " + trapdoorClickAttempts + " 次）");
            realClick(stand);
            cooldown = PACE_TRAPDOOR_CLICK;
        }
        case 3 -> {
            // V6.7p10：站位已经由 settlePosition 站到「柱子旁那一格中心」，
            // 这里只做最后 1 格的潜行贴边（蹲着不会掉进柱子里），走不动就说明到边缘了。
            int r = sneakStepToEdge(stand, TRIO_APPROACH_TIMEOUT);
            if (r == 1) {
                setThrowSub(4, "已到柱子边缘，低头投掷");
                cooldown = PACE_STEP;
            } else if (r == 2) {
                debugMsg("[贴边] 踩进气泡柱了，先退开重来");
                setThrowSub(5, "贴边时踩进水里");
                cooldown = PACE_STEP;
            } else if (r == 3) {
                // V6.7p22：人不在门板正对面 → 回去重新站位，绝不从侧面投
                debugMsg("[贴边] 人不在活板门正前方，退回重新站位");
                setThrowSub(2, "不在正前方，重新站位");
                cooldown = PACE_STEP;
            }
        }
        case 4 -> {
            int slot = findPearlHotbarSlot();
            if (slot < 0) {
                int inv = findPearlIndexMainInventory();
                if (inv >= 0) {
                    InvUtils.move().from(inv).toHotbar(mc.player.getInventory().getSelectedSlot());
                    cooldown = PACE_STEP;
                    return ThrowSeq.RUNNING;
                }
                return ThrowSeq.NO_PEARL;
            }
            sneakForThrow();
            // V6.7p11：投之前记一次背包珍珠数，投完用「数量是否下降」判定成功（PearlDrop 的做法）
            pearlCountBefore = countPearls();
            debugMsg("[投掷] 按住 Shift 投出（快捷栏槽位 " + slot + "，现有珍珠 " + pearlCountBefore + "）");
            doThrowPearl(slot, columnAimPoint(water));
            backoffTicks = TRIO_RETREAT_TIMEOUT;   // trio 投完蹲着后退（后退阶段处理停止）
            setThrowSub(5, "已投出，准备后退");
            cooldown = PACE_STEP;
        }
        case 5 -> {
            if (backOffToSafe(water)) {
                setThrowSub(6, "已退到安全距离");
                verifyStartTick = tick;
                cooldown = PACE_STEP;
            }
        }
        case 6 -> {
            // V6.7p11（照 PearlDrop）：**背包珍珠数下降 = 投出去了**。
            // 之前用「柱里能扫到自己的珍珠实体」判定，客户端实体同步一慢就误判成失败 → 重投 → 一次少两颗。
            boolean thrown = countPearls() < pearlCountBefore;
            if (thrown) {
                lastPearlThrowTick = tick;
                boolean inColumn = ownPearlInColumn(water);
                if (inColumn) {
                    debugMsg("[校验] 投掷成功：珍珠数 " + pearlCountBefore + " → " + countPearls()
                        + "，柱内也已检测到");
                } else {
                    // 数量下降只证明"扔出去了"，落点是否进柱另说（客户端实体可能还没同步）。
                    // 这里只提示，不重投——真没进柱的话，发「拉我」之前那次校验会拦住。
                    warning("珍珠已投出（数量 " + pearlCountBefore + " → " + countPearls()
                        + "），但柱内暂未检测到，若下趟回不来请检查落点");
                }
                onSuccess.run();
                return ThrowSeq.DONE;
            } else if (tick - verifyStartTick > TRIO_THROW_TIMEOUT) {
                throwRetries++;
                if (throwRetries >= TRIO_MAX_THROW_RETRIES) {
                    enterStuck("投掷珍珠 " + TRIO_MAX_THROW_RETRIES + " 次都没确认投出（珍珠数没变）");
                } else {
                    debugMsg("[校验] 珍珠数没变，第 " + throwRetries + " 次重投");
                    frontAlignTries = 0;
                    frontWalkStart = 0;
                    setThrowSub(2, "校验失败，重开活板门重投");
                    cooldown = PACE_STEP;
                }
            }
        }
    }

    return ThrowSeq.RUNNING;}

/** 投掷流程收尾：松键、回到“取货/存货”阶段。 */
void finishTrioThrow() {
    releaseSneak();
    releaseForward();
    throwSub = 0;
    throwRetries = 0;
    trapdoorClickAttempts = 0;
    boolean toStore = trioZone == StashMoveLogic.Zone.STORE;
    setTrioState(toStore ? TrioState.UNLOAD : TrioState.LOOT,
        toStore ? "回程票已就位，开始存货" : "回程票已就位，开始取货");
    cooldown = PACE_THROW_DONE;
    progress();
}

/** ④ 松开 shift、按 S 退离气泡柱（退到离柱心 ≥2.5 格），再回到投掷前的原位。 */
boolean backOffToSafe(BlockPos water) {
    // V6.7p12：后退全程保持蹲着（用户口径），只在退到安全距离后才由 finishTrioThrow 松开
    sneakForThrow();
    Vec3d center = Vec3d.ofCenter(water);
    double dist = Math.hypot(center.x - mc.player.getX(), center.z - mc.player.getZ());

    if (StashMoveLogic.needMoreBackoff(dist, TRIO_RETREAT_DISTANCE)) {
        // 还没退够：继续按 S（tick 处理器会在 backoffTicks 归零时松开）
        if (backoffTicks <= 0) {
            backoffTicks = 20;
            progress();
        }
        if (mc.player.isTouchingWater()) {
            // 在水里按 S 退不快，改用跳+后退
            mc.options.jumpKey.setPressed(true);
        }
        return false;
    }

    // 退够了：立刻松键，避免继续退过头
    if (mc.options != null) {
        mc.options.backKey.setPressed(false);
        mc.options.jumpKey.setPressed(false);
    }
    backoffTicks = 0;

    if (throwSafeSpot == null) return true;
    if (mc.player.getBlockPos().getSquaredDistance(throwSafeSpot) <= 4) return true;
    if (!PathManagers.get().isPathing()) {
        PathManagers.get().moveToPrecise(throwSafeSpot);
    }
    return false;
}

void trioSend() {
    // V6.7p4：发私信前再确认一次本区珍珠还在（被踩掉就不要发，回去重投）
    if (!ownPearlInColumn(trioTrapdoor().down(1))) {
        info("发私信前发现本区珍珠不在了，回去重投");
        setThrowSub(0, "珍珠不在了");
        throwRetries = 0;
        setTrioState(TrioState.THROW, "发私信前发现珍珠没了");
        return;
    }
    String target = trioZone == StashMoveLogic.Zone.SOURCE ? peerStore.get().trim() : peerSource.get().trim();
    if (target.isEmpty()) {
        enterStuck(trioZone == StashMoveLogic.Zone.SOURCE ? "请填写 3号ID（存储箱端）" : "请填写 2号ID（待搬运箱端）");
        return;
    }
    debugMsg("[私信] 向 " + target + " 发「拉我」");
    sendPullRequest(target);
    teleportWaitStart = tick;
    setTrioState(TrioState.WAIT_TELEPORT, "已发拉我，等待被拉走");
}

void trioWaitTeleport() {
    Vec3d now = mc.player.getEntityPos();
    if (lastPos != null && StashMoveLogic.teleportJumped(lastPos.x, lastPos.z, now.x, now.z, 32)) {
        trioZone = trioZone == StashMoveLogic.Zone.SOURCE ? StashMoveLogic.Zone.STORE : StashMoveLogic.Zone.SOURCE;
            blacklist.clear();
    chestApproachCache.clear();
    chestNoSpot.clear();
    chestFailedSpots.clear();
    storageFullWaitStart = 0;
        skippedUntil.clear();
        chestQueue.clear();
        queueIndex = 0;
        throwSub = 0;
        throwRetries = 0;
        trapdoorClickAttempts = 0;
        throwSafeSpot = null;
        // V6.7p7：先停 2 秒等区块加载，再开始脱离（用户口径：以前一落地就动手，判断全是错的）
        arriveWaitStart = tick;
        setTrioState(TrioState.ARRIVE_WAIT, "已到达" + zoneName());
        releaseMovementKeys();
        PathManagers.get().stop();
        info("已到达" + zoneName() + "，等 2 秒让区块加载");
        progress();
        return;
    }
    if (tick - teleportWaitStart > 300) {
        if (resendCount < 3) {
            int next = resendCount + 1;
            String target = trioZone == StashMoveLogic.Zone.SOURCE ? peerStore.get().trim() : peerSource.get().trim();
            sendPullRequest(target);
            resendCount = next;
            debugMsg("等待被拉走超时，重发第 " + resendCount + " 次");
            teleportWaitStart = tick;
        } else {
            enterStuck("等待被拉走超时（已重发 3 次）");
        }
    }
}

/**
 * 离「最近的那个区」有多远（水平距离，格）。
 *
 * <p>锚点用两个区的基准坐标：待搬运箱位置、存储箱位置（与 {@link #initialZone()} 判区用的是同一对，
 * 保证「判定所在区」和「距离检查」不会各说各话）。
 *
 * @return 两处坐标都没设置时返回 {@link Double#MAX_VALUE}
 */
double nearestZoneDistanceXZ() {
    if (mc.player == null) return Double.MAX_VALUE;
    BlockPos s = sourceTarget.get();
    BlockPos t = trioStoreChest.get();
    boolean hasS = s != null && !s.equals(BlockPos.ORIGIN);
    boolean hasT = t != null && !t.equals(BlockPos.ORIGIN);
    return StashMoveLogic.nearestZoneDistance(
        mc.player.getX(), mc.player.getZ(),
        hasS ? s.getX() + 0.5 : 0, hasS ? s.getZ() + 0.5 : 0, hasS,
        hasT ? t.getX() + 0.5 : 0, hasT ? t.getZ() + 0.5 : 0, hasT);
}

StashMoveLogic.Zone initialZone() {
    BlockPos source = sourceTarget.get();
    BlockPos store = trioStoreChest.get();
    double sx = source.equals(BlockPos.ORIGIN) ? Double.NaN : source.getX();
    double sz = source.equals(BlockPos.ORIGIN) ? Double.NaN : source.getZ();
    double tx = store.equals(BlockPos.ORIGIN) ? Double.NaN : store.getX();
    double tz = store.equals(BlockPos.ORIGIN) ? Double.NaN : store.getZ();
    return StashMoveLogic.nearerZone(mc.player.getX(), mc.player.getZ(), sx, sz, tx, tz);
}

// ==================== 拉珍珠端（miku 珍珠大管家） ====================

/** 到珍珠点/出发点「到了」没：水平 ≤2.5 且高度差 ≤2.5（与 GoalNear 目标同一套尺度）。 */
boolean nearPullPoint(BlockPos pos) {
    BlockPos p = mc.player.getBlockPos();
    return StashPearlLogic.nearPearlPoint(p.getX() - pos.getX(), p.getY() - pos.getY(),
        p.getZ() - pos.getZ(), PEARL_NEAR_HORIZONTAL, PEARL_NEAR_DY);
}

/**
 * 拉珍珠端的寻路（V6.7p20）。
 *
 * <p>⚠️ 以前用 `moveTo(pos, true)` = GoalXZ（只看 XZ、不看 Y）：
 * Baritone 为了到那个 XZ 会一路挖穿挡路的方块（allowBreak 默认开），
 * 在洞穴系统里就可能挖到基岩层；而且它「到没到」只看 XZ，和我们的点击判定不同源。
 * 现在改成 GoalNear(2)（Y 参与）+ 可选禁挖。
 */
void pathToPullTarget(BlockPos pos) {
    PathManagers.get().setAllowBreak(!pullerNoDig.get());
    PathManagers.get().moveToNear(pos, PULLER_GOAL_RANGE);
}

void tickPuller() {
    if (!pullActive || pullPos == null) return;

    if (pullPhase == 0) {
        if (tick - pullStartTick > pathTimeout.get()) {
            warning("拉珍珠赶路超时，已放弃");
            resetPull();
            return;
        }
        if (nearPullPoint(pullPos)) {
            // V6.7p13：点活板门加「确认 + 重试」——用门的状态是否翻转判断点中了没。
            boolean isTrapdoor = mc.world.getBlockState(pullPos).getBlock() instanceof TrapdoorBlock;
            if (!pullClickSent) {
                pullClickSent = true;
                pullClickAttempts = 1;
                pullTrapdoorWasOpen = isTrapdoor && trapdoorIsOpenOrAbsent(pullPos);
                pullClickStartTick = tick;
                realClick(pullPos);
                return;
            }
            boolean flipped = isTrapdoor && (trapdoorIsOpenOrAbsent(pullPos) != pullTrapdoorWasOpen);
            if (flipped) {
                finishPullClick();
            } else if (tick - pullClickStartTick > 10) {
                if (pullClickAttempts < 3) {
                    pullClickAttempts++;
                    pullTrapdoorWasOpen = isTrapdoor && trapdoorIsOpenOrAbsent(pullPos);
                    pullClickStartTick = tick;
                    debugMsg("[拉珍珠] 活板门没翻转，重试第 " + (pullClickAttempts - 1) + " 次");
                    realClick(pullPos);
                } else {
                    // 3 次都没翻转也发 ack，别让 1 号一直等
                    finishPullClick();
                }
            }
            return;
        }
        if (!PathManagers.get().isPathing()) pathToPullTarget(pullPos);
        return;
    }

    // 回出发点
    if (!returnToStart.get() || pullStartPos == null) {
        resetPull();
        return;
    }
    if (nearPullPoint(pullStartPos)) {
        resetPull();
        return;
    }
    if (tick - pullReturnStart > pathTimeout.get()) {
        resetPull();
        return;
    }
    if (!PathManagers.get().isPathing()) pathToPullTarget(pullStartPos);
}

void finishPullClick() {
    String ack = pullN >= 0 ? ackKeyword.get() + pullN : ackKeyword.get();
    sendPrivate(pullRequester, ack);
    info("已拉 " + pullRequester + " 的珍珠");
    pullPhase = 1;
    pullReturnStart = tick;
}

void resetPull() {
    pullActive = false;
    pullPos = null;
    pullRequester = null;
    pullN = -1;
    pullPhase = 0;
    pullClickSent = false;
    pullClickAttempts = 0;
    lastPullEndTick = tick;
    // V6.7p20：恢复 Baritone 的挖掘开关，别把「赶路不挖掘」带到别的模块
    PathManagers.get().setAllowBreak(true);
}

void handlePullRequest(PeerMessageLogic.Parsed parsed) {
    // 请求指令必须出现在正文开头，避免「不要拉我」「别拉我」这类聊天误触发。
    var req = PeerMessageLogic.matchRequestKeyword(parsed.content(), keyword.get());
    if (!req.matched()) return;

    String expected = mode.get() == Mode.TRIO ? peerMover.get().trim() : "";
    var white = pullWhitelist.get();
    boolean whiteFilled = white != null && !white.isEmpty();
    // V6.7p16：双号拉珍珠端**必须**填白名单才收请求（三号仍靠「1 号搬运端」锁定）。
    if (!PeerMessageLogic.pullGateOpen(mode.get() == Mode.TRIO, !expected.isEmpty(), whiteFilled)) {
        warnThrottled(mode.get() == Mode.TRIO
            ? "拉珍珠端未指定「1 号搬运端」，已忽略拉珍珠请求"
            : "双号拉珍珠端未填「拉珍珠白名单」，已拒绝所有拉珍珠请求");
        return;
    }
    if (!PeerMessageLogic.requesterAllowed(parsed.sender(), expected, white)) {
        debugMsg("忽略不在白名单/非预期搭档的拉珍珠请求：" + parsed.sender());
        return;
    }
    if (!PeerMessageLogic.pullCooldownElapsed(pullActive, tick, lastPullEndTick, pullCooldown.get())) {
        info(pullActive ? "当前已有珍珠在拉中，忽略 " + parsed.sender() + " 的请求"
            : "拉珍珠冷却中，忽略 " + parsed.sender() + " 的请求");
        return;
    }

    BlockPos point = resolvePearlPoint(parsed.sender());
    if (point == null) {
        sendPrivate(parsed.sender(), "没找到你的珍珠啊 " + parsed.sender());
        return;
    }
    double dist = Math.sqrt(mc.player.getBlockPos().getSquaredDistance(point));
    if (distanceCheck.get() && dist > maxDistance.get()) {
        sendPrivate(parsed.sender(), "我现在离你的珍珠太远，距离 " + (int) dist + " 格");
        return;
    }

    pullActive = true;
    pullPos = point;
    pullRequester = parsed.sender();
    pullN = req.number();
    pullStartTick = tick;
    pullPhase = 0;
    pullClickSent = false;
    pullClickAttempts = 0;
    pullStartPos = mc.player.getBlockPos();
    info("收到 " + parsed.sender() + " 的拉珍珠请求，出发");
}

void handleAck(PeerMessageLogic.Parsed parsed) {
    if (!ackKeyword.get().isBlank() && !parsed.content().contains(ackKeyword.get().trim())) return;
    var ack = PeerMessageLogic.matchKeyword(parsed.content(), ackKeyword.get());
    if (!ack.matched()) return;

    String expected = expectedPartnerId();
    if (expected.isEmpty() || !parsed.sender().equalsIgnoreCase(expected)) return;

    if (PeerMessageLogic.ackAccepts(ack, expectedN)) {
        ackReceived = true;
        debugMsg("收到确认消息：" + parsed.sender());
    }
}

String expectedPartnerId() {
    if (mode.get() == Mode.MOVER) return targetPlayer.get().trim();
    if (mode.get() == Mode.TRIO) {
        return trioZone == StashMoveLogic.Zone.SOURCE ? peerStore.get().trim() : peerSource.get().trim();
    }
    return "";
}

BlockPos resolvePearlPoint(String sender) {
    String key = sender.toLowerCase(Locale.ROOT);
    for (var e : pearlPoints.get().entrySet()) {
        if (!e.getKey().toLowerCase(Locale.ROOT).equals(key)) continue;
        int[] xyz = StashPearlLogic.parsePos(e.getValue());
        if (xyz != null) return new BlockPos(xyz[0], xyz[1], xyz[2]);
    }
    if (!searchSigns.get()) return null;
    BlockPos found = scanSignFor(sender);
    if (found != null) {
        pearlPoints.get().put(sender, StashPearlLogic.formatPos(found.getX(), found.getY(), found.getZ()));
        info("已通过告示牌记录 " + sender + " 的珍珠点");
    }
    return found;
}

BlockPos scanSignFor(String username) {
    if (mc.world == null) return null;
    String key = username.toLowerCase(Locale.ROOT);
    BlockPos center = mc.player.getBlockPos();
    int r = signRadius.get();
    for (int dx = -r; dx <= r; dx++) {
        for (int dz = -r; dz <= r; dz++) {
            for (int dy = -4; dy <= 4; dy++) {
                BlockPos p = center.add(dx, dy, dz);
                if (!(mc.world.getBlockEntity(p) instanceof SignBlockEntity sign)) continue;
                for (var line : sign.getFrontText().getMessages(false)) {
                    if (line.getString().toLowerCase(Locale.ROOT).contains(key)) {
                        info("找到包含名字的告示牌");
                        return p.down();
                    }
                }
            }
        }
    }
    return null;
}

// ==================== 通用工具 ====================

void sendPullRequest(String target) {
    expectedN = ++pullCount;
    ackReceived = false;
    resendCount = 0;
    lastSendTick = tick;
    sendPrivate(target, PeerMessageLogic.buildRequest(keyword.get(), expectedN));
    debugMsg("已发送「" + keyword.get() + expectedN + "」给 " + target);
    progress();
}
}
