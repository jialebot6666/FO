package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.MiningStats;
import com.fo.addon.utils.NetherrackTargetLogic;
import com.fo.addon.utils.NukerMoveLogic;
import com.fo.addon.utils.NukerSphericalLogic;
import com.fo.addon.utils.PickupTimeoutLogic;
import com.fo.addon.utils.StoreSlotLogic;
import meteordevelopment.meteorclient.events.entity.player.BlockBreakingCooldownEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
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
import meteordevelopment.orbit.EventPriority;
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
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * FO 下界岩采集（7.5p13）。
 *
 * <p>一个模块、一个“核爆挖掘”开关：
 * 开 = 球范围找下界岩；当前目标每 tick 推进，非瞬时方块挖完才冷却，
 * 瞬时方块同一 tick 连发（上限可配），一波结束后按核爆间隔冷却；
 * 关 = 照 AutoMining 残骸模式的状态机，只把目标换成下界岩，Baritone 直接 mine。
 * 两个模式共用单镐自动修镐、满包找安全位置存盒、自动扔垃圾、统计。
 * 不搞固定点、不扫镐盒、不做多镐 SWAP、不改 AutoMining 钻石模式。
 */
public class FONetherrackCollector extends Module {
    /** 核爆水平半径、纵向上下限（照 AutoMineSand 默认 4 / -6~+6） */
    private static final int NUKER_RANGE = 4;
    private static final int NUKER_MIN_DY = -6;
    private static final int NUKER_MAX_DY = 6;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgStats = settings.createGroup("统计");

    /** 状态机（照 AutoMining 残骸模式，去掉钻石/深暗专用状态） */
    public enum MiningState {
        IDLE,                    // 空闲（短暂等待后回到挖掘）
        MINING,                  // 挖掘目标矿石
        REPAIRING_PICKAXE,       // 挖石英修复镐子
        INVENTORY_FULL,          // 背包满，寻找安全放置位置
        FINDING_SAFE_SPOT,       // 重新寻找安全位置
        PATHING_TO_SAFE_SPOT,    // 寻路前往安全位置
        CLEARING_AREA,           // 挖掘 3x3x3 空间
        PLACING_SHULKER,         // 放置潜影盒
        STORING_ITEMS,           // 往潜影盒存储目标物品
        STORING_IN_ENDER_CHEST,  // 末影箱界面：存满盒 / 取空盒
        MINING_SHULKER,          // 挖掉已装满的潜影盒
        MINING_ENDER_CHEST,      // 挖掉末影箱
        PLACING_ENDER_CHEST,     // 放置末影箱
        PICKING_UP_ITEM,         // 拾取掉落物（潜影盒/末影箱）
        WAITING,                 // 等待 N tick 后回上一状态
        PLACE_ROTATE_WAIT,       // 放置旋转等待（简化：直接放置）
        PLACE_SNAPBACK_WAIT,     // 放置回弹等待（简化：直接恢复）
        OPEN_ROTATE_WAIT,        // 打开容器旋转等待（简化：直接交互）
        OPEN_SNAPBACK_WAIT       // 打开回弹等待（简化：直接恢复）
    }

    /** 拾取目标类型 */
    public enum PickupTarget {
        SHULKER_BOX,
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

    private final Setting<Boolean> nuker = sgGeneral.add(new BoolSetting.Builder()
        .name("核爆挖掘")
        .description("开启：球范围核爆挖下界岩；关闭：Baritone 逐块挖，不限启动Y。两个模式共用修镐和存盒。")
        .defaultValue(true)
        .onChanged(v -> onNukerModeChanged(v))
        .build());

    private final Setting<Integer> nukerBreakInterval = sgGeneral.add(new IntSetting.Builder()
        .name("核爆间隔")
        .description("一块或一波挖完后，至少等待多少tick再开始下一块或下一波，默认5。")
        .defaultValue(5)
        .min(1)
        .max(10)
        .sliderMin(1)
        .sliderMax(10)
        .build());

    private final Setting<Integer> nukerMaxInstaMine = sgGeneral.add(new IntSetting.Builder()
        .name("核爆连发上限")
        .description("单tick最多连续挖多少个瞬时方块，默认30；只对瞬间破坏生效。")
        .defaultValue(30)
        .min(1)
        .max(60)
        .sliderMin(1)
        .sliderMax(60)
        .build());

    private final Setting<Boolean> autoTrash = sgGeneral.add(new BoolSetting.Builder()
        .name("自动扔垃圾")
        .description("联动开启自动扔垃圾（白名单模式，保留石英、下界岩、镐、潜影盒、末影箱、食物、图腾）。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> autoKillAura = sgGeneral.add(new BoolSetting.Builder()
        .name("联动杀戮光环")
        .description("开启模块时同步开启 FO 杀戮光环，关闭时同步关闭（成对联动）")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> debugOutput = sgGeneral.add(new BoolSetting.Builder()
        .name("调试输出")
        .description("在聊天栏输出目标筛选、修镐和存盒状态.")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> avoidMobs = sgGeneral.add(new BoolSetting.Builder()
        .name("怪物避让")
        .description("设置 Baritone 怪物避让（探测半径/系数/刷怪笼避让）.")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> avoidBlocks = sgGeneral.add(new BoolSetting.Builder()
        .name("方块避让")
        .description("设置 Baritone 方块避让，防止挖到刷怪笼等危险方块.")
        .defaultValue(true)
        .build());

    private final Setting<Integer> pickaxeThreshold = sgGeneral.add(new IntSetting.Builder()
        .name("镐子耐久阈值")
        .description("时运镐剩余耐久低于该值时自动挖石英修复；两个模式都生效.")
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

    // ===== 统计 =====
    private final Setting<Boolean> miningStats = sgStats.add(new BoolSetting.Builder()
        .name("挖矿统计")
        .description("统计本局挖到的下界岩、存盒次数与效率，关闭模块时聊天汇报.")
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

    // ===== 修复超时 =====
    private int repairStartTick = 0;

    // ===== 统计 =====
    private final MiningStats miningStatsData = new MiningStats();
    private int lastStatsSampleTick = 0;
    private int lastStatsReportTick = 0;

    // ===== 目标位置 =====
    private BlockPos safeSpot = null;          // 安全放置位置（3x3x3 清理中心）
    private BlockPos placeTarget = null;       // 待放置方块位置
    private BlockPos placedPos = null;         // 已放置方块（潜影盒/末影箱）
    private BlockPos minePos = null;           // 正在手动挖掘的方块
    private BlockPos openTarget = null;        // 待打开的容器

    // ===== 核爆 =====
    private BlockPos nukerTarget = null;
    private BlockPos lastNukerTarget = null;
    private int lastNukeBreakTick = -100;      // 上次核爆完成/一波结束的 tick，用于波次冷却
    private List<int[]> nukerOffsets = List.of();
    private int nukerOffsetRange = -1;
    private BlockPos nearestNetherrack = null;
    private int nearestScanTick = -100;
    private int nukerNoTargetTicks = 0;

    private int repairPickaxeSlot = -1;        // 需要修复的镐子背包槽
    private PickupTarget pickupTargetType = null;
    private int pickupBaseCount = 0;           // 进入拾取时背包中目标物品数量（计数+1即拾取完成，对齐 misaka）
    private int pickupPathTicks = 0;           // 当前拾取寻路持续 tick（保留字段，V4.47 起不再用于门控）
    private boolean storingToEnder = false;    // 正在走末影箱取盒流程
    private boolean storedInCurrentBox = false; // 当前潜影盒是否真的存入过目标物品（统计存盒次数用）
    private int openContainerTicks = 0;          // V4.58：打开容器等待 tick（20 秒超时报错断开，防界面残留卡死）
    private String appliedYRange = null;          // V4.61：当前已应用的 Baritone Y 范围（"min~max"），变化才弹通知
    private boolean disconnectFlag = false;
    private String disconnectMsg = null;

    // ===== 3x3x3 清理 =====
    private final List<BlockPos> clearBlocks = new ArrayList<>();
    private int clearIndex = 0;

    public FONetherrackCollector() {
        super(AddonTemplate.CATEGORY, "FO 下界岩采集", "自动采集下界岩：核爆范围挖或逐块挖，自动修镐、满包找安全位置存盒。");
    }

    // ================= 生命周期 =================

    @Override
    public void onActivate() {
        if (mc.player == null || mc.world == null) {
            toggle();
            return;
        }

        if (mc.world.getRegistryKey() != World.NETHER) {
            error("仅限下界使用！");
            toggle();
            return;
        }

        int feetY = mc.player.getBlockPos().getY();
        if (nuker.get() && !NetherrackTargetLogic.isStartYAllowed(feetY)) {
            error("核爆只允许在Y=6启动，当前脚所在Y=" + feetY + "，请先到Y=6再开核爆！");
            toggle();
            return;
        }

        if (!(PathManagers.get() instanceof com.fo.addon.pathing.BaritonePathManager)) {
            error("未检测到 Baritone，无法寻路/挖掘！");
            toggle();
            return;
        }

        if (findFortunePickaxeSlot() == -1) {
            error("背包缺少时运镐！需要至少一把带时运附魔的镐。");
            toggle();
            return;
        }

        if (findStorageBoxSlot(Items.NETHERRACK) == -1 && findSlot(Items.ENDER_CHEST) == -1) {
            error("背包缺少存盒物品！需要可用的潜影盒或末影箱。");
            toggle();
            return;
        }

        AutoLog logPlus = Modules.get().get(AutoLog.class);
        if (logPlus != null && !logPlus.isActive()) {
            info("建议打开 FO Log增强版 模块（血量/图腾过低自动下线保护）");
        }

        PathManagers.get().applyMiningAvoidance(avoidMobs.get(), avoidBlocks.get());
        PathManagers.get().setAssumeExternalAutoTool(true);
        PathManagers.get().setMineScanDroppedItems(true);
        PathManagers.get().stop();
        // 只有普通模式需要 Baritone 液体避让；核爆模式自己过滤，切回普通时 startMining 会再写入
        if (!nuker.get()) {
            PathManagers.get().setLavaAvoidance(true);
            PathManagers.get().setFootProtection(true);
        }

        AutoTool autoTool = Modules.get().get(AutoTool.class);
        if (autoTool != null && !autoTool.isActive()) autoTool.toggle();

        if (autoTrash.get()) {
            AutoTrash trash = Modules.get().get(AutoTrash.class);
            if (trash != null) trash.enableForNetherrackLink();
        }

        if (autoKillAura.get()) {
            FOKillAura ka = Modules.get().get(FOKillAura.class);
            if (ka != null && !ka.isActive()) ka.toggle();
        }

        state = MiningState.MINING;
        tickCount = 0;
        miningStartedTick = 0;
        lastPickaxeCheck = 0;
        repairStartTick = 0;
        pathTimeoutTicks = 0;
        pickupTimeoutTicks = 0;
        placeRetryTicks = 0;
        stateWaitTicks = 0;
        openContainerTicks = 0;
        placeVerifyTicks = 0;
        clearBlocks.clear();
        clearIndex = 0;
        placeFailCount = 0;
        placeExpected = null;
        lastPlaceFailPos = null;
        lastOpenTick = -100;
        safeSpot = null;
        placeTarget = null;
        placedPos = null;
        standingTarget = null;
        openTarget = null;
        repairPickaxeSlot = -1;
        pickupTargetType = null;
        pickupBaseCount = 0;
        storingToEnder = false;
        storedInCurrentBox = false;
        disconnectFlag = false;
        disconnectMsg = null;
        nukerTarget = null;
        lastNukerTarget = null;
        lastNukeBreakTick = -nukerBreakInterval.get();
        nukerOffsets = List.of();
        nukerOffsetRange = -1;
        nearestNetherrack = null;
        nearestScanTick = -100;
        nukerNoTargetTicks = 0;
        miningStatsData.reset(true, 0, currentMiningValue());
        lastStatsSampleTick = 0;
        lastStatsReportTick = 0;
        if (!nuker.get()) startMining();
        info("已启动（" + (nuker.get() ? "核爆模式" : "普通模式") + "）");
        BlockPos foot = mc.player.getBlockPos();
        debug("调试：脚=" + foot.toShortString()
            + "，脚下方块=" + foot.down().toShortString()
            + "，保护区=脚/头/脚下一格");
    }

    @Override
    public void onDeactivate() {
        // 关闭前最后汇报一次本局统计
        reportStats();
        miningStatsData.stop();
        // 恢复 Baritone 设置 + 关闭联动 + 停止寻路/挖掘
        // 先恢复本模块的岩浆避让和脚底保护，再恢复 AutoMining 的通用避让，避免覆盖顺序反了
        PathManagers.get().setLavaAvoidance(false);
        PathManagers.get().setFootProtection(false);
        PathManagers.get().resetMiningAvoidance();
        PathManagers.get().restoreMineScanDroppedItems();
        if (autoTrash.get()) {
            AutoTrash trash = Modules.get().get(AutoTrash.class);
            if (trash != null) trash.disableForNetherrackLink();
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
        standingTarget = null;
        openContainerTicks = 0;
        openTarget = null;
        lastOpenTick = -100;
        placeVerifyTicks = 0;
        placeFailCount = 0;
        placeExpected = null;
        lastPlaceFailPos = null;
        repairStartTick = 0;
        appliedYRange = null;
        pathTimeoutTicks = 0;
        pickupTimeoutTicks = 0;
        placeRetryTicks = 0;
        stateWaitTicks = 0;
        clearBlocks.clear();
        clearIndex = 0;
        repairPickaxeSlot = -1;
        pickupTargetType = null;
        storingToEnder = false;
        storedInCurrentBox = false;
        pickupPathTicks = 0;
        pickupBaseCount = 0;
        nukerTarget = null;
        lastNukerTarget = null;
        nukerOffsets = List.of();
        nukerOffsetRange = -1;
        nearestNetherrack = null;
        nearestScanTick = -100;
        nukerNoTargetTicks = 0;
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

        // 断开连接兜底
        if (disconnectFlag) {
            disconnect(disconnectMsg != null ? disconnectMsg : "下界岩采集异常，自动断开连接");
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
            case PLACING_SHULKER -> placingShulker();
            case STORING_ITEMS -> storingItems();
            case STORING_IN_ENDER_CHEST -> storingInEnderChest();
            case MINING_SHULKER -> miningShulker();
            case MINING_ENDER_CHEST -> miningEnderChest();
            case PLACING_ENDER_CHEST -> placingEnderChest();
            case PICKING_UP_ITEM -> pickingUpItem();
            case WAITING -> waiting();
            case PLACE_ROTATE_WAIT, PLACE_SNAPBACK_WAIT, OPEN_ROTATE_WAIT, OPEN_SNAPBACK_WAIT -> rotateWaitFallthrough();
        }
    }

    // ================= 统计 / HUD =================

    /** 当前背包的下界岩数量 */
    private int currentMiningValue() {
        int value = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (!s.isEmpty() && s.getItem() == Items.NETHERRACK) value += s.getCount();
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

    /** 时运镐剩余耐久；没有时运镐时返回 -1（调试用） */
    private int currentPickaxeRemaining() {
        if (mc.player == null) return -1;
        int slot = repairPickaxeSlot >= 0 ? repairPickaxeSlot : findFortunePickaxeSlot();
        if (slot < 0 || slot >= mc.player.getInventory().size()) return -1;
        ItemStack s = mc.player.getInventory().getStack(slot);
        if (s.isEmpty() || !isPickaxe(s.getItem())) return -1;
        return Math.max(0, s.getMaxDamage() - s.getDamage());
    }

    /** 聊天汇报本局统计 */
    private void reportStats() {
        if (!miningStats.get() || !miningStatsData.isRunning() || mc.player == null) return;
        info("本局 " + MiningStats.formatDuration(tickCount)
            + "｜下界岩 " + miningStatsData.mined() + " 个"
            + String.format(java.util.Locale.ROOT, "｜效率 %.1f 个/小时", miningStatsData.efficiency(tickCount))
            + "｜存盒 " + miningStatsData.boxes() + " 次"
            + "｜" + currentPickaxeText());
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (!statsHud.get() || !miningStatsData.isRunning()) return;
        List<String> lines = List.of(
            "FO 下界岩采集",
            "下界岩 " + miningStatsData.mined() + " 个",
            String.format(java.util.Locale.ROOT, "%.1f 个/小时 · %s",
                miningStatsData.efficiency(tickCount), MiningStats.formatDuration(tickCount)),
            currentPickaxeText() + " · 存盒 " + miningStatsData.boxes() + " 次"
        );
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
            if (!nuker.get()) startMining();
        }
    }

    /** MINING：核爆走 nukerTick；普通模式走 Baritone mine(NETHERRACK) */
    private void mining() {
        if (isInventoryFull() && hasFullTargetStack(Items.NETHERRACK)) {
            PathManagers.get().stop();
            info("背包已满且至少有一整组下界岩，寻找安全位置存储");
            state = MiningState.INVENTORY_FULL;
            return;
        }
        if (isInventoryFull() && debugOutput.get() && tickCount % 100 == 0) {
            debug("背包已满但没有整组下界岩，不存盒，继续挖到满组");
        }

        if (mc.currentScreen == null) craftQuartzBlock();

        if (tickCount - lastPickaxeCheck >= 20) {
            lastPickaxeCheck = tickCount;
            int slot = findLowDurabilityPickaxe();
            if (slot != -1) {
                repairPickaxeSlot = slot;
                PathManagers.get().stop();
                nukerTarget = null;
                lastNukerTarget = null;
                miningStartedTick = tickCount;
                ItemStack pick = mc.player.getInventory().getStack(slot);
                debug("触发修镐：槽=" + slot + "，剩余耐久="
                    + NetherrackTargetLogic.remainingDurability(pick.getMaxDamage(), pick.getDamage())
                    + "，阈值=" + pickaxeThreshold.get());
                info("镐子耐久不足，开始挖掘石英修复");
                state = MiningState.REPAIRING_PICKAXE;
                return;
            }
        }

        if (nuker.get()) {
            if (canNuker()) nukerTick();
            return;
        }

        if (shouldRestartMining(PathManagers.get().isMining(), tickCount - miningStartedTick)) {
            miningStartedTick = tickCount;
            startMining();
        }
    }

    /** V4.62 对齐 misaka：mine 进程不激活（idle）且距上次重启 ≥100 tick 才重启挖掘（纯逻辑可测） */
    public static boolean shouldRestartMining(boolean miningActive, int elapsedTicks) {
        return !miningActive && elapsedTicks >= 100;
    }

    private void onNukerModeChanged(boolean enabled) {
        if (!isActive()) return;
        nukerTarget = null;
        nearestNetherrack = null;
        nearestScanTick = -100;
        nukerNoTargetTicks = 0;
        // 修镐走 Baritone 挖石英，仍按普通模式保留液体避让和脚底保护；其它状态按当前模式切换
        if (state == MiningState.REPAIRING_PICKAXE) {
            PathManagers.get().setLavaAvoidance(true);
            PathManagers.get().setFootProtection(true);
        } else {
            PathManagers.get().setLavaAvoidance(!enabled);
            PathManagers.get().setFootProtection(!enabled);
        }
        debug("切换模式：" + (enabled ? "核爆" : "普通") + "，状态=" + state);
        if (state != MiningState.MINING) return;
        if (enabled) {
            PathManagers.get().stop();
            lastNukeBreakTick = tickCount - nukerBreakInterval.get();
            info("已切换到核爆模式");
        } else {
            PathManagers.get().stop();
            miningStartedTick = tickCount;
            startMining();
            info("已切换到普通模式");
        }
    }

    /** 核爆门控：只在正常挖掘状态、未开界面时发包 */
    private boolean canNuker() {
        return nuker.get()
            && state == MiningState.MINING
            && mc.player != null
            && mc.world != null
            && mc.currentScreen == null;
    }

    // ================= 核爆模式 =================

    /**
     * 照 SlimefunHelper MineBot：当前目标每 tick 推进；非瞬时方块挖完才冷却；
     * 瞬时方块同一 tick 连发，最多“核爆连发上限”，一波结束后按“核爆间隔”冷却。
     */
    private void nukerTick() {
        int interval = nukerBreakInterval.get();
        int maxInstaMine = Math.max(1, nukerMaxInstaMine.get());
        int burst = 0;

        while (NetherrackTargetLogic.canContinueNukeBurst(burst, maxInstaMine)) {
            if (nukerTarget != null && mc.world.getBlockState(nukerTarget).isAir()) {
                // 目标在 tick 之间被服务器挖掉：按完成处理，本次不连发
                lastNukeBreakTick = tickCount;
                nukerTarget = null;
                if (debugOutput.get()) {
                    debug("核爆目标已空气，结束后冷却：间隔=" + interval + " tick，当前tick=" + tickCount);
                }
                return;
            }
            if (nukerTarget != null && !isLegalNukerTarget(nukerTarget)) {
                debug("核爆目标失效/超出交互距离: " + nukerTarget.toShortString());
                nukerTarget = null;
            }
            if (nukerTarget == null) {
                // 只在“新一波开始”时检查冷却；瞬时连发中途 burst > 0，不受间隔限制
                if (burst == 0
                    && !NetherrackTargetLogic.canNukeBreak(tickCount, lastNukeBreakTick, interval)) {
                    return;
                }
                nukerTarget = findNextMinePosSpherical();
                if (nukerTarget == null) {
                    handleNoNukeTarget();
                    return;
                }
            }
            nukerNoTargetTicks = 0;
            if (!nukerTarget.equals(lastNukerTarget)) {
                BlockPos foot = mc.player.getBlockPos();
                debug("核爆目标=" + nukerTarget.toShortString()
                    + "，相对脚 dy=" + (nukerTarget.getY() - foot.getY())
                    + "，脚下方块=" + foot.down().toShortString() + "（已保护）");
                lastNukerTarget = nukerTarget;
            }

            BlockPos target = nukerTarget;
            Vec3d shouldFacing = target.toCenterPos().subtract(mc.player.getEyePos());
            Direction dir = Direction.getFacing(shouldFacing).getOpposite();
            // 瞬时判定必须在 update 前取；方块变空气后 calcBlockBreakingDelta 不再可靠
            boolean instant = isInstantBreak(target);
            mc.interactionManager.updateBlockBreakingProgress(target, dir);

            if (!mc.world.getBlockState(target).isAir()) {
                // 非瞬时方块还没挖完：保留目标，下一 tick 继续推进
                return;
            }

            lastNukeBreakTick = tickCount;
            nukerTarget = null;
            burst++;
            if (debugOutput.get()) {
                debug("核爆完成一块：instant=" + instant + "，本tick第" + burst
                    + "块，上限=" + maxInstaMine + "，间隔=" + interval + " tick");
            }
            if (!instant) {
                // 非瞬时方块一块完成就进入冷却，不参与同 tick 连发
                return;
            }
        }
    }

    /** 核爆没有可挖目标时的拾取/移动/等待/逃离岩浆处理 */
    private void handleNoNukeTarget() {
        BlockPos nearest = findNearestNetherrackCached();
        boolean hasDrops = hasNetherrackDropsInRadius();
        boolean pathing = PathManagers.get().isPathing();
        switch (NukerMoveLogic.decide(hasDrops, nearest != null, pathing)) {
            case PICKUP -> PathManagers.get().pickupItems(FONetherrackCollector::isNetherrackItem);
            case MOVE_TO_SAND -> PathManagers.get().moveTo(nearest, false);
            case WAIT -> {
                // 正在寻路或确实没目标，等
            }
        }
        if (debugOutput.get() && tickCount % 20 == 0) {
            debug("核爆无目标：掉落物=" + hasDrops + "，最近下界岩="
                + (nearest == null ? "无" : nearest.toShortString()) + "，寻路中=" + pathing);
        }
        nukerNoTargetTicks++;
        if (nukerNoTargetTicks > 100 && nukerNoTargetTicks % 20 == 0
            && !PathManagers.get().isPathing()
            && hasLavaWithin(mc.player.getBlockPos(), 8)) {
            BlockPos escape = findLavaEscapeSpot();
            if (escape != null) {
                info("核爆附近没有可挖目标，先离开岩浆湖");
                PathManagers.get().moveTo(escape, false);
            }
            nukerNoTargetTicks = 0;
        }
    }

    /**
     * 照 AutoMineSand：核爆运行时清掉 Meteor 的客户端破坏冷却。
     *
     * <p>必须保留这一步：Minecraft 的 blockBreakingCooldown 是“每次调用
     * updateBlockBreakingProgress 才减 1”，如果像 p10 那样隔 5 tick 才调用一次，
     * 冷却会卡在高位，核爆看起来完全挖不动。当前目标每 tick 都推进；真正的波次冷却由
     * {@link #nukerBreakInterval} 和 lastNukeBreakTick 控制。
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    private void onBlockBreakingCooldown(BlockBreakingCooldownEvent event) {
        if (canNuker()) event.cooldown = 0;
    }

    /** 球范围找最近合法下界岩 */
    private BlockPos findNextMinePosSpherical() {
        ensureNukerOffsets(NUKER_RANGE);
        // 直接以玩家脚所在方块为中心；getSteppingPos()+1 在台阶/地毯上语义绕，容易把脚底算错
        BlockPos center = mc.player.getBlockPos();
        for (int[] v : nukerOffsets) {
            BlockPos p = center.add(v[0], v[1], v[2]);
            if (isLegalNukerTarget(p)) return p;
        }
        return null;
    }

    private void ensureNukerOffsets(int range) {
        if (nukerOffsetRange == range && !nukerOffsets.isEmpty()) return;
        // 水平半径 4、纵向 -6~+6：先按 6 生成球壳再裁掉水平超界，保证上下 6 层也能挖
        java.util.List<int[]> list = new java.util.ArrayList<>();
        for (int[] v : NukerSphericalLogic.offsets(NUKER_MAX_DY)) {
            if (Math.abs(v[0]) > range || Math.abs(v[2]) > range) continue;
            if (v[1] < NUKER_MIN_DY || v[1] > NUKER_MAX_DY) continue;
            list.add(v);
        }
        nukerOffsets = list;
        nukerOffsetRange = range;
    }

    /** 合法目标：下界岩、Y>=6、不在玩家脚/头/脚下一格、六面不贴岩浆、周围 1 格无岩浆 */
    private boolean isLegalNukerBlock(BlockPos pos) {
        if (mc.world == null || pos == null) return false;
        BlockState state = mc.world.getBlockState(pos);
        boolean netherrack = state.getBlock() == Blocks.NETHERRACK;
        BlockPos playerPos = mc.player.getBlockPos();
        // 脚下一格必须保护：getSteppingPos()+1 是脚格，偏移 dy=-1 正好是站立地面；
        // 只保护脚/头时，站在 Y=6 下界岩地面会把脚底方块挖掉。
        boolean protectedBlock = NetherrackTargetLogic.isProtectedPlayerOffset(
            pos.getX() - playerPos.getX(),
            pos.getY() - playerPos.getY(),
            pos.getZ() - playerPos.getZ()
        );
        return NetherrackTargetLogic.isLegalTarget(
            netherrack, pos.getY(), protectedBlock, touchesLava(pos), hasLavaWithin(pos, 1)
        );
    }

    /** 球范围发包目标：合法方块 + 在交互距离内 */
    private boolean isLegalNukerTarget(BlockPos pos) {
        return isLegalNukerBlock(pos) && isWithinReach(pos);
    }

    /** 六个面任意一面是岩浆 */
    private boolean touchesLava(BlockPos pos) {
        for (Direction d : Direction.values()) {
            if (mc.world.getBlockState(pos.offset(d)).getBlock() == Blocks.LAVA) return true;
        }
        return false;
    }

    /** 以 pos 为中心，半径 r 内是否有岩浆 */
    private boolean hasLavaWithin(BlockPos pos, int r) {
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (mc.world.getBlockState(pos.add(dx, dy, dz)).getBlock() == Blocks.LAVA) return true;
                }
            }
        }
        return false;
    }

    /** 核爆长时间没目标时，朝远离最近岩浆的方向找一块 1 格缓冲外的落脚点 */
    private BlockPos findLavaEscapeSpot() {
        BlockPos p = mc.player.getBlockPos();
        BlockPos nearestLava = null;
        double best = Double.MAX_VALUE;
        for (int dx = -8; dx <= 8; dx++) {
            for (int dy = -4; dy <= 4; dy++) {
                for (int dz = -8; dz <= 8; dz++) {
                    BlockPos q = p.add(dx, dy, dz);
                    if (mc.world.getBlockState(q).getBlock() != Blocks.LAVA) continue;
                    double d = p.getSquaredDistance(q);
                    if (d < best) {
                        best = d;
                        nearestLava = q;
                    }
                }
            }
        }
        if (nearestLava == null) return null;
        int sx = Integer.signum(p.getX() - nearestLava.getX());
        int sz = Integer.signum(p.getZ() - nearestLava.getZ());
        if (sx == 0 && sz == 0) sx = 1; // 岩浆就在脚下/头顶时，默认往 +X 逃
        for (int dist = 4; dist <= 12; dist += 2) {
            BlockPos q = p.add(sx * dist, 0, sz * dist);
            if (hasLavaWithin(q, 3)) continue;
            if (mc.world.getBlockState(q.down()).isAir()) continue;
            if (!mc.world.getBlockState(q).isAir() || !mc.world.getBlockState(q.up()).isAir()) continue;
            return q;
        }
        return null;
    }

    private boolean hasNetherrackDropsInRadius() {
        Box box = mc.player.getBoundingBox().expand(32);
        return !mc.world.getEntitiesByClass(ItemEntity.class, box, e -> isNetherrackItem(e.getStack())).isEmpty();
    }

    private BlockPos findNearestNetherrackCached() {
        if (nearestNetherrack != null && !isLegalNukerBlock(nearestNetherrack)) {
            nearestNetherrack = null;
        }
        if (nearestNetherrack != null && tickCount - nearestScanTick < 10) {
            return nearestNetherrack;
        }
        if (tickCount - nearestScanTick < 10) return nearestNetherrack;
        nearestScanTick = tickCount;
        nearestNetherrack = findNearestNetherrack(32);
        return nearestNetherrack;
    }

    private BlockPos findNearestNetherrack(int radius) {
        BlockPos center = mc.player.getBlockPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    BlockPos p = center.add(x, y, z);
                    if (mc.world.getBlockState(p).getBlock() != Blocks.NETHERRACK) continue;
                    if (!isLegalNukerBlock(p)) continue;
                    double d = center.getSquaredDistance(p);
                    if (d < bestDist) {
                        bestDist = d;
                        best = p;
                    }
                }
            }
        }
        return best;
    }

    /** 是否一 tick 能挖完 */
    private boolean isInstantBreak(BlockPos pos) {
        return mc.world.getBlockState(pos).calcBlockBreakingDelta(mc.player, mc.world, pos) >= 1.0F;
    }

    /** 是否在原版交互距离内 */
    private boolean isWithinReach(BlockPos pos) {
        Vec3d eye = mc.player.getEyePos();
        double reach = mc.player.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.BLOCK_INTERACTION_RANGE);
        return eye.squaredDistanceTo(Vec3d.ofCenter(pos)) <= reach * reach;
    }

    private static boolean isNetherrackItem(ItemStack stack) {
        return stack.getItem() == Items.NETHERRACK;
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
        // 60 秒还修不好就放弃本轮修镐，回采，不无限挖石英；照 AutoMining 残骸模式，
        // 这里只结束修镐状态，不关闭模块（p7 曾误改成 error + toggle）。
        if (NetherrackTargetLogic.isRepairTimedOut(tickCount - repairStartTick)) {
            warning("时运镐60秒未修复，先继续挖矿（照残骸模式）");
            debug("修镐超时：已修 " + (tickCount - repairStartTick) + " tick，剩余耐久="
                + currentPickaxeRemaining());
            finishRepair();
            return;
        }

        // 没在挖石英 → 立即启动挖掘（照 AutoMining 残骸模式，不再等 100 tick）
        if (!PathManagers.get().isMining()) {
            miningStartedTick = tickCount;
            info("开始挖掘石英矿修复镐子");
            PathManagers.get().setLavaAvoidance(true);
            PathManagers.get().setFootProtection(true);
            applyYRange(10, 117, "修镐石英");
            PathManagers.get().mine(Blocks.NETHER_QUARTZ_ORE);
            debug("修镐：已启动石英挖掘，剩余耐久=" + currentPickaxeRemaining());
        }

        // 石英合成（静默 2x2，不需要打开界面）
        if (mc.currentScreen == null) craftQuartzBlock();

        // 镐子已修复 → 停挖、恢复挖掘
        if (isPickaxeRepaired()) {
            info("镐子已完全修复，继续挖掘");
            finishRepair();
        }
    }

    /** 结束修镐：停挖掘、清状态、恢复挖掘 */
    private void finishRepair() {
        debug("结束修镐：剩余耐久=" + currentPickaxeRemaining());
        PathManagers.get().stop();
        repairPickaxeSlot = -1;
        repairStartTick = 0;
        miningStartedTick = tickCount;
        if (!nuker.get()) {
            startMining();
        } else {
            // 修镐期间临时保留的液体避让/脚底保护，修好回核爆时恢复
            PathManagers.get().setLavaAvoidance(false);
            PathManagers.get().setFootProtection(false);
            nukerTarget = null;
            lastNukerTarget = null;
            lastNukeBreakTick = tickCount - nukerBreakInterval.get();
        }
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

        // 清理完成 → 直接放潜影盒
        clearBlocks.clear();
        clearIndex = 0;
        info("3x3x3空间清理完成，准备放置潜影盒");
        state = MiningState.PLACING_SHULKER;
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
        Item targetItem = Items.NETHERRACK;

        // V4.53 对齐 misaka x0235：放盒前先查背包满盒 → 有满盒直接去末影箱换盒（不把满盒放地上再挖）
        if (findFullTargetBoxSlot(targetItem) != -1) {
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
        Item target = Items.NETHERRACK;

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

        // 只搬满一组的下界岩；所有满组在同一个 tick 内 QUICK_MOVE 完（照 FO 自动搬运的 1 tick 批量）
        int moved = storeFullTargetStacksOneTick(h);
        if (moved == 0) {
            // 没有可存入的整组目标物品 → 存完，挖盒；零头留在背包，继续挖到满组再存
            mc.player.closeHandledScreen();
            info("背包中没有可存入的整组" + target.getName().getString() + "，挖掉潜影盒");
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

        storedInCurrentBox = true;
        debug("1 tick 存入 " + moved + " 组" + target.getName().getString());
        // 点击已在本 tick 全部发出；等 2 tick 让服务端回写，再判断盒满/是否还有满组
        waitTicks(MiningState.STORING_ITEMS, 2);
    }

    /**
     * 1 tick 批量存入满组目标物：只扫潜影盒界面的玩家背包区（27~62），
     * 跳过少于一组的目标物；所有能放下的满组一次 QUICK_MOVE 完，不再一组等 5 tick。
     *
     * <p>盒内容量用 {@link StoreSlotLogic#findTargetSlot} 逐组预留，避免 QUICK_MOVE
     * 只移动一部分或盒子装不下时反复空点。
     *
     * @return 本 tick 点击的组数
     */
    private int storeFullTargetStacksOneTick(ShulkerBoxScreenHandler h) {
        int[] boxCounts = new int[27];
        boolean[] boxHasTarget = new boolean[27];
        for (int i = 0; i < 27; i++) {
            ItemStack stack = h.getSlot(i).getStack();
            boxCounts[i] = stack.getCount();
            boxHasTarget[i] = !stack.isEmpty() && stack.getItem() == Items.NETHERRACK;
        }

        int moved = 0;
        int last = Math.min(63, h.slots.size());
        for (int screenSlot = 27; screenSlot < last; screenSlot++) {
            ItemStack stack = h.getSlot(screenSlot).getStack();
            if (stack.isEmpty() || stack.getItem() != Items.NETHERRACK) continue;
            if (!NetherrackTargetLogic.isFullGroup(stack.getCount(), stack.getMaxCount())) continue;
            int boxSlot = StoreSlotLogic.findTargetSlot(boxCounts, boxHasTarget, stack.getMaxCount(), stack.getCount());
            if (boxSlot == -1) break; // 盒内已放不下整组，剩下的留背包
            mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
            boxCounts[boxSlot] += stack.getCount(); // 本 tick 内预留容量，防同批多点
            moved++;
        }
        return moved;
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
        Item target = Items.NETHERRACK;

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
                // 光标现在拿着空盒，放回刚腾出的背包槽，避免关界面丢光标
                mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
                debug("末影箱已满，与槽位 " + emptyBoxInEc + " 的空潜影盒交换");
                mc.player.closeHandledScreen();
                storingToEnder = false;
                state = MiningState.MINING_ENDER_CHEST;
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
        if (mineBlockWithSilkTouch(minePos)) {
            info("潜影盒已挖掉，准备拾取");
            minePos = null;
            startPickup(PickupTarget.SHULKER_BOX);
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

        // ③ 进入拾取即 200 tick 固定倒计时，每 tick 递减
        pickupTimeoutTicks--;
        boolean wasShulker = pickupTargetType == PickupTarget.SHULKER_BOX;
        switch (PickupTimeoutLogic.decide(wasShulker, pickupTimeoutTicks)) {
            case WAIT -> {
                return;
            }
            case RETRY -> {
                info("拾取超时，重新开始挖掘");
                PathManagers.get().stop();
                pickupTargetType = null;
                state = MiningState.MINING;
                return;
            }
            case DISCONNECT -> {
                info("拾取潜影盒超时，自动断开连接");
                PathManagers.get().stop();
                pickupTargetType = null;
                disconnect("§c拾取潜影盒超时，自动断开连接");
                return;
            }
        }
    }

    /** 拾取完成公共收尾：有满盒先去末影箱换盒，否则回挖掘 */
    private void completePickup(PickupTarget done) {
        PathManagers.get().stop();
        info("拾取完成");
        pickupTargetType = null;
        pickupPathTicks = 0;
        pickupBaseCount = 0;

        if (findFullTargetBoxSlot(Items.NETHERRACK) != -1) {
            info("背包有满盒，先放置末影箱换空盒");
            state = MiningState.PLACING_ENDER_CHEST;
        } else {
            state = MiningState.MINING;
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

    // ================= 挖掘 / 放置 / 打开 =================

    /** 启动普通模式 Baritone 挖掘：目标下界岩，不锁 Y（写入下界完整高度 0~256） */
    private void startMining() {
        // 每次普通模式启动/切回/修镐或存盒恢复前都重新写入，防 Baritone 设置被其它模块改掉。
        // 普通模式不锁 Y：用下界完整高度 0~256，避免残留 6~256 / 修镐 10~117 的范围限制。
        PathManagers.get().setLavaAvoidance(true);
        PathManagers.get().setFootProtection(true);
        PathManagers.get().setMiningYRange(0, 256);
        appliedYRange = null;
        PathManagers.get().mine(Blocks.NETHERRACK);
    }

    /** 应用 Baritone Y 范围，范围变化才弹中文通知（作业 6~256 / 修镐石英 10~117） */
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

    /** 放置方块到 target（地面放置：点下方方块 UP 面）；放置旋转开关控制是否转头。
     *  放完恢复原热键槽：避免把末影箱/潜影盒换到手上时，把镐子挤进背包。 */
    private void placeBlockAt(BlockPos target, int invSlot) {
        if (mc.player == null || mc.world == null) return;
        int previousSelected = mc.player.getInventory().getSelectedSlot();
        boolean movedFromInventory = invSlot > 8 && invSlot != previousSelected;
        // 交换到快捷栏
        if (invSlot > 8) {
            InvUtils.move().from(invSlot).toHotbar(previousSelected);
        } else if (invSlot != previousSelected) {
            InvUtils.swap(invSlot, false);
            mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket(invSlot));
        }

        BlockPos below = target.down();
        if (placeRotate.get()) {
            InteractionUtils.interactBlockSafely(below, Direction.UP);
        } else {
            net.minecraft.util.hit.BlockHitResult hit = new net.minecraft.util.hit.BlockHitResult(
                new net.minecraft.util.math.Vec3d(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5),
                Direction.UP, below, false);
            mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hit);
        }

        // 放完把原物品（通常是镐子）换回手上，方块退回原背包槽
        if (movedFromInventory) {
            InvUtils.move().from(previousSelected).to(invSlot);
        } else if (invSlot != previousSelected) {
            InvUtils.swap(previousSelected, false);
            mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket(previousSelected));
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
        return NetherrackTargetLogic.isLowDurability(maxDamage, damage, threshold);
    }

    /** 背包槽 → ShulkerBox/GenericContainer 屏幕槽（主背包 27-53，热键 54-62） */
    public static int invSlotToContainerScreen(int invSlot) {
        return invSlot < 9 ? invSlot + 54 : invSlot + 18;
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
        int size = Math.min(36, mc.player.getInventory().size());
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
            // 满盒不能继续装，别当成可存储盒（满盒走末影箱流程）
            if (allTarget && isShulkerFullStack(s)) isAllTarget[i] = false;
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

    /** 主背包 9~35 是否至少有一整组目标物（少于一组不触发存盒） */
    private boolean hasFullTargetStack(Item item) {
        for (int i = 9; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.getItem() == item && NetherrackTargetLogic.isFullGroup(stack.getCount(), stack.getMaxCount())) {
                return true;
            }
        }
        return false;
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
        // 光标里的潜影盒放回刚腾出的背包槽，避免关界面时光标物品抢占当前热键槽（把镐子挤进背包）
        mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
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
     *  半径 1→32 球壳由近到远；安全点 Y 下限（主世界 -56 / 地狱 6）；
     *  候选必须处在 5x5x5 全安全实体区域（x0015 语义），保证 3x3x3 挖得开、有支撑。
     *  同层内取距离最近者。 */
    private BlockPos findSafeSpot() {
        BlockPos playerPos = mc.player.getBlockPos();
        int minCenterY = mc.world.getRegistryKey() == net.minecraft.world.World.NETHER ? 6 : -56;
        for (int r = 1; r <= 32; r++) {
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            for (int dx = -r; dx <= r; dx++) {
                for (int dy = -r; dy <= r; dy++) {
                    for (int dz = -r; dz <= r; dz++) {
                        // 球壳：至少一个坐标轴落在半径边界（misaka x0005 同款）
                        if (Math.abs(dx) < r && Math.abs(dy) < r && Math.abs(dz) < r) continue;
                        BlockPos p = playerPos.add(dx, dy, dz);
                        if (!isSafeSpotCandidate(p.getY(), minCenterY, isSolid5x5x5(p))) continue;
                        // 5x5x5 外再留 1 格岩浆缓冲，整片湖边不选安全点
                        if (hasLavaWithin(p, 3)) continue;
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
     *  安全点 Y 本身不低于下限 + 5x5x5 全安全实体 */
    public static boolean isSafeSpotCandidate(int candidateY, int minY, boolean solid5x5x5) {
        return candidateY >= minY && solid5x5x5;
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
                        || b == Blocks.GRAVEL || s.isReplaceable()
                        || b instanceof ShulkerBoxBlock || b == Blocks.ENDER_CHEST
                        || b == Blocks.CHEST || b == Blocks.TRAPPED_CHEST || b == Blocks.BARREL
                        || b == Blocks.SPAWNER) return false;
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
