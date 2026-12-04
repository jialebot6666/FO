package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.AutoMiningCrafting;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.CraftingSlotMath;
import com.fo.addon.utils.MiningStats;
import com.fo.addon.utils.PickupNextLogic;
import com.fo.addon.utils.PickupTimeoutLogic;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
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
import net.minecraft.recipe.RecipeDisplayEntry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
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

/**
 * AutoMining — FO 自动挖矿（V4.30）。
 *
 * <p>移植自 misaka AutoMiningModule 自动挖矿状态机（23 态），适配 Meteor Client 1.21.11：
 * 钻石模式（主世界挖钻石矿，背包满后安全位置放工作台合成钻石块存入潜影盒）与
 * 残骸模式（下界挖远古残骸直接存潜影盒，镐耐久低时挖石英合成石英块修镐）。
 * Baritone 全部走 FO pathing 纯反射桥接；自动扔垃圾联动开启（白名单模式 + 确保含石英）。
 *
 * <p>模块名带 "FO " 前缀防重名冲突，前端全中文。
 */
public class AutoMining extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgStats = settings.createGroup("统计");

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

    private final Setting<MiningMode> miningMode = sgGeneral.add(new EnumSetting.Builder<MiningMode>()
        .name("挖矿模式")
        .description("钻石（主世界）或远古残骸（下界）.")
        .defaultValue(MiningMode.DIAMOND)
        .build());

    // V4.60：残骸模式挖掘 Y 范围限制（默认开 8~22，可关回不限制对比效率）
    private final Setting<Boolean> debrisYRange = sgGeneral.add(new BoolSetting.Builder()
        .name("残骸Y范围限制")
        .description("远古残骸模式限制挖掘 Y 8~22（残骸生成区间）；关闭则仅限制最低 Y=6 防挖穿基岩")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> autoTrash = sgGeneral.add(new BoolSetting.Builder()
        .name("自动扔垃圾")
        .description("联动开启自动扔垃圾（白名单模式，确保石英在保留列表；石英块会主动丢弃）.")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> autoKillAura = sgGeneral.add(new BoolSetting.Builder()
        .name("联动杀戮光环")
        .description("开启自动挖矿时同步开启 FO 杀戮光环，关闭时同步关闭（成对联动）")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> debugOutput = sgGeneral.add(new BoolSetting.Builder()
        .name("调试输出")
        .description("在聊天栏输出详细状态信息.")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> avoidMobs = sgGeneral.add(new BoolSetting.Builder()
        .name("怪物避让")
        .description("设置 Baritone 怪物避让（探测半径/系数/刷怪笼避让）.")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> avoidBlocks = sgGeneral.add(new BoolSetting.Builder()
        .name("方块避让")
        .description("设置 Baritone 避让深暗之域方块与刷怪笼，防止挖到监守者相关方块.")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> avoidDeepDark = sgGeneral.add(new BoolSetting.Builder()
        .name("深暗之域避让")
        .description("主世界钻石模式下，检测到身处深暗之域（minecraft:deep_dark）时自动逃离到安全位置.")
        .defaultValue(true)
        .build());

    private final Setting<Integer> pickaxeThreshold = sgGeneral.add(new IntSetting.Builder()
        .name("镐子耐久阈值")
        .description("镐子剩余耐久低于该值时，残骸模式自动挖石英修复（仅残骸模式生效）.")
        .defaultValue(200)
        .min(50)
        .sliderMin(50)
        .sliderMax(500)
        .build());

    private final Setting<Boolean> placeRotate = sgGeneral.add(new BoolSetting.Builder()
        .name("放置旋转")
        .description("放置/打开容器前旋转视角对准目标，避免服务器视线回溯拒绝交互.")
        .defaultValue(true)
        .build());

    private final Setting<Integer> craftWaitDelay = sgGeneral.add(new IntSetting.Builder()
        .name("合成等待延时")
        .description("合成相关点击之间的等待刻数，避免点击过快被服务器忽略.")
        .defaultValue(2)
        .min(0)
        .sliderMin(0)
        .sliderMax(20)
        .build());

    // ===== 统计 =====
    private final Setting<Boolean> miningStats = sgStats.add(new BoolSetting.Builder()
        .name("挖矿统计")
        .description("统计本局挖到的钻石/残骸、合成块数、存盒次数与效率，关闭模块时聊天汇报.")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> statsHud = sgStats.add(new BoolSetting.Builder()
        .name("统计面板")
        .description("在游戏画面角落显示本局统计.")
        .defaultValue(true)
        .build());

    private final Setting<StatsHudPosition> statsHudPosition = sgStats.add(new EnumSetting.Builder<StatsHudPosition>()
        .name("面板位置")
        .description("统计面板显示在哪个角落.")
        .defaultValue(StatsHudPosition.TOP_RIGHT)
        .build());

    private final Setting<Integer> statsReportMinutes = sgStats.add(new IntSetting.Builder()
        .name("汇报间隔")
        .description("每隔多少分钟在聊天栏汇报一次本局统计，0 为关闭定时汇报.")
        .defaultValue(10)
        .min(0)
        .sliderMin(0)
        .sliderMax(60)
        .build());

    // ===== 状态机 =====
    private MiningState state = MiningState.IDLE;
    private MiningState previousState = MiningState.IDLE;
    private int stateWaitTicks = 0;
    private int tickCount = 0;
    private int lastPickaxeCheck = 0;
    private int miningStartedTick = 0;
    private int pathTimeoutTicks = 0;
    private int pickupTimeoutTicks = 0;
    private int craftActionTicks = 0;
    private int craftAttempts = 0;
    private int placeActionTicks = 0;
    private int lastTrashTick = -100;
    private int placeRetryTicks = 0;             // V4.56：放置格被占用时"挪开一格重试"窗口
    private BlockPos standingTarget = null;      // V4.57：放置前强制回洞里的目标站立格

    // ===== 放置校验（7.4p1：发包后必须确认方块真的放下） =====
    private int placeVerifyTicks = 0;
    private int placeFailCount = 0;
    private Predicate<BlockState> placeExpected = null;
    private MiningState placeNextState = null;
    private BlockPos lastPlaceFailPos = null;
    private int lastOpenTick = -100;              // 打开容器节流：两次右键至少隔 4 tick

    // ===== 修复 / 逃离超时 =====
    private int repairStartTick = 0;
    private int escapeStartTick = 0;
    private int escapeRetryCount = 0;

    // ===== 统计 =====
    private final MiningStats miningStatsData = new MiningStats();
    private int lastStatsSampleTick = 0;
    private int lastStatsReportTick = 0;

    // ===== 目标位置 =====
    private BlockPos safeSpot = null;          // 安全放置位置（3x3x3 清理中心）
    private BlockPos placeTarget = null;       // 待放置方块位置
    private BlockPos placedPos = null;         // 已放置方块（工作台/潜影盒/末影箱）
    private BlockPos minePos = null;           // 正在手动挖掘的方块
    private BlockPos escapeTarget = null;      // 深暗之域逃离目标
    private BlockPos openTarget = null;        // 待打开的容器

    private int repairPickaxeSlot = -1;        // 需要修复的镐子背包槽
    private PickupTarget pickupTargetType = null;
    private int pickupBaseCount = 0;           // 进入拾取时背包中目标物品数量（计数+1即拾取完成，对齐 misaka）
    private int pickupPathTicks = 0;           // 当前拾取寻路持续 tick（保留字段，V4.47 起不再用于门控）
    private boolean storingToEnder = false;    // 正在走末影箱取盒流程
    private boolean storedInCurrentBox = false; // 当前潜影盒是否真的存入过目标物品（统计存盒次数用）
    private boolean pendingMiningTable = false; // 钻石模式：挖完潜影盒拾取后还需挖工作台
    private BlockPos pendingTablePos = null;    // 钻石模式：合成用的工作台位置（存盒链完成后挖掉）
    private int openContainerTicks = 0;          // V4.58：打开容器等待 tick（20 秒超时报错断开，防界面残留卡死）
    private String appliedYRange = null;          // V4.61：当前已应用的 Baritone Y 范围（"min~max"），变化才弹通知
    private boolean disconnectFlag = false;
    private String disconnectMsg = null;

    // ===== 3x3x3 清理 =====
    private final List<BlockPos> clearBlocks = new ArrayList<>();
    private int clearIndex = 0;

    public AutoMining() {
        super(AddonTemplate.CATEGORY, "FO 自动挖矿", "自动挖矿：钻石/残骸模式全自动挖掘、合成、存储、精准回收末影箱、深暗之域逃离。");
    }

    // ================= 生命周期 =================

    @Override
    public void onActivate() {
        if (mc.player == null || mc.world == null) {
            toggle();
            return;
        }

        // 世界维度检查
        boolean isNether = mc.world.getRegistryKey() == World.NETHER;
        if (miningMode.get() == MiningMode.DIAMOND && isNether) {
            error("钻石模式仅限主世界使用！");
            toggle();
            return;
        }
        if (miningMode.get() == MiningMode.ANCIENT_DEBRIS && !isNether) {
            error("残骸模式仅限下界使用！");
            toggle();
            return;
        }

        // V4.59 启动检查强制：时运镐 + 末影箱 + 工作台 + 精准采集镐（顺序判定，缺一不开）
        String missing = firstMissingStartupItem(
            findFortunePickaxeSlot() != -1,
            findSlot(Items.ENDER_CHEST) != -1,
            findSlot(Items.CRAFTING_TABLE) != -1,
            findSilkTouchPickaxeSlot() != -1);
        if (missing != null) {
            error("背包缺少必要物品！需要：" + missing);
            toggle();
            return;
        }

        // V4.59：提醒打开 FO Log增强版（自动下线保护，只提醒不强制）
        AutoLog logPlus = Modules.get().get(AutoLog.class);
        if (logPlus != null && !logPlus.isActive()) {
            info("建议打开 FO Log增强版 模块（血量/图腾过低自动下线保护）");
        }

        // Baritone 避让设置；工具交给彗星 AutoTool：
        // assumeExternalAutoTool=true 让 Baritone 不碰热键栏，mineScanDroppedItems=true 让它把地上的钻石当目标捡
        PathManagers.get().applyMiningAvoidance(avoidMobs.get(), avoidBlocks.get());
        PathManagers.get().setAssumeExternalAutoTool(true);
        PathManagers.get().setMineScanDroppedItems(true);
        AutoMiningCrafting.invalidateCache();

        // V4.55 方案C：单向联动确保 Meteor 原版 AutoTool 激活（时运优先挖矿 / 精准采集末影箱 / 铲斧自动切换），
        // 替代 FO 自锁时运镐；关 FO 时不动 AutoTool（系统级常驻模块，挖沙/种树同样受益）
        AutoTool autoTool = Modules.get().get(AutoTool.class);
        if (autoTool != null && !autoTool.isActive()) autoTool.toggle();

        // 自动扔垃圾联动
        if (autoTrash.get()) {
            AutoTrash trash = Modules.get().get(AutoTrash.class);
            if (trash != null) trash.enableForMineLink();
        }

        // FO 杀戮光环联动（成对：开→开）
        if (autoKillAura.get()) {
            FOKillAura ka = Modules.get().get(FOKillAura.class);
            if (ka != null && !ka.isActive()) ka.toggle();
        }

        // 初始化状态
        state = MiningState.MINING;
        tickCount = 0;
        miningStartedTick = 0;
        lastPickaxeCheck = 0;
        craftActionTicks = 0;
        craftAttempts = 0;
        escapeTarget = null;
        escapeStartTick = 0;
        escapeRetryCount = 0;
        repairStartTick = 0;
        placeVerifyTicks = 0;
        placeFailCount = 0;
        placeExpected = null;
        lastPlaceFailPos = null;
        lastOpenTick = -100;
        disconnectFlag = false;
        miningStatsData.reset(miningMode.get() == MiningMode.ANCIENT_DEBRIS, 0, currentMiningValue());
        lastStatsSampleTick = 0;
        lastStatsReportTick = 0;
        startMining();
        info("已启动（" + miningMode.get() + "）");
    }

    @Override
    public void onDeactivate() {
        // 关闭前最后汇报一次本局统计
        reportStats();
        miningStatsData.stop();
        // 恢复 Baritone 设置 + 关闭联动 + 停止寻路/挖掘
        PathManagers.get().resetMiningAvoidance();
        if (autoTrash.get()) {
            AutoTrash trash = Modules.get().get(AutoTrash.class);
            if (trash != null) trash.disableForMineLink();
        }
        // FO 杀戮光环联动（成对：关→关）
        if (autoKillAura.get()) {
            FOKillAura ka = Modules.get().get(FOKillAura.class);
            if (ka != null && ka.isActive()) ka.toggle();
        }
        PathManagers.get().stop();
        state = MiningState.IDLE;
        previousState = MiningState.IDLE;
        safeSpot = null;
        placeTarget = null;
        placedPos = null;
        escapeTarget = null;
        standingTarget = null;
        openContainerTicks = 0;
        openTarget = null;
        lastOpenTick = -100;
        placeVerifyTicks = 0;
        placeFailCount = 0;
        placeExpected = null;
        lastPlaceFailPos = null;
        repairStartTick = 0;
        escapeStartTick = 0;
        escapeRetryCount = 0;
        appliedYRange = null;
        clearBlocks.clear();
        clearIndex = 0;
        repairPickaxeSlot = -1;
        pickupTargetType = null;
        storingToEnder = false;
        storedInCurrentBox = false;
        pendingMiningTable = false;
        pendingTablePos = null;
        pickupPathTicks = 0;
        pickupBaseCount = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;
        tickCount++;

        // 统计采样（每 20 tick 一次）+ 定时聊天汇报
        if (miningStats.get() && miningStatsData.isRunning()) {
            if (tickCount - lastStatsSampleTick >= 20) {
                miningStatsData.sample(currentMiningValue());
                lastStatsSampleTick = tickCount;
            }
            int reportTicks = statsReportMinutes.get() * 1200;
            if (reportTicks > 0 && tickCount - lastStatsReportTick >= reportTicks) {
                reportStats();
                lastStatsReportTick = tickCount;
            }
        }

        // 深暗之域检测（V4.54 对齐 misaka 主 tick：每 tick 检测，仅钻石模式 + 避让开启 + 非逃离状态）
        if (miningMode.get() == MiningMode.DIAMOND && avoidDeepDark.get()
            && state != MiningState.ESCAPING_DEEP_DARK
            && isDeepDark(mc.player.getBlockPos())) {
            PathManagers.get().stop();
            info("检测到深暗之域，开始逃离");
            escapeTarget = null;
            escapeStartTick = tickCount;
            escapeRetryCount = 0;
            state = MiningState.ESCAPING_DEEP_DARK;
            return;
        }

        // 断开连接兜底
        if (disconnectFlag) {
            disconnect(disconnectMsg != null ? disconnectMsg : "自动挖矿异常，自动断开连接");
            disconnectFlag = false;
        }

        // 状态机分发
        switch (state) {
            case IDLE -> idle();
            case MINING -> mining();
            case REPAIRING_PICKAXE -> repairingPickaxe();
            case INVENTORY_FULL -> inventoryFull();
            case FINDING_SAFE_SPOT -> findingSafeSpot();
            case PATHING_TO_SAFE_SPOT -> pathingToSafeSpot();
            case CLEARING_AREA -> clearingArea();
            case PLACING_CRAFTING_TABLE -> placingCraftingTable();
            case CRAFTING -> crafting();
            case PLACING_SHULKER -> placingShulker();
            case STORING_ITEMS -> storingItems();
            case STORING_IN_ENDER_CHEST -> storingInEnderChest();
            case MINING_SHULKER -> miningShulker();
            case MINING_CRAFTING_TABLE -> miningCraftingTable();
            case MINING_ENDER_CHEST -> miningEnderChest();
            case PLACING_ENDER_CHEST -> placingEnderChest();
            case PICKING_UP_ITEM -> pickingUpItem();
            case WAITING -> waiting();
            case PLACE_ROTATE_WAIT, PLACE_SNAPBACK_WAIT, OPEN_ROTATE_WAIT, OPEN_SNAPBACK_WAIT -> rotateWaitFallthrough();
            case ESCAPING_DEEP_DARK -> escapingDeepDark();
        }
    }

    // ================= 统计 / HUD =================

    /** 当前背包的挖矿价值：钻石 1 颗=1，钻石块 1 块=9；残骸模式只数残骸 */
    private int currentMiningValue() {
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

    /** 时运镐耐久文字；没有时运镐时显示 -- */
    private String currentPickaxeText() {
        if (mc.player == null) return "时运镐 --";
        int slot = findFortunePickaxeSlot();
        if (slot == -1) return "时运镐 --";
        ItemStack s = mc.player.getInventory().getStack(slot);
        int remain = Math.max(0, s.getMaxDamage() - s.getDamage());
        return "时运镐 " + remain + "/" + s.getMaxDamage();
    }

    /** 聊天汇报本局统计 */
    private void reportStats() {
        if (!miningStats.get() || !miningStatsData.isRunning() || mc.player == null) return;
        info(miningStatsData.chatLine(tickCount, currentPickaxeText()));
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (!statsHud.get() || !miningStatsData.isRunning()) return;
        List<String> lines = miningStatsData.hudLines(tickCount, currentPickaxeText());
        int lineHeight = mc.textRenderer.fontHeight + 2;
        int width = 0;
        for (String line : lines) width = Math.max(width, mc.textRenderer.getWidth(line));
        int height = lines.size() * lineHeight;

        int x;
        int y;
        switch (statsHudPosition.get()) {
            case TOP_LEFT -> { x = 6; y = 6; }
            case TOP_RIGHT -> { x = event.screenWidth - width - 6; y = 6; }
            case BOTTOM_LEFT -> { x = 6; y = event.screenHeight - height - 6; }
            default -> { x = event.screenWidth - width - 6; y = event.screenHeight - height - 6; }
        }

        event.drawContext.fill(x - 3, y - 3, x + width + 3, y + height + 3, 0x80000000);
        for (int i = 0; i < lines.size(); i++) {
            event.drawContext.drawText(mc.textRenderer, lines.get(i), x, y + i * lineHeight, 0xFFFFFFFF, true);
        }
    }

    // ================= 状态处理 =================

    /** IDLE：短暂等待后回到挖掘 */
    private void idle() {
        if (tickCount % 2 == 0) {
            state = MiningState.MINING;
            startMining();
        }
    }

    /** MINING：挖掘循环（每 100 tick 重启挖掘；背包满/镐耐久低时切换） */
    private void mining() {
        // 背包满 → 停挖 → 找安全位置
        if (isInventoryFull()) {
            PathManagers.get().stop();
            info("背包已满，寻找安全位置存储");
            state = MiningState.INVENTORY_FULL;
            return;
        }

        // V4.54 对齐 misaka x0230：残骸模式每 tick 静默合成石英块并丢弃（防石英占满背包）
        if (miningMode.get() == MiningMode.ANCIENT_DEBRIS) {
            craftQuartzBlock();
        }

        // 残骸模式：每 20 tick 检查镐耐久
        if (miningMode.get() == MiningMode.ANCIENT_DEBRIS && tickCount - lastPickaxeCheck >= 20) {
            lastPickaxeCheck = tickCount;
            int slot = findLowDurabilityPickaxe();
            if (slot != -1) {
                repairPickaxeSlot = slot;
                PathManagers.get().stop();
                info("镐子耐久不足，开始挖掘石英修复");
                state = MiningState.REPAIRING_PICKAXE;
                return;
            }
        }

        // V4.62 对齐 misaka x0230：mine 进程 idle（周围找不到矿、进程结束）才重启全图扫描，
        // 且距上次重启 ≥100 tick——防止无条件每 5 秒重发 mine 打断正在进行的挖掘
        if (shouldRestartMining(PathManagers.get().isMining(), tickCount - miningStartedTick)) {
            miningStartedTick = tickCount;
            startMining();
        }
    }

    /** V4.62 对齐 misaka：mine 进程不激活（idle）且距上次重启 ≥100 tick 才重启挖掘（纯逻辑可测） */
    public static boolean shouldRestartMining(boolean miningActive, int elapsedTicks) {
        return !miningActive && elapsedTicks >= 100;
    }

    /** REPAIRING_PICKAXE：挖石英 + 随身 2x2 合成石英块丢弃 + 修复判定 */
    private void repairingPickaxe() {
        if (repairPickaxeSlot == -1 || mc.player.getInventory().getStack(repairPickaxeSlot).isEmpty()) {
            repairPickaxeSlot = -1;
            repairStartTick = 0;
            state = MiningState.MINING;
            return;
        }

        // 7.4p1：修镐只修时运镐；进状态时把它切到手上，保证经验修补落在它身上
        if (repairStartTick == 0) {
            repairStartTick = tickCount;
            ensureFortuneInHand();
        }
        // 60 秒还修不好就放弃，回挖矿，不无限挖石英
        if (tickCount - repairStartTick > 1200) {
            info("时运镐60秒未修复，继续挖矿");
            finishRepair();
            return;
        }

        // V4.55 方案C：不再 FO 自锁时运镐（AutoTool 时运优先挖矿/精准采集末影箱/铲斧自动切换）
        // 没在挖石英 → 启动挖掘（V4.61：放开到石英生成区间 10~117，不受残骸 8~22 限制，防石英少卡修镐/挖到基岩层）
        if (!PathManagers.get().isMining()) {
            info("开始挖掘石英矿修复镐子");
            applyYRange(10, 117, "修镐石英");
            PathManagers.get().mine(Blocks.NETHER_QUARTZ_ORE);
        }

        // 石英合成（静默 2x2，不需要打开界面）
        craftQuartzBlock();

        // 镐子已修复 → 立即恢复残骸 Y 范围并继续挖掘
        if (isPickaxeRepaired()) {
            info("镐子已完全修复，继续挖掘残骸");
            finishRepair();
        }
    }

    /** 结束修镐：停挖掘、清状态、恢复残骸 Y 范围回挖矿 */
    private void finishRepair() {
        PathManagers.get().stop();
        repairPickaxeSlot = -1;
        repairStartTick = 0;
        startMining();
        state = MiningState.MINING;
    }

    /** 修镐前把时运镐切到当前热键槽（在背包里就挪到手上） */
    private void ensureFortuneInHand() {
        int fortune = findFortunePickaxeSlot();
        if (fortune == -1) return;
        int selected = mc.player.getInventory().getSelectedSlot();
        if (fortune == selected) return;
        if (fortune > 8) {
            InvUtils.move().from(fortune).toHotbar(selected);
            repairPickaxeSlot = selected;
        } else {
            InvUtils.swap(fortune, false);
            mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket(fortune));
            repairPickaxeSlot = fortune;
        }
    }

    /** INVENTORY_FULL：找安全放置位置（玩家周围 5x5x5 全实体 → 就地 3x3x3；否则 32 格范围） */
    private void inventoryFull() {
        BlockPos playerPos = mc.player.getBlockPos();

        // misaka x0027：背包满 → 找安全位置；找到后 2 格内就地清理 3x3x3，否则寻路过去
        BlockPos spot = findSafeSpot();
        if (spot == null) {
            error("找不到安全的位置放置方块");
            toggle();
            return;
        }
        safeSpot = spot;
        debug("找到安全位置: " + spot.toShortString());
        double dist = playerPos.getSquaredDistance(spot);
        state = dist < 4 ? MiningState.CLEARING_AREA : MiningState.PATHING_TO_SAFE_SPOT;
    }

    /** FINDING_SAFE_SPOT：重新找安全位置（misaka x0027 同款：找到后按距离分流） */
    private void findingSafeSpot() {
        if (safeSpot == null) {
            BlockPos spot = findSafeSpot();
            if (spot != null) {
                safeSpot = spot;
                info("找到安全位置: " + spot.toShortString());
            } else {
                info("找不到安全的位置放置方块，等待后重试");
                waitTicks(MiningState.FINDING_SAFE_SPOT, 40);
                return;
            }
        }
        double dist = mc.player.getBlockPos().getSquaredDistance(safeSpot);
        if (dist < 4) {
            state = MiningState.CLEARING_AREA;
        } else {
            state = MiningState.PATHING_TO_SAFE_SPOT;
        }
    }

    /** PATHING_TO_SAFE_SPOT：寻路前往安全位置（600 tick 超时重新找） */
    private void pathingToSafeSpot() {
        if (safeSpot == null) {
            state = MiningState.FINDING_SAFE_SPOT;
            return;
        }

        if (!PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(safeSpot, false);
            debug("正在前往安全位置: " + safeSpot.toShortString());
            pathTimeoutTicks = 0;
        } else {
            pathTimeoutTicks++;
            if (pathTimeoutTicks > 600) {
                PathManagers.get().stop();
                info("寻路超时，重新寻找安全位置");
                safeSpot = null;
                state = MiningState.FINDING_SAFE_SPOT;
                return;
            }
        }

        if (mc.player.getBlockPos().getSquaredDistance(safeSpot) < 4) {
            PathManagers.get().stop();
            state = MiningState.CLEARING_AREA;
        }
    }

    /** CLEARING_AREA：挖出 3x3x3 空间（safeSpot 为中心） */
    private void clearingArea() {
        if (safeSpot == null) {
            state = MiningState.FINDING_SAFE_SPOT;
            return;
        }

        // 扫描 3x3x3 非空气方块
        if (clearBlocks.isEmpty()) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos p = safeSpot.add(dx, dy, dz);
                        if (!mc.world.getBlockState(p).isAir()) {
                            clearBlocks.add(p);
                        }
                    }
                }
            }
            clearIndex = 0;
            debug("需要清理 " + clearBlocks.size() + " 个方块（3x3x3空间）");
        }

        if (clearIndex < clearBlocks.size()) {
            BlockPos target = clearBlocks.get(clearIndex);
            debug("正在挖掘: " + target.toShortString() + " (" + (clearIndex + 1) + "/" + clearBlocks.size() + ")");
            if (mineBlock(target)) {
                clearIndex++;
                debug("挖掘完成，进度: " + clearIndex + "/" + clearBlocks.size());
            }
            return;
        }

        // 清理完成 → 钻石模式放工作台，残骸模式直接放潜影盒
        clearBlocks.clear();
        clearIndex = 0;
        info("3x3x3空间清理完成，准备放置方块");
        if (miningMode.get() == MiningMode.DIAMOND) {
            if (findSlot(Items.CRAFTING_TABLE) != -1) {
                info("进入放置工作台状态");
                state = MiningState.PLACING_CRAFTING_TABLE;
            } else {
                error("背包中没有工作台！");
                toggle();
            }
        } else {
            info("进入放置潜影盒状态");
            state = MiningState.PLACING_SHULKER;
        }
    }

    /** PLACING_CRAFTING_TABLE：找位置放工作台 → CRAFTING */
    private void placingCraftingTable() {
        // 7.4p1：先处理上一 tick 的放置校验
        if (handlePlacement()) return;

        if (safeSpot == null) {
            state = MiningState.FINDING_SAFE_SPOT;
            return;
        }
        // V4.57：放置前强制回洞里固定站位，到位才放（防洞沿/乱位放工作台撞头）
        if (!ensureStandingInHole()) return;
        int slot = findSlot(Items.CRAFTING_TABLE);
        if (slot == -1) {
            error("背包中没有工作台！");
            toggle();
            return;
        }
        BlockPos target = findPlacePosition(safeSpot);
        if (target == null) {
            // V4.56：放置格被占用 → 挪开一格重试；窗口耗尽才报错关闭
            if (!retryPlaceMove()) return;
            error("找不到合适的放置位置！");
            toggle();
            return;
        }
        placeRetryTicks = 0;
        placeTarget = target;
        placeBlockAt(target, slot);
        craftAttempts = 0;
        craftActionTicks = 0;
        beginPlacement(target, st -> st.isOf(Blocks.CRAFTING_TABLE), MiningState.CRAFTING);
        debug("已到位，放置工作台到: " + target.toShortString());
    }

    /** CRAFTING：打开工作台 → 钻石合成 → 放潜影盒存钻石块（对齐 misaka：CRAFTING→PLACING_SHULKER） */
    private void crafting() {
        // 打开工作台（未打开时交互；V4.58：先关残留界面 + 20 秒超时报错断开）
        if (!(mc.currentScreen instanceof CraftingScreen)) {
            closeScreenIfOpen(CraftingScreen.class);
            openContainer(placedPos);
            if (++openContainerTicks >= OPEN_CONTAINER_TIMEOUT_TICKS) {
                info("打开工作台超时，自动断开连接");
                disconnect("§c打开工作台超时，自动断开连接");
                toggle();
                return;
            }
            return;
        }
        openContainerTicks = 0;

        if (craftDiamondBlock()) {
            mc.player.closeHandledScreen();
            // 记录工作台位置（后续存盒链会覆盖 placedPos），存完盒后回来挖掉
            pendingTablePos = placedPos;
            info("合成阶段结束，先放潜影盒存储");
            state = MiningState.PLACING_SHULKER;
        }
    }

    /** PLACING_SHULKER：找存储目标盒放盒 → STORING_ITEMS；无盒 → 末影箱流程 */
    private void placingShulker() {
        // 7.4p1：先处理上一 tick 的放置校验
        if (handlePlacement()) return;

        if (safeSpot == null) {
            state = MiningState.FINDING_SAFE_SPOT;
            return;
        }
        // V4.57：放置前强制回洞里固定站位，到位才放（防洞沿/乱位放盒撞头）
        if (!ensureStandingInHole()) return;
        Item targetItem = miningMode.get() == MiningMode.DIAMOND ? Items.DIAMOND_BLOCK : Items.ANCIENT_DEBRIS;

        // V4.53 对齐 misaka x0235：放盒前先查背包满盒 → 有满盒直接去末影箱换盒（不把满盒放地上再挖）
        if (hasFullShulkerInInventory()) {
            if (!storingToEnder) {
                storingToEnder = true;
                info("背包有已装满的潜影盒，先放入末影箱换空盒");
                state = MiningState.PLACING_ENDER_CHEST;
                return;
            }
        }

        int slot = findStorageBoxSlot(targetItem);
        if (slot == -1) {
            // 背包无空潜影盒 → 末影箱取盒流程
            if (!storingToEnder) {
                storingToEnder = true;
                info("背包没有空潜影盒，从末影箱获取");
                state = MiningState.PLACING_ENDER_CHEST;
                return;
            }
            // 末影箱流程已走完仍无盒 → 断开
            disconnectFlag = true;
            disconnectMsg = "§c没有可用的空潜影盒，自动断开连接";
            toggle();
            return;
        }
        BlockPos target = findPlacePosition(safeSpot);
        if (target == null) {
            // V4.56：放置格被占用 → 挪开一格重试；窗口耗尽才报错关闭
            if (!retryPlaceMove()) return;
            error("找不到合适的放置位置！");
            toggle();
            return;
        }
        placeRetryTicks = 0;
        placeTarget = target;
        placeBlockAt(target, slot);
        storedInCurrentBox = false;
        beginPlacement(target, st -> st.getBlock() instanceof ShulkerBoxBlock, MiningState.STORING_ITEMS);
        debug("已到位，放置潜影盒到: " + target.toShortString());
        storingToEnder = false;
    }

    /** STORING_ITEMS：打开潜影盒，把背包目标物品 QUICK_MOVE 进盒；盒满 → 挖盒 */
    private void storingItems() {
        if (placedPos == null) {
            state = MiningState.MINING;
            return;
        }

        // 打开潜影盒（V4.58：先关残留界面 + 20 秒超时报错断开）
        if (!(mc.currentScreen instanceof ShulkerBoxScreen)) {
            closeScreenIfOpen(ShulkerBoxScreen.class);
            openContainer(placedPos);
            if (++openContainerTicks >= OPEN_CONTAINER_TIMEOUT_TICKS) {
                info("打开潜影盒超时，自动断开连接");
                disconnect("§c打开潜影盒超时，自动断开连接");
                toggle();
                return;
            }
            return;
        }
        openContainerTicks = 0;

        ShulkerBoxScreenHandler h = (ShulkerBoxScreenHandler) mc.player.currentScreenHandler;
        Item target = miningMode.get() == MiningMode.DIAMOND ? Items.DIAMOND_BLOCK : Items.ANCIENT_DEBRIS;

        // 盒已满 → 关界面 → 挖盒
        if (isShulkerFull(h)) {
            mc.player.closeHandledScreen();
            info("潜影盒已满，挖掉潜影盒");
            if (storedInCurrentBox) {
                miningStatsData.addBox();
                miningStatsData.noteStorage(currentMiningValue());
            }
            storedInCurrentBox = false;
            minePos = placedPos;
            placedPos = null;
            state = MiningState.MINING_SHULKER;
            return;
        }

        // 找背包目标物品并移入盒内（一次一组）
        int invSlot = findInvSlot(target);
        if (invSlot == -1) {
            // 背包没有可存储的目标物品 → 存完，挖盒
            mc.player.closeHandledScreen();
            info("背包中没有可存储的" + target.getName().getString() + "，挖掉潜影盒");
            if (storedInCurrentBox) {
                miningStatsData.addBox();
                miningStatsData.noteStorage(currentMiningValue());
            }
            storedInCurrentBox = false;
            minePos = placedPos;
            placedPos = null;
            state = MiningState.MINING_SHULKER;
            return;
        }

        // 背包槽 → 潜影盒界面屏幕槽（ShulkerBox: 主背包 27-53，热键 54-62）
        int screenSlot = invSlot < 9 ? invSlot + 54 : invSlot + 18;
        mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
        storedInCurrentBox = true;
        waitTicks(MiningState.STORING_ITEMS, 5);
    }

    /** STORING_IN_ENDER_CHEST：末影箱界面——存满盒入箱 / 取空盒 / 无可换则断开 */
    private void storingInEnderChest() {
        if (placedPos == null) {
            storingToEnder = false;
            state = MiningState.MINING;
            return;
        }

        // 打开末影箱（V4.58：先关残留界面 + 20 秒超时报错断开）
        if (!(mc.currentScreen instanceof net.minecraft.client.gui.screen.ingame.GenericContainerScreen)) {
            closeScreenIfOpen(net.minecraft.client.gui.screen.ingame.GenericContainerScreen.class);
            openContainer(placedPos);
            if (++openContainerTicks >= OPEN_CONTAINER_TIMEOUT_TICKS) {
                info("打开末影箱超时，自动断开连接");
                disconnect("§c打开末影箱超时，自动断开连接");
                toggle();
                return;
            }
            return;
        }
        openContainerTicks = 0;

        GenericContainerScreenHandler h = (GenericContainerScreenHandler) mc.player.currentScreenHandler;
        Item target = miningMode.get() == MiningMode.DIAMOND ? Items.DIAMOND_BLOCK : Items.ANCIENT_DEBRIS;

        // A. 背包有"装满目标物品的潜影盒" → 放入末影箱空槽
        int fullBoxSlot = findFullTargetBoxSlot(target);
        if (fullBoxSlot != -1) {
            int emptyEcSlot = findEmptyContainerSlot(h, 0, 26);
            if (emptyEcSlot != -1) {
                // 背包槽 → 末影箱界面屏幕槽（主背包 27-53，热键 54-62）
                int screenSlot = fullBoxSlot < 9 ? fullBoxSlot + 54 : fullBoxSlot + 18;
                mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
                mc.interactionManager.clickSlot(h.syncId, emptyEcSlot, 0, SlotActionType.PICKUP, mc.player);
                debug("已将装满" + target.getName().getString() + "的潜影盒放入末影箱槽位 " + emptyEcSlot);
                waitTicks(MiningState.STORING_IN_ENDER_CHEST, 4);
                return;
            }
            // 末影箱满：找末影箱中的空潜影盒交换
            int emptyBoxInEc = findEmptyShulkerInContainer(h);
            if (emptyBoxInEc != -1) {
                int screenSlot = fullBoxSlot < 9 ? fullBoxSlot + 54 : fullBoxSlot + 18;
                mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
                mc.interactionManager.clickSlot(h.syncId, emptyBoxInEc, 0, SlotActionType.PICKUP, mc.player);
                debug("末影箱已满，与槽位 " + emptyBoxInEc + " 的空潜影盒交换");
                waitTicks(MiningState.STORING_IN_ENDER_CHEST, 4);
                return;
            }
            // 末影箱满且无可交换 → 断开
            disconnectFlag = true;
            disconnectMsg = "§c末影箱已满且没有可交换的潜影盒，自动断开连接";
            toggle();
            return;
        }

        // B. 取出末影箱中"可继续使用"的潜影盒（空盒 / 含目标物的未满盒）
        //    V4.53 对齐 misaka x0230：背包有空槽 → QUICK_MOVE；背包满 → 用背包目标物交换（x0005 语义）
        int boxSlot = findTakableShulkerInContainer(h, target);
        if (boxSlot != -1) {
            if (hasEmptyInventorySlot()) {
                mc.interactionManager.clickSlot(h.syncId, boxSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
                debug("已从末影箱取出潜影盒，继续放置");
            } else if (!takeShulkerWithTrade(h, boxSlot, target)) {
                disconnectFlag = true;
                disconnectMsg = "§c背包已满且没有可交换的" + target.getName().getString() + "，自动断开连接";
                toggle();
                return;
            }
            // V4.40：取盒完成 → 关界面 → 挖掉末影箱回收（对齐 misaka 顺序：取盒后接 MINING_ENDER_CHEST）。
            // 下一轮 PLACING_SHULKER 放盒时用刚取到的盒（中间隔了挖/拾取末影箱，服务端回包已同步）。
            mc.player.closeHandledScreen();
            storingToEnder = false;
            state = MiningState.MINING_ENDER_CHEST;
            return;
        }

        // C. 末影箱里也没有可用的潜影盒 → 断开
        disconnectFlag = true;
        disconnectMsg = "§c末影箱中没有可用的潜影盒，自动断开连接";
        toggle();
    }

    /** MINING_SHULKER：挖掉放置的潜影盒 → 拾取 */
    private void miningShulker() {
        if (minePos == null) {
            state = MiningState.MINING;
            return;
        }
        if (mineBlock(minePos)) {
            info("潜影盒已挖掉，准备拾取");
            minePos = null;
            // 钻石模式：存完盒后还需挖掉工作台（对齐 misaka：MINING_SHULKER→MINING_CRAFTING_TABLE）
            if (miningMode.get() == MiningMode.DIAMOND && pendingTablePos != null) {
                pendingMiningTable = true;
            }
            startPickup(PickupTarget.SHULKER_BOX);
            state = MiningState.PICKING_UP_ITEM;
        }
    }

    /** MINING_CRAFTING_TABLE：挖掉工作台 → 拾取 */
    private void miningCraftingTable() {
        if (placedPos == null) {
            state = MiningState.MINING;
            return;
        }
        if (mineBlock(placedPos)) {
            info("工作台已挖掉，准备拾取");
            placedPos = null;
            startPickup(PickupTarget.CRAFTING_TABLE);
            state = MiningState.PICKING_UP_ITEM;
        }
    }

    /** MINING_ENDER_CHEST：挖掉末影箱 → 拾取 */
    private void miningEnderChest() {
        if (placedPos == null) {
            storingToEnder = false;
            state = MiningState.MINING;
            return;
        }
        if (mineBlockWithSilkTouch(placedPos)) {
            info("末影箱已挖掉，准备拾取");
            placedPos = null;
            // V4.47 bug1：对齐 misaka x0180 语义——末影箱链挖完同样挂"待挖工作台"标志，
            // 拾取完成/超时后都先挖工作台，不再遗忘（原逻辑只有挖潜影盒时挂标志）
            if (miningMode.get() == MiningMode.DIAMOND && pendingTablePos != null) {
                pendingMiningTable = true;
            }
            startPickup(PickupTarget.ENDER_CHEST);
            state = MiningState.PICKING_UP_ITEM;
        }
    }

    /** PLACING_ENDER_CHEST：找位置放末影箱 → STORING_IN_ENDER_CHEST */
    private void placingEnderChest() {
        // 7.4p1：先处理上一 tick 的放置校验
        if (handlePlacement()) return;

        if (safeSpot == null) {
            storingToEnder = false;
            state = MiningState.FINDING_SAFE_SPOT;
            return;
        }
        // V4.57：放置前强制回洞里固定站位，到位才放（防"拾取后原地放末影箱撞头回弹"）
        if (!ensureStandingInHole()) return;
        int slot = findSlot(Items.ENDER_CHEST);
        if (slot == -1) {
            error("背包中没有末影箱！");
            toggle();
            return;
        }
        BlockPos target = findPlacePosition(safeSpot);
        if (target == null) {
            // V4.56：放置格被占用 → 挪开一格重试；窗口耗尽才报错关闭
            if (!retryPlaceMove()) return;
            error("找不到合适的放置位置！");
            toggle();
            return;
        }
        placeRetryTicks = 0;
        placeTarget = target;
        placeBlockAt(target, slot);
        beginPlacement(target, st -> st.isOf(Blocks.ENDER_CHEST), MiningState.STORING_IN_ENDER_CHEST);
        debug("已到位，放置末影箱到: " + target.toShortString());
    }

    /** 进入拾取：记录目标类型、设 200 tick 超时倒计时、记录背包目标物品基数（计数+1即拾取完成，对齐 misaka x0016） */
    private void startPickup(PickupTarget target) {
        pickupTargetType = target;
        pickupTimeoutTicks = PickupTimeoutLogic.MAX_TIMEOUT_TICKS;
        pickupPathTicks = 0;
        pickupBaseCount = countTargetInInventory(target);
    }

    /** 背包中目标物品总数量（含堆栈合并后的数量） */
    private int countTargetInInventory(PickupTarget target) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (pickupItemMatches(s.getItem(), target)) count += s.getCount();
        }
        return count;
    }

    /** 物品是否匹配拾取目标 */
    private boolean pickupItemMatches(Item item, PickupTarget target) {
        return switch (target) {
            case SHULKER_BOX -> isShulkerBoxItem(item);
            case CRAFTING_TABLE -> item == Items.CRAFTING_TABLE;
            case ENDER_CHEST -> item == Items.ENDER_CHEST;
        };
    }

    /** PICKING_UP_ITEM：寻路拾取目标掉落物（200 tick 固定倒计时超时，对齐 misaka x0016；潜影盒超时断开，其余回挖矿重试） */
    private void pickingUpItem() {
        if (pickupTargetType == null) {
            state = MiningState.MINING;
            return;
        }

        // ① 完成判定：背包目标物品计数 > 进入拾取时基数（misaka 语义，不受掉落物实体干扰）
        if (countTargetInInventory(pickupTargetType) > pickupBaseCount) {
            PickupTarget done = pickupTargetType; // 记录刚拾取的类型（completePickup 内会清空）
            completePickup(done);
            return;
        }

        // ② V4.50 bug修复：改用 Baritone pickup 持续拾取（对齐挖沙 AutoMineSand 成功经验）。
        //    原 moveTo(GoalGetToBlock) 只走到目标相邻格就停 → 玩家踩不到掉落物 → 拾取卡死"只发一次寻路"。
        //    pickup 无距离限制（不受 findPickupDrop 10 格限制），捡完自动结束；重复调用 Baritone 内部复用不刷网络。
        PathManagers.get().pickupItems(stack -> pickupItemMatches(stack.getItem(), pickupTargetType));

        // ③ V4.54 对齐 misaka x0016：进入拾取即 200 tick 固定倒计时，每 tick 递减（不看掉落物是否可见）
        pickupTimeoutTicks--;
        boolean wasShulker = pickupTargetType == PickupTarget.SHULKER_BOX;
        switch (PickupTimeoutLogic.decide(wasShulker, pickupTimeoutTicks)) {
            case WAIT -> {
                return;
            }
            case RETRY -> {
                // V4.47 bug2a：对齐 misaka——拾取超时后，钻石模式还有待挖工作台 → 先挖工作台再回挖矿；
                // 原逻辑直接清空 pendingTablePos 导致工作台被永久遗忘
                info("拾取超时，重新开始挖掘");
                PathManagers.get().stop();
                pickupTargetType = null;
                if (miningMode.get() == MiningMode.DIAMOND && pendingTablePos != null) {
                    placedPos = pendingTablePos;
                    pendingTablePos = null;
                    pendingMiningTable = false;
                    info("拾取超时，先挖掉工作台");
                    state = MiningState.MINING_CRAFTING_TABLE;
                } else {
                    pendingMiningTable = false;
                    pendingTablePos = null;
                    state = MiningState.MINING;
                }
                return;
            }
            case DISCONNECT -> {
                // ④ 潜影盒是核心资产：超时直接断开连接防丢（misaka 语义）
                info("拾取潜影盒超时，自动断开连接");
                PathManagers.get().stop();
                pickupTargetType = null;
                pendingMiningTable = false;
                pendingTablePos = null;
                disconnect("§c拾取潜影盒超时，自动断开连接");
                return;
            }
        }
    }

    /** 拾取完成公共收尾：V4.49 对齐 misaka case 0/1/2——满盒先换空盒（工作台延后），末影箱换完再挖工作台 */
    private void completePickup(PickupTarget done) {
        PathManagers.get().stop();
        info("拾取完成");
        pickupTargetType = null;
        pickupPathTicks = 0;
        pickupBaseCount = 0;

        // 决策表（对齐 misaka x0275）：拾取类型 → 满盒/待挖工作台 → 下一步
        switch (PickupNextLogic.decide(PickupNextLogic.PickupKind.valueOf(done.name()),
            hasFullShulkerInInventory(), pendingMiningTable)) {
            case PLACE_ENDER_CHEST -> {
                // 拾取完潜影盒、背包仍有满盒 → 立即放末影箱换空盒（工作台留到换盒链完成后）
                // 注意：不清 pendingTablePos/pendingMiningTable，换完盒后继续挖工作台
                info("背包有满盒，先放置末影箱换空盒");
                state = MiningState.PLACING_ENDER_CHEST;
            }
            case MINE_CRAFTING_TABLE -> {
                // 末影箱换盒链完成 / 无满盒 → 接着挖工作台（对齐 misaka x0180 语义）
                pendingMiningTable = false;
                placedPos = pendingTablePos;
                pendingTablePos = null;
                info("拾取完成，挖掉工作台");
                state = MiningState.MINING_CRAFTING_TABLE;
            }
            case MINING -> {
                pendingMiningTable = false;
                pendingTablePos = null;
                state = MiningState.MINING;
            }
        }
    }

    /** WAITING：倒计时后回上一状态 */
    private void waiting() {
        if (stateWaitTicks > 0) {
            stateWaitTicks--;
            return;
        }
        state = previousState;
    }

    /** rotate 等待状态：FO 用 InteractionUtils 同步旋转+交互，直接转上一状态（保持枚举对齐 misaka） */
    private void rotateWaitFallthrough() {
        state = previousState != MiningState.IDLE ? previousState : MiningState.MINING;
    }

    /** ESCAPING_DEEP_DARK：深暗质心反向 128 格逃离（V4.54 对齐 misaka x0005/x0076/x0273） */
    private void escapingDeepDark() {
        // 7.4p1：30 秒未逃出去 → 重算方向；连续 3 次失败 → 报错关模块，不永远卡在逃离态
        if (escapeStartTick == 0) escapeStartTick = tickCount;
        if (tickCount - escapeStartTick > 600) {
            escapeRetryCount++;
            if (escapeRetryCount >= 3) {
                error("逃离深暗之域失败3次，请手动离开深暗之域");
                toggle();
                return;
            }
            info("逃离超时，重新计算逃离方向");
            escapeTarget = null;
            escapeStartTick = tickCount;
        }

        if (escapeTarget == null) {
            escapeTarget = computeEscapeTargetPos();
            if (escapeTarget == null) {
                error("无法计算逃离方向，请手动离开深暗之域");
                state = MiningState.MINING;
                return;
            }
            PathManagers.get().moveTo(escapeTarget, false);
            info("正在逃离深暗之域: " + escapeTarget.toShortString());
            return;
        }

        // 已到达安全点（非深暗 biome 且距离 < 100 格，对齐 misaka x0273）→ 继续挖掘
        if (!isDeepDark(mc.player.getBlockPos()) && mc.player.getBlockPos().getSquaredDistance(escapeTarget) < 100) {
            PathManagers.get().stop();
            info("已逃离深暗之域，继续挖掘");
            escapeTarget = null;
            escapeStartTick = 0;
            escapeRetryCount = 0;
            state = MiningState.MINING;
        }
    }

    /** 逃离目标计算（V4.54 对齐 misaka x0005()）：周围 ±64 格、步长 16 采样深暗点质心，方向 = 玩家 − 质心，归一化 ×128 */
    private BlockPos computeEscapeTargetPos() {
        BlockPos p = mc.player.getBlockPos();
        int[] deepX = new int[81];
        int[] deepZ = new int[81];
        int count = 0;
        for (int ox = -64; ox <= 64; ox += 16) {
            for (int oz = -64; oz <= 64; oz += 16) {
                if (isDeepDark(p.add(ox, 0, oz))) {
                    deepX[count] = p.getX() + ox;
                    deepZ[count] = p.getZ() + oz;
                    count++;
                }
            }
        }
        int[] target = computeEscapeTarget(p.getX(), p.getY(), p.getZ(), deepX, deepZ, count);
        if (target == null) return null;
        return new BlockPos(target[0], target[1], target[2]);
    }

    /** 深暗逃离目标计算（纯逻辑，可单测；V4.54 对齐 misaka x0005()）：
     *  深暗采样点质心 → 反向方向（玩家−质心）归一化 ×128，Y = max(玩家Y, 0)；
     *  无深暗点 → null；方向长度 < 1 → 兜底 (1, 0)。返回 {x, y, z}。 */
    public static int[] computeEscapeTarget(int playerX, int playerY, int playerZ, int[] deepX, int[] deepZ, int count) {
        if (count <= 0) return null;
        long sumX = 0, sumZ = 0;
        for (int i = 0; i < count; i++) {
            sumX += deepX[i];
            sumZ += deepZ[i];
        }
        int avgX = (int) (sumX / count);
        int avgZ = (int) (sumZ / count);
        int dx = playerX - avgX;
        int dz = playerZ - avgZ;
        double dist = Math.sqrt((double) dx * dx + (double) dz * dz);
        if (dist < 1.0) {
            dx = 1;
            dz = 0;
            dist = 1.0;
        }
        int tx = playerX + (int) ((double) dx / dist * 128.0);
        int tz = playerZ + (int) ((double) dz / dist * 128.0);
        int ty = Math.max(playerY, 0);
        return new int[]{tx, ty, tz};
    }

    // ================= 挖掘 / 放置 / 打开 =================

    /** 启动 Baritone 挖掘（按模式；V4.60 残骸模式接入 Y 范围限制，V4.61 切钻石恢复不限制） */
    private void startMining() {
        switch (miningMode.get()) {
            case DIAMOND -> {
                applyYRange(6, 256, "钻石挖掘"); // 消除 maxY 残留，钻石不限制（minY=6 防挖穿基岩，与 misaka 一致）
                PathManagers.get().mine(Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE);
            }
            case ANCIENT_DEBRIS -> {
                int[] range = debrisYRange(debrisYRange.get());
                applyYRange(range[0], range[1], "残骸挖掘");
                PathManagers.get().mine(Blocks.ANCIENT_DEBRIS);
            }
        }
    }

    /** V4.61：应用 Baritone Y 范围，范围变化才弹中文通知（修镐石英 10~117 / 残骸 8~22 / 钻石 6~256） */
    private void applyYRange(int minY, int maxY, String label) {
        PathManagers.get().setMiningYRange(minY, maxY);
        if (isYRangeChanged(appliedYRange, minY, maxY)) {
            appliedYRange = minY + "~" + maxY;
            info("Y范围已切换：" + label + "（" + minY + "~" + maxY + "）");
        }
    }

    /** V4.61 范围变化判定（纯逻辑可测）：appliedKey 与目标范围不同 → 需要弹通知 */
    public static boolean isYRangeChanged(String appliedKey, int minY, int maxY) {
        return !(minY + "~" + maxY).equals(appliedKey);
    }

    /** V4.60 残骸 Y 范围（纯逻辑可测）：限制开 → [8,22]（残骸生成区间）；关 → [6,256]（仅防挖穿基岩） */
    public static int[] debrisYRange(boolean limited) {
        return limited ? new int[]{8, 22} : new int[]{6, 256};
    }

    /**
     * 手动挖一个方块（移植 misaka x0044）：距离 > 5 格先寻路；
     * 在范围内自动换最佳工具并发包挖掘，方块变空气即完成。
     */
    private boolean mineBlock(BlockPos pos) {
        return mineBlockWithTool(pos, findBestToolSlot(pos));
    }

    /** 挖末影箱专用：优先精准采集镐（回收末影箱本体），没有则回退普通挖（消耗式） */
    private boolean mineBlockWithSilkTouch(BlockPos pos) {
        boolean hasSilk = findSilkTouchPickaxeSlot() != -1;
        ToolStrategy s = pickaxeStrategy(false, true, hasSilk);
        int toolSlot = (s == ToolStrategy.SILK_TOUCH) ? findSilkTouchPickaxeSlot() : findBestToolSlot(pos);
        return mineBlockWithTool(pos, toolSlot);
    }

    /** 挖掘共用流程：工具切换（-1 表示保持当前槽）→ 朝向 → 发包挖掘 */
    private boolean mineBlockWithTool(BlockPos pos, int toolSlot) {
        if (mc.world.getBlockState(pos).isAir()) return true;
        if (mc.world.getBlockState(pos).getHardness(mc.world, pos) < 0) {
            debug("方块不可挖掘: " + pos.toShortString());
            return true;
        }

        // 距离 > 5 格 → 寻路（每 tick 只发起一次）
        if (mc.player.getBlockPos().getSquaredDistance(pos) > 25.0) {
            if (minePos == null || !minePos.equals(pos)) {
                minePos = pos;
                PathManagers.get().moveTo(pos, false);
                debug("距离方块太远，开始寻路: " + pos.toShortString());
            }
            return false;
        }

        // 切换工具
        if (toolSlot != -1 && toolSlot != mc.player.getInventory().getSelectedSlot()) {
            if (toolSlot > 8) {
                InvUtils.move().from(toolSlot).toHotbar(mc.player.getInventory().getSelectedSlot());
            } else {
                InvUtils.swap(toolSlot, false);
                mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket(toolSlot));
            }
        }

        // 朝向 + 发包挖掘
        int faceIdx = FacingLogic.bestFaceIndex(
            mc.player.getEyePos().x, mc.player.getEyePos().y, mc.player.getEyePos().z,
            pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        Direction face = Direction.values()[faceIdx];
        mc.player.swingHand(Hand.MAIN_HAND);
        mc.interactionManager.updateBlockBreakingProgress(pos, face);

        return mc.world.getBlockState(pos).isAir();
    }

    /** 开始一次放置校验：等 10 tick 后确认世界里的方块是不是预期方块 */
    private void beginPlacement(BlockPos target, Predicate<BlockState> expected, MiningState nextState) {
        placedPos = target;
        placeExpected = expected;
        placeNextState = nextState;
        placeVerifyTicks = 10;
    }

    /**
     * 放置校验。
     * @return true 表示本 tick 已处理（等待中或已成功/已关闭），调用方直接 return；
     *         false 表示校验失败但还可以换位置重试，调用方继续往下找新位置。
     */
    private boolean handlePlacement() {
        if (placeVerifyTicks <= 0) return false;
        if (--placeVerifyTicks > 0) return true;

        BlockState actual = placedPos == null ? null : mc.world.getBlockState(placedPos);
        if (actual != null && placeExpected != null && placeExpected.test(actual)) {
            placeVerifyTicks = 0;
            placeFailCount = 0;
            lastPlaceFailPos = null;
            MiningState next = placeNextState;
            placeExpected = null;
            placeNextState = null;
            waitTicks(next, 10);
            return true;
        }

        // 没放上：记下这个格，换位置重试；连续 3 次失败直接关模块
        BlockPos failed = placedPos;
        placeVerifyTicks = 0;
        placeExpected = null;
        placeNextState = null;
        placedPos = null;
        lastPlaceFailPos = failed;
        placeFailCount++;
        if (placeFailCount >= 3) {
            error("放置方块连续失败3次，关闭模块");
            toggle();
            return true;
        }
        info("方块没有放下，换位置重试");
        return false;
    }

    /** 放置方块到 target（地面放置：点下方方块 UP 面）；放置旋转开关控制是否转头 */
    private void placeBlockAt(BlockPos target, int invSlot) {
        // 交换到快捷栏
        if (invSlot > 8) {
            InvUtils.move().from(invSlot).toHotbar(mc.player.getInventory().getSelectedSlot());
        } else {
            InvUtils.swap(invSlot, false);
            mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket(invSlot));
        }

        BlockPos below = target.down();
        if (placeRotate.get()) {
            InteractionUtils.interactBlockSafely(below, Direction.UP);
        } else {
            if (mc.player == null || mc.world == null) return;
            net.minecraft.util.hit.BlockHitResult hit = new net.minecraft.util.hit.BlockHitResult(
                new net.minecraft.util.math.Vec3d(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5),
                Direction.UP, below, false);
            mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hit);
        }
    }

    /** 打开容器（潜影盒/工作台/末影箱）：六面检测选面，转头交互 */
    /** V4.58：界面守卫——当前界面非目标容器且非空 → 强制关闭（客户端同步清 currentScreen），
     *  防容器残留导致 openContainer 静默 return 卡死（如工作台界面没关干净就进存储链） */
    private void closeScreenIfOpen(Class<?> target) {
        if (mc.currentScreen != null && !target.isInstance(mc.currentScreen)) {
            mc.player.closeHandledScreen();
        }
    }

    /** V4.58：打开容器超时判定（20 秒 = 400 tick），超时报错断开连接，绝不无限卡 */
    public static final int OPEN_CONTAINER_TIMEOUT_TICKS = 20 * 20;

    public static boolean isOpenContainerTimeout(int waitedTicks) {
        return waitedTicks >= OPEN_CONTAINER_TIMEOUT_TICKS;
    }

    private void openContainer(BlockPos pos) {
        if (pos == null || mc.currentScreen != null) return;
        if (mc.player.getBlockPos().getSquaredDistance(pos) > 9.0) {
            PathManagers.get().moveTo(pos, false);
            return;
        }
        // 7.4p1：两次右键至少隔 4 tick，避免高延迟下每 tick 发包把界面开了又关
        if (tickCount - lastOpenTick < 4) return;
        lastOpenTick = tickCount;
        int faceIdx = FacingLogic.bestFaceIndex(
            mc.player.getEyePos().x, mc.player.getEyePos().y, mc.player.getEyePos().z,
            pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        Direction face = Direction.values()[faceIdx];
        InteractionUtils.interactBlockSafely(pos, face);
    }

    // ================= 钻石合成（CraftingScreenHandler） =================

    /**
     * 钻石合成（7.4p1 走配方书）：
     * 输出槽有钻石块 → 取出（5 tick 等待）→ 继续下一轮；
     * 钻石 ≥ 9 → 请求服务端按配方书铺料 → 等结果；不到 9 个则结束本轮。
     */
    private boolean craftDiamondBlock() {
        if (craftActionTicks > 0) {
            craftActionTicks--;
            return false;
        }
        if (!(mc.currentScreen instanceof CraftingScreen)) return false;

        CraftingScreenHandler h = (CraftingScreenHandler) mc.player.currentScreenHandler;
        ItemStack out = h.getSlot(0).getStack();

        // 输出槽有钻石块 → 取出到背包，等 5 tick 后继续下一轮
        if (!out.isEmpty() && out.getItem() == Items.DIAMOND_BLOCK) {
            if (!canAcceptCrafted()) {
                int dropDiamondSlot = findLargestDiamondSlot(h);
                if (dropDiamondSlot != -1) {
                    int dropped = h.getSlot(dropDiamondSlot).getStack().getCount();
                    mc.interactionManager.clickSlot(h.syncId, dropDiamondSlot, 0, SlotActionType.PICKUP, mc.player);
                    mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.PICKUP, mc.player);
                    miningStatsData.noteDrop(dropped);
                    craftActionTicks = 5;
                    info("背包已满，丢弃一组钻石腾出空间");
                    return false;
                }
                info("背包已满且没有钻石可丢，先存储现有物品");
                tookOutBlock = false;
                return true;
            }
            mc.interactionManager.clickSlot(h.syncId, 0, 0, SlotActionType.QUICK_MOVE, mc.player);
            tookOutBlock = true;
            craftAttempts = 0;
            craftActionTicks = 5;
            debug("取出钻石块");
            return false;
        }

        // 上一块取出后的等待结束，继续看还能不能合下一块
        if (tookOutBlock && out.isEmpty()) {
            miningStatsData.addBlock();
            tookOutBlock = false;
            return false;
        }

        // 钻石不足 9 个 → 本轮合成结束，关台去存储
        if (diamondCount(h) < 9) {
            debug("钻石不足9个，无法继续合成，先存储现有钻石块");
            tookOutBlock = false;
            return true;
        }

        // 走配方书：服务端按配方把材料铺进合成格
        RecipeDisplayEntry recipe = AutoMiningCrafting.findRecipe(Items.DIAMOND_BLOCK);
        if (recipe == null) {
            // 7.4p2：配方书里没有钻石块 → 提示用户手动合一次解锁，并关闭模块；
            // 解锁后重新打开模块即可走配方书自动合成。
            tookOutBlock = false;
            toggle();
            info("您当前未解锁钻石块配方书，请手动合成一次钻石块以便解锁配方书才能自动合成。");
            return false;
        }
        if (++craftAttempts > 5) {
            info("合成连续5次没有结果，先存储现有物品");
            craftAttempts = 0;
            tookOutBlock = false;
            return true;
        }
        AutoMiningCrafting.placeRecipe(h, recipe, true);
        craftActionTicks = Math.max(5, craftWaitDelay.get());
        debug("配方书铺料，等待合成结果...");
        return false;
    }

    /** 背包能否接住一块钻石块：有空位，或已有未满的钻石块堆 */
    private boolean canAcceptCrafted() {
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (s.isEmpty()) return true;
            if (s.getItem() == Items.DIAMOND_BLOCK && s.getCount() < s.getMaxCount()) return true;
        }
        return false;
    }

    private boolean tookOutBlock = false;

    /** 统计钻石数量（背包 + 合成格） */
    private int diamondCount(CraftingScreenHandler h) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (s.getItem() == Items.DIAMOND) count += s.getCount();
        }
        for (int i = 1; i <= 9; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (s.getItem() == Items.DIAMOND) count += s.getCount();
        }
        return count;
    }

    /** 找背包中钻石数量最多的槽位 → 返回合成台界面屏幕槽（换算见 CraftingSlotMath，对齐 misaka x0005） */
    private int findLargestDiamondSlot(CraftingScreenHandler h) {
        int best = -1;
        int bestCount = 0;
        boolean inGrid = false;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (s.getItem() == Items.DIAMOND && s.getCount() > bestCount) {
                bestCount = s.getCount();
                best = i;
                inGrid = false;
            }
        }
        // 配方书铺料后钻石可能全在合成格（1-9），也要能从这里丢，避免背包满时产物取不出来
        for (int i = 1; i <= 9; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (s.getItem() == Items.DIAMOND && s.getCount() > bestCount) {
                bestCount = s.getCount();
                best = i;
                inGrid = true;
            }
        }
        if (best == -1) return -1;
        return inGrid ? best : CraftingSlotMath.inventoryIndexToCraftingScreenSlot(best);
    }

    // ================= 石英合成（PlayerScreenHandler 静默 2x2） =================

    /**
     * 石英合成（移植 misaka x0247）：随身 2x2 合成格 4 石英 → 1 石英块；
     * 输出槽的石英块主动丢弃（白名单不含石英块，防占背包）。
     */
    private void craftQuartzBlock() {
        PlayerScreenHandler h = mc.player.playerScreenHandler;

        // 输出槽有石英块 → 丢弃
        ItemStack out = h.getSlot(0).getStack();
        if (!out.isEmpty() && out.getItem() == Items.QUARTZ_BLOCK) {
            mc.interactionManager.clickSlot(h.syncId, 0, 0, SlotActionType.PICKUP, mc.player);
            mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.PICKUP, mc.player);
            returnCursorStackPlayer(h);
            info("丢弃石英块");
            return;
        }

        // 石英总量 < 4 → 等挖更多
        if (countQuartz(h) < 4) return;

        // 合成格（1-4）石英数 0< n <4 → 清空合成格
        int gridQuartz = 0;
        for (int i = 1; i <= 4; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (s.getItem() == Items.QUARTZ) gridQuartz += s.getCount();
        }
        if (gridQuartz > 0 && gridQuartz < 4) {
            debug("合成栏石英不足4个，清空合成栏");
            for (int i = 1; i <= 4; i++) {
                if (!h.getSlot(i).getStack().isEmpty()) {
                    mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.QUICK_MOVE, mc.player);
                    return;
                }
            }
            return;
        }
        if (gridQuartz >= 4) return; // 等合成结果

        // 找背包（主背包 9-35 屏幕槽，热键 36-44 屏幕槽）中的石英
        int quartzSlot = findQuartzScreenSlot(h);
        if (quartzSlot == -1) return;

        // 拖拽 4 石英入合成格 1-4
        mc.interactionManager.clickSlot(h.syncId, quartzSlot, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.QUICK_CRAFT, mc.player);
        for (int i = 1; i <= 4; i++) {
            mc.interactionManager.clickSlot(h.syncId, i, 1, SlotActionType.QUICK_CRAFT, mc.player);
        }
        mc.interactionManager.clickSlot(h.syncId, -999, 2, SlotActionType.QUICK_CRAFT, mc.player);
        if (!h.getCursorStack().isEmpty()) {
            mc.interactionManager.clickSlot(h.syncId, quartzSlot, 0, SlotActionType.PICKUP, mc.player);
        }
        returnCursorStackPlayer(h);
        debug("放入石英到合成栏");
    }

    /** 统计石英数量（背包 + 合成格） */
    private int countQuartz(PlayerScreenHandler h) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (s.getItem() == Items.QUARTZ) count += s.getCount();
        }
        for (int i = 1; i <= 4; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (s.getItem() == Items.QUARTZ) count += s.getCount();
        }
        return count;
    }

    /** PlayerScreenHandler 布局找石英屏幕槽：主背包 9-35、热键 36-44 */
    private int findQuartzScreenSlot(PlayerScreenHandler h) {
        for (int i = 9; i <= 35; i++) {
            if (h.getSlot(i).getStack().getItem() == Items.QUARTZ) return i;
        }
        for (int i = 36; i <= 44; i++) {
            if (h.getSlot(i).getStack().getItem() == Items.QUARTZ) return i;
        }
        return -1;
    }

    /** 光标剩余放回（PlayerScreenHandler 布局：主背包屏幕 9-35，热键 36-44） */
    private void returnCursorStackPlayer(PlayerScreenHandler h) {
        if (h.getCursorStack().isEmpty()) return;
        for (int i = 9; i <= 35; i++) {
            if (h.getSlot(i).getStack().isEmpty()) {
                mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.PICKUP, mc.player);
                return;
            }
        }
        for (int i = 36; i <= 44; i++) {
            if (h.getSlot(i).getStack().isEmpty()) {
                mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.PICKUP, mc.player);
                return;
            }
        }
        mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.PICKUP, mc.player);
    }

    // ================= 背包 / 容器判定 =================

    /** 背包满：主背包 9-35 全非空（纯逻辑，可单测） */
    public static boolean isInventoryFull(int[] mainInventoryCounts) {
        for (int i = 9; i < 36; i++) {
            if (mainInventoryCounts[i] <= 0) return false;
        }
        return true;
    }

    private boolean isInventoryFull() {
        int[] counts = new int[36];
        for (int i = 0; i < 36; i++) {
            counts[i] = mc.player.getInventory().getStack(i).getCount();
        }
        return isInventoryFull(counts);
    }

    /** 时运等级（1.21.11：Enchantments.FORTUNE 是 RegistryKey，需经注册表取 RegistryEntry） */
    private int getFortuneLevel(ItemStack stack) {
        if (mc.world == null) return 0;
        var reg = mc.world.getRegistryManager().getOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT);
        var entry = reg.getEntry(reg.get(Enchantments.FORTUNE));
        return EnchantmentHelper.getLevel(entry, stack);
    }

    /** 找时运镐（fortune > 0 的镐子）背包槽 */
    private int findFortunePickaxeSlot() {
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (isPickaxe(s.getItem()) && getFortuneLevel(s) > 0) {
                return i;
            }
        }
        return -1;
    }

    /** 找低耐久的时运镐（只修时运镐，避免修到精准/备用镐） */
    private int findLowDurabilityPickaxe() {
        int slot = findFortunePickaxeSlot();
        if (slot == -1) return -1;
        ItemStack s = mc.player.getInventory().getStack(slot);
        return isPickaxeDurabilityLow(s.getMaxDamage(), s.getDamage(), pickaxeThreshold.get()) ? slot : -1;
    }

    /** 镐子是否已完全修复（V4.54 对齐 misaka x0038：修到 damage==0 满耐久才算修好） */
    private boolean isPickaxeRepaired() {
        if (repairPickaxeSlot == -1 || repairPickaxeSlot >= mc.player.getInventory().size()) return false;
        ItemStack s = mc.player.getInventory().getStack(repairPickaxeSlot);
        if (s.isEmpty() || !isPickaxe(s.getItem())) return false;
        return s.getDamage() == 0;
    }

    /** 镐子判定（纯逻辑，可单测） */
    public static boolean isPickaxe(Item item) {
        return item == Items.DIAMOND_PICKAXE || item == Items.NETHERITE_PICKAXE
            || item == Items.IRON_PICKAXE || item == Items.STONE_PICKAXE
            || item == Items.WOODEN_PICKAXE || item == Items.GOLDEN_PICKAXE;
    }

    /** 镐子剩余耐久低于阈值（纯逻辑，可单测） */
    public static boolean isPickaxeDurabilityLow(int maxDamage, int damage, int threshold) {
        return maxDamage - damage < threshold;
    }

    /** 背包槽 → CraftingScreenHandler 屏幕槽（主背包 10-36，热键 37-45） */
    public static int invSlotToCraftingScreen(int invSlot) {
        return invSlot < 9 ? invSlot + 37 : invSlot + 1;
    }

    /** 背包槽 → ShulkerBox/GenericContainer 屏幕槽（主背包 27-53，热键 54-62） */
    public static int invSlotToContainerScreen(int invSlot) {
        return invSlot < 9 ? invSlot + 54 : invSlot + 18;
    }

    /** 钻石合成条件：钻石 >= 9（纯逻辑，可单测） */
    public static boolean canCraftDiamondBlock(int diamondCount) {
        return diamondCount >= 9;
    }

    /** 石英合成条件：石英 >= 4（纯逻辑，可单测） */
    public static boolean canCraftQuartzBlock(int quartzCount) {
        return quartzCount >= 4;
    }

    /** 找空潜影盒背包槽（含 CONTAINER 组件且 0 物品，或组件为 null） */
    private int findEmptyShulkerSlot() {
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (isShulkerBoxItem(s.getItem()) && isShulkerEmpty(s)) return i;
        }
        return -1;
    }

    /** 选存储目标盒（V4.52 对齐 misaka x0014）：优先"盒内全为目标物 + 目标物最多"的盒子，
     *  其次第一个全空盒；都没有 → -1（调用方走末影箱流程）。
     *  修复：背包里含目标物的未满盒被无视（FO 旧逻辑只认空盒），导致不存盒/误走末影箱取盒失败。 */
    private int findStorageBoxSlot(Item target) {
        int size = mc.player.getInventory().size();
        int[] targetCounts = new int[size];
        boolean[] isEmpty = new boolean[size];
        boolean[] isAllTarget = new boolean[size];
        for (int i = 0; i < size; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (!isShulkerBoxItem(s.getItem())) continue;   // 非潜影盒槽不参与
            ContainerComponent c = s.get(DataComponentTypes.CONTAINER);
            if (c == null) {
                isEmpty[i] = true;
                continue;
            }
            boolean allTarget = true;
            int count = 0;
            for (ItemStack inner : c.iterateNonEmpty()) {
                if (inner.getItem() == target) {
                    count += inner.getCount();
                } else {
                    allTarget = false;
                }
            }
            isAllTarget[i] = allTarget;
            targetCounts[i] = count;
        }
        return pickStorageBox(targetCounts, isEmpty, isAllTarget);
    }

    /** 选盒纯逻辑（可单测，对齐 misaka x0014）：
     *  优先全目标盒中目标物最多者；其次第一个空盒；都没有 → -1 */
    public static int pickStorageBox(int[] targetCounts, boolean[] isEmpty, boolean[] isAllTarget) {
        int bestSlot = -1;
        int bestCount = -1;
        for (int i = 0; i < targetCounts.length; i++) {
            if (isAllTarget[i] && targetCounts[i] > bestCount) {
                bestCount = targetCounts[i];
                bestSlot = i;
            }
        }
        if (bestSlot != -1) return bestSlot;
        for (int i = 0; i < targetCounts.length; i++) {
            if (isEmpty[i]) return i;
        }
        return -1;
    }

    /** 潜影盒是否为空（纯逻辑，可单测） */
    public static boolean isShulkerEmpty(ItemStack stack) {
        ContainerComponent c = stack.get(DataComponentTypes.CONTAINER);
        if (c == null) return true;
        return !c.iterateNonEmpty().iterator().hasNext();
    }

    /** 找背包中指定物品槽 */
    private int findSlot(Item item) {
        for (int i = 0; i < 36; i++) {
            if (mc.player.getInventory().getStack(i).getItem() == item) return i;
        }
        return -1;
    }

    /** 找背包中指定物品槽（含快捷栏优先热键） */
    private int findInvSlot(Item item) {
        return findSlot(item);
    }

    /** 背包是否还有空槽 */
    private boolean hasEmptyInventorySlot() {
        for (int i = 0; i < 36; i++) {
            if (mc.player.getInventory().getStack(i).isEmpty()) return true;
        }
        return false;
    }

    /** 潜影盒界面是否已满（V4.53 对齐 misaka x0034：27 格全非空 **且** 每格满堆叠才算满） */
    private boolean isShulkerFull(ShulkerBoxScreenHandler h) {
        int[] counts = new int[27];
        int[] maxCounts = new int[27];
        for (int i = 0; i < 27; i++) {
            ItemStack s = h.getSlot(i).getStack();
            counts[i] = s.getCount();
            maxCounts[i] = s.getMaxCount();
        }
        return isShulkerFull(counts, maxCounts);
    }

    /** 潜影盒界面满盒判定（纯逻辑，可单测；V4.53 对齐 misaka x0034）：
     *  27 格全非空且每格都满堆叠才算满；存在空格或未满堆叠格 → 未满（继续填充最后一格）。 */
    public static boolean isShulkerFull(int[] stackCounts, int[] maxCounts) {
        for (int i = 0; i < 27; i++) {
            if (stackCounts[i] <= 0) return false;
            if (stackCounts[i] < maxCounts[i]) return false;
        }
        return true;
    }

    /** 找背包中"含目标物且 27 格全满堆叠"的潜影盒槽（V4.54 对齐 misaka x0092：只存含目标物的满盒进末影箱） */
    private int findFullTargetBoxSlot(Item target) {
        boolean[] fullStack = new boolean[36];
        boolean[] containsTarget = new boolean[36];
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (!isShulkerBoxItem(s.getItem())) continue;
            ContainerComponent c = s.get(DataComponentTypes.CONTAINER);
            if (c == null) continue;
            int count = 0;
            boolean allFull = true;
            boolean hasTarget = false;
            for (ItemStack inner : c.iterateNonEmpty()) {
                count++;
                if (inner.getCount() < inner.getMaxCount()) allFull = false;
                if (inner.getItem() == target) hasTarget = true;
            }
            if (count >= 27 && allFull) fullStack[i] = true;
            containsTarget[i] = hasTarget;
        }
        return findFullTargetBoxSlotPure(fullStack, containsTarget);
    }

    /** 纯逻辑版：返回第一个"27 格满堆叠且含目标物"的盒槽（可单测；对齐 misaka x0092） */
    public static int findFullTargetBoxSlotPure(boolean[] fullStack, boolean[] containsTarget) {
        int len = Math.min(fullStack.length, containsTarget.length);
        for (int i = 0; i < len; i++) {
            if (fullStack[i] && containsTarget[i]) return i;
        }
        return -1;
    }

    /** 单个潜影盒堆是否为"满盒"（27 槽全满且无空槽）——纯逻辑，可单测；对齐 misaka x0024 */
    public static boolean isShulkerFullStack(ItemStack stack) {
        ContainerComponent c = stack.get(DataComponentTypes.CONTAINER);
        if (c == null) return false;
        int count = 0;
        for (ItemStack inner : c.iterateNonEmpty()) {
            count++;
            if (inner.getCount() < inner.getMaxCount()) return false;
        }
        return count >= 27;
    }

    /** V4.49 对齐 misaka x0024：背包里是否有"满盒"（任何 27 槽全满的潜影盒）——拾取潜影盒后立即检测 */
    private boolean hasFullShulkerInInventory() {
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (isShulkerBoxItem(s.getItem()) && isShulkerFullStack(s)) return true;
        }
        return false;
    }

    /** 找容器空槽（0-26 范围） */
    private int findEmptyContainerSlot(GenericContainerScreenHandler h, int from, int to) {
        for (int i = from; i <= to; i++) {
            if (h.getSlot(i).getStack().isEmpty()) return i;
        }
        return -1;
    }

    /** 找容器中的空潜影盒槽 */
    private int findEmptyShulkerInContainer(GenericContainerScreenHandler h) {
        for (int i = 0; i < 27; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (isShulkerBoxItem(s.getItem()) && isShulkerEmpty(s)) return i;
        }
        return -1;
    }

    /** 找末影箱中"可继续使用"的潜影盒槽（V4.53 对齐 misaka x0230）：
     *  空盒 或 盒内全为目标物且未满 27 格 都可取；含杂物盒跳过。 */
    private int findTakableShulkerInContainer(GenericContainerScreenHandler h, Item target) {
        boolean[] isEmpty = new boolean[27];
        boolean[] isAllTarget = new boolean[27];
        int[] filledCounts = new int[27];
        for (int i = 0; i < 27; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (!isShulkerBoxItem(s.getItem())) continue;
            ContainerComponent c = s.get(DataComponentTypes.CONTAINER);
            if (c == null) {
                isEmpty[i] = true;
                continue;
            }
            boolean allTarget = true;
            int filled = 0;
            for (ItemStack inner : c.iterateNonEmpty()) {
                filled++;
                if (inner.getItem() != target) {
                    allTarget = false;
                    break;
                }
            }
            isAllTarget[i] = allTarget;
            filledCounts[i] = filled;
        }
        return pickTakableShulker(isEmpty, isAllTarget, filledCounts);
    }

    /** 可取盒判定（纯逻辑，可单测；V4.53 对齐 misaka x0230）：
     *  按遍历顺序取第一个"空盒"或"全目标物且未满 27 格"的盒子；都没有 → -1。 */
    public static int pickTakableShulker(boolean[] isEmpty, boolean[] isAllTarget, int[] filledCounts) {
        for (int i = 0; i < isEmpty.length; i++) {
            if (isEmpty[i]) return i;
            if (isAllTarget[i] && filledCounts[i] < 27) return i;
        }
        return -1;
    }

    /** 背包满时用目标物交换潜影盒（V4.53 对齐 misaka x0005(684)）：
     *  拿起背包目标物 → 点末影箱盒槽（目标物进盒、盒进光标，关界面后盒回背包）；无目标物可换 → false。 */
    private boolean takeShulkerWithTrade(GenericContainerScreenHandler h, int ecSlot, Item target) {
        boolean[] matches = new boolean[36];
        for (int i = 0; i < 36; i++) {
            matches[i] = mc.player.getInventory().getStack(i).getItem() == target;
        }
        int tradeSlot = findTradeSlot(matches);
        if (tradeSlot == -1) return false;
        int screenSlot = tradeSlot < 9 ? tradeSlot + 54 : tradeSlot + 18;
        mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(h.syncId, ecSlot, 0, SlotActionType.PICKUP, mc.player);
        debug("背包已满，用" + target.getName().getString() + "交换潜影盒");
        return true;
    }

    /** 找背包目标物槽（纯逻辑，可单测；V4.53 对齐 misaka x0005(684) 主背包+热键遍历） */
    public static int findTradeSlot(boolean[] invItemMatches) {
        for (int i = 0; i < invItemMatches.length; i++) {
            if (invItemMatches[i]) return i;
        }
        return -1;
    }

    /** 潜影盒物品判定（纯逻辑，可单测） */
    public static boolean isShulkerBoxItem(Item item) {
        return item instanceof BlockItem && ((BlockItem) item).getBlock() instanceof ShulkerBoxBlock;
    }

    // ================= 位置搜索 =================

    /** 安全位置搜索（V4.51 全面对齐 misaka x0005）：
     *  半径 1→32 球壳由近到远；Y 下限（主世界 -58 / 地狱 6，留 2 格余量）；
     *  候选必须处在 5x5x5 全安全实体区域（x0015 语义），保证 3x3x3 挖得开、有支撑。
     *  同层内取距离最近者。 */
    private BlockPos findSafeSpot() {
        BlockPos playerPos = mc.player.getBlockPos();
        int minY = mc.world.getRegistryKey() == net.minecraft.world.World.NETHER ? 6 : -58;
        for (int r = 1; r <= 32; r++) {
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            for (int dx = -r; dx <= r; dx++) {
                for (int dy = -r; dy <= r; dy++) {
                    for (int dz = -r; dz <= r; dz++) {
                        // 球壳：至少一个坐标轴落在半径边界（misaka x0005 同款）
                        if (Math.abs(dx) < r && Math.abs(dy) < r && Math.abs(dz) < r) continue;
                        BlockPos p = playerPos.add(dx, dy, dz);
                        if (!isSafeSpotCandidate(p.getY() - 2, minY, isSolid5x5x5(p))) continue;
                        double dist = playerPos.getSquaredDistance(p);
                        if (dist < bestDist) {
                            bestDist = dist;
                            best = p;
                        }
                    }
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    /** 安全位置候选判定（纯布尔，可单测）：
     *  Y 下限（候选 y-2 需 ≥ minY，misaka x0005 留 2 格洞内余量）+ 5x5x5 全安全实体 */
    public static boolean isSafeSpotCandidate(int yMinusTwo, int minY, boolean solid5x5x5) {
        return yMinusTwo >= minY && solid5x5x5;
    }

    /** 5x5x5 全安全实体检查（misaka x0015 语义）：
     *  范围内任一方块为 空气/流体/岩浆/水/岩浆块/花/高草/短草/火把/雪/沙砾/可替换 → 不合格（草方块算安全） */
    private boolean isSolid5x5x5(BlockPos center) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockState s = mc.world.getBlockState(center.add(dx, dy, dz));
                    Block b = s.getBlock();
                    if (s.isAir()
                        || b instanceof FluidBlock
                        || b == Blocks.LAVA || b == Blocks.WATER || b == Blocks.MAGMA_BLOCK
                        || b instanceof TallPlantBlock || b instanceof ShortPlantBlock
                        || b instanceof FlowerBlock
                        || b == Blocks.TORCH || b == Blocks.WALL_TORCH || b == Blocks.SNOW
                        || b == Blocks.GRAVEL || s.isReplaceable()) return false;
                }
            }
        }
        return true;
    }

    /** 放置位置搜索（V4.57：跳过玩家整个碰撞箱——脚底格 + 头顶格。
     *  玩家站洞里（脚踩洞底实体、头占洞底层）时，洞底层正是"下方有支撑"的放格层，
     *  选中它会被自身 AABB 顶住 → 服务端拒绝 → 放盒/末影箱回弹（手动放也放不下）） */
    private BlockPos findPlacePosition(BlockPos center) {
        BlockPos playerFeet = mc.player.getBlockPos();
        BlockPos playerHead = playerFeet.up();
        // 第一轮（misaka 语义）：safeSpot 周围 3x3x3，跳过玩家身体格（脚底+头顶）
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = center.add(dx, dy, dz);
                    if (isPlaceableSlot(canPlaceAt(p), p.equals(playerFeet) || p.equals(playerHead) || p.equals(lastPlaceFailPos))) return p;
                }
            }
        }
        // 第二轮兜底：玩家周围 3x3x3，同样跳过身体格
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = playerFeet.add(dx, dy, dz);
                    if (isPlaceableSlot(canPlaceAt(p), p.equals(playerFeet) || p.equals(playerHead) || p.equals(lastPlaceFailPos))) return p;
                }
            }
        }
        return null;
    }

    /** 放置候选格判定（V4.57，纯逻辑可单测）：目标格可放置 且 不被玩家身体（脚底/头顶）阻挡 */
    public static boolean isPlaceableSlot(boolean placeable, boolean isBlockedByPlayer) {
        return placeable && !isBlockedByPlayer;
    }

    /** V4.57 放置前强制站位：玩家必须在洞里固定站立格（safeSpot 正下方洞底格）1.5 格内，
     *  否则 moveTo 回去并提示；返回 true 表示已到位可放置。
     *  解决"拾取后玩家在洞里乱位/洞沿 → 放盒/末影箱撞头回弹" */
    private boolean ensureStandingInHole() {
        if (safeSpot == null) return false;
        BlockPos standPos = safeSpot.add(0, -1, 0);
        if (mc.player.getBlockPos().getSquaredDistance(standPos) <= 2.25) return true;
        if (!PathManagers.get().isPathing() || !standPos.equals(standingTarget)) {
            standingTarget = standPos;
            PathManagers.get().moveTo(standPos, false);
            info("返回放置位置: " + standPos.toShortString());
        }
        return false;
    }

    /** 放置格找不到时的兜底：先挪开一格（玩家可能占满可放格），40 tick 重试窗口；
     *  返回 true 表示重试窗口已耗尽（调用方应报错关闭），false 表示等待重试中 */
    private boolean retryPlaceMove() {
        if (placeRetryTicks <= 0) {
            placeRetryTicks = 40;
            BlockPos p = mc.player.getBlockPos().add(1, 0, 0);
            PathManagers.get().moveTo(p, false);
            info("放置位置被占用，挪开一格后重试");
            return false;
        }
        placeRetryTicks--;
        return placeRetryTicks <= 0;
    }

    /** 放置判定纯逻辑（对齐 misaka x0023：目标格空气 + 下方非空气/非液体）——纯布尔可单测 */
    public static boolean canPlaceOn(boolean targetIsAir, boolean belowIsAir, boolean belowFluidEmpty) {
        return targetIsAir && !belowIsAir && belowFluidEmpty;
    }

    /** 放置判定（misaka x0023(BlockPos)：目标格空气 + 下方非空气/非液体） */
    private boolean canPlaceAt(BlockPos p) {
        BlockState target = mc.world.getBlockState(p);
        BlockState below = mc.world.getBlockState(p.down());
        return canPlaceOn(target.isAir(), below.isAir(), below.getFluidState().isEmpty());
    }

    /** 深暗之域判定（依赖 MC biome，保留模块内） */
    private boolean isDeepDark(BlockPos pos) {
        RegistryKey<Biome> key = mc.world.getBiome(pos).getKey().orElse(null);
        return key != null && key.equals(RegistryKey.of(RegistryKeys.BIOME, Identifier.of("minecraft", "deep_dark")));
    }

    // ================= 工具 =================

    private void waitTicks(MiningState backTo, int ticks) {
        previousState = backTo;
        stateWaitTicks = ticks;
        state = MiningState.WAITING;
    }

    private void debug(String msg) {
        if (debugOutput.get()) info(msg);
    }

    private void disconnect(String msg) {
        if (mc.player != null && mc.player.networkHandler != null) {
            mc.player.networkHandler.getConnection().disconnect(Text.literal(msg));
        }
    }

    /** V4.59 启动检查缺失物品判定（纯逻辑，可单测）：按顺序返回首个缺失项中文名，齐全返回 null */
    public static String firstMissingStartupItem(boolean hasFortunePick, boolean hasEnderChest,
                                                 boolean hasCraftingTable, boolean hasSilkPick) {
        if (!hasFortunePick) return "时运镐";
        if (!hasEnderChest) return "末影箱";
        if (!hasCraftingTable) return "工作台";
        if (!hasSilkPick) return "精准采集镐";
        return null;
    }

    /** 选最佳挖掘工具：完全复用彗星 AutoTool 的评分（末影箱精准、矿石时运、木头斧头、石头镐） */
    private int findBestToolSlot(BlockPos target) {
        BlockState state = mc.world.getBlockState(target);
        int bestSlot = -1;
        double bestScore = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.isEmpty()) continue;
            double score = AutoTool.getScore(stack, state, true, true, AutoTool.EnchantPreference.Fortune, s -> true);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    // ================= V4.31 方案B：工具策略（锁时运 / 精准采集挖末影箱） =================

    /** 挖箱/挖矿工具选择策略（纯逻辑，可单测）。
     *  @param miningOre    正在挖矿（钻石/残骸/石英）——必须时运，防止精准采集把钻石挖成原矿
     *  @param enderChest   正在挖末影箱——有精准采集镐就用精准（回收本体），没有就消耗式时运
     *  @param hasSilkPickaxe 背包是否有精准采集镐
     */
    public enum ToolStrategy { FORTUNE, SILK_TOUCH, ANY }

    public static ToolStrategy pickaxeStrategy(boolean miningOre, boolean enderChest, boolean hasSilkPickaxe) {
        if (enderChest) return hasSilkPickaxe ? ToolStrategy.SILK_TOUCH : ToolStrategy.FORTUNE;
        if (miningOre) return ToolStrategy.FORTUNE;
        return ToolStrategy.ANY;
    }

    /** 找"镐子 + 精准采集"背包槽（挖末影箱回收本体用），找不到返回 -1 */
    private int findSilkTouchPickaxeSlot() {
        if (mc.world == null) return -1;
        var reg = mc.world.getRegistryManager().getOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT);
        var entry = reg.getEntry(reg.get(Enchantments.SILK_TOUCH));
        for (int i = 0; i < 36; i++) {
            ItemStack st = mc.player.getInventory().getStack(i);
            if (st.isEmpty()) continue;
            if (isPickaxe(st.getItem()) && EnchantmentHelper.getLevel(entry, st) > 0) return i;
        }
        return -1;
    }
}
