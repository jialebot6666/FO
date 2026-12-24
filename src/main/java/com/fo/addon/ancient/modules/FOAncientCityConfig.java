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

public abstract class FOAncientCityConfig extends meteordevelopment.meteorclient.systems.modules.Module {
    protected FOAncientCityConfig(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** 命中记录落盘位置（游戏目录下，每个玩家各存自己的一份）。 */
static final String STORE_FILE_NAME = "fo-ancient-chests.json";

/**
 * Xaero 路径点颜色。
 *
 * <p>直接给 Xaero 的颜色枚举名（{@code WaypointColor}），不再用数字索引猜——
 * 枚举常量已对着真实 Xaero jar 核对：{@code GOLD}=金、{@code BLUE}=蓝、{@code PURPLE}=浅紫。
 */
static final String WAYPOINT_COLOR_GOLD = "GOLD";
static final String WAYPOINT_COLOR_BLUE = "BLUE";
static final String WAYPOINT_COLOR_PURPLE = "PURPLE";

/**
 * 「上一 tick 准星指向的方块」记录的时效（tick）。
 *
 * <p>开箱那一刻的准星指向是判断「刚打开的是哪个方块」的唯一依据，过期就不能再用
 * （防止一个无关 GUI 借旧指向触发判定）。开箱检测与自动偷取共用这个阈值。
 */
static final int TARGET_FRESH_TICKS = 10;

SettingGroup sgGeneral = settings.getDefaultGroup();
SettingGroup sgSeed = settings.createGroup("种子设置");
SettingGroup sgHighlight = settings.createGroup("高亮");
SettingGroup sgSteal = settings.createGroup("自动偷取");
/**
 * 累计统计单独一个分组（V6.29）。
 *
 * <p>Meteor 的设置分组渲染成 {@code WSection} —— 本身就是「能展开能关闭」的面板，
 * 与「高亮」「自动偷取」同一种控件。用户要求统计放在「初始延迟」下面并单独成组，
 * 所以这里建在 sgSteal 之后（分组按创建顺序渲染）。
 */
SettingGroup sgStats = settings.createGroup("累计统计");

Setting<LootTarget> searchTypeSetting;
/** 聊天结果与 Xaero 航点名字是否带「附魔金×N」。 */
Setting<Boolean> showGoldCountSetting;
/** 只搜「肥箱」：附魔金个数 ≥ 阈值 的箱子才保留，其余连标记都不写。 */
Setting<Boolean> onlyFatChestSetting;
/** 肥箱阈值（默认 3，判定是 ≥阈值）。 */
Setting<Integer> fatChestThresholdSetting;
Setting<GameVersionOption> gameVersionSetting;
Setting<Integer> searchRadiusSetting;
Setting<Boolean> showDistanceSetting;
Setting<Boolean> autoSearchSetting;
Setting<Boolean> debugModeSetting;

Setting<String> seedSetting;
Setting<Boolean> applySeedSetting;
Setting<Boolean> startSearchSetting;

Setting<Boolean> highlightSetting;
Setting<Integer> highlightRadiusSetting;
Setting<SettingColor> goldColorSetting;
Setting<SettingColor> blueColorSetting;
Setting<SettingColor> purpleColorSetting;
Setting<Boolean> autoCleanSetting;
Setting<Boolean> beamSetting;
Setting<XaeroWaypointBridge.Preference> waypointChannelSetting;

Setting<Boolean> autoStealSetting;
/** V6.7p21：只偷「本模块搜索命中的箱子」，防止开自己基地/村庄箱子被顺手牵羊。 */
Setting<Boolean> stealOnlyHitsSetting;
/** 只读展示：累计偷取统计（V6.27；V6.29 挪到独立的「累计统计」分组里）。 */
Setting<Boolean> stealStatsSetting;
Setting<List<Item>> stealItemsSetting;
Setting<Integer> swiftSneakMinLevelSetting;
Setting<Integer> stealDelaySetting;
Setting<Integer> stealRandomDelaySetting;
Setting<Integer> stealInitDelaySetting;

MinecraftClient mc;
Long manualSeed;
volatile boolean searching;
CompletableFuture<Void> searchTask;

/**
 * 待写入的命中点：<b>搜索结果在后台线程算出，但落盘与 Xaero 路径点写入必须在客户端线程做</b>。
 *
 * <p>这不是洁癖 —— V6.10 实机崩溃就是踩在这里：搜索跑在 CompletableFuture 后台线程，
 * 直接调 Xaero 的 {@code ThirdPartyWaypoints.add(...)}，而 Xaero 的渲染线程每帧都在遍历
 * 同一张 HashMap，于是渲染线程抛 ConcurrentModificationException 整局崩掉。
 * Xaero 的路径点容器不是线程安全的，也不该由我们去同步它的内部迭代。
 * 同理，{@code AncientChestStore} 也是普通 LinkedHashMap，后台写 + 客户端线程清理会打架。
 */
Deque<PendingMark> pendingMarks = new ArrayDeque<>();
/** 最近一次搜索用的种子；渲染时用它过滤本地记录，防止别的种子的残留记录产生假高亮。 */
volatile Long activeSeed;
/** 本轮搜索的结果首次落地前，先【整体替换】该作用域的旧记录（旧记录可能来自别的种子）。 */
boolean storeReplacePending;
/** 本轮搜索零结果：需要客户端线程清掉旧标记（整体替换语义）。 */
volatile boolean clearPending;

/** 一个待应用的命中点（坐标 + 标签 + 预生成的路径点名字 + 附魔金个数）。 */
record PendingMark(int x, int y, int z, String label, String waypointName, int goldCount) {
    /** 兼容旧调用：数量未知，按 0 处理。 */
    PendingMark(int x, int y, int z, String label, String waypointName) {
        this(x, y, z, label, waypointName, 0);
    }
}

/** 已找到的目标箱子记录（按作用域分组）。 */
AncientChestStore chestStore = new AncientChestStore();
boolean storeLoaded;

/**
 * 「已应用的种子」的本地持久化（V6.28，全局一份）。
 *
 * <p>{@link #manualSeed} 只活在内存里，每次启动游戏都归零 —— 于是用户每次开模块都得重点一次
 * 「应用种子」。现在点一次就把值存进 {@code fo-ancient-seed.json}，激活时自动带回来。
 */
AncientSeedStore seedStore = new AncientSeedStore();
boolean seedStoreLoaded;

/** 上一 tick 准星指向的方块，用来判断「刚打开的是哪个箱子」。 */
BlockPos lastTargetedBlock;
/** {@link #lastTargetedBlock} 的记录时间（tick），用于过滤过期指向。 */
long lastTargetedAtTick;
boolean wasContainerOpen;
long tickCounter;
int cleanCooldown;

// ---------- 自动偷取（V6.25）----------

/**
 * 待偷取的容器槽位队列。
 *
 * <p><b>只在客户端线程消费</b>：彗星端原版是在后台线程里 {@code Thread.sleep} 后再点槽位，
 * 那等于从非渲染线程发交互包。本项目在 V6.11 已经吃过一次「后台线程动共享状态」的亏
 * （Xaero 渲染线程 ConcurrentModificationException 直接崩游戏），所以这里改成
 * 「事件里只快照槽位 → TickEvent.Post 里逐个取」，全程不跨线程。
 */
Deque<Integer> stealQueue = new ArrayDeque<>();
/** {@link #stealQueue} 所属容器的 syncId；界面一关或换成别的容器，整队作废。 */
int stealQueueSyncId = -1;
/** 距下一次取物还要等几刻（对应彗星端的 delay / initial-delay / random）。 */
int stealDelayTimer;
/** 本轮偷到的物品统计（物品名 → 个数），取完在聊天栏汇报一次。 */
Map<String, Integer> stealSummary = new LinkedHashMap<>();

/**
 * 上一次点击的槽位，以及那一刻该槽位里的东西——用于**下一刻核对这次点击是否真的取走了**。
 *
 * <p>为什么要核对：{@code InvUtils.shiftClick().slotId(i)} 不返回成败，背包满时点击等于白点。
 * 直接在心那一刻记账会让「累计统计」虚高（用户要的是长期累计，数字必须可信）。
 * shift 点击是整组挪走，所以下一刻该槽位变空 = 真取到；还剩原来的数量 = 没生效，不记。
 */
int pendingStealSlot = -1;
String pendingStealItemId;
String pendingStealBookEnchantId;
int pendingStealBookLevel;
int pendingStealCount;

/** V6.7p21：命中判定的水平半径（格）——双箱两半可能只记了其中一半，不用精确相等。 */
static final int SEARCH_HIT_RADIUS = 3;
/** 「只偷命中箱」但没有搜索记录时，提示只发一次。 */
boolean warnedNoSearchRecord;

/** 累计统计有改动、还没落盘。 */
boolean stealStatsDirty;

/**
 * 「柱子地表 Y」缓存：key = (x<<32)|z。每根柱子只扫一次地表，维度切换时整体失效。
 */
Map<Long, Integer> groundCache = new HashMap<>();
Object groundCacheWorld;

/**
 * 服务端是否会同步箱子的 LootTable 字段给客户端（自适应学习，见 {@link AncientOpenedChestPolicy}）。
 * 只有确认同步后，才允许凭「lootTable == null」判定箱子被开过。
 */
boolean lootSyncConfirmed;
}
