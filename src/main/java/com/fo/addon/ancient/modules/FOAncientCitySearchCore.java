package com.fo.addon.ancient.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.ancient.core.AncientChestExtractor;
import com.fo.addon.ancient.core.AncientCityBiomeCheck;
import com.fo.addon.ancient.core.AncientChestStore;
import com.fo.addon.ancient.core.AncientEnchantData;
import com.fo.addon.ancient.core.AncientGeometry;
import com.fo.addon.ancient.core.AncientJigsawSimulator;
import com.fo.addon.ancient.core.AncientLootEvaluator;
import com.fo.addon.ancient.core.AncientLootTable;
import com.fo.addon.ancient.core.AncientOpenedChestPolicy;
import com.fo.addon.ancient.core.AncientResourceSource;
import com.fo.addon.ancient.core.AncientSearchLogic;
import com.fo.addon.ancient.core.AncientSeedStore;
import com.fo.addon.ancient.core.AncientStealStats;
import com.fo.addon.ancient.core.FoundChest;
import com.fo.addon.ancient.core.GameVersionOption;
import com.fo.addon.ancient.core.LootTarget;
import com.fo.addon.ancient.core.StealStatsFile;
import com.fo.addon.ancient.core.XaeroWaypointBridge;
import com.fo.addon.utils.AncientCityLocatorLogic;
import com.fo.addon.utils.AncientStealLogic;
import com.fo.addon.utils.StealStatsSetting;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.events.packets.InventoryEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.ItemListSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;

public abstract class FOAncientCitySearchCore extends FOAncientCitySteal {
    protected FOAncientCitySearchCore(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/**
 * 当前世界的种子（能拿到才返回）：单人/内置服直接问服务端；
 * 联机时退回「已应用的种子设置」。拿不到返回 {@code null}（此时渲染不做种子过滤，
 * 保持「重启后高亮还在」的持久化行为）。
 */
Long currentSeedGuess() {
    try {
        if (mc.getServer() != null) {
            return mc.getServer().getOverworld().getSeed();
        }
        if (applySeedSetting.get()) {
            return AncientSearchLogic.parseSeedInput(seedSetting.get().trim());
        }
    } catch (RuntimeException e) {
        // 种子串解析失败等情况就当作不知道
    }
    return null;
}

/**
 * 清理「已经没了」的箱子：箱子被打开，或者被挖掉/换成了别的方块。
 * 两种情况都把世界高亮与 Xaero 路径点一并删除。
 */
void cleanupStaleMarks() {
    if (mc.player == null || mc.world == null) return;
    String scope = currentScope();
    if (scope == null || chestStore.isEmpty(scope)) return;

    boolean changed = false;

    // 1) 刚打开容器：用上一 tick 的准星指向判断开的是哪个箱子。
    //    V6.16 实机 bug：玩家背包(E)也是 HandledScreen，走到箱子前按 E 开背包，
    //    被旧判定误当成「开箱」，把准星指着那个箱子的标记删了（且删的是本地记录，
    //    关掉背包也不会恢复）。修两处：显式排除玩家自己的背包界面；
    //    并要求指向记录是 10 tick 内的，防止过期的旧指向被无关 GUI 触发。
    if (mc.crosshairTarget instanceof BlockHitResult hit) {
        lastTargetedBlock = hit.getBlockPos();
        lastTargetedAtTick = tickCounter;
    }
    boolean containerOpen = mc.currentScreen instanceof HandledScreen<?>
        && !(mc.currentScreen instanceof InventoryScreen);
    if (containerOpen && !wasContainerOpen && lastTargetedBlock != null
        && tickCounter - lastTargetedAtTick <= TARGET_FRESH_TICKS) {
        // 先记入「已开名单」（V6.19）：之后所有搜索都跳过这个坐标，
        // 重开模块/重新搜索不会再把开过的箱子加回来。
        // V6.7p21：只有「搜索命中的箱子」才写名单 —— 旧实现把玩家开过的任何 ChestBlock
        // 都记进去，既让 opened 无界膨胀，也会让「只偷命中箱」把自家仓库误判成命中。
        if (mc.world.getBlockState(lastTargetedBlock).getBlock() instanceof ChestBlock
            && chestStore.isSearchHit(scope, lastTargetedBlock.getX(),
                lastTargetedBlock.getZ(), SEARCH_HIT_RADIUS)) {
            chestStore.markOpened(scope, lastTargetedBlock.getX(), lastTargetedBlock.getZ());
        }
        if (chestStore.remove(scope, lastTargetedBlock.getX(), lastTargetedBlock.getZ())) {
            XaeroWaypointBridge.removeWaypointAt(lastTargetedBlock.getX(), lastTargetedBlock.getZ());
            debug("箱子已打开，删除高亮与路径点: " + lastTargetedBlock.toShortString());
            changed = true;
        }
        // 双箱：两半是同一个战利品，另一半一并删
        if (removePartnerMark(scope, lastTargetedBlock)) {
            changed = true;
        }
    }
    wasContainerOpen = containerOpen;

    // 2) 周期性检查箱子是否还在（限流，别每 tick 扫）
    if (--cleanCooldown <= 0) {
        cleanCooldown = 20;
        BlockPos p = mc.player.getBlockPos();
        int radius = Math.min(highlightRadiusSetting.get(), 128);
        for (AncientChestStore.Mark m : AncientChestStore.within(
                chestStore.marks(scope), p.getX(), p.getY(), p.getZ(), radius)) {
            BlockPos pos = new BlockPos(m.x(), m.y(), m.z());
            if (!isChunkLoaded(pos)) continue;   // 未加载的区块读出来是空气，不能当成被挖了
            BlockState state = mc.world.getBlockState(pos);
            if (state.getBlock() instanceof ChestBlock) {
                // 顺手自适应学习「服务端是否下发 LootTable」；确认下发后，
                // 「null = 已开过」能抓到关着模块时被开掉的箱子（区块重载后字段已被服务端清空）
                if (mc.world.getBlockEntity(pos) instanceof LootableContainerBlockEntity lootable) {
                    boolean present = lootable.getLootTable() != null;
                    AncientOpenedChestPolicy.Decision d =
                        AncientOpenedChestPolicy.decide(lootSyncConfirmed, present);
                    if (present) {
                        lootSyncConfirmed = true;
                    } else if (d == AncientOpenedChestPolicy.Decision.OPENED) {
                        chestStore.markOpened(scope, m.x(), m.z());
                        if (chestStore.remove(scope, m.x(), m.z())) {
                            XaeroWaypointBridge.removeWaypointAt(m.x(), m.z());
                            debug("箱子已开过（战利品已生成），删除高亮与路径点: " + pos.toShortString());
                            changed = true;
                        }
                    }
                }
                continue;
            }
            if (chestStore.remove(scope, m.x(), m.z())) {
                XaeroWaypointBridge.removeWaypointAt(m.x(), m.z());
                debug("箱子不在了（被挖/被替换），删除高亮与路径点: " + pos.toShortString());
                changed = true;
            }
        }
    }

    // 只有真的删掉了东西才写盘，避免每秒一次无谓的磁盘 IO
    if (changed) {
        saveStore();
    }
}

/**
 * 双箱：开一半时另一半也是同一个战利品，一并删。
 *
 * <p>搭档方向照抄原版 {@code ChestBlock} 的判定（字节码核对）：
 * {@code CHEST_TYPE == LEFT ? facing.rotateYClockwise() : facing.rotateYCounterclockwise()}。
 * 只按这一个方向找搭档，不会误伤相邻摆放的同朝向单箱/另一组双箱。
 */
boolean removePartnerMark(String scope, BlockPos pos) {
    BlockState state = mc.world.getBlockState(pos);
    if (!(state.getBlock() instanceof ChestBlock)) {
        return false;
    }
    Direction facing = state.get(ChestBlock.FACING);
    ChestType type = state.get(ChestBlock.CHEST_TYPE);
    if (type == ChestType.SINGLE) {
        return false;
    }
    Direction partnerDir = type == ChestType.LEFT
        ? facing.rotateYClockwise()
        : facing.rotateYCounterclockwise();
    BlockPos partner = pos.offset(partnerDir);
    if (!isChunkLoaded(partner)) {
        return false;
    }
    BlockState partnerState = mc.world.getBlockState(partner);
    if (!(partnerState.getBlock() instanceof ChestBlock)
        || partnerState.get(ChestBlock.CHEST_TYPE) == ChestType.SINGLE) {
        return false;
    }
    chestStore.markOpened(scope, partner.getX(), partner.getZ());
    if (chestStore.remove(scope, partner.getX(), partner.getZ())) {
        XaeroWaypointBridge.removeWaypointAt(partner.getX(), partner.getZ());
        debug("双箱另一半已随开删除高亮与路径点: " + partner.toShortString());
        return true;
    }
    return false;
}

void startSearch() {
    if (searching) {
        warning("搜索正在进行中...");
        return;
    }
    if (mc.player == null) {
        error("玩家不存在");
        return;
    }
    Long seed = manualSeed;
    if (seed == null && mc.getServer() != null) {
        seed = mc.getServer().getOverworld().getSeed();
    }
    if (seed == null) {
        error("无法获取世界种子，请手动设置种子");
        return;
    }
    activeSeed = seed;
    storeReplacePending = true;
    clearPending = false;
    pendingMarks.clear();
    setSearching(true);
    BlockPos playerPos = mc.player.getBlockPos();
    info("开始搜索古城中的" + searchTypeSetting.get() + "... 半径: "
        + searchRadiusSetting.get() + " 区块 版本: " + gameVersionSetting.get());
    long finalSeed = seed;
    searchTask = CompletableFuture.runAsync(() -> {
        try {
            scanForCities(finalSeed, playerPos);
        } catch (Throwable t) {
            error("异步任务异常: " + t.getMessage());
            debugStack(t);
        } finally {
            setSearching(false);
        }
    });
}

void scanForCities(long seed, BlockPos playerPos) {
    List<FoundChest> results = new ArrayList<>();
    int radius = searchRadiusSetting.get();

    // 群系验证走原版：BuiltinRegistries 构造 NoiseConfig + MultiNoiseBiomeSource，
    // 按世界种子在 quart 坐标采样，判 Deep Dark。零原生依赖、零黑盒。
    // 古城定位改为纯 Java（零原生依赖、零黑盒）。
    // 语义：半径单位是区块，但距离按「方块距离」算，基准点是城市原点方块坐标
    //（旧实现按区块距离、基准点是「城市原点 + 8」，两者在半径边界会差半个区块）。
    info("搜索参数: 半径=" + radius + "区块, 种子=" + seed);
    info("战利品表版本: " + gameVersionSetting.get());
    List<AncientCityLocatorLogic.City> cities =
        AncientCityLocatorLogic.findNearby(seed, playerPos.getX(), playerPos.getZ(), radius);
    info("定位完成: 半径内候选古城 " + cities.size() + " 座");

    info("群系验证: 已启用（原版 MultiNoiseBiomeSource）");
    AncientResourceSource structures = AncientResourceSource.bundledStructures();
    AncientResourceSource pools = AncientResourceSource.bundledPools();

    int total = cities.size();
    AtomicInteger done = new AtomicInteger();
    AtomicInteger found = new AtomicInteger();
    AtomicInteger lastPct = new AtomicInteger(-1);
    AtomicLong jigsawNanos = new AtomicLong();
    AtomicLong biomeNanos = new AtomicLong();
    List<FoundChest> syncResults = Collections.synchronizedList(results);
    // 原版 NoiseConfig / MultiNoiseSampler 只在本地读，但每个线程各持一份最稳
    ThreadLocal<AncientCityBiomeCheck> checks =
        ThreadLocal.withInitial(() -> new AncientCityBiomeCheck(seed));

    cities.parallelStream().forEach(city -> {
        if (!searching) {
            return;
        }
        int current = done.incrementAndGet();
        int pct = current * 100 / Math.max(1, total);
        int prev = lastPct.get();
        if (pct - prev >= 10 && lastPct.compareAndSet(prev, pct)) {
            // 注意：Meteor info() 内部 String.format，裸 % 必须转义为 %% 否则抛 Conversion 异常
            info("进度: " + current + "/" + total + " (" + pct + "%%)  已找到 " + found.get() + " 个古城");
        }

        int cityChunkX = city.chunkX();
        int cityChunkZ = city.chunkZ();
        try {
            long t0 = System.nanoTime();
            List<AncientJigsawSimulator.Piece> pieces =
                AncientJigsawSimulator.simulate(seed, cityChunkX, cityChunkZ, structures, pools);
            jigsawNanos.addAndGet(System.nanoTime() - t0);

            AncientGeometry.BoundingBox centerBb = pieces.get(0).bb;
            int centerX = (centerBb.minX + centerBb.maxX) / 2;
            int centerZ = (centerBb.minZ + centerBb.maxZ) / 2;

            long t1 = System.nanoTime();
            boolean viable = checks.get().isDeepDarkAtCenter(centerX, centerZ);
            biomeNanos.addAndGet(System.nanoTime() - t1);

            debug("古城候选 区块 " + cityChunkX + "," + cityChunkZ
                + " 方块 " + city.blockX() + "," + city.blockZ()
                + " 群系采样 " + centerX + "," + centerZ + " 深暗之域=" + viable);
            if (!viable) {
                return;
            }
            found.incrementAndGet();
            List<FoundChest> chests = chestsOfOneCity(seed, cityChunkX, cityChunkZ, playerPos, pieces, structures);
            debug("城市箱子收集完成: 候选 " + chests.size() + " 个");
            syncResults.addAll(chests);
        } catch (Throwable t) {
            // UnsatisfiedLinkError 等 Error 不能中断整个扫描
            debug("古城 区块 " + cityChunkX + "," + cityChunkZ + " 处理异常: " + t);
            debugStack(t);
        }
    });
    checks.remove();

    info("耗时拆分: 拼图 " + (jigsawNanos.get() / 1_000_000L) + " ms，群系采样 "
        + (biomeNanos.get() / 1_000_000L) + " ms（并行，线程数 "
        + Runtime.getRuntime().availableProcessors() + "）");

    reportResults(results, playerPos);
    setSearching(false);
}

/**
 * 重放一座古城的结构、取出箱子并掷骰判定（纯 Java，无黑盒）。
 *
 * @param cityChunkX 古城所在【区块】X（与 {@code AncientCityLocatorLogic.City.chunkX()} 一致）
 * @param cityChunkZ 古城所在【区块】Z
 */
List<FoundChest> chestsOfOneCity(long seed, int cityChunkX, int cityChunkZ, BlockPos playerPos,
                                         List<AncientJigsawSimulator.Piece> pieces,
                                         AncientResourceSource structures) {
    List<FoundChest> results = new ArrayList<>();
    // 战利品表按游戏版本挑。表在版本间有三处差异：
    //   ≤1.20.6 附魔旧语法 / 1.21.6 起第 8 条由 saddle 常量变 leather uniform / ≥26.1 少 name_tag。
    // 选错会让每一次加权抽取错位 —— 实机表现正是「位置对、物品全错」。
    AncientResourceSource dataSource =
        AncientResourceSource.bundledLootTables(gameVersionSetting.get());

    List<AncientChestExtractor.Chest> chests =
        AncientChestExtractor.extract(pieces, seed, structures);
    debug("古城结构生成完成: 区块 " + cityChunkX + "," + cityChunkZ
        + " 拼图块 " + pieces.size() + " 箱子 " + chests.size());

    AncientEnchantData enchantData = AncientEnchantData.bundled();
    LootTarget target = searchTypeSetting.get();

    for (AncientChestExtractor.Chest chest : chests) {
        String lootTableId = chest.lootTable().replace("minecraft:", "");
        AncientLootTable table = AncientLootTable.load(lootTableId, dataSource);
        List<AncientLootEvaluator.ItemStack> items =
            AncientLootEvaluator.roll(table, chest.seed(), enchantData);

        // 与旧实现一致：「两者都搜索」是「任一命中就收」，不是「必须同时命中」
        boolean hasGold = target != LootTarget.SWIFT_SNEAK_3
            && AncientLootEvaluator.hasEnchantedGoldenApple(items);
        boolean hasSwift = target != LootTarget.ENCHANTED_GOLDEN_APPLE
            && AncientLootEvaluator.hasSwiftSneak(items, 3);
        int goldCount = AncientLootEvaluator.countEnchantedGoldenApple(items);
        // 「只挖肥箱」：有附魔金但数量不够的箱子直接忽略，连标记都不写
        if (onlyFatChestSetting.get() && hasGold
            && goldCount < fatChestThresholdSetting.get()) {
            debug("箱子 " + chest.x() + "," + chest.y() + "," + chest.z()
                + " 附魔金仅 " + goldCount + " 个，低于阈值 " + fatChestThresholdSetting.get() + "，忽略");
            continue;
        }
        if (!hasGold && !hasSwift) {
            debug("箱子 " + chest.x() + "," + chest.y() + "," + chest.z()
                + " 判定: 附魔金=" + hasGold + " 迅捷3=" + hasSwift + "（无目标物品，跳过）");
            continue;
        }

        double dist = Math.sqrt(
            Math.pow(chest.x() - playerPos.getX(), 2)
                + Math.pow(chest.y() - playerPos.getY(), 2)
                + Math.pow(chest.z() - playerPos.getZ(), 2));
        String label = hasGold && hasSwift ? AncientChestStore.LABEL_BOTH
            : hasGold ? AncientChestStore.LABEL_GOLD : AncientChestStore.LABEL_SWIFT;
        results.add(new FoundChest(new BlockPos(chest.x(), chest.y(), chest.z()), dist, label, goldCount));
        debug("箱子命中: " + chest.x() + "," + chest.y() + "," + chest.z() + " -> " + label
            + " 附魔金×" + goldCount);
    }
    return results;
}

void reportResults(List<FoundChest> results, BlockPos playerPos) {
    if (results.isEmpty()) {
        warning("在指定范围内未找到包含" + searchTypeSetting.get() + "的古城箱子");
        // 整体替换语义：零结果也要清旧标记，否则上一轮的残留记录会被当成新结果。
        // 真正清理由客户端线程的 flushPendingMarks 做（Xaero/存档都只能在客户端线程碰）。
        clearPending = true;
        return;
    }
    results.sort(Comparator.comparingDouble(fc -> fc.distance));

    // 本方法跑在搜索线程上，只做两件安全的事：整理待写入队列 + 输出聊天。
    // 落盘与 Xaero 写入都交给客户端线程（onTickPost），避免与渲染线程抢共享状态。
    for (int i = 0; i < results.size(); i++) {
        FoundChest fc = results.get(i);
        String goldText = showGoldCountSetting.get() && fc.goldCount > 0
            ? " 附魔金×" + fc.goldCount : "";
        String name = showDistanceSetting.get()
            ? String.format("%s%s #%d (%.0fm)", fc.label, goldText, i + 1, fc.distance)
            : String.format("%s%s #%d", fc.label, goldText, i + 1);
        pendingMarks.add(new PendingMark(
            fc.pos.getX(), fc.pos.getY(), fc.pos.getZ(), fc.label, name, fc.goldCount));
    }

    info("=".repeat(50));
    info("搜索完成！找到 " + results.size() + " 个箱子:");
    info("=".repeat(50));
    for (int i = 0; i < results.size(); i++) {
        FoundChest fc = results.get(i);
        String goldText = showGoldCountSetting.get() && fc.goldCount > 0
            ? " 附魔金×" + fc.goldCount : "";
        if (showDistanceSetting.get()) {
            info(String.format("[#%d][%s%s] 位置: %d, %d, %d (距离: %.0f 米)",
                i + 1, fc.label, goldText, fc.pos.getX(), fc.pos.getY(), fc.pos.getZ(), fc.distance));
        } else {
            info(String.format("[#%d][%s%s] 位置: %d, %d, %d",
                i + 1, fc.label, goldText, fc.pos.getX(), fc.pos.getY(), fc.pos.getZ()));
        }
    }
    info("=".repeat(50));
    info("高亮：附魔金=金色 / 迅捷潜行3=蓝色 / 两者=紫色；走近 " + highlightRadiusSetting.get() + " 格内自动显示");
    info("已开或已被挖掉的箱子会自动删掉高亮与路径点");
    info("=".repeat(50));
}

/**
 * 把队列里的命中点真正落地：写进本地记录 + 写进 Xaero 路径点。
 *
 * <p><b>只允许在客户端线程调用</b>（渲染也在这个线程上）—— 这是 V6.10 实机崩溃的修复点：
 * 以前这一步在后台线程直接调 Xaero，渲染线程正在遍历同一张 HashMap，
 * 于是抛 ConcurrentModificationException 把整局崩掉。
 */
void flushPendingMarks() {
    // 搜索线程还在往队列里加结果时不能读/清：ArrayDeque 不是线程安全的。
    // searching 是 volatile，置 false 之前的 add 对客户端线程可见。
    if (searching) return;
    if (clearPending) {
        clearPending = false;
        loadStore();
        String scope = currentScope();
        if (scope != null && storeReplacePending) {
            storeReplacePending = false;
            clearWaypointsOf(chestStore.marks(scope));
            chestStore.clearMarks(scope);
            if (activeSeed != null) chestStore.setScopeSeed(scope, activeSeed);
            saveStore();
        }
    }
    if (pendingMarks.isEmpty()) {
        return;
    }
    List<PendingMark> batch = new ArrayList<>(pendingMarks);
    pendingMarks.clear();
    debug("开始写入 " + batch.size() + " 个命中点（客户端线程）");

    // 1) 本地记录落盘（跨重启保留），高亮框与路径点都由这份记录驱动。
    //    每轮搜索【整体替换】该作用域的旧记录，并把种子一并记下：
    //    旧记录可能来自别的种子（或旧版本的错误判定），合并留着的话，
    //    只要那个位置恰好有真实箱子就会产生假高亮 —— V6.12 实机「别的箱子也高亮」的根源。
    loadStore();
    String scope = currentScope();
    int recorded = 0;
    int skippedOpened = 0;
    List<PendingMark> toWrite = new ArrayList<>();
    if (scope != null) {
        if (storeReplacePending) {
            storeReplacePending = false;
            // 本轮结果要【整体替换】旧记录：先把上一批写入的路径点撤掉再清记录。
            // 「已开名单」刻意保留（clearMarks 而非 clear）——开过的箱子正是靠它
            // 在新一轮搜索里被跳过（V6.19）
            clearWaypointsOf(chestStore.marks(scope));
            chestStore.clearMarks(scope);
        }
        if (activeSeed != null) {
            chestStore.setScopeSeed(scope, activeSeed);
        }
        for (PendingMark m : batch) {
            // 「已开名单」里的坐标跳过：不写标记、不恢复高亮、不加路径点（V6.19）
            if (chestStore.isOpen(scope, m.x(), m.z())) {
                skippedOpened++;
                continue;
            }
            if (chestStore.add(scope, new AncientChestStore.Mark(
                m.x(), m.y(), m.z(), m.label(), m.goldCount()))) {
                recorded++;
                toWrite.add(m);
            }
        }
        saveStore();
    }

    // 2) Xaero 路径点：附魔金=金色、迅捷潜行3=蓝色、两者=紫色（只写未被跳过的）
    if (!toWrite.isEmpty()) {
        writeWaypoints(toWrite);
    }

    if (scope != null && recorded > 0) {
        info("已记录 " + recorded + " 个新箱子到本地（本地共 " + chestStore.size(scope) + " 个）"
            + (skippedOpened > 0 ? "；已跳过 " + skippedOpened + " 个开过的箱子" : ""));
    }
}
}
