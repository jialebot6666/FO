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

public abstract class StashMoverBase extends StashMoverConfig {
    protected StashMoverBase(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/**
 * 双号搬运端的路线（V6.7p14 按三号的走法重排）。
 *
 * <p>旧顺序是「发拉我 → 等收到 → 走向柱子 → 投珍珠 → 还珍珠 → 走去存储箱 → 卸货 → 自杀」，
 * 两个硬伤：① 收到「收到N」时人还在待搬运箱区，代码立刻开始走向存储区的活板门
 * （源区读不到那边的区块，站位搜索必然返回空 → 直接把活板门当归宿点跨图寻路），
 * 被珍珠拉过去的瞬间旧路径还活着，人就会顺着旧路往回走/乱走；
 * ② 卸货排在投珍珠后面，投掷链路任何一环不过，卸货永远轮不到 —— 表现为「不储存」。
 *
 * <p>现在的路线（与三号同构）：
 * 取货 → 发拉我 → 等确认 → <b>等落地</b> → <b>到达静默 2 秒</b> → <b>脱离气泡柱</b>
 * → 卸货 → 取珍珠 → 投回程票 → 还余量 → <b>确认腔室有珍珠</b> → 延时自杀 → 重生。
 */
enum MoverState {
    ZONE_CHECK,
    LOOT, ENDER_PUT, SEND, WAIT_ACK, WAIT_TELEPORT, ARRIVE_WAIT, SETTLE,
    UNLOAD, ENDER_TAKE, TAKE_PEARL, THROW, PUT_BACK, CONFIRM_PEARL,
    SUICIDE_PREP, SUICIDE_LAVA, DEAD_WAIT, REFILL, STUCK
}

/**
 * 三号模式 1 号搬运端的阶段（V6.7p3 重排：校正 → 补货 → 投珍珠 → 取货/存货 → 私信）。
 *
 * <p>V6.7p7 在最前面插入 {@link #ARRIVE_WAIT}：被拉过来后先停 2 秒等区块加载再动手
 * （用户实机反馈：以前一落地就立刻开活板门/脱离，地形还没同步，判断全乱）。
 */
enum TrioState {
    ARRIVE_WAIT, SETTLE, RESTOCK, THROW, LOOT, ENDER_PUT, UNLOAD, ENDER_TAKE, SEND, WAIT_TELEPORT, STUCK, REFILL
}

// ==================== 运行时状态 ====================

/**
 * 三号模式节奏常量（V6.7p7，用户口径「一步一步来，不要那么紧凑」）。
 *
 * <p>全部以 tick 计（20 tick = 1 秒）。原来各步骤之间只隔 2~5 tick，
 * 服务端还没把结果同步回来就进了下一步，表现就是「跳步、看起来没等」。
 */
static final int ARRIVE_WAIT_TICKS = 40;    // 被拉过来后先等 2 秒（区块/实体加载）
static final int PACE_SETTLE_DONE = 10;     // 脱离完成 → 下一步
static final int PACE_STEP = 6;             // 投掷子步骤之间
static final int PACE_THROW_DONE = 10;      // 投完 → 取货/存货
static final int PACE_RESTOCK_DONE = 10;    // 补珍珠完成 → 投掷
static final int PACE_TRAPDOOR_CLICK = 14;  // 点活板门后等方块状态同步

// ===== V6.7p20：拉珍珠端的到达判定（与寻路目标同一套尺度）=====
/** 水平离珍珠点多近算「到了」（格）。 */
static final double PEARL_NEAR_HORIZONTAL = 2.5;
/** 高度差多大以内算「到了」（格）。 */
static final double PEARL_NEAR_DY = 2.5;
/** 寻路目标给的容忍度（GoalNear range，格）。 */
static final int PULLER_GOAL_RANGE = 2;

// ===== V6.7p14：双号的回程票（腔室珍珠）确认 =====
/** 连续这么多 tick 都在腔室里检测到自己的珍珠才算确认（实体同步有延迟，看一帧不算）。 */
static final int PEARL_CONFIRM_TICKS = 6;
/** 投出后等多久还没在腔室里看到珍珠 → 判定没进柱，重投（100 tick = 5 秒）。 */
static final int PEARL_CONFIRM_TIMEOUT = 100;
/** 投完到「确定要自杀」之间允许重走正前方的次数（V6.7p18，用户口径：最多重走 3 次）。 */
static final int FRONT_ALIGN_MAX_TRIES = 3;
/** 单次「走到正前方」的等待上限（tick）：超了算一次重走。 */
static final int FRONT_ALIGN_TIMEOUT = 240;

// ===== V6.7p11：照 PearlDrop 校准的一套判定阈值与超时 =====
/** 判定「已居中」的最大水平距离（格）。超过说明还没到边缘。 */
static final double TRIO_CENTER_DIST = 1.2;
/** 判定「人在门板正对面那一格」的水平容差（格）：格子半宽 0.5，留 0.05 余量。 */
static final double FRONT_CELL_TOLERANCE = 0.45;
/** 四个水平方向（告示牌扫描 / 方向换算用）。 */
static final Direction[] HORIZONTAL_DIRS = {
    Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
};
/** 告示牌扫描高度：活板门正上方 1~3 格（用户口径：这段内必定有告示牌）。 */
static final int SIGN_SCAN_UP = 3;
/** 判定珍珠「在 1×1 柱内」的水平容差（格）：半宽 0.5，留 0.05 余量（V6.7p22 收紧，原 0.9）。 */
static final double PEARL_IN_COLUMN_XZ = 0.55;
/** 判定「已居中」需要连续满足的 tick 数（PearlDrop centerStallTicks）。 */
static final int TRIO_CENTER_STALL_TICKS = 6;
/** 单次投掷确认超时（tick）。PearlDrop throwTimeoutTicks。 */
static final int TRIO_THROW_TIMEOUT = 40;
/** 投掷重试上限。 */
static final int TRIO_MAX_THROW_RETRIES = 3;
/** 退回安全距离（格）。PearlDrop retreatDistance —— 原来我们用的 2.5 太远。 */
static final double TRIO_RETREAT_DISTANCE = 1.0;
/** 走近柱子的超时（tick）。 */
static final int TRIO_APPROACH_TIMEOUT = 120;
/** 退回超时（tick）。 */
static final int TRIO_RETREAT_TIMEOUT = 80;

/**
 * 防卡参数（V6.7p9，照搬 ZenithProxy futa 插件 AntiStuck 的判定思路）。
 *
 * <p>原理：人一旦被卡住（挤在方块里/被水柱顶住），服务端会不停发位置校正包
 * （{@link PlayerPositionLookS2CPacket}），客户端每收一个就回一个确认包。
 * 所以「5 秒内收到 6 次」基本就等于卡住了——正常玩不会这么频繁。
 * 检测到之后：松键 → 停寻路 → 等 20 tick 让状态稳定 → 寻路到最近的能站人的格子。
 */
static final int ANTI_STUCK_TRIGGER = 8;
static final long ANTI_STUCK_WINDOW_MS = 5000;
static final int ANTI_STUCK_SETTLE_TICKS = 20;
/** 两次脱困之间的最小间隔（V6.7p38：5 秒 → 10 秒，避免刚脱困又被同一批包喂到阈值）。 */
static final long ANTI_STUCK_COOLDOWN_MS = 10_000;

// ===== V6.7p21：过滤箱（有物品但不符合「只拿潜影盒」）的处理 =====
/** 跳过期：10 秒后才允许重新打开同一个箱子，避免每 tick 重复开同一个箱子。 */
static final int SKIP_TICKS = 200;
/** 「箱子被过滤」提示的最小间隔（tick）：30 秒一条。 */
static final int FILTERED_WARN_INTERVAL = 600;

long tick;
int cooldown;

// 双号搬运
MoverState moverState = MoverState.LOOT;
final Set<BlockPos> blacklist = new HashSet<>();
/**
 * 「箱里有物品、但不符合过滤条件」的箱子 → 跳过期（tick）。
 *
 * <p>V6.7p21：这类箱子不能拉黑（拉黑后整趟都不再被看），也不能每 tick 重开，
 * 所以只跳过 {@link #SKIP_TICKS}，等补货或用户改设置后还能重试。
 */
final LinkedHashMap<BlockPos, Long> skippedUntil = new LinkedHashMap<>();
/** 上一次「箱子被过滤」提示的 tick（30 秒一条，别刷屏）。 */
long lastFilteredWarnTick;
final List<BlockPos> chestQueue = new ArrayList<>();
int queueIndex;
BlockPos openChest;
/** 连续点击同一个箱子却没打开的次数（点不开就报错，不再无限沉默重试）。 */
int openAttempts;
/** 当前寻路目标（寻路守卫：同一目标不重复下发，避免每 tick 重置 Baritone 路径）。 */
BlockPos pathTarget;
/**
 * 当前寻路目标的类型（V6.7p23）。
 *
 * <p>同一个坐标在不同层之间切换时，目标类型也要跟着变，否则「同目标不重复下发」的守卫
 * 会把新目标吞掉。
 */
PathGoal pathGoal;
/**
 * 每个箱子算好的落脚点（V6.7p25）：spot = 该站的空气格，los = 从那里能不能直视箱子。
 * 箱子换层/被拆/不再可站时重算；{@link #chestNoSpot} 记「算过，周围确实没有可站格」。
 */
final Map<BlockPos, ChestApproach> chestApproachCache = new HashMap<>();
/** 四周 3 格内没有可站格的箱子（本次会话不再尝试，避免每 tick 重算 + 反复走箱子正上方）。 */
final Set<BlockPos> chestNoSpot = new HashSet<>();
/**
 * 换格机制（V6.7p33）：每个箱子「试过失败的落脚点」→ 失败时刻。
 * 选格时跳过它们；{@link #SPOT_RETRY_AFTER_TICKS} 之后自动过期（地形可能变了）。
 */
final Map<BlockPos, LinkedHashMap<BlockPos, Long>> chestFailedSpots = new HashMap<>();
/** 失败落脚点的重试间隔：60 秒。 */
static final long SPOT_RETRY_AFTER_TICKS = 1200;
/** 上次换格的 tick（40 tick 节流：一次失败只换一次格）。 */
long lastSpotRotateTick;

// ===== 存储箱满仓等待（V6.7p35） =====
/** 存储箱满仓等待的起始 tick；0 = 未在等待。 */
long storageFullWaitStart;
/** 等待的存储箱（换箱重新计时）。 */
BlockPos storageFullWaitChest;
/**
 * 存储箱满仓等待上限：3 分钟。
 * 漏斗每 8 game tick 吸 1 个物品（2.5 个/秒），一组潜影盒（27 格不可叠）单漏斗约 11 秒吸完，
 * 多个漏斗更快；3 分钟足够覆盖最慢的常见场地，超过即视为漏斗故障，按原语义关模块/卡死。
 */
static final long STORAGE_FULL_WAIT_LIMIT = 3600;
/** 当前正在接近的箱子 + 开始时间（走不到就报警/跳过，别无限挂着）。 */
BlockPos approachChest;
long approachStartTick;
/** 单个箱子「走到落脚点」的等待上限（30 秒）；超时按模式决定跳过还是继续。 */
static final int APPROACH_TIMEOUT = 600;
/** 选箱子时最多向后看几个，挑「落脚点有视线」的那个（V6.7p25）。 */
static final int LOS_LOOKAHEAD = 4;

// ===== V6.7p27：末影箱中转 =====
/** 本趟是否已经往末影箱存过货（一趟只存一次，避免来回倒腾）。 */
boolean enderPutDone;
/** 本趟是否已经从末影箱取过货（一趟只取一次）。 */
boolean enderTakeDone;
/** 本次要打开的那台末影箱（进状态时扫出来的）。 */
BlockPos enderTarget;
/** 末影箱扫描缓存（附近没有时也缓存一小会儿，别每 tick 全立方体扫一遍）。 */
BlockPos enderChestCache;
long enderChestCacheTick;
/** 进入末影箱状态的 tick（用于「打不开就放弃本趟」的超时）。 */
long enderStateStart;
/** 单次末影箱操作（存/取）的等待上限：30 秒（含从 2~6 格外走过来的时间）。 */
static final int ENDER_STATE_TIMEOUT = 600;
/** 末影箱状态里「关掉非末影箱界面」的容忍次数，超过就判定识别异常并降级（V6.7p29）。 */
static final int ENDER_CLOSE_LIMIT = 3;
/** 本状态里已经关掉过几次「不是末影箱」的界面（防止打开/关闭死循环）。 */
int enderCloseCount;
/** 是否已经打过「末影箱界面已就绪」的调试行（每趟只打一次）。 */
boolean enderOpenLogged;
/** 「附近没有末影箱」的负缓存时长（tick）。 */
static final int ENDER_SCAN_TTL = 20;
long pathStartTick;
/** 同一个精确走位目标开始的时间（用于 20 秒超时判定，不随每次重发归零）。 */
long pathToSince;
int pathRetries;
boolean finalTrip;
int pullCount;
int expectedN;
boolean ackReceived;
long lastSendTick;
int resendCount;
long verifyStartTick;
long lastPearlThrowTick;

// ===== V6.7p14：双号的「等落地 / 到达 / 回程票确认」三件事 =====
/** 发出「拉我」后开始等落地的 tick。 */
long dualTeleportWaitStart;
/** 等落地阶段已经原样重发了几次（与 ack 阶段的重发分开计数）。 */
int dualTeleportResends;
/** 落地后静默开始的 tick（等区块加载）。 */
long dualArriveWaitStart;
/** 脱离气泡柱开始计时的 tick（0 = 还没开始）。 */
long dualSettleStart;
/** 连续几 tick 在腔室里检测到自己的珍珠（确认回程票用）。 */
int pearlConfirmStreak;
/** 回程票确认成功的那一 tick；0 = 未确认，**禁止自杀**。 */
long pearlConfirmedTick;
/** 本轮确认开始计时的 tick。 */
long pearlConfirmStart;
/** 本轮已经因为「没确认到」重投了几次。 */
int pearlConfirmRetries;
long refillStartTick;
BlockPos cachedLava;
long lavaScanTick;
int warnCooldown;
String stuckReason = "";
long nextAlarmTick;
boolean forwardHeld;
/** 投掷后按 S 后退的剩余 tick（防止脚踩气泡柱触发珍珠）。 */
int backoffTicks;
/** 投掷时是否按住潜行键。 */
boolean sneakHeld;

// 三号模式
TrioState trioState = TrioState.SETTLE;
/** 投掷子步骤：0=开始/检珍珠 1=校正站位 2=开活板门 3=潜行走近 4=投掷 5=退回 6=校验 */
int throwSub;
int throwRetries;
BlockPos throwSafeSpot;
/** V6.7p18：开门后「纠到正前方」已经重走了几次。 */
int frontAlignTries;
/** V6.7p18：本轮纠位的开始 tick（0 = 还没开始）。 */
long frontWalkStart;

// ===== V6.7p10：短按键站位（1 格级不再调寻路）=====
BlockPos stepTarget;
int stepTicks;
int stepStuckTicks;
int stepPhase;
double stepLastX;
double stepLastZ;
int stepFailCount;
// 最后 1 格「潜行贴到边缘」的计数
int edgeTicks;
int edgeStuckTicks;
/** 连续满足「走不动 + 离柱心 <1.2」的 tick 数（PearlDrop 的 centerStallTicks）。 */
int edgeCentered;
int edgePhase;
double edgeLastX;
double edgeLastZ;
/** 投掷前记录的背包珍珠数：数量下降 = 投出去了（V6.7p11，PearlDrop 的判定方式）。 */
int pearlCountBefore;
/** 补货子步骤（V6.7p12）：0=未开始 1=已拿起整堆 2=逐颗放 3=放回余量 4=确认光标空后关闭。 */
int restockPhase;
/** 放回余量的尝试次数（防止死循环把所有槽位都试一遍）。 */
int restockPutbackTries;
/** 走到目标格中心的判定半径（格）。 */
static final double STEP_ARRIVE_EPS = 0.35;
/** 挂起的交互动作：等本 tick 的移动包（带新朝向）发完再执行。 */
Runnable afterMoveAction;

/** 每个区第一次找到的安全站位（缓存后复用，避免每次传送过来都重新搜一遍）。 */
final java.util.Map<StashMoveLogic.Zone, BlockPos> zoneSafeSpot = new java.util.HashMap<>();
int restockRetries;
long nextPearlCheckTick;
StashMoveLogic.Zone trioZone = StashMoveLogic.Zone.UNKNOWN;
long teleportWaitStart;
Vec3d lastPos;

// V6.7p7：到达后等待 + 逐步诊断
/** 被拉过来后开始等待的 tick（ARRIVE_WAIT 截止点）。 */
long arriveWaitStart;
/** 连续点活板门没打开的累计次数（换目标/打开成功即归零）。 */
int trapdoorClickAttempts;
/** 「退开重来」轮数（V6.7p12，连点 6 次没开就退开换角度，最多 2 轮）。 */
int trapdoorRetreats;
/** 上一次打印的「朝向三来源」摘要（只在结论变化时打印，避免每 tick 刷屏）。 */
String lastSideDump = "";
/** 调试心跳：上次打印摘要的 tick。 */
long lastHeartbeatTick;
/** 心跳摘要真正打印出去的 tick（内容不变时用它控制「仍在…」的间隔）。 */
long lastHeartbeatPrintTick;
/** 上一次打印的状态/子步骤，用于“只在变化时打印”。 */
String lastHeartbeatSummary = "";

// ===== 防卡（V6.7p9，照搬 ZenithProxy futa 插件 AntiStuck 的判定思路）=====
/** 位置校正包洪泛检测：5 秒内 6 次 = 卡脚。 */
final TeleportFloodDetector teleportFlood =
    new TeleportFloodDetector(ANTI_STUCK_WINDOW_MS, ANTI_STUCK_TRIGGER);
/** >=0 表示防卡流程正在进行（此时状态机让路）。 */
int antiStuckTicks = -1;
/** 防卡冷却截止时间（毫秒），避免连续触发。 */
long antiStuckCooldownUntil;
/** 本次防卡已经救过几次（用于日志/诊断）。 */
int antiStuckCount;
/** 网络线程发现「疑似卡脚」时置位，由客户端线程（onTick）接手处理。 */
volatile boolean antiStuckPending;
/** V6.7p38 诊断：本窗口内被忽略的整坐标传送次数（珍珠拉人/重生/跨维度）。 */
int ignoredTeleports;

// 拉珍珠
boolean pullActive;
BlockPos pullPos;
String pullRequester;
int pullN = -1;
long pullStartTick;
int pullPhase;
boolean pullClickSent;
boolean pullTrapdoorWasOpen;
long pullClickStartTick;
int pullClickAttempts;
BlockPos pullStartPos;
long pullReturnStart;
/** 上一次拉珍珠结束（或放弃）的 tick，用于请求冷却。 */
long lastPullEndTick = -100_000L;

// 三号珍珠补货（精确补到 target，一颗一颗）
int restockStepsLeft;
int restockChestSlot;
int restockInvSlot;

/** 本轮卸货是否真的卸过东西（统计「趟数」用，空手开局不算一趟）。 */
boolean unloadedSomething;
/** 长时间无进展看门狗（防死循环卡住不报警）。 */
long lastProgressTick;

/** 双号的源区锚点：单箱 = 目标箱子，框选 = 框中心，自动搜索 = 没有（null）。 */
BlockPos dualSourceAnchor() {
    switch (chestMode.get()) {
        case SINGLE -> {
            BlockPos t = targetChest.get();
            return t.equals(BlockPos.ORIGIN) ? null : t;
        }
        case RANGE -> {
            BlockPos a = pos1.get();
            BlockPos b = pos2.get();
            if (a.equals(BlockPos.ORIGIN) || b.equals(BlockPos.ORIGIN)) return null;
            return new BlockPos((a.getX() + b.getX()) / 2,
                (a.getY() + b.getY()) / 2, (a.getZ() + b.getZ()) / 2);
        }
        default -> {
            return null;
        }
    }
}

/** 到存储侧三个锚点（存储箱 / 珍珠箱 / 活板门）的最近水平距离；都没配返回 {@code MAX_VALUE}。 */
double nearestStoreAnchorDistanceXZ() {
    double best = Double.MAX_VALUE;
    for (BlockPos p : new BlockPos[]{storeChest.get(), pearlChest.get(), trapdoor.get()}) {
        if (p == null || p.equals(BlockPos.ORIGIN)) continue;
        double d = Math.hypot(mc.player.getX() - (p.getX() + 0.5),
            mc.player.getZ() - (p.getZ() + 0.5));
        if (d < best) best = d;
    }
    return best;
}

String distText(BlockPos p) {
    return numberText(Math.hypot(mc.player.getX() - (p.getX() + 0.5),
        mc.player.getZ() - (p.getZ() + 0.5))) + " 格";
}

static String numberText(double d) {
    return String.format(Locale.ROOT, "%.0f", d);
}

/** 「投一颗珍珠进柱子」共享子流程的结果（V6.7p13 起，三人 1号 与 双号搬运端共用）。 */
enum ThrowSeq { RUNNING, DONE, NO_PEARL, FAILED }

/**
 * 站位目的（V6.7p22）。
 *
 * <ul>
 *   <li>{@link #ESCAPE}：先从气泡柱里出来，允许站到附近任意能站的格；</li>
 *   <li>{@link #THROW}：投掷前的站位，**只允许活板门门板的正对面**，正前方被挡就拒绝投掷，
 *       绝不退到侧面（旧实现会打分挑侧面，实机就是「往两旁投」）。</li>
 * </ul>
 */
enum SettlePurpose { ESCAPE, THROW }

/** 箱子旁算好的落脚点（V6.7p25）：spot 是空气格，los = 从那里能不能直视箱子。 */
record ChestApproach(BlockPos spot, boolean los) {
}

/** 靠近箱子的三种结果（V6.7p25）：已经能开 / 正在走 / 周围没有可站格。 */
enum Approach { IN_RANGE, MOVING, NO_SPOT }

/**
 * 寻路目标的两种口径（V6.7p25）。
 *
 * <ul>
 *   <li>{@link #PRECISE}：GoalNear(pos, 0)，脚必须落在目标格（近处用，站得准）；</li>
 *   <li>{@link #NEAR}：GoalNear(pos, 1)，3D 距离 1 格内（远处用，容错高）。</li>
 * </ul>
 *
 * <p>⚠️ 两个都必须让 Y 参与，并且目标永远是**箱子旁边的空气格**，不是箱子本身 ——
 * 这是「不会走到箱子正上方」的根本保证。
 */
enum PathGoal { PRECISE, NEAR }
}
