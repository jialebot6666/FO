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

public abstract class StashMoverChest extends StashMoverMove {
    protected StashMoverChest(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/**
 * 在箱子周围找「站过去就能开」的落脚点（V6.7p25）。
 *
 * <p>候选由 {@link StashChestSpotLogic} 生成（搬运专用，不复用挖沙那套）：
 * 水平 1~3 圈 × {chestY, chestY+1}，**排除箱子自身那一列**，所以永远不会出现「站箱子上」。
 * 排序：有视线 &gt; 离得近 &gt; 同层。
 *
 * <p>结果按箱子缓存；落脚点不可站了会重算；四周确实没有可站格时记进
 * {@link #chestNoSpot}，本次会话不再尝试这个箱子。
 *
 * @return 落脚点；四周 3 格内没有可站格时返回 null
 */
ChestApproach findChestApproach(BlockPos chest) {
    if (mc.world == null || mc.player == null || chest == null) return null;
    // 区块没加载 / 箱子已经没了：方块会长成空气，这时候算出来的「没落脚点」是假结论，
    // 绝不能记进 chestNoSpot（否则远距离补珍珠时会把珍珠箱永久拉黑）。
    var chestState = mc.world.getBlockState(chest);
    if (!(chestState.getBlock() instanceof ChestBlock)
        && !(chestState.getBlock() instanceof ShulkerBoxBlock)
        && !(chestState.getBlock() instanceof EnderChestBlock)) {
        return null;
    }
    if (chestNoSpot.contains(chest)) return null;
    ChestApproach cached = chestApproachCache.get(chest);
    if (cached != null && isStandable(cached.spot()) && !isSpotFailed(chest, cached.spot())) return cached;

    BlockPos partner = chestPartner(chest);

    // V6.7p33：候选 = 箱子周围 1~3 圈 + **玩家当前格的水平邻格**。
    // 邻格解决「就差旁边挪一格」：站得稍远时，隔壁那格在箱子 3 圈之外，根本不在旧候选里。
    List<int[]> cands = new ArrayList<>(StashChestSpotLogic.candidates(chest.getX(), chest.getY(), chest.getZ()));
    BlockPos feet = mc.player.getBlockPos();
    for (Direction h : HORIZONTAL_DIRS) {
        BlockPos n = feet.offset(h);
        cands.add(new int[]{n.getX(), n.getY(), n.getZ()});
    }

    // 两遍：第一遍跳过「最近失败过」的格；全被失败记录盖住就清掉重选（允许重新逐个再试一轮）
    for (int pass = 0; pass < 2; pass++) {
        ChestApproach best = null;
        double bestScore = Double.MAX_VALUE;
        for (int[] c : cands) {
            BlockPos p = new BlockPos(c[0], c[1], c[2]);
            if (pass == 0 && isSpotFailed(chest, p)) continue;
            if (!isStandable(p)) continue;
            // 站过去必须真的够得着（V6.7p28：按包围盒距离预筛，否则选到 2 格外的点会永远开不了）
            if (eyeBoxDistanceAt(p, chest) > openReach.get()) continue;
            boolean los = hasLineOfSight(p, chest, partner);
            double distSq = mc.player.getBlockPos().getSquaredDistance(p);
            double score = StashChestSpotLogic.score(los, distSq, c[1] - chest.getY());
            if (score < bestScore) {
                bestScore = score;
                best = new ChestApproach(p, los);
            }
        }
        if (best != null) {
            chestApproachCache.put(chest, best);
            // 只打相对距离，不打坐标（NoCoordinatesInLogsTest 守卫：日志语句里不得出现坐标表达式）
            double dist = Math.hypot(mc.player.getX() - (best.spot().getX() + 0.5),
                mc.player.getZ() - (best.spot().getZ() + 0.5));
            debugMsg("[接近] 落脚点" + (best.los() ? "有视线" : "无视线（发包开箱）")
                + "，水平距 " + String.format(Locale.ROOT, "%.1f", dist) + " 格");
            return best;
        }
        if (pass == 0 && clearFailedSpots(chest)) {
            debugMsg("[接近] 周围格子都试过一轮，重新逐个再试");
            continue;
        }
        break;
    }
    chestNoSpot.add(chest);
    chestApproachCache.remove(chest);
    debugMsg("[接近] 箱子四周 3 格内没有可站的格子 → 跳过（绝不站到箱子正上方）");
    return null;
}

/** 这个落脚点是不是「最近试过失败」（{@link #SPOT_RETRY_AFTER_TICKS} 后自动过期，顺带清过期记录）。 */
boolean isSpotFailed(BlockPos chest, BlockPos spot) {
    LinkedHashMap<BlockPos, Long> failed = chestFailedSpots.get(chest);
    if (failed == null) return false;
    failed.values().removeIf(t -> tick - t > SPOT_RETRY_AFTER_TICKS);
    return failed.containsKey(spot);
}

/** 候选全被失败记录盖住时清空该箱子的失败记录，允许重新逐个再试一轮。@return 确实清过才 true */
boolean clearFailedSpots(BlockPos chest) {
    LinkedHashMap<BlockPos, Long> failed = chestFailedSpots.get(chest);
    if (failed == null || failed.isEmpty()) return false;
    failed.clear();
    return true;
}

/** 把一个落脚点记为「失败」（V6.7p33 换格机制）：缓存作废，下次选择跳过它。 */
void markSpotFailed(BlockPos chest, BlockPos spot, String reason) {
    if (chest == null || spot == null) return;
    chestFailedSpots.computeIfAbsent(chest, k -> new LinkedHashMap<>()).put(spot.toImmutable(), tick);
    chestApproachCache.remove(chest);
    debugMsg("[接近] 落脚点不行（" + reason + "）→ 换下一格");
}

// ==================== 存储箱满仓等待（V6.7p35） ====================

/**
 * 存储箱已满时的统一处理：**等漏斗吸走物品**，不关模块、不进 STUCK（V6.7p35）。
 *
 * <p>为什么以前没这个问题、1 tick 下必现：慢速卸货每 tick 只点一格，漏斗始终跟得上，
 * 箱子从不会真正满仓；1 tick 批量把 27~36 格瞬间倒进去，箱子必然满 —— 而漏斗
 * 每 8 game tick 才吸 1 个（一组潜影盒单漏斗约 11 秒），这段时间既不是「箱子坏了」
 * 也不是「等人工清理」，就是正常等漏斗。
 *
 * <p>等待期间：保持界面打开（服务端会持续推送槽位更新，空位一出现立即可见）、
 * 每 5 秒提示一次已等时长、每 tick 喂 {@code progress()} 防 2 分钟看门狗误杀。
 *
 * @param chest 存储箱坐标（用于区分「同一箱继续等」还是「换箱重新计时」）
 * @return true = 继续等待（调用方本 tick 结束）；false = 超过 {@link #STORAGE_FULL_WAIT_LIMIT}，
 *         调用方按原语义兜底（关模块 / 卡死）
 */
boolean waitStorageDrain(BlockPos chest) {
    if (storageFullWaitStart == 0 || storageFullWaitChest == null || !chest.equals(storageFullWaitChest)) {
        storageFullWaitStart = tick;
        storageFullWaitChest = chest;
    }
    progress();   // 等漏斗是有意义的动作，喂看门狗
    long waitedSec = (tick - storageFullWaitStart) / 20;
    warnThrottled("存储箱已满，等漏斗吸走物品（已等 " + waitedSec + " 秒，超时 " + (STORAGE_FULL_WAIT_LIMIT / 20) + " 秒）…");
    return waitedSec < STORAGE_FULL_WAIT_LIMIT / 20;
}


/**
 * 从某个落脚点能不能直视箱子（V6.7p25）。
 *
 * <p>用脚位置 + 1.62 模拟眼睛高度，往箱子中心打一条 {@code COLLIDER} 射线；
 * 首个命中的方块是箱子（或双箱另一半）才算有视线。箱子夹在墙里、只露出半格时这里会判 false，
 * 但那种情况依然可以用发包开，所以不是硬门槛。
 */
boolean hasLineOfSight(BlockPos spot, BlockPos chest, BlockPos partner) {
    if (mc.world == null || mc.player == null) return false;
    Vec3d from = new Vec3d(spot.getX() + 0.5, spot.getY() + 1.62, spot.getZ() + 0.5);
    Vec3d to = Vec3d.ofCenter(chest);
    BlockHitResult hit = mc.world.raycast(new RaycastContext(from, to,
        RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player));
    if (hit == null) return false;
    BlockPos hp = hit.getBlockPos();
    return hp.equals(chest) || (partner != null && hp.equals(partner));
}

/** 停掉「靠近箱子」这条寻路（避免一边走一边点箱子）。 */
void stopApproachPath() {
    if (PathManagers.get().isPathing()) PathManagers.get().stop();
    releaseMovementKeys();
    clearPathTarget();
}

/**
 * 走近某个「可交互方块」并返回能不能点——只用于<b>活板门</b>这类非容器目标（V6.7p25）。
 *
 * <p>箱子不要用这个（箱子要走 {@link #approachChest}：找箱子旁落脚点，绝不站箱子上）；
 * 活板门本来就要贴到它旁边/上面点，GoalNear(方块,1) 的语义正好合适。
 */
boolean approachForOpen(BlockPos pos) {
    if (pos == null || pos.equals(BlockPos.ORIGIN) || mc.player == null) return false;
    if (canOpenFromHere(pos)) {
        stopApproachPath();
        return true;
    }
    pathTo(pos, PathGoal.NEAR);
    return false;
}

/**
 * 靠近并打开箱子（V6.7p25）。
 *
 * <p>能开就开；要走路就走到能开为止；四周没有可站格时：
 * 单箱模式已经在 {@link #approachChest} 里报警暂停，搜索/框选模式则把这个箱子拉黑换下一个。
 *
 * @return true = 本 tick 已经把开箱动作发出去
 */
boolean goOpenChest(BlockPos chest) {
    return goOpenChest(chest, true);
}

/**
 * 靠近并打开箱子 / 末影箱（V6.7p27 增加 critical）。
 *
 * @param critical true = 打不开就报警暂停（存储箱/珍珠箱/单箱目标）；
 *                 false = 打不开只提示、由调用方降级（末影箱：跳过本趟中转）
 */
boolean goOpenChest(BlockPos chest, boolean critical) {
    if (chest == null || chest.equals(BlockPos.ORIGIN)) return false;
    Approach a = approachChest(chest);
    if (a == Approach.IN_RANGE) {
        openChestAt(chest);
        return true;
    }
    if (a == Approach.NO_SPOT) {
        // 队列箱子（搜索/框选）：跳过换下一个；固定目标：按 critical 决定报警还是降级
        if (chestQueue.contains(chest)) {
            blacklistChest(chest);
            openChest = null;
            debugMsg("[接近] 已跳过这个箱子（四周没有落脚点）");
        } else if (critical) {
            enterStuck("箱子周围 3 格内没有可站的格子（不会站到箱子正上方），请检查结构");
        } else {
            warnThrottled("末影箱旁边没有可站的格子，本趟跳过末影箱中转");
        }
    }
    return false;
}

/**
 * 开箱前靠近（V6.7p25 重写）。
 *
 * <p>用户口径：
 * <ol>
 *   <li><b>当前位置能开就直接开</b> —— 不寻路、不做多余动作；</li>
 *   <li>要寻路的话，<b>走到能开就停</b>（每 tick 先判距离，够了立刻停路 + 开箱）；</li>
 *   <li><b>绝不走到箱子正上方</b> —— 目标是箱子旁边的空气格，不是箱子本身。</li>
 * </ol>
 *
 * <p>旧实现（p22/p23）把箱子本身当寻路目标：GoalXZ 会为了凑 XZ 往下挖，
 * GoalNear(箱子,1) 又把「站在箱子正上方」算成到达 —— 两条都不符合用户口径，这里一并去掉。
 */
Approach approachChest(BlockPos pos) {
    if (pos == null || pos.equals(BlockPos.ORIGIN) || mc.player == null) return Approach.NO_SPOT;

    // 点了几次没开（V6.7p28 触发，V6.7p33 改动作）：不再「往最近的格挤」——那大概率还是同一格，
    // Baritone 认为目标格已到达就会原地不动（实机死锁：站在缓存格里贴边，眼距差半格开不了）。
    // 现在把当前落脚点记为失败 → 重新选格；候选里有「玩家邻格」，通常就是旁边挪一格。
    // 40 tick 节流：一次失败只换一次格。
    int tries = pos.equals(openChest) ? openAttempts : 0;
    if (tries >= 2 && tick - lastSpotRotateTick > 40) {
        ChestApproach cur = chestApproachCache.get(pos);
        if (cur != null) {
            lastSpotRotateTick = tick;
            approachStartTick = tick;
            markSpotFailed(pos, cur.spot(), "点了 " + tries + " 次没开");
        }
    }

    // ① 已经在可点击距离内：停路 + 松键，直接开
    if (canOpenFromHere(pos)) {
        stopApproachPath();
        return Approach.IN_RANGE;
    }

    // ② 箱子所在区块没加载 / 方块已经不在了：**不能判成「没有落脚点」**
    //    （否则会把存储箱/珍珠箱永久拉黑），原地等它加载/等人工处理。
    //    ⚠️ V6.7p29：这里必须把末影箱也算进来。p27 加末影箱时漏了这一处，
    //    导致「末影箱在 2 格外（不在开箱距离内）」时直接返回 MOVING、根本不寻路，
    //    人就站在原地等 15 秒超时 —— 实机表现就是「检测到了但不打开」。
    var posState = mc.world.getBlockState(pos);
    if (!(posState.getBlock() instanceof ChestBlock)
        && !(posState.getBlock() instanceof ShulkerBoxBlock)
        && !(posState.getBlock() instanceof EnderChestBlock)) {
        return Approach.MOVING;
    }

    // ③ 找箱子旁边的落脚点（有视线优先）；找不到就报告，绝不往箱子正上方走
    ChestApproach approach = findChestApproach(pos);
    if (approach == null) {
        resetApproachTimer();
        return Approach.NO_SPOT;
    }

    if (!pos.equals(approachChest)) {
        approachChest = pos;
        approachStartTick = tick;
    } else if (tick - approachStartTick > APPROACH_TIMEOUT) {
        // 队列里的箱子（搜索/框选）走不到就换下一个；
        // 固定目标（存储箱/珍珠箱/单箱）不再原地干等 —— 作废当前落脚点换一格重走（V6.7p33）
        if (chestQueue.contains(pos)) {
            warning("走到箱子旁边超时（" + (APPROACH_TIMEOUT / 20) + " 秒），跳过这个箱子");
            resetApproachTimer();
            blacklistChest(pos);
            return Approach.NO_SPOT;
        }
        warning("走到箱子旁边超时（" + (APPROACH_TIMEOUT / 20) + " 秒），换一个落脚点重走");
        ChestApproach original = approach;
        markSpotFailed(pos, approach.spot(), "30 秒走不到");
        resetApproachTimer();
        approach = findChestApproach(pos);
        if (approach == null) approach = original;   // 理论上到不了：原点至少可站
    }

    // ④ 目标永远是落脚空气格；远处用 NEAR 容错，近处用 PRECISE 站准
    BlockPos spot = approach.spot();
    double distSq = mc.player.getBlockPos().getSquaredDistance(spot);
    pathTo(spot, distSq <= 64 ? PathGoal.PRECISE : PathGoal.NEAR);
    return Approach.MOVING;
}

void openChestAt(BlockPos pos) {
    if (pos == null) return;
    // ⚠️ V6.7p7 修复：换目标必须重新计数。
    // 原来 openAttempts 只在「容器真的打开」时归零，换到下一个箱子仍继续累加；
    // 连着几个箱子各点两三次没开（比如站位略偏），凑够 8 次就误报
    // 「连续 8 次都打不开箱子」并永久暂停 —— 这就是用户说的「有时候不会打开箱子」。
    if (!pos.equals(openChest)) {
        openAttempts = 0;
        if (debug.get()) {
            info("[开箱] 换目标，失败计数归零");
        }
    }
    openChest = pos;
    // 保险：调用方已经判过距离，这里再兜一次，避免别处漏判后隔空点击
    if (approachChest(pos) != Approach.IN_RANGE) return;
    if (openAttempts >= 8) {
        enterStuck("连续 8 次都打不开箱子（检查是否被方块挡住或位置填错）");
        return;
    }
    openAttempts++;
    Vec3d center = Vec3d.ofCenter(pos);
    debugMsg("[开箱] 点击第 " + openAttempts + " 次"
        + "（眼→箱体 " + String.format(Locale.ROOT, "%.2f", eyeBoxDistance(pos))
        + " / 上限 " + String.format(Locale.ROOT, "%.1f", openReach.get())
        + "，界面=" + (mc.currentScreen == null ? "无" : mc.currentScreen.getClass().getSimpleName()) + "）");
    realClick(pos);
    cooldown = 15;
    progress();
}

BlockPos nextLootChest() {
    ChestMode m = mode.get() == Mode.TRIO ? sourceChestMode.get() : chestMode.get();
    return switch (m) {
        case SINGLE -> {
            BlockPos t = mode.get() == Mode.TRIO ? sourceTarget.get() : targetChest.get();
            if (t.equals(BlockPos.ORIGIN) || blacklist.contains(t) || isSkipped(t)) yield null;
            yield t;
        }
        case RANGE -> nextFromQueue(true);
        case AUTO -> nextFromQueue(false);
    };
}

BlockPos nextFromQueue(boolean ranged) {
    if (chestQueue.isEmpty() || queueIndex >= chestQueue.size()) {
        chestQueue.clear();
        queueIndex = 0;
        if (ranged) {
            BlockPos a = mode.get() == Mode.TRIO ? sourcePos1.get() : pos1.get();
            BlockPos b = mode.get() == Mode.TRIO ? sourcePos2.get() : pos2.get();
            if (a.equals(BlockPos.ORIGIN) || b.equals(BlockPos.ORIGIN)) return null;
            scanChestsInBox(a, b, chestQueue, false);
        } else {
            BlockPos center = mc.player.getBlockPos();
            scanChestsInBox(center.add(-searchDistance.get(), -searchDistance.get(), -searchDistance.get()),
                center.add(searchDistance.get(), searchDistance.get(), searchDistance.get()), chestQueue,
                ignoreSingleChest.get());
            chestQueue.sort((x, y) -> Double.compare(
                mc.player.getBlockPos().getSquaredDistance(x),
                mc.player.getBlockPos().getSquaredDistance(y)));
        }
        // V6.7p17：自家仓库永远不进待搬运队列（含双箱搭档另一半）——
        // 判区只管「走哪一段」，这条名单管「哪些箱子永远不能碰」，两件事互不依赖。
        chestQueue.removeIf(this::isStoreSideChest);
        if (chestQueue.isEmpty()) return null;
    }
    // 先跳掉前缀里的拉黑/临时跳过，保证后面的「看 4 个」不会越扫越长
    while (queueIndex < chestQueue.size()
        && (blacklist.contains(chestQueue.get(queueIndex)) || isSkipped(chestQueue.get(queueIndex)))) {
        queueIndex++;
    }
    // 再在同一批候选里**优先挑有视线的**（V6.7p25）。
    // 只看前 LOS_LOOKAHEAD 个：落脚点结果按箱子缓存，通常第一个就命中，不会每个 tick 重算。
    BlockPos firstAny = null;
    int looked = 0;
    for (int i = queueIndex; i < chestQueue.size() && looked < LOS_LOOKAHEAD; i++) {
        BlockPos p = chestQueue.get(i);
        if (blacklist.contains(p) || isSkipped(p)) continue;
        looked++;
        if (firstAny == null) firstAny = p;
        ChestApproach a = findChestApproach(p);
        if (a != null && a.los()) {
            queueIndex = i;      // 下次从这一个继续
            return p;
        }
    }
    return firstAny;
}

/** 扫描长方体范围内的箱子（双箱只记一份；单箱按「忽略单个箱子」过滤）。 */
void scanChestsInBox(BlockPos a, BlockPos b, List<BlockPos> out, boolean skipSingle) {
    int minX = Math.min(a.getX(), b.getX()), maxX = Math.max(a.getX(), b.getX());
    int minY = Math.min(a.getY(), b.getY()), maxY = Math.max(a.getY(), b.getY());
    int minZ = Math.min(a.getZ(), b.getZ()), maxZ = Math.max(a.getZ(), b.getZ());
    Set<BlockPos> seen = new HashSet<>();
    for (int x = minX; x <= maxX; x++) {
        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                BlockPos p = new BlockPos(x, y, z);
                var state = mc.world.getBlockState(p);
                if (!(state.getBlock() instanceof ChestBlock)) continue;
                ChestType type = state.get(ChestBlock.CHEST_TYPE);
                if (type == ChestType.SINGLE) {
                    if (skipSingle) continue;
                    out.add(p);
                    continue;
                }
                if (seen.contains(p)) continue;
                Direction facing = state.get(ChestBlock.FACING);
                int[] off = StashMoveLogic.chestOtherHalfOffset(type == ChestType.LEFT,
                    facing.getOffsetX(), facing.getOffsetZ());
                BlockPos other = p.add(off[0], 0, off[1]);
                seen.add(p);
                seen.add(other);
                out.add(p);
            }
        }
    }
}

void blacklistChest(BlockPos pos) {
    if (pos == null) return;
    blacklist.add(pos);
    BlockPos partner = chestPartner(pos);
    if (partner != null) blacklist.add(partner);
}

/**
 * 把「有物品、但不符合过滤条件」的箱子跳过一小段时间（V6.7p21）。
 *
 * <p>刻意<b>不</b>拉黑：拉黑会让它整趟都不再被看，即使之后补了潜影盒也搬不到；
 * 跳过 {@link #SKIP_TICKS} 后还会重试。
 */
void skipChest(BlockPos pos) {
    if (pos == null) return;
    skippedUntil.put(pos, tick + SKIP_TICKS);
    debugMsg("[取货] 箱内有物品但不符合过滤条件，跳过（" + (SKIP_TICKS / 20) + " 秒后可重试）");
}

/** 当前仍在跳过期内的箱子数量（顺便清掉过期项）。 */
int filteredCount() {
    if (skippedUntil.isEmpty()) return 0;
    skippedUntil.entrySet().removeIf(e -> tick >= e.getValue());
    return skippedUntil.size();
}

/** 这个箱子是否还在跳过期。过期即移除，允许重新打开。 */
boolean isSkipped(BlockPos pos) {
    if (pos == null) return false;
    Long until = skippedUntil.get(pos);
    if (until == null) return false;
    if (tick >= until) {
        skippedUntil.remove(pos);
        return false;
    }
    return true;
}

/**
 * 「箱子都被过滤条件挡掉」的定期说明（30 秒一条）。
 *
 * <p>顺带调 {@link #progress()}：这是「在等补货/等用户改设置」的正常状态，
 * 不该被 2 分钟看门狗当成卡死。
 */
void warnFiltered() {
    progress();
    if (tick - lastFilteredWarnTick < FILTERED_WARN_INTERVAL) return;
    lastFilteredWarnTick = tick;
    warning("待搬运箱区有 " + filteredCount() + " 个箱子不符合「只拿潜影盒」，已跳过（不会搬空它们）；"
        + "如果这不是你要的，请关掉「只拿潜影盒」");
}
}
