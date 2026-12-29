package com.fo.addon.modules;
import net.minecraft.block.BlockState;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.client.MinecraftClient;
import com.fo.addon.utils.StashInitLogic;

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


/**
 * FO 自动搬运（V6.7 新增）。
 *
 * <p>一个模块三种模式（模式下拉）：
 * <ul>
 *   <li><b>搬运端（双号）</b>：移植 misaka StashMover 的搬运状态机（开箱取物 → 发拉我N → 等确认 →
 *       投滞留珍珠 → 还珍珠 → 卸货 → 自杀回重生点），私信换成 3C3U 的 「/m 玩家名 拉我N / 收到N」；</li>
 *   <li><b>拉珍珠端（双号）</b>：移植 miku 珍珠大管家（珍珠点映射 + 右键活板门录入 + 告示牌识别 +
 *       距离检查 + Baritone 寻路 + miku 交互工具点活板门 + 赶路超时 + 回出发点）；</li>
 *   <li><b>三号模式</b>：1 号搬运 + 2 号待搬运箱端 + 3 号存储箱端，三个号各开一个角色；
 *       1 号在两区之间纯拉珍珠往返、不自杀；珍珠箱全路线只有一个，&lt;4 精确补到 16、不还珍珠。
 *       另可只开 1 号搬运端，把 2/3 号交给 ZenithProxy 插件拉珍珠。</li>
 * </ul>
 *
 * <p>相对 misaka 修复的 3 个 bug：
 * <ol>
 *   <li>等「收到N」加了超时 + 自动重发（原实现只发一次，丢消息就永久卡死）；</li>
 *   <li>珍珠滞留检测只认<b>自己的</b>珍珠（原实现会把别人的珍珠当成功）；</li>
 *   <li>删掉投掷前「准星指方块就等视线清空」检查（水柱结构下永不通过，直接 pitch 90° 投）。</li>
 * </ol>
 *
 * <p>⚠️ 双号搬运：<b>重生点必须设在待搬运箱旁边</b>（箱子搜索半径最大 20 格，超出会一直报警）。
 */
public class StashMover extends StashMoverTrio {

// ===== 8.7p1：扫描初始化 + 腔室自动加载 =====
private static final double SCAN_RANGE = 16.0;
private static final int SIGN_SCAN_UP = 3;
BlockPos scanStorePos, scanLootPos, scanPearlPos;
String scanSummary = "还没扫描。站到箱子旁点「扫描展示框」。";
StashMoveLogic.Zone lastAutoLoadZone = null;
boolean dualChamberLoaded;

public StashMover() {
    super(AddonTemplate.CATEGORY, "FO 自动搬运",
        "珍珠超穿自动搬运：双号搬运/拉珍珠、三号模式（1搬运+2拉珍珠）。"
            + "⚠️ 双号搬运模式的出生点必须设在待搬运箱旁边（箱子搜索半径最大 20 格）。");

    FoStopKey.install(this);
}

// ==================== 生命周期 ====================

@Override
public void onActivate() {
    tick = 0;
    cooldown = 0;
    blacklist.clear();
    chestApproachCache.clear();
    chestNoSpot.clear();
    chestFailedSpots.clear();
    storageFullWaitStart = 0;
    skippedUntil.clear();
    lastFilteredWarnTick = 0;
    chestQueue.clear();
    queueIndex = 0;
    openChest = null;
    openAttempts = 0;
    clearPathTarget();
    pathStartTick = 0;
    pathRetries = 0;
    finalTrip = false;
    ackReceived = false;
    resendCount = 0;
    cachedLava = null;
    stuckReason = "";
    nextAlarmTick = 0;
    forwardHeld = false;
    backoffTicks = 0;
    sneakHeld = false;
    lastPullEndTick = -100_000L;
    restockStepsLeft = 0;
    pullActive = false;
    unloadedSomething = false;
    lastProgressTick = 0;
    resetEnderTrip();
    invalidateEnderCache();
    lastAutoLoadZone = null;
    dualChamberLoaded = false;

    // V6.7p14：双号新增的几个阶段状态
    dualTeleportWaitStart = 0;
    dualTeleportResends = 0;
    dualArriveWaitStart = 0;
    dualSettleStart = 0;
    pearlConfirmStreak = 0;
    pearlConfirmedTick = 0;
    pearlConfirmStart = 0;
    pearlConfirmRetries = 0;

    // V6.7p17：先判区再决定走哪一段——站在存储区开模块时不能再从 LOOT 起步
    //（自动搜索会把存储箱当待搬运箱，单箱/框选会直接寻路去源区）
    moverState = MoverState.ZONE_CHECK;
    trioState = TrioState.SETTLE;
    trioZone = StashMoveLogic.Zone.UNKNOWN;
    throwSub = 0;
    throwRetries = 0;
    throwSafeSpot = null;
    zoneSafeSpot.clear();
    restockRetries = 0;
    nextPearlCheckTick = 0;
    arriveWaitStart = 0;
    trapdoorClickAttempts = 0;
    trapdoorRetreats = 0;
    restockPhase = 0;
    restockPutbackTries = 0;
    lastHeartbeatTick = 0;
    lastHeartbeatPrintTick = 0;
    lastHeartbeatSummary = "";
    teleportFlood.clear();
    antiStuckTicks = -1;
    antiStuckCooldownUntil = 0;
    antiStuckCount = 0;
    antiStuckPending = false;
    ignoredTeleports = 0;
    lastPos = mc.player != null ? mc.player.getEntityPos() : null;

    if (isTrioMover()) {
        // V6.7p8：这里**不判区**。启动位置是随机的，判区 + 距离检查统一放到 tickTrioMover 的
        // 第一次 tick 里做（那里有「离两个区都太远就报警」的门槛）。原来在这里直接 initialZone()，
        // 会绕过距离检查。
        trioZone = StashMoveLogic.Zone.UNKNOWN;
        trioState = TrioState.SETTLE;
    }
}

@Override
public void onDeactivate() {
    releaseMovementKeys();
    PathManagers.get().stop();
    PathManagers.get().setAllowBreak(true);
    blacklist.clear();
    chestApproachCache.clear();
    chestNoSpot.clear();
    chestFailedSpots.clear();
    storageFullWaitStart = 0;
    chestQueue.clear();
    pullActive = false;
}

@EventHandler
void onGameLeft(GameLeftEvent event) {
    // 用户口径：断线/退服清零本次搬运统计（关模块不清）
    StashStats.get().reset();
    pullActive = false;
    teleportFlood.clear();
}

// ==================== 防卡（V6.7p9） ====================

/**
 * 统计服务端**橡皮筋式**位置校正的频率，判断是否「卡脚」。
 *
 * <p>人卡住时服务端会不停把你拉回原位（每拉一次就是一个相对校正包），
 * 5 秒内收到 8 次基本等于卡死。正常跑图不会到这个量。
 *
 * <p>V6.7p38 修误报（三号模式频繁报「检测到频繁传送」）：原来**所有**
 * {@link PlayerPositionLookS2CPacket} 都算一次，把「珍珠拉人／重生／跨维度」这类
 * 整坐标传送也当成了卡脚证据——三号模式一趟来回就有 2 次，很容易凑到阈值。
 * 现在按 {@code relatives} 分流：整坐标传送（空集合）直接忽略并清窗口，
 * 只有带 X/Y/Z（或 DELTA_*）的相对校正才计数；纯视角同步也不计。
 */
@EventHandler
void onPacketReceive(PacketEvent.Receive event) {
    if (!(event.packet instanceof PlayerPositionLookS2CPacket packet)) return;
    // V6.7p13：搬运端（双号/三人1号）与拉珍珠端（双号/三人2/3号）都参与防卡
    if (!isMoverRole() && !isPullerRole()) return;

    Set<PositionFlag> relatives = packet.relatives();
    if (relatives.isEmpty()) {
        // 整坐标传送 = 合法位移（珍珠拉人 / 重生 / 跨维度），不是卡脚
        teleportFlood.clear();
        ignoredTeleports++;
        return;
    }
    boolean hasPosition = relatives.contains(PositionFlag.X) || relatives.contains(PositionFlag.Y)
        || relatives.contains(PositionFlag.Z) || relatives.contains(PositionFlag.DELTA_X)
        || relatives.contains(PositionFlag.DELTA_Y) || relatives.contains(PositionFlag.DELTA_Z);
    if (!hasPosition) return;   // 只同步视角，与卡脚无关

    // ⚠️ 这个回调在**网络线程**：只记时间戳 + 置标志，绝不碰玩家/按键/寻路。
    // 真正的处理放到 onTick（客户端线程），见 tickAntiStuck 的调用点。
    if (teleportFlood.record(System.currentTimeMillis())) {
        antiStuckPending = true;
    }
}

// ==================== 主循环 ====================

@EventHandler
void onTick(TickEvent.Pre event) {
    if (mc.player == null || mc.world == null) return;
    tick++;
    lastPos = lastPos == null ? mc.player.getEntityPos() : lastPos;

    // 容器已打开 → 说明上一次点击成功，点击失败计数归零
    if (containerOpen()) openAttempts = 0;

    // 投完珍珠立即按 S 后退，避免站在气泡柱上触发珍珠（每 tick 处理，不受动作冷却影响）
    if (backoffTicks > 0) {
        mc.options.backKey.setPressed(true);
        backoffTicks--;
        if (backoffTicks <= 0) mc.options.backKey.setPressed(false);
    }

    // V6.7p9：防卡流程优先，进行中时状态机整体让路（否则一边救一边按原逻辑走，越救越卡）
    if (antiStuckTicks >= 0) {
        tickAntiStuck();
        return;
    }
    // 网络线程只置标志，真正的判定/动作在这里（客户端线程）做
    if (antiStuckPending) {
        antiStuckPending = false;
        long now = System.currentTimeMillis();
        if (tick >= 100 && now >= antiStuckCooldownUntil) {
            // V6.7p38：在气泡柱里 / 传送与投掷阶段，位置校正包本来就是常态，
            //   这时候打断只会把正在进行的投掷流程搅乱（p37 实机就是越救越乱）。
            boolean inWater = mc.player != null && mc.player.isTouchingWater();
            if (inWater || inLegitTeleportPhase()) {
                teleportFlood.clear();
                if (debug.get()) {
                    info("【防卡】忽略一次（" + (inWater ? "在水里" : "传送/投掷阶段") + "）");
                }
            } else {
                startAntiStuck();
                return;
            }
        }
    }

    if (cooldown > 0) {
        cooldown--;
        return;
    }

    // V6.7p13：正在寻路且真的在移动 → 算进展（双号/三人通用，不再只限 trio）。
    // 否则「从很远处走去珍珠箱/柱子」会被 2 分钟看门狗误杀；Baritone 原地打转不算。
    if (PathManagers.get().isPathing() && lastPos != null
        && !StashMoveLogic.isStalled(lastPos.x, lastPos.z, mc.player.getX(), mc.player.getZ(), 0.05)) {
        progress();
    }

    try {
        maybeAutoLoadChamber();
        if (isMoverRole()) {
            if (mode.get() == Mode.TRIO) tickTrioMover();
            else tickDualMover();
        } else if (isPullerRole()) {
            tickPuller();
        }
    } catch (Exception e) {
        if (debug.get()) error("自动搬运出错: " + e);
    } finally {
        if (lastPos != null) lastPos = mc.player.getEntityPos();
    }
}

/** 本 tick 的移动包（带朝向）发完之后再执行挂起的交互动作。 */
@EventHandler
void onMovementPost(SendMovementPacketsEvent.Post event) {
    if (afterMoveAction == null) return;
    Runnable action = afterMoveAction;
    afterMoveAction = null;
    action.run();
}

@EventHandler
void onReceiveMessage(ReceiveMessageEvent event) {
    if (mc.player == null || mc.world == null) return;

    var pattern = PeerMessageLogic.compileRegex(customRegex.get() ? regex.get() : PeerMessageLogic.DEFAULT_REGEX);
    var parsed = PeerMessageLogic.parsePrivate(event.getMessage().getString(), pattern);
    if (parsed == null) return;

    if (isPullerRole()) handlePullRequest(parsed);
    if (isMoverRole()) handleAck(parsed);
}

@EventHandler
void onInteractBlock(InteractBlockEvent event) {
    if (!isPullerRole() || !setupMode.get() || mc.world == null) return;
    BlockPos pos = event.result.getBlockPos();
    if (!(mc.world.getBlockState(pos).getBlock() instanceof TrapdoorBlock)) return;
    event.setCancelled(true);
    String name = "新珍珠点" + pearlPoints.get().size();
    pearlPoints.get().put(name, StashPearlLogic.formatPos(pos.getX(), pos.getY(), pos.getZ()));
    info("已记录珍珠点「" + name + "」，请在设置里把它改成玩家 ID");
}

// ==================== 渲染 ====================

@EventHandler
void onRender(Render3DEvent event) {
    if (mc.player == null || mc.world == null) return;

    Color green = new Color(0, 255, 0, 100);        // 珍珠房活板门
    Color blue = new Color(0, 170, 255, 100);       // 珍珠箱
    Color yellow = new Color(255, 255, 0, 100);     // 存储箱
    Color orange = new Color(255, 140, 0, 100);     // 已搬空拉黑
    Color cyan = new Color(0, 255, 255, 100);       // 珍珠点（拉珍珠端）
    Color source = new Color(255, 0, 200, 160);     // 待搬运箱（品红，最显眼）
    Color faint = new Color(255, 0, 200, 45);       // 扫描到的其它待搬运箱（淡）
    Color active = new Color(255, 255, 255, 220);   // 当前正在操作的箱子

    if (isMoverRole()) {
        if (isDualMover()) {
            drawIfSet(event, targetChest.get(), source);    // 待搬运箱（单箱子模式的坐标）
            drawIfSet(event, trapdoor.get(), green);
            drawIfSet(event, pearlChest.get(), blue);
            drawIfSet(event, storeChest.get(), yellow);
        } else {
            drawIfSet(event, sourceTarget.get(), source);   // 待搬运箱（三号模式坐标）
            drawIfSet(event, sourceTrapdoor.get(), green);
            drawIfSet(event, storeTrapdoor.get(), green);
            drawIfSet(event, trioStoreChest.get(), yellow);
        }
        // 自动/框选扫到的待搬运箱队列（当前目标另外用高亮画）
        for (BlockPos p : chestQueue) {
            if (p.equals(openChest)) continue;
            event.renderer.box(p, faint, faint, ShapeMode.Sides, 0);
        }
        // 当前正在操作（要点开）的箱子：白框全亮，一眼看出它在开哪一格
        if (openChest != null && !openChest.equals(BlockPos.ORIGIN)) {
            event.renderer.box(openChest, active, active, ShapeMode.Both, 0);
        }
        for (BlockPos p : blacklist) {
            event.renderer.box(p, orange, orange, ShapeMode.Sides, 0);
        }
    }

    if (isPullerRole()) {
        for (String v : pearlPoints.get().values()) {
            int[] xyz = StashPearlLogic.parsePos(v);
            if (xyz == null) continue;
            event.renderer.box(new BlockPos(xyz[0], xyz[1], xyz[2]), cyan, cyan, ShapeMode.Sides, 0);
        }
        if (pullActive && pullPos != null) {
            event.renderer.box(pullPos, green, green, ShapeMode.Both, 0);
        }
    }
}

// ==================== 扫描初始化 + 腔室自动加载（8.7p1） ====================

@Override
void scanInit() {
    if (mc.player == null || mc.world == null) {
        scanSummary = "还没进游戏，进服后再扫描。";
        return;
    }
    BlockPos center = mc.player.getBlockPos();
    BlockPos store = null, loot = null, pearl = null;
    double sd = Double.MAX_VALUE, ld = Double.MAX_VALUE, pd = Double.MAX_VALUE;
    for (ItemFrameEntity frame : mc.world.getEntitiesByClass(ItemFrameEntity.class,
        mc.player.getBoundingBox().expand(SCAN_RANGE), e -> true)) {
        ItemStack held = frame.getHeldItemStack();
        if (held.isEmpty()) continue;
        String id = Registries.ITEM.getId(held.getItem()).toString();
        StashInitLogic.MarkRole role = StashInitLogic.roleOfMarker(id);
        if (role == StashInitLogic.MarkRole.NONE) continue;
        BlockPos pos = resolveFrameContainer(frame);
        if (pos == null) continue;
        double d = pos.getSquaredDistance(center);
        if (role == StashInitLogic.MarkRole.STORE && d < sd) { sd = d; store = pos; }
        else if (role == StashInitLogic.MarkRole.LOOT && d < ld) { ld = d; loot = pos; }
        else if (role == StashInitLogic.MarkRole.PEARL && d < pd) { pd = d; pearl = pos; }
    }
    scanStorePos = store; scanLootPos = loot; scanPearlPos = pearl;

    List<String> lines = new ArrayList<>();
    if (isDualMover()) {
        if (store != null) { storeChest.set(store); lines.add("存储箱 " + store.toShortString()); }
        if (loot != null) {
            chestMode.set(ChestMode.SINGLE); targetChest.set(loot);
            lines.add("取货箱 " + loot.toShortString() + "（已切单箱）");
        }
        if (pearl != null) { pearlChest.set(pearl); lines.add("珍珠箱 " + pearl.toShortString()); }
    } else if (isTrioMover()) {
        if (store != null) { trioStoreChest.set(store); lines.add("存储箱 " + store.toShortString()); }
        if (loot != null) {
            sourceChestMode.set(ChestMode.SINGLE); sourceTarget.set(loot);
            lines.add("取货箱 " + loot.toShortString() + "（已切单箱）");
        }
        if (pearl != null) {
            BlockPos srcAnchor = sourceTarget.get(), stAnchor = trioStoreChest.get();
            boolean hasSrc = isSetPos(srcAnchor), hasSt = isSetPos(stAnchor);
            double dSrc = hasSrc ? pearl.getSquaredDistance(srcAnchor) : Double.MAX_VALUE;
            double dSt = hasSt ? pearl.getSquaredDistance(stAnchor) : Double.MAX_VALUE;
            StashMoveLogic.Zone z = StashInitLogic.pearlZone(dSrc, dSt, hasSrc, hasSt);
            if (z == StashMoveLogic.Zone.SOURCE) {
                sourcePearlChest.set(pearl); lines.add("珍珠箱→待搬运区 " + pearl.toShortString());
            } else if (z == StashMoveLogic.Zone.STORE) {
                storePearlChest.set(pearl); lines.add("珍珠箱→存储区 " + pearl.toShortString());
            } else {
                lines.add("珍珠箱 " + pearl.toShortString() + "：先设取货/存储箱才能分区，未写入");
            }
        }
    } else {
        lines.add("拉珍珠端不搬货，不用扫描箱子。");
    }
    if (isMoverRole() && store == null && loot == null && pearl == null) {
        lines.add("周围 16 格没认到标记展示框（红石块/红石粉/珍珠）。");
    }
    scanSummary = String.join("\n", lines);
    // 聊天栏只报认到了哪几类箱子，绝不带坐标（无政府服坐标泄露=暴露基地）
    if (isMoverRole()) {
        List<String> found = new ArrayList<>();
        if (store != null) found.add("存储箱");
        if (loot != null) found.add("取货箱");
        if (pearl != null) found.add("珍珠箱");
        info(found.isEmpty()
            ? "【搬运】扫描初始化：周围 16 格没认到标记展示框（红石块/红石粉/珍珠）"
            : "【搬运】扫描初始化：认到" + String.join("、", found) + "，坐标已填入设置");
    }
}

@Override
String initStatus() {
    return scanSummary;
}

static boolean isSetPos(BlockPos p) {
    return p != null && !p.equals(BlockPos.ORIGIN);
}

/** 展示框标记 → 对应容器：箱子/陷阱箱（双箱取另一半）或木桶；框下 2 格潜影盒。 */
BlockPos resolveFrameContainer(ItemFrameEntity frame) {
    Direction facing = frame.getHorizontalFacing();
    BlockPos attached = frame.getAttachedBlockPos();
    if (attached != null) {
        BlockPos supportPos = attached.offset(facing.getOpposite());
        BlockState support = mc.world.getBlockState(supportPos);
        if (isScanChest(support)) {
            BlockPos other = otherChestHalf(support, supportPos);
            return other != null ? other : supportPos;
        }
        if (support.isOf(Blocks.BARREL)) return supportPos;
    }
    BlockPos below2 = frame.getBlockPos().down(2);
    if (mc.world.getBlockState(below2).getBlock() instanceof ShulkerBoxBlock) return below2;
    return null;
}

static boolean isScanChest(BlockState st) {
    return st.isOf(Blocks.CHEST) || st.isOf(Blocks.TRAPPED_CHEST);
}

BlockPos otherChestHalf(BlockState state, BlockPos pos) {
    if (!state.contains(ChestBlock.CHEST_TYPE) || !state.contains(ChestBlock.FACING)) return null;
    ChestType type = state.get(ChestBlock.CHEST_TYPE);
    if (type == ChestType.SINGLE) return null;
    Direction dir = state.get(ChestBlock.FACING);
    Direction neighborDir = switch (dir) {
        case NORTH -> type == ChestType.LEFT ? Direction.EAST : Direction.WEST;
        case SOUTH -> type == ChestType.LEFT ? Direction.WEST : Direction.EAST;
        case WEST -> type == ChestType.LEFT ? Direction.NORTH : Direction.SOUTH;
        case EAST -> type == ChestType.LEFT ? Direction.SOUTH : Direction.NORTH;
        default -> null;
    };
    if (neighborDir == null) return null;
    BlockPos neighbor = pos.offset(neighborDir);
    BlockState other = mc.world.getBlockState(neighbor);
    if (!isScanChest(other)) return null;
    if (other.get(ChestBlock.CHEST_TYPE) == type) return null;
    if (other.get(ChestBlock.FACING) != dir) return null;
    return neighbor;
}

/** 每 tick 调用，但按区切换/开机节流：只在需要时真正扫一次腔室。 */
void maybeAutoLoadChamber() {
    if (!isMoverRole() || mc.player == null || mc.world == null) return;
    if (isTrio()) {
        if (trioZone == StashMoveLogic.Zone.UNKNOWN || trioZone == lastAutoLoadZone) return;
        lastAutoLoadZone = trioZone;
        autoLoadChamber(trioZone == StashMoveLogic.Zone.SOURCE ? sourceTrapdoor : storeTrapdoor);
    } else if (isDualMover()) {
        if (dualChamberLoaded) return;
        dualChamberLoaded = true;
        autoLoadChamber(trapdoor);
    }
}

/** 找周围 16 格里牌面含本号名字的告示牌：下方 1 格活板门 → 腔室=下方 1 格，否则下方 2 格。 */
void autoLoadChamber(Setting<BlockPos> trapdoorSetting) {
    String name = mc.player.getName().getString();
    BlockPos center = mc.player.getBlockPos();
    BlockPos bestSign = null;
    double best = Double.MAX_VALUE;
    BlockPos min = center.add(-16, -SIGN_SCAN_UP, -16);
    BlockPos max = center.add(16, SIGN_SCAN_UP, 16);
    for (BlockPos p : BlockPos.iterate(min, max)) {
        if (!(mc.world.getBlockState(p).getBlock() instanceof AbstractSignBlock)) continue;
        if (!(mc.world.getBlockEntity(p) instanceof SignBlockEntity sign)) continue;
        StringBuilder sb = new StringBuilder();
        for (var line : sign.getFrontText().getMessages(false)) sb.append(line.getString()).append('\n');
        if (!StashInitLogic.signContainsName(sb.toString(), name)) continue;
        double d = p.getSquaredDistance(center);
        if (d < best) { best = d; bestSign = p.toImmutable(); }
    }
    if (bestSign == null) return;
    boolean trapdoorAtDown1 = mc.world.getBlockState(bestSign.down(1)).getBlock() instanceof TrapdoorBlock;
    int steps = StashInitLogic.chamberDownSteps(trapdoorAtDown1);
    BlockPos chamber = bestSign.down(steps);
    trapdoorSetting.set(chamber);
    info("【搬运】腔室自动加载：" + StashInitLogic.chamberAnnounce(trapdoorAtDown1) + "（坐标已填入设置）");
}

void drawIfSet(Render3DEvent event, BlockPos pos, Color color) {
    if (pos == null || pos.equals(BlockPos.ORIGIN)) return;
    event.renderer.box(pos, color, color, ShapeMode.Both, 0);
}
}
