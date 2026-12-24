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

public abstract class StashMoverTrio extends StashMoverDual {
    protected StashMoverTrio(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 三号模式（1 号搬运端） ====================

void tickTrioMover() {
    if (trioZone == StashMoveLogic.Zone.UNKNOWN) {
        // V6.7p8：启动位置是随机的（可能在 2 号点、3 号点、珍珠箱旁，也可能在两区之外），
        // 先看「离最近的区有多远」：近的自己走过去，远的报警等人，别横跨地图乱跑。
        double near = nearestZoneDistanceXZ();
        if (near == Double.MAX_VALUE) {
            enterStuck("请先设置「待搬运箱位置」与「存储箱位置」");
            return;
        }
        int limit = startMaxDistance.get();
        if (near > limit) {
            enterStuck("离两个区都太远（最近 " + Math.round(near) + " 格，上限 " + limit
                + " 格），请先走到 2 号点或 3 号点再开模块");
            return;
        }
        trioZone = initialZone();
        if (trioZone == StashMoveLogic.Zone.UNKNOWN) {
            enterStuck("请先设置「待搬运箱位置」与「存储箱位置」");
            return;
        }
        if (debug.get()) {
            info("【搬运】判定在" + zoneName() + "（离最近区锚点 " + Math.round(near) + " 格），本区珍珠箱"
                + (zonePearlChest().equals(BlockPos.ORIGIN) ? "未配置" : "已配置"));
        }
        // 直接赋值：trioState 本来就是 SETTLE，走 setTrioState 会被「状态没变」挡掉而不打印
        trioState = TrioState.SETTLE;
        lastProgressTick = tick;
        cooldown = PACE_STEP;
    }
    if (trioState != TrioState.STUCK && tick - lastProgressTick > 2400) {
        enterStuck("长时间没有进展（2 分钟无有效动作）");
        return;
    }

    trioHeartbeat();

    // V6.7p4：取货/存货期间每 5 秒确认一次本区珍珠还在（被踩掉就回去重投）
    if ((trioState == TrioState.LOOT || trioState == TrioState.UNLOAD)
        && tick >= nextPearlCheckTick) {
        nextPearlCheckTick = tick + 100;
        if (!ownPearlInColumn(trioTrapdoor().down(1))) {
            closeScreen();
            releaseMovementKeys();
            info("检测到本区珍珠消失（可能踩到气泡柱），重新投掷");
            setThrowSub(0, "珍珠没了");
            throwRetries = 0;
            setTrioState(TrioState.THROW, "本区珍珠消失了");
            return;
        }
    }

    // V6.7p4：干活期间出现位置突跳 = 意外传送（踩到珍珠被拉走），停下来等人工确认
    if ((trioState == TrioState.LOOT || trioState == TrioState.UNLOAD) && lastPos != null
        && StashMoveLogic.teleportJumped(lastPos.x, lastPos.z, mc.player.getX(), mc.player.getZ(), 32)) {
        enterStuck("检测到意外传送（可能踩到气泡柱），请手动检查");
        return;
    }

    switch (trioState) {
        case ARRIVE_WAIT -> trioArriveWait();
        case SETTLE -> trioSettle();
        case RESTOCK -> trioRestock();
        case THROW -> trioThrow();
        case LOOT -> trioLoot();
        case ENDER_PUT -> trioEnderPut();
        case REFILL -> trioRefill();
        case UNLOAD -> trioUnload();
        case ENDER_TAKE -> trioEnderTake();
        case SEND -> trioSend();
        case WAIT_TELEPORT -> trioWaitTeleport();
        case STUCK -> tickStuck();
    }
}

/**
 * 到达等待（V6.7p7，用户口径）：被拉过来后先原地停 2 秒。
 *
 * <p>为什么不直接干活：刚传送落地时区块还没同步完、脚下方块可能还是空气，
 * 立刻判断「站没站稳 / 活板门开没开」必然全是错的，然后就一路错下去。
 * 这 2 秒里只做三件事：松键、停寻路、什么都不碰。
 */
void trioArriveWait() {
    releaseMovementKeys();
    if (PathManagers.get().isPathing()) PathManagers.get().stop();
    long waited = tick - arriveWaitStart;
    if (debug.get() && waited % 20 == 0) {
        info("【三号】等待加载 " + (waited / 20) + "/" + (ARRIVE_WAIT_TICKS / 20) + " 秒");
    }
    if (waited < ARRIVE_WAIT_TICKS) return;
    setTrioState(TrioState.SETTLE, "等待结束，开始脱离");
    cooldown = PACE_STEP;
}

void trioLoot() {
    if (inventoryFull()) {
        if (tryEnterEnderPut(() -> setTrioState(TrioState.ENDER_PUT, "背包满，先存末影箱"))) return;
        closeScreen();
        debugMsg("[取货] 背包已满，结束取货");
        setTrioState(TrioState.SEND, "背包已满，取货结束");
        return;
    }
    if (containerOpen()) {
        StashMoveLogic.TakeOutcome outcome = takeFromContainer();
        if (outcome == StashMoveLogic.TakeOutcome.TAKEN) return;

        closeScreen();
        // V6.7p21：箱内有物品但都不符合过滤条件 —— 不拉黑、不判「搬空」，跳过后找下一个
        if (outcome == StashMoveLogic.TakeOutcome.NO_MATCH) {
            skipChest(openChest);
            openChest = null;
            trapdoorClickAttempts = 0;
            cooldown = PACE_STEP;
            return;
        }

        // V6.7p36：三号单箱 + 「等待箱子填充」→ 等刷新而不是拉黑搬空（对齐双号 REFILL）
        if (mode.get() == Mode.TRIO && sourceChestMode.get() == ChestMode.SINGLE
            && waitForFill.get() && openChest.equals(sourceTarget.get())) {
            closeScreen();
            refillStartTick = tick;
            blacklist.remove(openChest);
            openChest = null;
            info("待搬运箱已空，等待刷新…");
            setTrioState(TrioState.REFILL, "待搬运箱已空，等待刷新");
            return;
        }
        debugMsg("[取货] 这个箱子取完了，拉黑并找下一个");
        blacklistChest(openChest);
        openChest = null;
        trapdoorClickAttempts = 0;
        cooldown = PACE_STEP;
        return;
    }
    BlockPos chest = nextLootChest();
    if (chest == null) {
        // V6.7p21：有箱子、只是都被「只拿潜影盒」挡掉时，不能报「已搬空」——
        // 那会让用户以为没货。留在取货状态等补货/改设置，并定期说明原因。
        if (filteredCount() > 0) {
            warnFiltered();
            progress();
            return;
        }
        // V6.7p36：三号单箱 + 「等待箱子填充」→ 等刷新（含此前被拉黑过的场景）
        if (mode.get() == Mode.TRIO && sourceChestMode.get() == ChestMode.SINGLE
            && waitForFill.get() && !sourceTarget.get().equals(BlockPos.ORIGIN)) {
            refillStartTick = tick;
            blacklist.remove(sourceTarget.get());
            info("待搬运箱已空，等待刷新…");
            setTrioState(TrioState.REFILL, "待搬运箱已空，等待刷新");
            return;
        }
        enterStuck("待搬运箱区已搬空（没有可搬的箱子了）");
        return;
    }
    if (!goOpenChest(chest)) return;
}

void trioUnload() {
    BlockPos store = trioStoreChest.get();
    if (store.equals(BlockPos.ORIGIN)) {
        enterStuck("三号模式请先设置存储箱位置");
        return;
    }
    if (!containerOpen()) {
        if (!hasItemsToUnload()) {
            finishTrioUnload();
            return;
        }
        if (!(mc.world.getBlockState(store).getBlock() instanceof ChestBlock)) {
            enterStuck("存储箱不存在");
            return;
        }
        if (!goOpenChest(store)) return;
        return;
    }
    // V6.7p35：同双号 —— 等漏斗吸走物品，不直接进 STUCK
    if (containerIsFull()) {
        if (waitStorageDrain(store)) return;
        storageFullWaitStart = 0;
        closeScreen();
        enterStuck("存储箱超过 " + (STORAGE_FULL_WAIT_LIMIT / 20) + " 秒仍满，请检查漏斗");
        return;
    }
    storageFullWaitStart = 0;
    // V6.7p34：1 tick 瞬时存取 —— 全部可卸物品一次点完；没点过就按「卸完了」收尾
    if (oneTickTransfer.get()) {
        if (!unloadAllInOneTick()) {
            closeScreen();
            finishTrioUnload();
            return;
        }
        return;
    }
    int slot = findInventorySlotToUnload();
    if (slot < 0) {
        closeScreen();
        finishTrioUnload();
        return;
    }
    unloadedSomething = true;
    clickSlot(slot, SlotActionType.QUICK_MOVE);
    cooldown = Math.max(1, clickDelay.get());
    progress();
}

/** 三号：把货存进附近末影箱（V6.7p27）。 */
void trioEnderPut() {
    if (!enderPutTick()) {
        setTrioState(TrioState.LOOT, "末影箱存货完成，继续取货");
        cooldown = PACE_STEP;
    }
}

/** 三号：到存储区后把末影箱里的货取出来（V6.7p27）。 */
void trioEnderTake() {
    if (!enderTakeTick()) {
        setTrioState(TrioState.UNLOAD, "末影箱取货完成，继续卸货");
        cooldown = PACE_STEP;
    }
}

/**
 * 三号单箱「等待填充」（V6.7p36，对齐双号 dualRefill）：
 * 待搬运箱拿空后原地等它重新填满（漏斗/箱子刷新），到点按背包情况收尾。
 */
void trioRefill() {
    BlockPos chestPos = sourceTarget.get();
    if (chestPos.equals(BlockPos.ORIGIN)) {
        enterStuck("单箱子模式请先设置待搬运箱位置");
        return;
    }
    if (!(mc.world.getBlockState(chestPos).getBlock() instanceof ChestBlock)) {
        enterStuck("待搬运箱不存在");
        return;
    }
    if (!containerOpen()) {
        if (!goOpenChest(chestPos)) return;
        return;
    }
    if (!containerEmpty()) {
        closeScreen();
        blacklist.remove(chestPos);
        info("箱子有物品了，继续搬运");
        setTrioState(TrioState.LOOT, "待搬运箱已刷新，继续取货");
        return;
    }
    if ((tick - refillStartTick) / 20 >= waitTimeout.get()) {
        closeScreen();
        if (inventoryEmpty()) {
            info("背包已空，关闭模块");
            toggle();
        } else {
            setTrioState(TrioState.SEND, "等待超时，先送已有的货");
        }
        return;
    }
    progress();   // 等刷新是有意义的动作，防 2 分钟看门狗
    closeScreen();
    cooldown = 20;
}

/** 三号：卸货真正结束（卸空 + 末影箱也取完）→ 计趟数、清标记、回发信。 */
/**
 * 三号卸货收尾（V6.7p31 改成统一入口）：trioUnload 的**所有**「卸完了」出口都走这里。
 *
 * <p>顺序与 {@link #finishDualUnload()} 同构：先问末影箱要不要取货 →
 * 取完回 UNLOAD 再卸一轮 → 全部落袋才真正收尾回发信。
 */
void finishTrioUnload() {
    if (tryEnterEnderTake(() -> setTrioState(TrioState.ENDER_TAKE, "存货完成，去末影箱取货"))) return;
    if (unloadedSomething) StashStats.get().addTrip();
    unloadedSomething = false;
    info("本趟卸货完成：本次共 " + StashStats.get().displayText());
    if (enderPutDone && !enderTakeDone) {
        warning("本趟末影箱里的货没取出来（存储区附近没找到末影箱？可填「存储箱区末影箱位置」坐标指定），会留到下一趟");
    }
    resetEnderTrip();
    invalidateEnderCache();
    setTrioState(TrioState.SEND, "存货完成");
}

void trioRestock() {
    BlockPos chestPos = zonePearlChest();
    if (chestPos == null || chestPos.equals(BlockPos.ORIGIN)) {
        enterStuck("请设置" + zoneName() + "的珍珠箱位置（或「通用珍珠箱」）");
        return;
    }
    int have = countPearls();
    int target = Math.max(restockTarget.get(), restockThreshold.get());
    int need = StashPearlLogic.missingToTarget(have, restockThreshold.get(), target);
    if (need == 0 && restockPhase == 0) {
        debugMsg("【搬运】珍珠 " + have + " 颗已够（阈值 " + restockThreshold.get() + "），不用补");
        setTrioState(TrioState.THROW, "珍珠数量已够");
        cooldown = PACE_RESTOCK_DONE;
        return;
    }
    // V6.7p4：取消 64 格距离闸——珍珠不够就寻路过去补（走不过去由看门狗报警）
    double distSq = mc.player.getBlockPos().getSquaredDistance(chestPos);
    if (!containerOpen()) {
        if (restockPhase != 0) {
            warning("补货途中界面被关掉了，重置补货步骤（若少了珍珠请检查）");
            restockPhase = 0;
            restockPutbackTries = 0;
        }
        // 开新容器前先关掉可能残留的界面，避免读到别的容器
        if (mc.currentScreen != null) {
            closeScreen();
            cooldown = 5;
            return;
        }
        // V6.7p25：和取货同一套靠近逻辑（能开就开、要走走到能开、目标是箱子旁落脚点）
        if (!goOpenChest(chestPos)) {
            if (debug.get() && tick % 40 == 0) {
                info("【搬运】走近珍珠箱（" + String.format(Locale.ROOT, "%.0f", Math.sqrt(distSq)) + " 格外）");
            }
            return;
        }
        return;
    }

    // ===== V6.7p12：拆成显式子步骤，**光标不空绝不关界面** =====
    // 原来「放回余量」和「关界面」挤在同一个 tick：服务端可能先处理关界面，
    // 光标上那堆珍珠就掉地上了。更坑的是——如果箱里那堆刚好等于需要的数量，
    // 光标本来就是空的，最后那次「放回」点击会把整堆**重新拿起来**，然后关界面直接丢。
    switch (restockPhase) {
        case 0 -> {
            restockStepsLeft = need;
            restockChestSlot = findPearlSlotInContainer();
            restockInvSlot = findPearlSlotInInventory();
            debugMsg("【搬运】开始补货：差 " + need + " 颗，箱内槽位=" + restockChestSlot
                + " 背包槽位=" + restockInvSlot);
            if (restockChestSlot < 0) {
                var handler = containerHandler();
                debugMsg("【搬运】界面=" + (handler == null ? "null" : handler.getClass().getSimpleName())
                    + " 槽位=" + (handler == null ? 0 : handler.slots.size())
                    + " 找到珍珠槽位=" + restockChestSlot);
                closeScreen();
                restockStepsLeft = 0;
                if (restockRetries < 2) {
                    restockRetries++;
                    debugMsg("珍珠箱里没读到珍珠，第 " + restockRetries + " 次重开确认");
                    cooldown = 20;
                    return;
                }
                restockRetries = 0;
                if (have > 0) {
                    info("珍珠箱里没有珍珠了，先用剩余 " + have + " 颗");
                    setTrioState(TrioState.THROW, "珍珠箱空了，用剩余珍珠");
                    cooldown = PACE_RESTOCK_DONE;
                } else {
                    enterStuck("珍珠箱里没有珍珠");
                }
                return;
            }
            restockRetries = 0;
            if (restockInvSlot < 0) restockInvSlot = findEmptyInventorySlot();
            if (restockInvSlot < 0) {
                closeScreen();
                enterStuck("背包没有空位放珍珠");
                return;
            }
            clickSlot(restockChestSlot, SlotActionType.PICKUP);   // 拿起整堆（光标上）
            restockPhase = 1;
            restockPutbackTries = 0;
            cooldown = Math.max(1, clickDelay.get());
            progress();
        }
        case 1 -> {
            // 逐颗右键放到背包珍珠堆；光标空了（箱里那堆不够）也算这一步结束
            if (restockStepsLeft > 0 && cursorPearlCount() > 0) {
                clickSlot(restockInvSlot, SlotActionType.PICKUP, 1);
                restockStepsLeft--;
                cooldown = Math.max(1, clickDelay.get());
                progress();
                return;
            }
            restockPhase = 2;
            cooldown = 2;
        }
        case 2 -> {
            if (cursorEmpty()) {
                restockPhase = 3;
                cooldown = 2;
                return;
            }
            // 余量放回：优先原槽（空着或还是珍珠），否则找任意空容器槽
            int putback = putbackSlot();
            if (putback >= 0) clickSlot(putback, SlotActionType.PICKUP);
            restockPutbackTries++;
            cooldown = Math.max(1, clickDelay.get());
            progress();
            if (restockPutbackTries > 4) {
                warning("珍珠放不回箱子，改塞进背包空格");
                int inv = findEmptyInventorySlot();
                if (inv >= 0) clickSlot(inv, SlotActionType.PICKUP);
            }
        }
        case 3 -> {
            // 光标必须是空的才允许关界面（否则那堆珍珠会掉地上）
            if (!cursorEmpty()) {
                restockPhase = 2;
                cooldown = 2;
                return;
            }
            closeScreen();
            restockPhase = 0;
            restockPutbackTries = 0;
            debugMsg("【搬运】补货完成，现在有 " + countPearls() + " 颗");
            setTrioState(TrioState.THROW, "补货完成");
            cooldown = PACE_RESTOCK_DONE;
        }
    }
}

/**
 * 每 2 秒打一条心跳摘要：区域 / 状态 / 子步骤 / 珍珠数 / 离柱心距离 / 活板门状态 / 是否在水里。
 *
 * <p>只在「调试输出」开启时打印；内容无变化时跳过，避免同一状态刷满屏。
 */
void trioHeartbeat() {
    if (!debug.get()) return;
    if (tick - lastHeartbeatTick < 40) return;
    lastHeartbeatTick = tick;

    BlockPos td = trioTrapdoor();
    String zone = trioZone == StashMoveLogic.Zone.SOURCE ? "待搬运箱区"
        : trioZone == StashMoveLogic.Zone.STORE ? "存储箱区" : "未知区";
    String dist = "-";
    String door = "-";
    if (td != null && !td.equals(BlockPos.ORIGIN)) {
        Vec3d c = Vec3d.ofCenter(td.down(1));
        double d = Math.hypot(c.x - mc.player.getX(), c.z - mc.player.getZ());
        dist = String.format(Locale.ROOT, "%.2f", d);
        door = trapdoorIsOpenOrAbsent(td) ? "开" : "关";
    }
    String summary = zone + " 状态=" + trioState
        + (trioState == TrioState.THROW ? "(子步骤" + throwSub + ":" + THROW_SUB_NAMES[Math.min(throwSub, 6)] + ")" : "")
        + " 珍珠=" + countPearls()
        + " 距柱心=" + dist
        + " 活板门=" + door
        + " 在水里=" + (mc.player.isTouchingWater() ? "是" : "否");

    // 内容变了就打；内容没变则每 10 秒补一条「仍在…」，让人知道没死（也方便算卡了多久）
    if (summary.equals(lastHeartbeatSummary)) {
        if (tick - lastHeartbeatPrintTick < 200) return;
        info("[三号][心跳] 仍在 " + summary);
    } else {
        info("[三号][心跳] " + summary);
    }
    lastHeartbeatSummary = summary;
    lastHeartbeatPrintTick = tick;
}
}
