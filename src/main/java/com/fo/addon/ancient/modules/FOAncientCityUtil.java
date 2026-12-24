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

public abstract class FOAncientCityUtil extends FOAncientCityConfig {
    protected FOAncientCityUtil(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/**
 * Baritone 风格的目标柱：从箱子顶画到地表，颜色与高亮一致。
 *
 * <p>穿墙可见是刻意的 —— {@code event.renderer} 走 Meteor 的 {@code NO_DEPTH_TEST}
 * 管线（另一个 {@code depthRenderer} 才受地形遮挡）。古城箱子在 y≈-51 的地下，
 * 柱子要从地表就能看到才有「找挖掘点」的意义。地表 Y 每个箱子只扫一次（缓存）。
 */
void drawBeam(Render3DEvent event, int x, int y, int z, SettingColor color) {
    Object dim = mc.world != null ? mc.world.getRegistryKey() : null;
    if (dim != groundCacheWorld) {
        groundCache.clear();
        groundCacheWorld = dim;
    }
    long key = ((long) x << 32) | (z & 0xFFFFFFFFL);
    Integer ground = groundCache.get(key);
    if (ground == null) {
        ground = findSurfaceY(x, z);
        if (ground == null) {
            return; // 区块未加载等，本帧不画柱子（高亮框照画）
        }
        groundCache.put(key, ground);
    }
    if (ground <= y + 1) {
        return; // 地表不高于箱顶（城市露出地面等），柱子没有意义
    }
    double half = 0.0625; // 全宽 1/8 格，Baritone 风格细柱
    event.renderer.box(x + 0.5 - half, y + 1, z + 0.5 - half,
        x + 0.5 + half, ground, z + 0.5 + half, color, color, ShapeMode.Both, 0);
}

/** 箱子正上方的地表 Y（首个非空气方块之上）。区块未加载或异常时返回 null。 */
Integer findSurfaceY(int x, int z) {
    BlockPos pos = new BlockPos(x, mc.world.getBottomY(), z);
    if (!isChunkLoaded(pos)) {
        return null;
    }
    try {
        return mc.world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
    } catch (RuntimeException e) {
        return null;
    }
}

/** 命中类型 → 高亮/路径点颜色。 */
SettingColor colorOf(String label) {
    if (AncientChestStore.LABEL_GOLD.equals(label)) return goldColorSetting.get();
    if (AncientChestStore.LABEL_SWIFT.equals(label)) return blueColorSetting.get();
    return purpleColorSetting.get();
}

String waypointColorOf(String label) {
    if (AncientChestStore.LABEL_GOLD.equals(label)) return WAYPOINT_COLOR_GOLD;
    if (AncientChestStore.LABEL_SWIFT.equals(label)) return WAYPOINT_COLOR_BLUE;
    return WAYPOINT_COLOR_PURPLE;
}

// ==================== 命中记录的落盘与清理 ====================

/** 当前作用域：服务器地址（单人则「单人」）+ 维度，避免不同服务器/维度的记录互相串。 */
String currentScope() {
    if (mc.world == null) return null;
    String server = mc.getCurrentServerEntry() != null
        ? mc.getCurrentServerEntry().address : "单人";
    return server + "|" + mc.world.getRegistryKey().getValue();
}

/**
 * 这个箱子是不是「本模块搜索命中的箱子」（V6.7p21）。
 *
 * <p>判定用命中记录 + 已开名单，水平半径 {@link #SEARCH_HIT_RADIUS} 格：
 * 双箱两半可能只记了其中一半；而箱子刚被打开时命中记录会被移除，
 * 同一 tick 到达的容器同步事件靠「已开名单」仍能认出来。
 */
boolean isSearchHit(BlockPos pos) {
    if (pos == null) return false;
    String scope = currentScope();
    if (scope == null) return false;
    return chestStore.isSearchHit(scope, pos.getX(), pos.getZ(), SEARCH_HIT_RADIUS);
}

/** 当前作用域有没有任何搜索记录（把「没搜过」和「不是这个箱子」区分开，提示文案不同）。 */
boolean hasAnySearchRecord() {
    String scope = currentScope();
    if (scope == null) return false;
    return chestStore.size(scope) > 0 || chestStore.openedCount(scope) > 0;
}

static Path storePath() {
    return FabricLoader.getInstance().getGameDir().resolve(STORE_FILE_NAME);
}

void loadStore() {
    if (storeLoaded) return;
    storeLoaded = true;
    Path path = storePath();
    try {
        chestStore = Files.exists(path)
            ? AncientChestStore.fromJson(Files.readString(path, StandardCharsets.UTF_8))
            : new AncientChestStore();
    } catch (IOException | RuntimeException e) {
        chestStore = new AncientChestStore();
        warning("读取古城箱子记录失败，已从空记录开始: " + e.getMessage());
    }
}

void saveStore() {
    Path path = storePath();
    try {
        Files.writeString(path, chestStore.toJson(), StandardCharsets.UTF_8);
    } catch (IOException e) {
        warning("保存古城箱子记录失败: " + e.getMessage());
    }
}

boolean isChunkLoaded(BlockPos pos) {
    try {
        return mc.world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4);
    } catch (RuntimeException e) {
        return false;
    }
}

// ==================== 供「FO 附魔金采集」使用的公开桥接 ====================
// 新模块只读本模块的标记/种子，并通过这里触发搜索、写已开名单；
// 不复制搜索逻辑、不在后台线程直接改 fo-ancient-chests.json。

/** 搜索是否正在进行（附魔金采集用来等待自动搜索完成）。 */
/** 供采集模块读取「只挖肥箱」开关。 */
public boolean isOnlyFatChest() {
    return onlyFatChestSetting.get();
}

/** 供采集模块读取肥箱阈值。 */
public int getFatChestThreshold() {
    return fatChestThresholdSetting.get();
}

public boolean isSearching() {
    return searching;
}

/** 自动偷取是否开启（附魔金采集检测到就先暂停，避免两个模块抢同一个箱子）。 */
public boolean isAutoStealEnabled() {
    return autoStealSetting.get();
}

/** 搜索结果是否还有未落到存档的记录（异步线程算完到客户端线程落盘之间有几 tick 空窗）。 */
public boolean hasPendingResults() {
    if (searching) return true;
    if (clearPending) return true;
    return !pendingMarks.isEmpty();
}

/** 由附魔金采集触发的自动搜索：沿用本模块现有的半径/类型/种子设置。 */
public void startAutoSearch() {
    if (mc.player == null || mc.world == null) return;
    if (searching) return;
    startSearch();
}

/** 当前作用域（服务器 + 维度）；没有进入世界时返回 null。 */
public String currentScopeKey() {
    return currentScope();
}

/** 当前作用域的全部命中记录（优先用本模块内存里的最新数据）。 */
public List<AncientChestStore.Mark> currentMarks() {
    loadStore();
    String scope = currentScope();
    return scope == null ? List.of() : chestStore.marks(scope);
}

/** 某个水平坐标是否已在「已开名单」里。 */
public boolean isChestOpened(int x, int z) {
    loadStore();
    String scope = currentScope();
    return scope != null && chestStore.isOpen(scope, x, z);
}

/**
 * 附魔金采集开箱成功后调用：写入已开名单、删高亮与路径点，并把双箱另一半一并处理。
 * 只在客户端线程调用。
 */
public void markChestOpenedExternally(int x, int y, int z) {
    loadStore();
    String scope = currentScope();
    if (scope == null) return;
    BlockPos pos = new BlockPos(x, y, z);
    chestStore.markOpened(scope, x, z);
    if (chestStore.remove(scope, x, z)) {
        XaeroWaypointBridge.removeWaypointAt(x, z);
    }
    removePartnerMark(scope, pos);
    saveStore();
}

/**
 * 把命中位置写进 Xaero 路径点，并明确告知实际走通的通道。
 *
 * <p>刻意把「没装 Xaero」和「装了但版本对不上」分开报 —— 旧实现两者都报
 * 「Xaero地图模组未安装」，在装了 Xaero 的客户端上纯属误导。
 */
void writeWaypoints(List<PendingMark> batch) {
    XaeroWaypointBridge.Preference pref = waypointChannelSetting.get();
    XaeroWaypointBridge.Channel channel = XaeroWaypointBridge.pick(pref);

    debug("Xaero 状态: " + XaeroWaypointBridge.statusText()
        + " | 官方通道=" + XaeroWaypointBridge.officialSupported()
        + " 路径点集通道=" + XaeroWaypointBridge.waypointSetSupported()
        + " | 实测通道=" + channel);

    if (channel == XaeroWaypointBridge.Channel.NONE) {
        warning(XaeroWaypointBridge.statusText() + "，无法添加路径点（世界内高亮不受影响）");
        if (pref != XaeroWaypointBridge.Preference.AUTO) {
            warning("当前「路径点写入方式」被设为「" + pref + "」，可改回「自动」再试");
        }
        return;
    }

    int added = 0;
    for (PendingMark m : batch) {
        if (XaeroWaypointBridge.addWaypoint(pref, m.x(), m.y(), m.z(),
                m.waypointName(), m.label(), waypointColorOf(m.label()))) {
            added++;
        }
    }

    if (added == 0) {
        warning("Xaero 路径点写入失败（" + XaeroWaypointBridge.statusText()
            + "）。若此刻不在游戏世界内（例如停在主界面），请先进入世界再重试。");
        return;
    }

    String channelName = channel == XaeroWaypointBridge.Channel.OFFICIAL
        ? "官方第三方接口（不占用你自己的路径点列表）"
        : "玩家路径点集（会出现在你自己的路径点列表里）";
    info("已写入 " + added + "/" + batch.size() + " 个路径点到 Xaero，通道: " + channelName);
}

/** 把本模块写入的路径点撤掉（按记录坐标逐个删；桥内部两条通道都会尝试）。 */
int clearWaypointsOf(List<AncientChestStore.Mark> marks) {
    int removed = 0;
    for (AncientChestStore.Mark m : marks) {
        if (XaeroWaypointBridge.removeWaypointAt(m.x(), m.z())) {
            removed++;
        }
    }
    return removed;
}

/** 应用种子开关回调：解析输入、写入手动种子，并**持久化记住**（V6.28）。 */
void onApplySeedChanged(boolean apply) {
    if (!apply) return;

    String seedText = seedSetting.get().trim();

    // 清空输入框再点应用 = 忘掉保存的种子（关闭「自动应用」的唯一出口）
    if (seedText.isEmpty()) {
        manualSeed = null;
        seedStore.setSeed(null);
        boolean cleared = seedStore.save();
        info(cleared ? "已清除保存的种子（下次打开模块不再自动应用）"
            : "已清除本次生效的种子（⚠️ 文件写入失败，重启后可能仍会自动应用）");
        applySeedSetting.set(false);
        return;
    }

    long parsed;
    try {
        parsed = AncientSearchLogic.parseSeedInput(seedText);
    } catch (RuntimeException e) {
        error("设置种子失败: " + e.getMessage());
        applySeedSetting.set(false);
        return;
    }

    manualSeed = parsed;
    seedStore.setSeed(parsed);
    // 记住它：以后每次打开模块自动带上，不用再点（用户要求，V6.28）
    boolean saved = seedStore.save();
    info("已设置种子: " + seedText + (saved
        ? "（已保存，下次打开模块自动生效）"
        : "（⚠️ 保存失败，本次有效但重启后需重新应用）"));
    applySeedSetting.set(false);
}

/** 读一次「已应用的种子」（幂等）。 */
void loadSeedStore() {
    if (seedStoreLoaded) return;
    seedStoreLoaded = true;
    seedStore.setSeed(AncientSeedStore.load().seed());
}

void setSearching(boolean value) {
    searching = value;
}

/** 调试模式输出（未开启时静默）。 */
void debug(String msg) {
    if (debugModeSetting.get()) {
        info("[调试] " + msg);
    }
}

/** 调试模式输出完整异常堆栈到聊天。 */
void debugStack(Throwable t) {
    if (!debugModeSetting.get()) {
        return;
    }
    info("[调试] 异常: " + t);
    for (StackTraceElement el : t.getStackTrace()) {
        info("[调试]   at " + el);
    }
    Throwable cause = t.getCause();
    while (cause != null) {
        info("[调试] 由以下原因引起: " + cause);
        for (StackTraceElement el : cause.getStackTrace()) {
            info("[调试]   at " + el);
        }
        cause = cause.getCause();
    }
}
    abstract void startSearch();
    abstract boolean removePartnerMark(String scope, BlockPos pos);
}
