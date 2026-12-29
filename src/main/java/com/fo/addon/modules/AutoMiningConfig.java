package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.CraftingSlotMath;
import com.fo.addon.utils.MiningStats;
import com.fo.addon.utils.PickupNextLogic;
import com.fo.addon.utils.PickupTimeoutLogic;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.AutoTool;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.FlowerBlock;
import net.minecraft.block.GrassBlock;
import net.minecraft.block.ShortPlantBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

public abstract class AutoMiningConfig extends meteordevelopment.meteorclient.systems.modules.Module {
    protected AutoMiningConfig(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }
SettingGroup sgGeneral = settings.getDefaultGroup();
SettingGroup sgStats = settings.createGroup("统计");

/** 挖矿模式 */
public enum MiningMode {
    DIAMOND("钻石（主世界）"),
    ANCIENT_DEBRIS("远古残骸（下界）");

    private final String label;

    MiningMode(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}

/** 23 态状态机（对齐 misaka x0278） */
public enum MiningState {
    IDLE,                    // 空闲（短暂等待后回到挖掘）
    MINING,                  // 挖掘目标矿石
    REPAIRING_PICKAXE,       // 挖石英修复镐子
    INVENTORY_FULL,          // 背包满，寻找安全放置位置
    FINDING_SAFE_SPOT,       // 重新寻找安全位置
    PATHING_TO_SAFE_SPOT,    // 寻路前往安全位置
    CLEARING_AREA,           // 挖掘 3x3x3 空间
    PLACING_CRAFTING_TABLE,  // 放置工作台（钻石模式）
    CRAFTING,                // 打开工作台合成钻石块
    PLACING_SHULKER,         // 放置潜影盒
    STORING_ITEMS,           // 往潜影盒存储目标物品
    STORING_IN_ENDER_CHEST,  // 末影箱界面：存满盒 / 取空盒
    MINING_SHULKER,          // 挖掉已装满的潜影盒
    MINING_CRAFTING_TABLE,   // 挖掉工作台
    MINING_ENDER_CHEST,      // 挖掉末影箱
    PLACING_ENDER_CHEST,     // 放置末影箱
    PICKING_UP_ITEM,         // 拾取掉落物（潜影盒/工作台/末影箱）
    WAITING,                 // 等待 N tick 后回上一状态
    PLACE_ROTATE_WAIT,       // 放置旋转等待（简化：直接放置）
    PLACE_SNAPBACK_WAIT,     // 放置回弹等待（简化：直接恢复）
    OPEN_ROTATE_WAIT,        // 打开容器旋转等待（简化：直接交互）
    OPEN_SNAPBACK_WAIT,      // 打开回弹等待（简化：直接恢复）
    ESCAPING_DEEP_DARK       // 逃离深暗之域（主世界）
}

/** 拾取目标类型 */
public enum PickupTarget {
    SHULKER_BOX,
    CRAFTING_TABLE,
    ENDER_CHEST
}

/** 统计面板位置 */
public enum StatsHudPosition {
    TOP_LEFT("左上"),
    TOP_RIGHT("右上"),
    BOTTOM_LEFT("左下"),
    BOTTOM_RIGHT("右下");

    private final String label;

    StatsHudPosition(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}

Setting<MiningMode> miningMode = sgGeneral.add(new EnumSetting.Builder<MiningMode>()
    .name("挖矿模式")
    .description("钻石（主世界）或远古残骸（下界）.")
    .defaultValue(MiningMode.DIAMOND)
    .build());

// V4.60：残骸模式挖掘 Y 范围限制（默认开 8~22，可关回不限制对比效率）
Setting<Boolean> debrisYRange = sgGeneral.add(new BoolSetting.Builder()
    .name("残骸Y范围限制")
    .description("远古残骸模式限制挖掘 Y 8~22（残骸生成区间）；关闭则仅限制最低 Y=6 防挖穿基岩")
    .defaultValue(true)
    .build());

Setting<Boolean> autoTrash = sgGeneral.add(new BoolSetting.Builder()
    .name("自动扔垃圾")
    .description("联动开启自动扔垃圾（白名单模式，确保石英在保留列表；石英块会主动丢弃）.")
    .defaultValue(true)
    .build());

Setting<Boolean> autoKillAura = sgGeneral.add(new BoolSetting.Builder()
    .name("联动杀戮光环")
    .description("开启自动挖矿时同步开启 FO 杀戮光环，关闭时同步关闭（成对联动）")
    .defaultValue(true)
    .build());

Setting<Boolean> debugOutput = sgGeneral.add(new BoolSetting.Builder()
    .name("调试输出")
    .description("在聊天栏输出详细状态信息.")
    .defaultValue(false)
    .build());

Setting<Boolean> avoidMobs = sgGeneral.add(new BoolSetting.Builder()
    .name("怪物避让")
    .description("设置 Baritone 怪物避让（探测半径/系数/刷怪笼避让）.")
    .defaultValue(true)
    .build());

Setting<Boolean> avoidBlocks = sgGeneral.add(new BoolSetting.Builder()
    .name("方块避让")
    .description("设置 Baritone 避让深暗之域方块与刷怪笼，防止挖到监守者相关方块.")
    .defaultValue(true)
    .build());

Setting<Boolean> avoidDeepDark = sgGeneral.add(new BoolSetting.Builder()
    .name("深暗之域避让")
    .description("主世界钻石模式下，检测到身处深暗之域（minecraft:deep_dark）时自动逃离到安全位置.")
    .defaultValue(true)
    .build());

Setting<Integer> pickaxeThreshold = sgGeneral.add(new IntSetting.Builder()
    .name("镐子耐久阈值")
    .description("镐子剩余耐久低于该值时，残骸模式自动挖石英修复（仅残骸模式生效）.")
    .defaultValue(200)
    .min(50)
    .sliderMin(50)
    .sliderMax(500)
    .build());

Setting<Boolean> placeRotate = sgGeneral.add(new BoolSetting.Builder()
    .name("放置旋转")
    .description("放置/打开容器前旋转视角对准目标，避免服务器视线回溯拒绝交互.")
    .defaultValue(true)
    .build());

Setting<Integer> craftWaitDelay = sgGeneral.add(new IntSetting.Builder()
    .name("合成等待延时")
    .description("合成相关点击之间的等待刻数，避免点击过快被服务器忽略.")
    .defaultValue(2)
    .min(0)
    .sliderMin(0)
    .sliderMax(20)
    .build());

// ===== 统计 =====
Setting<Boolean> miningStats = sgStats.add(new BoolSetting.Builder()
    .name("挖矿统计")
    .description("统计本局挖到的钻石/残骸、合成块数、存盒次数与效率，关闭模块时聊天汇报.")
    .defaultValue(true)
    .build());

Setting<Boolean> statsHud = sgStats.add(new BoolSetting.Builder()
    .name("统计面板")
    .description("在游戏画面角落显示本局统计.")
    .defaultValue(true)
    .build());

Setting<StatsHudPosition> statsHudPosition = sgStats.add(new EnumSetting.Builder<StatsHudPosition>()
    .name("面板位置")
    .description("统计面板显示在哪个角落.")
    .defaultValue(StatsHudPosition.TOP_RIGHT)
    .build());

Setting<Integer> statsReportMinutes = sgStats.add(new IntSetting.Builder()
    .name("汇报间隔")
    .description("每隔多少分钟在聊天栏汇报一次本局统计，0 为关闭定时汇报.")
    .defaultValue(10)
    .min(0)
    .sliderMin(0)
    .sliderMax(60)
    .build());

// ===== 状态机 =====
MiningState state = MiningState.IDLE;
MiningState previousState = MiningState.IDLE;
int stateWaitTicks = 0;
int tickCount = 0;
int lastPickaxeCheck = 0;
int miningStartedTick = 0;
int pathTimeoutTicks = 0;
int pickupTimeoutTicks = 0;
int craftActionTicks = 0;
int craftAttempts = 0;
int placeActionTicks = 0;
int lastTrashTick = -100;
int placeRetryTicks = 0;             // V4.56：放置格被占用时"挪开一格重试"窗口
BlockPos standingTarget = null;      // V4.57：放置前强制回洞里的目标站立格
// 7.4p1：放置校验（发包后确认方块真的放下）
int placeVerifyTicks = 0;
int placeFailCount = 0;
Predicate<BlockState> placeExpected = null;
MiningState placeNextState = null;
BlockPos lastPlaceFailPos = null;
int lastOpenTick = -100;              // 打开容器节流：两次右键至少隔 4 tick
// 修复 / 逃离超时
int repairStartTick = 0;
int escapeStartTick = 0;
int escapeRetryCount = 0;
// 统计
final MiningStats miningStatsData = new MiningStats();
int lastStatsSampleTick = 0;
int lastStatsReportTick = 0;
boolean storedInCurrentBox = false; // 当前潜影盒是否真的存入过目标物品（统计存盒次数用）

// ===== 目标位置 =====
BlockPos safeSpot = null;          // 安全放置位置（3x3x3 清理中心）
BlockPos placeTarget = null;       // 待放置方块位置
BlockPos placedPos = null;         // 已放置方块（工作台/潜影盒/末影箱）
BlockPos minePos = null;           // 正在手动挖掘的方块
BlockPos escapeTarget = null;      // 深暗之域逃离目标
BlockPos openTarget = null;        // 待打开的容器

int repairPickaxeSlot = -1;        // 需要修复的镐子背包槽
PickupTarget pickupTargetType = null;
int pickupBaseCount = 0;           // 进入拾取时背包中目标物品数量（计数+1即拾取完成，对齐 misaka）
int pickupPathTicks = 0;           // 当前拾取寻路持续 tick（保留字段，V4.47 起不再用于门控）
boolean storingToEnder = false;    // 正在走末影箱取盒流程
boolean pendingMiningTable = false; // 钻石模式：挖完潜影盒拾取后还需挖工作台
BlockPos pendingTablePos = null;    // 钻石模式：合成用的工作台位置（存盒链完成后挖掉）
int openContainerTicks = 0;          // V4.58：打开容器等待 tick（20 秒超时报错断开，防界面残留卡死）
String appliedYRange = null;          // V4.61：当前已应用的 Baritone Y 范围（"min~max"），变化才弹通知
boolean disconnectFlag = false;
String disconnectMsg = null;

// ===== 3x3x3 清理 =====
List<BlockPos> clearBlocks = new ArrayList<>();
int clearIndex = 0;

/** 当前背包的挖矿价值：钻石 1 颗=1，钻石块 1 块=9；残骸模式只数残骸 */
int currentMiningValue() {
    if (mc.player == null) return 0;
    int value = 0;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (s.isEmpty()) continue;
        if (miningMode.get() == MiningMode.ANCIENT_DEBRIS) {
            if (s.getItem() == Items.ANCIENT_DEBRIS) value += s.getCount();
        } else {
            if (s.getItem() == Items.DIAMOND) value += s.getCount();
            else if (s.getItem() == Items.DIAMOND_BLOCK) value += s.getCount() * 9;
        }
    }
    return value;
}

void debug(String msg) {
    if (debugOutput.get()) info(msg);
}
}
