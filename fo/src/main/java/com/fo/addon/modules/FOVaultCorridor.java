package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.ancient.core.AncientSearchLogic;
import com.fo.addon.ancient.core.AncientSeedStore;
import com.fo.addon.pathing.IPathManager;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.ManualDockSetting;
import com.fo.addon.utils.TrialChamberListSetting;
import com.fo.addon.utils.VaultEspLogic;
import com.fo.addon.utils.VaultPreviewLogic;
import com.fo.addon.vault.CorridorDigger;
import com.fo.addon.vault.CorridorAnnouncements;
import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorNetwork;
import com.fo.addon.vault.CorridorPlan;
import com.fo.addon.vault.CorridorShellPlanner;
import com.fo.addon.vault.FaceRetryLogic;
import com.fo.addon.vault.ManualDockStore;
import com.fo.addon.vault.TrialChainPlan;
import com.fo.addon.vault.TrialChamberRecord;
import com.fo.addon.vault.TrialChamberFieldScan;
import com.fo.addon.vault.TrialChamberStore;
import com.fo.addon.vault.TrialChamberVaultPredictor;
import com.fo.addon.vault.VaultCorridorCheckpointStore;
import com.fo.addon.vault.VaultConnectionEvidence;
import com.fo.addon.vault.VaultCorridorStore;
import com.fo.addon.vault.VaultGuardLogic;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.VaultBlock;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.EmptyChunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * FO 不详宝库盾构机（8.0p4）：一条 3 宽 2 高的高速，把 128 格内的不祥宝库串成一棵树。
 *
 * <p>核心行为（v6 方案 + 8.0p2 修复）：
 * <ul>
 *   <li>宝库永远在前进方向的右手列，宝库那一格永远不挖；</li>
 *   <li>挖到宝库那一层不停，跳过宝库格，标记已连，继续往前；</li>
 *   <li>每面 3 宽 × 2 高，先挖面、再整层换海晶灯地板，一面一验，验完才前进；</li>
 *   <li>地板放不下、走不到、液体封不住——暂停等人，不自动换下一个宝库；</li>
 *   <li>预先渲染默认开，只画蓝色规划线；渲染完成后点「开始」才出发；</li>
 *   <li>男中音去起点/去当前面允许挖、放，海晶灯+默认方块垫脚；</li>
 *   <li>26.1 全量种子推演补齐未加载区块里的整座试炼之地宝库；</li>
 *   <li>全部连完自动关闭模块。</li>
 * </ul>
 */
public class FOVaultCorridor extends Module {

    private enum Stage {
        RECORDING, READY, TRAVEL, POSITION, DIG, BUILD, CLEAN, WAIT_CHUNK, PAUSED, DONE
    }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgTrials = settings.createGroup("试炼之地");
    private final SettingGroup sgDock = settings.createGroup("手动接驳");
    private final SettingGroup sgDig = settings.createGroup("挖掘");
    private final SettingGroup sgSeed = settings.createGroup("种子");
    private final SettingGroup sgRender = settings.createGroup("渲染");

    private final Setting<Integer> scanRadius = sgGeneral.add(new IntSetting.Builder()
        .name("扫描半径")
        .description("搜索宝库的范围（格）。默认 128，只扫已加载区块。")
        .defaultValue(128)
        .range(32, 500)
        .sliderRange(32, 500)
        .visible(() -> false)
        .build());

    private final Setting<Double> rescanInterval = sgGeneral.add(new DoubleSetting.Builder()
        .name("重扫间隔")
        .description("多久重新扫描一遍已加载区块（秒）。")
        .defaultValue(2.0)
        .min(0.5)
        .max(10.0)
        .sliderMin(0.5)
        .sliderMax(10.0)
        .visible(() -> false)
        .build());

    private final Setting<Boolean> preview = sgGeneral.add(new BoolSetting.Builder()
        .name("预先渲染")
        .description("先画出整条通道；关掉只隐藏蓝色规划线，宝库和当前面照常显示。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> start = sgGeneral.add(new BoolSetting.Builder()
        .name("开始")
        .description("第一次渲染完成后点一下，男中音才出发挖掘；暂停后只认继续。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> pause = sgGeneral.add(new BoolSetting.Builder()
        .name("暂停")
        .description("立即暂停当前挖掘和走位，方便看卡在哪里；点「继续」接着干。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> resume = sgGeneral.add(new BoolSetting.Builder()
        .name("继续")
        .description("暂停后打开这一项，回到当前面接着挖；会自动复位。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> clearAbandoned = sgGeneral.add(new BoolSetting.Builder()
        .name("清空放弃记录")
        .description("清掉当前服务器记下的放弃宝库，重新预演；会自动复位。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> clearConnected = sgGeneral.add(new BoolSetting.Builder()
        .name("清空已连")
        .description("清掉当前服务器记下的已连宝库，重新预演；会自动复位。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> debugMode = sgGeneral.add(new BoolSetting.Builder()
        .name("调试模式")
        .description("默认关闭：所有播报和试炼之地列表都不显示坐标，只保留简短结果和操作提示。打开后才显示坐标、平面/脚高、具体方块、逐面施工与重试原因等详细播报；只在排查问题时开。")
        .defaultValue(false)
        .build());

    private final Setting<String> floorBlock = sgDig.add(new StringSetting.Builder()
        .name("地板方块")
        .description("原地板3格用的方块 id（空中放置），必须是可放置方块，默认海晶灯。")
        .defaultValue("minecraft:sea_lantern")
        .build());

    private final Setting<String> shellBlock = sgDig.add(new StringSetting.Builder()
        .name("外壳方块")
        .description("8.2p14 新增：道路外面一圈灯壳用什么方块，默认海晶灯；可改成别的可放置方块。")
        .defaultValue("minecraft:sea_lantern")
        .build());

    private final Setting<Boolean> replaceShellSolid = sgDig.add(new BoolSetting.Builder()
        .name("替换实心方块")
        .description("默认关：外壳目标格若已有其他实心方块就跳过不挖不换。打开：必须替换，先自写挖掘清掉再空中放置成外壳方块；宝库/容器等保护方块仍不挖。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> cleanAround = sgDig.add(new BoolSetting.Builder()
        .name("清理宝库周围")
        .description("每段挖到宝库后，把 26 邻格里的蜡烛、花盆、灯笼、铜格栅等全部挖掉；宝库本体和容器不动。")
        .defaultValue(true)
        .build());

    private final Setting<Integer> autoRetries = sgDig.add(new IntSetting.Builder()
        .name("自动重试次数")
        .description("男中音一面没做完、暂停或超时后自动重试几次；0 = 直接暂停等人。")
        .defaultValue(FaceRetryLogic.DEFAULT_RETRIES)
        .range(0, 10)
        .sliderRange(0, 10)
        .build());

    private final Setting<Integer> minFloor = sgDig.add(new IntSetting.Builder()
        .name("最少地板")
        .description("背包里至少要有多少个地板方块才开工。")
        .defaultValue(64)
        .range(0, 512)
        .sliderRange(0, 512)
        .build());

    private final Setting<Integer> pickPercent = sgDig.add(new IntSetting.Builder()
        .name("镐耐久下限")
        .description("镐剩余耐久低于这个百分比就换下一把。")
        .defaultValue(20)
        .range(5, 80)
        .sliderRange(5, 80)
        .build());

    private final Setting<Double> reach = sgDig.add(new DoubleSetting.Builder()
        .name("可及距离")
        .description("自写挖/空中放置的客户端手长闸门，默认4.5；实机若反作弊更严可往下调（最低1.5），硬上限4.5。")
        .defaultValue(4.5)
        .min(1.5)
        .max(4.5)
        .sliderMin(1.5)
        .sliderMax(4.5)
        .build());

    private final Setting<Integer> stuckTicks = sgDig.add(new IntSetting.Builder()
        .name("卡住判定")
        .description("连续多少游戏刻没有一块挖掉就判卡住。")
        .defaultValue(60)
        .range(20, 200)
        .sliderRange(20, 200)
        .build());

    private final Setting<Boolean> autoWalk = sgDig.add(new BoolSetting.Builder()
        .name("自动前进")
        .description("一面挖完自动往前走一格。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> stepMode = sgDig.add(new BoolSetting.Builder()
        .name("单步")
        .description("每挖一块停一下，方便盯着看。")
        .defaultValue(false)
        .build());

    private final Setting<String> seedSetting = sgSeed.add(new StringSetting.Builder()
        .name("种子")
        .description("试炼之地推演用的世界种子，和古城同一个种子。")
        .defaultValue("-7346913998703726680")
        .build());

    private final Setting<Boolean> applySeed = sgSeed.add(new BoolSetting.Builder()
        .name("应用种子")
        .description("保存输入框里的种子，之后开模块自动使用；会自动复位。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> predict = sgSeed.add(new BoolSetting.Builder()
        .name("种子推演")
        .description("用种子推算未加载区块里整座试炼之地的不详宝库。")
        .defaultValue(true)
        .visible(() -> false)
        .build());

    private final Setting<SettingColor> vaultColor = sgRender.add(new ColorSetting.Builder()
        .name("宝库颜色")
        .description("还没连上的宝库颜色。")
        .defaultValue(new SettingColor(255, 210, 40, 220))
        .build());

    private final Setting<SettingColor> predictedColor = sgRender.add(new ColorSetting.Builder()
        .name("预测颜色")
        .description("全量种子推演出来、还没实地确认的宝库颜色。")
        .defaultValue(new SettingColor(255, 240, 120, 180))
        .visible(() -> false)
        .build());

    private final Setting<SettingColor> targetColor = sgRender.add(new ColorSetting.Builder()
        .name("当前目标")
        .description("正在挖向的宝库颜色。")
        .defaultValue(new SettingColor(255, 120, 30, 240))
        .build());

    private final Setting<SettingColor> startColor = sgRender.add(new ColorSetting.Builder()
        .name("起点颜色")
        .description("起点宝库的颜色，额外带一个 3×3×3 白框。")
        .defaultValue(new SettingColor(255, 255, 255, 240))
        .build());

    private final Setting<SettingColor> connectedColor = sgRender.add(new ColorSetting.Builder()
        .name("已连颜色")
        .description("已经连上的宝库颜色。")
        .defaultValue(new SettingColor(80, 255, 120, 220))
        .build());

    private final Setting<SettingColor> abandonedColor = sgRender.add(new ColorSetting.Builder()
        .name("放弃颜色")
        .description("放弃的宝库颜色。")
        .defaultValue(new SettingColor(255, 70, 70, 220))
        .build());

    private final Setting<Boolean> renderVault = sgRender.add(new BoolSetting.Builder()
        .name("渲染宝库")
        .description("把所有宝库画成实心方块；关掉只隐藏方块，不影响扫描和施工。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> renderRoute = sgRender.add(new BoolSetting.Builder()
        .name("渲染路线")
        .description("画 3 宽 2 高通道轮廓；8.2p2 起每个面只画一个整框，不再逐格小方块。")
        .defaultValue(true)
        .build());

    private final Setting<SettingColor> routeColor = sgRender.add(new ColorSetting.Builder()
        .name("路线颜色")
        .description("预先渲染的 3 宽 2 高通道轮廓颜色。")
        .defaultValue(new SettingColor(255, 255, 255, 230))
        .visible(renderRoute::get)
        .build());

    private final Setting<Boolean> renderFace = sgRender.add(new BoolSetting.Builder()
        .name("渲染当前面")
        .description("把正在挖的那一面 3×2 方块画成白框。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> renderFloor = sgRender.add(new BoolSetting.Builder()
        .name("渲染地板")
        .description("画 3 格宽的海晶灯地板带。默认开，这是判断路线走向的主要参照。")
        .defaultValue(true)
        .build());

    private final Setting<SettingColor> floorColor = sgRender.add(new ColorSetting.Builder()
        .name("地板颜色")
        .description("预先渲染画的 3 格宽海晶灯地板带。")
        .defaultValue(new SettingColor(0, 160, 255, 120))
        .visible(renderFloor::get)
        .build());

    private final Setting<SettingColor> faceColor = sgRender.add(new ColorSetting.Builder()
        .name("当前面颜色")
        .description("正在挖的那一面 3×2 方块框。")
        .defaultValue(new SettingColor(255, 255, 255, 200))
        .build());

    // 预先渲染统一只画方框线，不填色，避免挡住视野。

    // ==================== 扫描状态 ====================

    private final Map<Long, VaultEspLogic.Hit> hits = new HashMap<>();
    private final Set<Long> seenInPass = new HashSet<>();
    private final List<long[]> pendingChunks = new ArrayList<>();
    private int pendingCursor;
    private long nextPassAtMs;
    private boolean passCompleteOnce;
    private boolean rootMarked;
    private long nextGateNoticeMs;
    private Object lastDimension;

    // ==================== 种子推演 ====================

    private final AncientSeedStore seedStore = new AncientSeedStore();
    private Long manualSeed;
    private final Map<Long, TrialChamberVaultPredictor.PredictedVault> predicted = new LinkedHashMap<>();
    private long lastPredictAtMs;
    private int lastPredictX = Integer.MIN_VALUE;
    private int lastPredictZ = Integer.MIN_VALUE;
    private int lastPredictRadius = -1;
    private int predictedNotified;
    private CompletableFuture<List<TrialChamberVaultPredictor.PredictedVault>> predictFuture;
    private long predictToken;
    private long predictionAppliedToken = -1;

    // ==================== 组网 / 施工状态 ====================

    private final CorridorDigger digger = new CorridorDigger();
    private VaultCorridorStore store = new VaultCorridorStore();
    private TrialChamberStore chamberStore = new TrialChamberStore();
    private ManualDockStore dockStore = new ManualDockStore();
    /** 本份全局图纸里被识别为“内部已完工接驳站”的宝库坐标；到站不重复记账/清理。 */
    private final Set<Long> dockingStationKeys = new HashSet<>();
    private final TrialChamberListSetting trialList;
    private final ManualDockSetting manualDock;
    private ManualDockStore.Anchors manualAnchors = ManualDockStore.Anchors.NONE;

    private Stage stage = Stage.RECORDING;
    private List<CorridorNetwork.Node> nodes = new ArrayList<>();
    private List<CorridorNetwork.Step> steps = new ArrayList<>();
    private int rootIndex = -1;
    /** 当前全局图纸里实际参与的试炼之地座数（已连完/放弃的空号会跳过）。 */
    private int planChambers;
    private int stepIndex;
    private int currentNode = -1;

    private CorridorGeometry.Route route;
    private List<CorridorGeometry.Face> faces = new ArrayList<>();
    private int faceIndex;
    private CorridorNetwork.Node targetNode;
    private Object routeDimension;

    /**
     * 预演时一次算死的整份图纸，按 stepIndex 对齐；施工只照它挖，不再按玩家位置重算。
     * 元素可能是 null（这一段规划失败），那时会退化成现场规划并置 planFrozen=false。
     */
    private final List<CorridorGeometry.Route> plannedRoutes = new ArrayList<>();
    private List<CorridorGeometry.Face> shellPlanFaces;
    private List<CorridorShellPlanner.FaceTargets> shellPlan = List.of();
    private final List<double[]> previewShell = new ArrayList<>();
    /** 图纸第一段的起点（预演时定死，施工沿用）。 */
    private BlockPos planAnchor;
    private boolean planFrozen;
    private String lastCheckpointSignature = "";

    private BlockPos travelGoal;
    private int travelTicks;
    private BlockPos positionGoal;
    private int positionTicks;
    private int buildTicks;
    private int faceRetryCount;
    private int buildSettleTicks;
    private int plannedFloorCount;
    private int chunkWaitTicks;
    private boolean repositionForFace;
    private boolean cleanedEdge;
    private int cleanTicks;
    private int legacyRecheckTicks;
    private int suffixRepairAttempts;
    private final Set<Long> repairTriedObstacles = new HashSet<>();

    private final List<double[]> previewFloors = new ArrayList<>();
    private final List<double[]> previewTunnels = new ArrayList<>();
    private final Set<String> previewKeys = new HashSet<>();
    private boolean networkBuilt;
    private boolean renderReady;
    private boolean startedOnce;
    private boolean tunnelTravel;
    private boolean walkOnly;
    private boolean pendingDisable;
    private long lastPauseNoticeMs;
    private String manualReason = "";
    private String manualBrief = "";

    public FOVaultCorridor() {
        super(AddonTemplate.CATEGORY, "FO 不详宝库盾构机",
            "手动记录 1~10 座试炼之地，3 宽 2 高通道把不详宝库串成一条链，地板铺海晶灯。");

        store = VaultCorridorStore.load();
        chamberStore = TrialChamberStore.load();
        dockStore = ManualDockStore.load();
        trialList = sgTrials.add(new TrialChamberListSetting.Builder()
            .name("试炼之地列表")
            .description("依次到 1~10 号试炼之地加载区块后点「确定当前位置」；每记录一座自动预演，每行右侧的「删除」可删任意号。")
            .headerText(this::trialHeader)
            .rowLines(this::trialLines)
            .footerText(this::trialFooter)
            .confirmAction(this::recordCurrentChamber)
            .removeAtAction(this::removeChamberAt)
            .removeLastAction(this::removeLastChamber)
            .clearAction(this::clearChamberList)
            .build());

        manualDock = sgDock.add(new ManualDockSetting.Builder()
            .name("手动接驳点")
            .description("可选：站在海晶灯（当前地板方块）上记录手动出发点或手动接入点。两个都不选时沿用自动接驳；按服务器+维度保存，并随冻结图纸/断点恢复。")
            .startSelected(() -> dockStore.anchors(currentScope()).hasStart())
            .endSelected(() -> dockStore.anchors(currentScope()).hasEnd())
            .startStatus(() -> manualPointStatus(dockStore.anchors(currentScope()).hasStart()))
            .endStatus(() -> manualPointStatus(dockStore.anchors(currentScope()).hasEnd()))
            .summary(this::manualRouteSummary)
            .recordStart(this::recordManualStart)
            .clearStart(this::clearManualStart)
            .recordEnd(this::recordManualEnd)
            .clearEnd(this::clearManualEnd)
            .build());

        FoStopKey.install(this);
    }

    // ==================== 播报（8.2p11：默认不带坐标） ====================

    /** 正常播报：始终显示；调试模式关闭时输出前再兜底去掉任何坐标片段。 */
    private void notify(String format, Object... args) {
        if (debugMode.get()) {
            info(format, args);
            return;
        }
        String message = args == null || args.length == 0
            ? format : String.format(Locale.ROOT, format, args);
        info("%s", CorridorAnnouncements.redactCoordinates(message));
    }

    /** 调试播报：只有打开「调试模式」才发到聊天栏；坐标和逐面详情只能走这里。 */
    private void debugInfo(String format, Object... args) {
        if (!debugMode.get()) {
            return;
        }
        info("[调试] " + format, args);
    }

    /** 暂停播报用：调试模式给详细原因；正常模式只给不含坐标的简短原因。 */
    private String pauseReasonForChat() {
        if (debugMode.get()) {
            return manualReason;
        }
        return manualBrief.isEmpty() ? CorridorAnnouncements.briefReason(manualReason) : manualBrief;
    }

    @Override
    public void onActivate() {
        store = VaultCorridorStore.load();
        chamberStore = TrialChamberStore.load();
        dockStore = ManualDockStore.load();
        loadSeed();
        resetAll();
        lastDimension = mc.world == null ? null : mc.world.getRegistryKey();
        if (mc.world != null) {
            VaultCorridorCheckpointStore.Data checkpoint = VaultCorridorCheckpointStore.load();
            if (checkpoint != null && restoreCheckpoint(checkpoint)) {
                return;
            }
        }
        if (mc.world != null && (!chamberStore.chambers(currentScope()).isEmpty()
            || dockStore.hasAny(currentScope()))) {
            rebuildManualPlan();
        } else {
            stage = Stage.RECORDING;
            notify("手动选择试炼之地：请到 1 号试炼之地并加载区块，打开设置页「试炼之地」点「确定当前位置（记录下一号）」。");
        }
    }

    @Override
    public void onDeactivate() {
        digger.stop();
        PathManagers.get().stopBuilding();
        PathManagers.get().stop();
        PathManagers.get().endTunnelTravel();
        PathManagers.get().endWalkOnly();
        tunnelTravel = false;
        walkOnly = false;
        predictToken++;
        predictFuture = null;
        saveCheckpoint(true);
        store.saveIfDirty();
        chamberStore.saveIfDirty();
        dockStore.saveIfDirty();
        stage = Stage.RECORDING;
    }

    private boolean canResume() {
        return route != null && targetNode != null && !faces.isEmpty()
            && faceIndex >= 0 && faceIndex < faces.size()
            && Objects.equals(routeDimension, mc.world == null ? null : mc.world.getRegistryKey())
            && !dockingStationKeys.contains(BlockPos.asLong(targetNode.x(), targetNode.y(), targetNode.z()));
    }

    private void loadSeed() {
        seedStore.setSeed(AncientSeedStore.load().seed());
        manualSeed = seedStore.seed();
        if (manualSeed == null) {
            try {
                manualSeed = AncientSearchLogic.parseSeedInput(seedSetting.get().trim());
            } catch (RuntimeException e) {
                manualSeed = null;
            }
        }
    }

    /** 清掉种子推演的缓存/在途任务，下一次扫描会重新全量推演。 */
    private void resetPrediction() {
        predicted.clear();
        predictToken++;
        predictionAppliedToken = -1;
        predictFuture = null;
        lastPredictAtMs = 0;
        lastPredictX = Integer.MIN_VALUE;
        lastPredictZ = Integer.MIN_VALUE;
        lastPredictRadius = -1;
        predictedNotified = 0;
    }

    private void resetAll() {
        hits.clear();
        seenInPass.clear();
        pendingChunks.clear();
        pendingCursor = 0;
        nextPassAtMs = 0;
        passCompleteOnce = false;
        lastDimension = null;
        resetPrediction();
        resetNetwork();
        stage = Stage.RECORDING;
        pendingDisable = false;
        lastPauseNoticeMs = 0;
        manualReason = "";
        manualBrief = "";
        digger.stop();
        PathManagers.get().stop();
    }

    private void resetScan() {
        hits.clear();
        seenInPass.clear();
        pendingChunks.clear();
        pendingCursor = 0;
        nextPassAtMs = 0;
        passCompleteOnce = false;
    }

    private void resetNetwork() {
        nodes = new ArrayList<>();
        steps = new ArrayList<>();
        rootIndex = -1;
        stepIndex = 0;
        currentNode = -1;
        cleanedEdge = false;
        cleanTicks = 0;
        suffixRepairAttempts = 0;
        legacyRecheckTicks = 0;
        repairTriedObstacles.clear();
        route = null;
        faces = new ArrayList<>();
        faceIndex = 0;
        targetNode = null;
        routeDimension = null;
        previewFloors.clear();
        previewShell.clear();
        previewTunnels.clear();
        previewKeys.clear();
        dockingStationKeys.clear();
        manualAnchors = ManualDockStore.Anchors.NONE;
        plannedRoutes.clear();
        planAnchor = null;
        planFrozen = false;
        lastCheckpointSignature = "";
        networkBuilt = false;
        renderReady = false;
        startedOnce = false;
        tunnelTravel = false;
        walkOnly = false;
        PathManagers.get().endTunnelTravel();
        PathManagers.get().endWalkOnly();
        rootMarked = false;
        predictedNotified = 0;
        travelGoal = null;
        travelTicks = 0;
        positionGoal = null;
        positionTicks = 0;
        buildTicks = 0;
        faceRetryCount = 0;
        buildSettleTicks = 0;
        chunkWaitTicks = 0;
        plannedFloorCount = 0;
        planChambers = 0;
        digger.stop();
        PathManagers.get().stopBuilding();
    }

    // ==================== tick ====================

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.world == null || mc.player == null) {
            return;
        }
        handleSettings();

        Object dimension = mc.world.getRegistryKey();
        if (!Objects.equals(dimension, lastDimension)) {
            lastDimension = dimension;
            predicted.clear();
            resetNetwork();
            stage = Stage.RECORDING;
            notify("维度变了，已切换到该维度的试炼之地列表。");
            rebuildManualPlan();
        }

        switch (stage) {
            case RECORDING -> {
                // 等玩家点「确定当前位置」记录下一座试炼之地。
            }
            case READY -> {
                // 只等「开始」；预先渲染开关不再负责出发，避免关掉渲染就自动开挖。
            }
            case TRAVEL -> tickTravel();
            case POSITION -> tickPosition();
            case DIG -> tickDig();
            case BUILD -> tickBuild();
            case CLEAN -> tickClean();
            case WAIT_CHUNK -> tickWaitChunk();
            case PAUSED -> {
                if (System.currentTimeMillis() - lastPauseNoticeMs > 5000) {
                    lastPauseNoticeMs = System.currentTimeMillis();
                    notify("暂停中：%s。处理完点「继续」。", pauseReasonForChat());
                }
            }
            case DONE -> {
                if (pendingDisable) {
                    pendingDisable = false;
                    mc.execute(this::toggle);
                }
            }
            default -> {
            }
        }
        // 含未核实推演点的旧记录暂不出图；保持模块开启并走到现场加载区块后，自动重扫并立即重建真实路线。
        if (legacyRecheckTicks > 0 && !startedOnce
            && (stage == Stage.RECORDING || stage == Stage.READY)) {
            legacyRecheckTicks--;
            if (legacyRecheckTicks == 0) {
                String scope = currentScope();
                if (scope != null) {
                    ReconciledChambers checked = reconcileLegacyChambers(scope, true);
                    if (checked.changed()) {
                        rebuildManualPlan();
                    } else if (checked.waitingForField() > 0) {
                        legacyRecheckTicks = 40;
                    }
                }
            }
        }
        saveCheckpoint(false);
    }

    private void handleSettings() {
        if (applySeed.get()) {
            applySeed.set(false);
            String text = seedSetting.get().trim();
            if (text.isEmpty()) {
                manualSeed = null;
                seedStore.setSeed(null);
                seedStore.save();
                notify("已清除种子。");
            } else {
                try {
                    manualSeed = AncientSearchLogic.parseSeedInput(text);
                    seedStore.setSeed(manualSeed);
                    boolean saved = seedStore.save();
                    notify("已应用种子 %s%s。", text, saved ? "" : "（保存失败，本次有效）");
                } catch (RuntimeException e) {
                    notify("种子解析失败：%s", e.getMessage());
                }
            }
            predicted.clear();
            resetNetwork();
            stage = Stage.RECORDING;
            rebuildManualPlan();
        }
        if (start.get()) {
            start.set(false);
            if (stage == Stage.READY && renderReady && !startedOnce) {
                if (planAnchor == null
                    || mc.player.getBlockPos().getSquaredDistance(planAnchor) > 32.0 * 32.0) {
                    if (debugMode.get()) {
                        debugInfo("请回到 1 号试炼之地起点 (%d,%d,%d) 附近再点「开始」。",
                            planAnchor == null ? 0 : planAnchor.getX(),
                            planAnchor == null ? 0 : planAnchor.getY(),
                            planAnchor == null ? 0 : planAnchor.getZ());
                    } else {
                        notify("请回到 1 号试炼之地起点附近再点「开始」。");
                    }
                } else if (!planFrozen) {
                    notify("当前图纸还有段没规划成功，检查预演后再点「开始」。");
                } else {
                    int haveFloor = countFloor();
                    if (plannedFloorCount > 0 && haveFloor < plannedFloorCount) {
                        notify("提示：预演预计需要约 %d 个地板方块，背包目前只有 %d 个；不够时男中音会暂停。",
                            plannedFloorCount, haveFloor);
                    }
                    if (gateOk()) {
                        startTravel();
                    } else {
                        pauseManual(gateReason());
                    }
                }
            } else if (stage == Stage.PAUSED) {
                notify("暂停中只认「继续」，点「开始」不会重新出发。");
            } else if (startedOnce) {
                notify("已经出发过了；暂停后请点「继续」。");
            } else {
                notify("还没有可施工的图纸：先记录至少 1 座试炼之地并等预演完成，再点「开始」。");
            }
        }
        if (pause.get()) {
            pause.set(false);
            if (stage == Stage.TRAVEL || stage == Stage.POSITION || stage == Stage.DIG
                || stage == Stage.BUILD) {
                pauseManual("手动暂停：" + currentWorkLabel());
            } else if (stage == Stage.PAUSED) {
                notify("已经在暂停中：%s。点「继续」接着干。", pauseReasonForChat());
            } else {
                notify("当前没有正在进行的挖掘或走位，不需要暂停。");
            }
        }
        if (resume.get()) {
            resume.set(false);
            if (stage == Stage.PAUSED || digger.isPaused()) {
                resumeManual();
            } else {
                notify("当前没有暂停的挖掘。");
            }
        }
        if (clearAbandoned.get()) {
            clearAbandoned.set(false);
            int removed = store.clearAbandoned(currentScope());
            store.saveIfDirty();
            predicted.clear();
            resetNetwork();
            stage = Stage.RECORDING;
            rebuildManualPlan();
            notify("已清空 %d 条放弃记录，已重新预演。", removed);
        }
        if (clearConnected.get()) {
            clearConnected.set(false);
            int removed = store.clearConnected(currentScope());
            boolean saved = store.saveIfDirty();
            predicted.clear();
            resetNetwork();
            stage = Stage.RECORDING;
            rebuildManualPlan();
            notify("已清空 %d 条已连记录%s，已重新预演。", removed, saved ? "" : "（保存失败，本次有效）");
        }
    }

    /** 给手动暂停的详细原因（仅调试模式显示）带上当前工作面/走位坐标，正常模式由 briefReason 去掉坐标。 */
    private String currentWorkLabel() {
        if (stage == Stage.TRAVEL && travelGoal != null) {
            return "去起点 " + travelGoal.toShortString();
        }
        if (stage == Stage.POSITION && positionGoal != null) {
            return "回站位 " + positionGoal.toShortString();
        }
        if (faceIndex >= 0 && faceIndex < faces.size()) {
            CorridorGeometry.Face face = faces.get(faceIndex);
            return "第 " + (faceIndex + 1) + "/" + faces.size() + " 面，平面 "
                + face.plane() + "，脚高 " + face.footY();
        }
        if (targetNode != null) {
            return "目标宝库 (" + targetNode.x() + "," + targetNode.y() + "," + targetNode.z() + ")";
        }
        return "当前没有明确坐标";
    }

    private void resumeManual() {
        manualReason = "";
        manualBrief = "";
        if (cleanedEdge) {
            // 清理宝库周围时被暂停：剩下的不挖了，直接推进到下一段。
            cleanedEdge = false;
            PathManagers.get().stopBuilding();
            advanceEdge();
            return;
        }
        if (route != null && !faces.isEmpty() && faceIndex >= 0 && faceIndex < faces.size()) {
            if (!gateOk()) {
                pauseManual(gateReason());
                return;
            }
            resumeCurrentFace();
            return;
        }
        if (targetNode != null) {
            beginEdge();
            return;
        }
        if (rootIndex >= 0 && rootIndex < nodes.size()) {
            digger.stop();
            startTravel();
            return;
        }
        resetScan();
        resetNetwork();
        stage = Stage.RECORDING;
        notify("没有可续的进度，已回到试炼之地记录模式。");
    }

    private void resumeCurrentFace() {
        digger.stop();
        faceRetryCount = 0;
        buildSettleTicks = 0;
        CorridorGeometry.Face face = faces.get(faceIndex);
        int[] stand = CorridorGeometry.standPos(face);
        positionGoal = new BlockPos(stand[0], stand[1], stand[2]);
        positionTicks = 0;
        repositionForFace = true;
        stage = Stage.POSITION;
        if (!travelWalk(positionGoal)) return;
        debugInfo("回到当前面挖掘位 (%d,%d,%d)。", positionGoal.getX(), positionGoal.getY(), positionGoal.getZ());
    }

    private void pauseManual(String reason) {
        pauseManual(reason, null);
    }

    /**
     * @param reason 详细原因（调试模式显示，可含坐标/内部方块名）
     * @param brief  正常模式的简短安全原因（不含坐标）；null 时由 {@link CorridorAnnouncements#briefReason} 生成
     */
    private void pauseManual(String reason, String brief) {
        String detail = reason == null ? "未知原因" : reason;
        String safe = brief == null ? CorridorAnnouncements.briefReason(detail) : brief;
        if (stage == Stage.PAUSED && detail.equals(manualReason)) {
            manualBrief = safe;
            return;
        }
        manualReason = detail;
        manualBrief = safe;
        digger.stop();
        PathManagers.get().stopBuilding();
        PathManagers.get().stop();
        PathManagers.get().endTunnelTravel();
        PathManagers.get().endWalkOnly();
        tunnelTravel = false;
        walkOnly = false;
        stage = Stage.PAUSED;
        lastPauseNoticeMs = System.currentTimeMillis();
        notify("暂停：%s。处理完点「继续」。", pauseReasonForChat());
    }

    // ==================== 扫描 ====================

    private void scanTick() {
        if (pendingChunks.isEmpty() && System.currentTimeMillis() >= nextPassAtMs) {
            startPass();
        }
        if (pendingChunks.isEmpty()) {
            return;
        }

        long start = System.nanoTime();
        long budget = 2_000_000L;
        int processed = 0;
        while (pendingCursor < pendingChunks.size() && processed < 32) {
            if (processed > 0 && VaultEspLogic.budgetSpent(System.nanoTime() - start, budget)) {
                break;
            }
            long[] chunk = pendingChunks.get(pendingCursor++);
            scanChunk((int) chunk[0], (int) chunk[1]);
            processed++;
        }
        if (pendingCursor >= pendingChunks.size()) {
            pendingChunks.clear();
            pendingCursor = 0;
            hits.keySet().retainAll(seenInPass);
            prunePredicted();
            nextPassAtMs = System.currentTimeMillis()
                + (long) Math.max(500.0, rescanInterval.get() * 1000.0);
            passCompleteOnce = true;
        }
    }

    private void startPass() {
        seenInPass.clear();
        pendingChunks.clear();
        pendingCursor = 0;

        double radius = scanRadius.get();
        double r2 = radius * radius;
        int chunkRadius = (int) Math.ceil(radius / 16.0);
        int playerChunkX = mc.player.getBlockX() >> 4;
        int playerChunkZ = mc.player.getBlockZ() >> 4;
        double px = mc.player.getX();
        double pz = mc.player.getZ();

        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                int cx = playerChunkX + dx;
                int cz = playerChunkZ + dz;
                double centerX = (cx << 4) + 8.0;
                double centerZ = (cz << 4) + 8.0;
                double ddx = centerX - px;
                double ddz = centerZ - pz;
                if (ddx * ddx + ddz * ddz > r2) {
                    continue;
                }
                if (!mc.world.getChunkManager().isChunkLoaded(cx, cz)) {
                    continue;
                }
                pendingChunks.add(new long[]{cx, cz});
            }
        }
        if (pendingChunks.isEmpty()) {
            nextPassAtMs = System.currentTimeMillis() + 1000L;
        }
    }

    private void scanChunk(int cx, int cz) {
        Chunk chunk = mc.world.getChunk(cx, cz);
        if (chunk == null || chunk instanceof EmptyChunk) {
            return;
        }

        ChunkSection[] sections = chunk.getSectionArray();
        int bottomY = mc.world.getBottomY();
        for (int i = 0; i < sections.length; i++) {
            ChunkSection section = sections[i];
            if (section == null || section.isEmpty()) {
                continue;
            }
            if (!section.hasAny(state -> state.isOf(Blocks.VAULT))) {
                continue;
            }

            int baseY = bottomY + i * 16;
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (!isOminous(state)) {
                            continue;
                        }
                        BlockPos pos = new BlockPos((cx << 4) + x, baseY + y, (cz << 4) + z);
                        BlockState worldState;
                        try {
                            worldState = mc.world.getBlockState(pos);
                        } catch (RuntimeException e) {
                            continue;
                        }
                        if (!isOminous(worldState)) {
                            continue;
                        }
                        long key = pos.asLong();
                        hits.put(key, new VaultEspLogic.Hit(pos.getX(), pos.getY(), pos.getZ()));
                        seenInPass.add(key);
                    }
                }
            }
        }
    }

    private static boolean isOminous(BlockState state) {
        return state != null
            && state.isOf(Blocks.VAULT)
            && Boolean.TRUE.equals(state.get(VaultBlock.OMINOUS));
    }

    // ==================== 种子推演 ====================

    private void predictTick() {
        if (!predict.get()) {
            predictToken++;
            predictFuture = null;
            if (!predicted.isEmpty()) {
                predicted.clear();
            }
            return;
        }
        Long seed = currentSeed();
        if (seed == null || mc.player == null) {
            predicted.clear();
            return;
        }
        if (predictFuture != null && !predictFuture.isDone()) {
            return;
        }
        long now = System.currentTimeMillis();
        int px = mc.player.getBlockX();
        int pz = mc.player.getBlockZ();
        int radius = scanRadius.get();
        boolean moved = Math.abs(px - lastPredictX) > 16 || Math.abs(pz - lastPredictZ) > 16
            || radius != lastPredictRadius;
        if (!moved && now - lastPredictAtMs < 5000) {
            return;
        }
        lastPredictAtMs = now;
        lastPredictX = px;
        lastPredictZ = pz;
        lastPredictRadius = radius;

        long token = ++predictToken;
        predictionAppliedToken = -1;
        predictFuture = CompletableFuture.supplyAsync(() ->
            TrialChamberVaultPredictor.predictAll(seed, px, pz, radius));
        predictFuture.whenComplete((list, error) -> {
            if (mc != null) {
                mc.execute(() -> applyPrediction(token, list, error));
            }
        });
    }

    /** 后台全量推演完成，回主线程合并；已加载区块仍以实地扫描为准。 */
    private void applyPrediction(long token, List<TrialChamberVaultPredictor.PredictedVault> list,
                                 Throwable error) {
        if (token != predictToken) {
            return;
        }
        predictFuture = null;
        predictionAppliedToken = token;
        if (error != null) {
            if (predictedNotified >= 0) {
                predictedNotified = -1;
                debugInfo("全量种子推演失败：%s（只靠实地扫描继续）", error.getMessage());
            }
            return;
        }
        Map<Long, TrialChamberVaultPredictor.PredictedVault> next = new LinkedHashMap<>();
        String scope = currentScope();
        for (TrialChamberVaultPredictor.PredictedVault v : list) {
            if (store.isConnected(scope, v.x(), v.y(), v.z())
                || store.isAbandoned(scope, v.x(), v.y(), v.z())) {
                continue;
            }
            if (hits.containsKey(v.key())) {
                continue;
            }
            // 已加载的区块以实地扫描为准；预测只在没加载的地方补位
            if (mc.world != null && mc.world.getChunkManager().isChunkLoaded(v.x() >> 4, v.z() >> 4)) {
                continue;
            }
            next.put(v.key(), v);
        }
        predicted.clear();
        predicted.putAll(next);
        if (!predicted.isEmpty() && predictedNotified != predicted.size()) {
            predictedNotified = predicted.size();
            debugInfo("全量种子推演：整座试炼之地共 %d 个未加载不详宝库。", predicted.size());
        }
    }

    private Long currentSeed() {
        if (manualSeed != null) {
            return manualSeed;
        }
        try {
            return AncientSearchLogic.parseSeedInput(seedSetting.get().trim());
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 已加载区块里实地没扫到，就判预测失败，别让路线一直往空处挖。 */
    private void prunePredicted() {
        if (predicted.isEmpty()) {
            return;
        }
        predicted.values().removeIf(v -> {
            int cx = v.x() >> 4;
            int cz = v.z() >> 4;
            return mc.world.getChunkManager().isChunkLoaded(cx, cz) && !hits.containsKey(v.key());
        });
    }

    // ==================== 手动试炼之地（8.2p1） ====================

    private String trialHeader() {
        String scope = currentScope();
        int count = scope == null ? 0 : chamberStore.count(scope);
        return "已记录 " + count + " / " + TrialChamberStore.MAX_CHAMBERS + " 座试炼之地";
    }

    private List<String> trialLines() {
        String scope = currentScope();
        if (scope == null) {
            return List.of();
        }
        List<TrialChamberRecord> records = chamberStore.chambers(scope);
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            TrialChamberRecord r = records.get(i);
            int available = 0;
            int connected = 0;
            ConnectionInspection inspected = inspectConnections(scope, r, false);
            for (int vi = 0; vi < r.vaults().size(); vi++) {
                TrialChamberRecord.Vault v = r.vaults().get(vi);
                if (inspected.connected()[vi]) {
                    connected++;
                } else if (!store.isAbandoned(scope, v.x(), v.y(), v.z())) {
                    available++;
                }
            }
            String status;
            if (available > 0) {
                status = "可用 " + available + " 个";
            } else if (connected > 0) {
                status = "内部已连完（可作接驳站，已连 " + connected + " 个）";
            } else {
                status = "无可用宝库（均已放弃）";
            }
            String verifiedText = r.fullyFieldVerified()
                ? "现场实扫确认 " + r.verifiedCount() + " 个"
                : (debugMode.get()
                    ? "旧记录未核对（当时仅命中 " + r.verifiedCount() + "/" + r.vaultCount() + "，加载该区域后自动按实扫纠正）"
                    : "旧记录未核对（加载该区域后自动按实扫纠正）");
            String chunkText = debugMode.get()
                ? "起点区块 (" + r.startChunkX() + "," + r.startChunkZ() + ")｜" : "";
            lines.add((i + 1) + " 号｜" + chunkText + "真实不祥宝库 " + r.vaultCount()
                + " 个｜" + verifiedText + "｜" + status);
        }
        return lines;
    }

    private String trialFooter() {
        String scope = currentScope();
        if (scope == null) {
            return "";
        }
        List<TrialChamberRecord> records = chamberStore.chambers(scope);
        if (startedOnce) {
            return "施工中/断点已恢复：每行右侧「删除」仍可用，会先停止当前施工并按新列表重排；记录与清空请先停模块。";
        }
        if (records.isEmpty()) {
            return "到 1 号试炼之地加载区块后点「确定当前位置（记录下一号）」。";
        }
        Long seed = currentSeed();
        Long stored = chamberStore.seed(scope);
        if (seed == null) {
            return "先填写「种子」并点「应用种子」。";
        }
        if (stored != null && stored.longValue() != seed.longValue()) {
            return "当前种子与已记录列表不一致：恢复原种子或清空列表重新记录。";
        }
        if (records.size() >= TrialChamberStore.MAX_CHAMBERS) {
            return "已满 10 号；可看全局预演，或清空列表重新选。";
        }
        return "请前往 " + (records.size() + 1) + " 号试炼之地并加载区块；到了再点「确定当前位置」。";
    }

    private boolean canEditTrialList() {
        return !startedOnce && (stage == Stage.RECORDING || stage == Stage.READY);
    }

    private void recordCurrentChamber() {
        if (!isActive()) {
            notify("请先开启模块再记录试炼之地。");
            return;
        }
        if (mc.player == null || mc.world == null) {
            return;
        }
        if (!canEditTrialList()) {
            notify("正在施工或暂停中，不能修改试炼之地列表；先停掉本模块再改。");
            return;
        }
        String scope = currentScope();
        if (scope == null) {
            return;
        }
        Long seed = currentSeed();
        if (seed == null) {
            notify("当前没有可用的世界种子；先在「种子」里填好并点「应用种子」。");
            return;
        }
        // 记录前先修复旧格式的未核实记录（若有）。这些记录不再被当成真实目标。
        ReconciledChambers reconciled = reconcileLegacyChambers(scope);
        int recordNumber = chamberStore.count(scope) + 1;
        if (recordNumber > TrialChamberStore.MAX_CHAMBERS) {
            notify("最多记录 10 座试炼之地；要重选请点「清空列表」。");
            return;
        }
        Long storedSeed = chamberStore.seed(scope);
        if (recordNumber > 1 && (storedSeed == null || storedSeed.longValue() != seed.longValue())) {
            notify("当前种子与已记录列表不一致；请恢复原种子或清空列表重新记录。");
            return;
        }

        BlockPos playerPos = mc.player.getBlockPos();
        TrialChamberVaultPredictor.Chamber chamber = TrialChamberVaultPredictor.findChamberAt(
            seed, playerPos.getX(), playerPos.getY(), playerPos.getZ(), 64.0);
        if (chamber == null) {
            notify("附近没有找到试炼之地；请站到试炼之地里面并加载区块后再点「确定当前位置」。");
            return;
        }
        List<TrialChamberRecord> existing = chamberStore.chambers(scope);
        for (int i = 0; i < existing.size(); i++) {
            if (existing.get(i).isSameStructure(chamber.startChunkX(), chamber.startChunkZ())) {
                notify("这座已经是 %d 号试炼之地，不用重复记录。", i + 1);
                if (reconciled.changed()) {
                    rebuildManualPlan();
                }
                return;
            }
        }

        // 8.2p10：种子推演只用来认结构的起点区块/大致包围盒，不再作为宝库坐标来源。
        // 必须扫描现场世界里真实的不祥宝库方块；整块扫描范围全部加载才允许记录，避免半份假表。
        ChamberSiteScan site = scanChamberSite(chamber.minX(), chamber.minZ(), chamber.maxX(), chamber.maxZ());
        if (!site.fullyLoaded()) {
            notify("这座试炼之地的区块还没全部加载完；请在里面和四周走一圈，等区块加载好后再点「确定当前位置」。");
            return;
        }
        List<TrialChamberRecord.Vault> actualVaults = site.actual();
        if (actualVaults.isEmpty()) {
            notify("现场没有扫描到真实的不祥宝库（种子/结构版本可能对不上），没有记录。");
            return;
        }
        int predictedHits = TrialChamberFieldScan.countPredictedMatches(chamber.vaults(), actualVaults);
        if (predictedHits < chamber.vaults().size()) {
            debugInfo("种子推演 %d 个位置只命中 %d 个真实宝库，与现场不一致；已忽略推演点，仅按现场实扫到的 %d 个真实不祥宝库记录和规划。",
                chamber.vaults().size(), predictedHits, actualVaults.size());
        }

        List<TrialChamberRecord.Vault> available = new ArrayList<>();
        List<TrialChamberRecord.Vault> connected = new ArrayList<>();
        List<int[]> evidenceCoords = new ArrayList<>(actualVaults.size());
        for (TrialChamberRecord.Vault v : actualVaults) {
            evidenceCoords.add(new int[]{v.x(), v.y(), v.z()});
        }
        ConnectionInspection inspected = inspectConnections(scope, evidenceCoords, true);
        store.saveIfDirty();
        for (int vi = 0; vi < actualVaults.size(); vi++) {
            TrialChamberRecord.Vault v = actualVaults.get(vi);
            if (store.isAbandoned(scope, v.x(), v.y(), v.z())) {
                continue;
            }
            if (inspected.connected()[vi]) {
                connected.add(v);
            } else {
                available.add(v);
            }
        }
        if (available.isEmpty() && connected.isEmpty()) {
            notify("这座试炼之地的宝库都已经放弃，没有可用的接驳点，不能记录。");
            return;
        }
        // 内部已连完的试炼之地依然有价值：它是上一座跨号隧道可以接入的现成网络（接驳站）。
        // 此时不再要求“必须还有没连的宝库”，而是在已连宝库里就近选一个接驳点。
        boolean dockingOnly = available.isEmpty();
        List<TrialChamberRecord.Vault> candidates = dockingOnly ? connected : available;
        TrialChamberRecord.Vault entry = nearestVault(candidates, playerPos.getX(), playerPos.getY(), playerPos.getZ());
        BlockPos entryPos = new BlockPos(entry.x(), entry.y(), entry.z());
        BlockPos anchor = safeStandNear(entryPos);
        if (anchor == null || anchor.equals(entryPos)) {
            anchor = playerPos;
        }

        List<TrialChamberRecord.Vault> vaults = actualVaults;
        TrialChamberRecord record = new TrialChamberRecord(
            chamber.startChunkX(), chamber.startChunkZ(),
            chamber.minX(), chamber.minY(), chamber.minZ(), chamber.maxX(), chamber.maxY(), chamber.maxZ(),
            playerPos.getX(), playerPos.getY(), playerPos.getZ(),
            entry.x(), entry.y(), entry.z(),
            anchor.getX(), anchor.getY(), anchor.getZ(),
            vaults.size(), vaults.size(), vaults);

        TrialChamberStore.AddResult result = chamberStore.add(scope, seed, record);
        if (result != TrialChamberStore.AddResult.ADDED) {
            switch (result) {
                case DUPLICATE -> notify("这座试炼之地已经记录过了。");
                case FULL -> notify("最多记录 10 座试炼之地。");
                case SEED_MISMATCH -> notify("当前种子与已记录列表不一致，没有记录。");
                default -> { }
            }
            return;
        }
        boolean saved = chamberStore.saveIfDirty();
        if (dockingOnly) {
            if (debugMode.get()) {
                debugInfo("已记录 %d 号试炼之地为接驳站：起点区块 (%d,%d)，现场实扫确认 %d 个真实不祥宝库（内部已连完 %d 个）%s；无需重挖内部，将由上一号跨号隧道接入。",
                    recordNumber, chamber.startChunkX(), chamber.startChunkZ(), vaults.size(), connected.size(),
                    saved ? "" : "（保存失败，本次有效）");
            } else {
                notify("已记录 %d 号试炼之地为接驳站：现场实扫确认 %d 个真实不祥宝库（内部已连完 %d 个）%s；无需重挖内部，将由上一号跨号隧道接入。",
                    recordNumber, vaults.size(), connected.size(), saved ? "" : "（保存失败，本次有效）");
            }
        } else {
            if (debugMode.get()) {
                debugInfo("已记录 %d 号试炼之地：起点区块 (%d,%d)，现场实扫确认 %d 个真实不祥宝库%s。",
                    recordNumber, chamber.startChunkX(), chamber.startChunkZ(), vaults.size(),
                    saved ? "" : "（保存失败，本次有效）");
            } else {
                notify("已记录 %d 号试炼之地：现场实扫确认 %d 个真实不祥宝库%s。",
                    recordNumber, vaults.size(), saved ? "" : "（保存失败，本次有效）");
            }
        }
        rebuildManualPlan();
        if (recordNumber >= TrialChamberStore.MAX_CHAMBERS) {
            notify("已满 10 号；点「开始」会按 1→10 顺序把内部链和跨号隧道一次施工完。");
        } else {
            notify("请前往 %d 号试炼之地并加载区块；到了之后再点「确定当前位置」。", recordNumber + 1);
        }
    }

    private static TrialChamberRecord.Vault nearestVault(List<TrialChamberRecord.Vault> vaults,
                                                         int x, int y, int z) {
        TrialChamberRecord.Vault best = vaults.get(0);
        double bestDist = Double.MAX_VALUE;
        for (TrialChamberRecord.Vault v : vaults) {
            double dx = v.x() - x;
            double dy = v.y() - y;
            double dz = v.z() - z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d < bestDist) {
                bestDist = d;
                best = v;
            }
        }
        return best;
    }

    // ==================== 现场实扫真实宝库（8.2p10） ====================

    private record ChamberSiteScan(boolean fullyLoaded, List<TrialChamberRecord.Vault> actual) {
    }

    private record UsableChamber(int number, TrialChamberRecord record) {
    }

    private record ReconciledChambers(List<UsableChamber> usable, int waitingForField, boolean changed) {
    }

    /**
     * 以世界客户端收到的真实方块为唯一依据，扫描预测包围盒（水平外扩 16 格）内的不祥宝库。
     * 只有扫描范围覆盖到的每个区块都已加载且不是 EmptyChunk 时才算完整；
     * 否则返回 not loaded，调用方不得用不完整结果当整座宝库表。
     */
    private ChamberSiteScan scanChamberSite(TrialChamberRecord record) {
        return scanChamberSite(record.minX(), record.minZ(), record.maxX(), record.maxZ());
    }

    private ChamberSiteScan scanChamberSite(int minX, int minZ, int maxX, int maxZ) {
        if (mc.world == null) {
            return new ChamberSiteScan(false, List.of());
        }
        TrialChamberFieldScan.Box box = TrialChamberFieldScan.box(minX, minZ, maxX, maxZ);
        for (int cx = box.minChunkX(); cx <= box.maxChunkX(); cx++) {
            for (int cz = box.minChunkZ(); cz <= box.maxChunkZ(); cz++) {
                if (!mc.world.getChunkManager().isChunkLoaded(cx, cz)) {
                    return new ChamberSiteScan(false, List.of());
                }
                Chunk chunk = mc.world.getChunk(cx, cz);
                if (chunk == null || chunk instanceof EmptyChunk) {
                    return new ChamberSiteScan(false, List.of());
                }
            }
        }

        List<TrialChamberRecord.Vault> found = new ArrayList<>();
        int bottomY = mc.world.getBottomY();
        for (int cx = box.minChunkX(); cx <= box.maxChunkX(); cx++) {
            for (int cz = box.minChunkZ(); cz <= box.maxChunkZ(); cz++) {
                Chunk chunk = mc.world.getChunk(cx, cz);
                if (chunk == null || chunk instanceof EmptyChunk) {
                    return new ChamberSiteScan(false, List.of());
                }
                ChunkSection[] sections = chunk.getSectionArray();
                for (int i = 0; i < sections.length; i++) {
                    ChunkSection section = sections[i];
                    if (section == null || section.isEmpty()) {
                        continue;
                    }
                    // 和 ESP 同款调色板级廉价过滤：整段没有宝库方块就不逐格看。
                    if (!section.hasAny(state -> state.isOf(Blocks.VAULT))) {
                        continue;
                    }
                    int baseY = bottomY + i * 16;
                    for (int y = 0; y < 16; y++) {
                        for (int x = 0; x < 16; x++) {
                            for (int z = 0; z < 16; z++) {
                                BlockState state = section.getBlockState(x, y, z);
                                if (!isOminous(state)) {
                                    continue;
                                }
                                int wx = (cx << 4) + x;
                                int wz = (cz << 4) + z;
                                if (!box.contains(wx, wz)) {
                                    continue;
                                }
                                int wy = baseY + y;
                                BlockPos pos = new BlockPos(wx, wy, wz);
                                // 二次确认世界坐标确实是同一个不祥宝库，防 section 索引错位。
                                BlockState worldState;
                                try {
                                    worldState = mc.world.getBlockState(pos);
                                } catch (RuntimeException e) {
                                    continue;
                                }
                                if (isOminous(worldState)) {
                                    found.add(new TrialChamberRecord.Vault(wx, wy, wz));
                                }
                            }
                        }
                    }
                }
            }
        }
        return new ChamberSiteScan(true, TrialChamberFieldScan.sortedDistinct(found));
    }

    /**
     * 旧版本在“推演只命中一部分”时仍把整张推演表存进记录，导致路线指向不存在的宝库。
     * 每次重建图纸前先处理这类旧记录：
     * - 范围已全部加载：用现场真实扫描结果替换整张表；实扫为 0 则移除失效记录并落盘；
     * - 范围未加载完：保留原记录待以后核对，但本次绝不拿未核实推演点参与规划。
     * 已全部现场核对的记录（新格式，或旧版整座 100% 命中）即使在未加载区块也可信。
     */
    private ReconciledChambers reconcileLegacyChambers(String scope) {
        return reconcileLegacyChambers(scope, false);
    }

    private ReconciledChambers reconcileLegacyChambers(String scope, boolean quietWaiting) {
        List<TrialChamberRecord> stored = chamberStore.chambers(scope);
        List<TrialChamberRecord> persisted = new ArrayList<>();
        List<UsableChamber> usable = new ArrayList<>();
        int waiting = 0;
        boolean changed = false;
        for (int index = 0; index < stored.size(); index++) {
            TrialChamberRecord r = stored.get(index);
            int number = index + 1;
            if (r.fullyFieldVerified()) {
                persisted.add(r);
                usable.add(new UsableChamber(number, r));
                continue;
            }
            ChamberSiteScan site = scanChamberSite(r);
            TrialChamberFieldScan.Action action = TrialChamberFieldScan.decide(r, site.fullyLoaded(), site.actual().size());
            switch (action) {
                case WAIT_FOR_CHUNKS -> {
                    persisted.add(r);
                    waiting++;
                    if (!quietWaiting) {
                        if (debugMode.get()) {
                            debugInfo("旧记录含未核实的种子推演点，扫描范围还没全部加载：这座暂不参与规划；请到该试炼之地（起点区块 %d,%d）加载四周区块后重建预演。",
                                r.startChunkX(), r.startChunkZ());
                        } else {
                            notify("有旧试炼之地记录需加载现场区块核对，这座暂不参与规划；请到该试炼之地加载四周区块，加载齐后会自动重建预演。");
                        }
                    }
                }
                case REPLACE_WITH_ACTUAL -> {
                    TrialChamberRecord fixed = r.withActualVaults(site.actual());
                    persisted.add(fixed);
                    usable.add(new UsableChamber(number, fixed));
                    changed = true;
                    if (debugMode.get()) {
                        debugInfo("现场实扫纠正旧记录（起点区块 %d,%d）：原推演 %d 个、当时只验证 %d 个；真实扫描到 %d 个不祥宝库，已丢弃未命中的推演点并只按真实位置规划。",
                            r.startChunkX(), r.startChunkZ(), r.vaultCount(), r.verifiedCount(), fixed.vaultCount());
                    } else {
                        notify("已按现场实扫纠正旧试炼之地记录：真实不祥宝库 %d 个，只按真实位置规划。", fixed.vaultCount());
                    }
                }
                case REMOVE_INVALID -> {
                    changed = true;
                    if (debugMode.get()) {
                        debugInfo("现场实扫该区域没有真实不祥宝库（起点区块 %d,%d），已移除失效旧记录，不再生成假路线。",
                            r.startChunkX(), r.startChunkZ());
                    } else {
                        notify("现场实扫该区域没有真实不祥宝库，已移除失效旧试炼之地记录，不再生成假路线。");
                    }
                }
                default -> {
                    persisted.add(r);
                    usable.add(new UsableChamber(number, r));
                }
            }
        }
        if (changed) {
            boolean replaced = chamberStore.replaceChambers(scope, persisted);
            boolean saved = chamberStore.saveIfDirty();
            if (replaced && !saved) {
                notify("现场纠正后的试炼之地列表保存失败，本次运行仍按实扫结果生效。");
            }
        }
        return new ReconciledChambers(List.copyOf(usable), waiting, changed);
    }

    private void removeLastChamber() {
        int count = chamberStore.count(currentScope());
        if (count == 0) {
            if (!isActive()) {
                notify("请先开启模块再修改试炼之地列表。");
            } else if (!canEditTrialList()) {
                notify("正在施工或暂停中，不能修改试炼之地列表；先停掉本模块再改。");
            } else {
                notify("列表是空的，没有可删除的试炼之地。");
            }
            return;
        }
        removeChamberAt(count - 1);
    }

    /** 删除任意编号（界面1基编号）的试炼之地；剩余按原记录顺序自动前移重排，并丢弃旧冻结图纸重算预演。 */
    private void removeChamberAt(int index) {
        if (!isActive()) {
            notify("请先开启模块再修改试炼之地列表。");
            return;
        }
        // 任意号删除随时可用：若正在施工/断点暂停，先停当前机器与旧图纸，再按剩余列表重排。
        // （记录新号与清空列表仍受施工锁保护，避免误触；删除是显式选择要移除的目标。）
        boolean interrupted = startedOnce || stage == Stage.TRAVEL || stage == Stage.POSITION
            || stage == Stage.DIG || stage == Stage.BUILD || stage == Stage.CLEAN || stage == Stage.WAIT_CHUNK;
        String scope = currentScope();
        TrialChamberRecord removed = chamberStore.removeAt(scope, index);
        if (removed == null) {
            notify("列表里没有第 %d 号试炼之地，无法删除。", index + 1);
            return;
        }
        boolean saved = chamberStore.saveIfDirty();
        int remaining = chamberStore.count(scope);
        if (remaining > 0) {
            if (debugMode.get()) {
                debugInfo("%s已删除第 %d 号试炼之地：起点区块 (%d,%d)%s；其余 %d 座已按原顺序重新编号，正在按新列表重排预演。",
                    interrupted ? "已停止当前施工并丢弃旧冻结图纸；" : "",
                    index + 1, removed.startChunkX(), removed.startChunkZ(), saved ? "" : "（保存失败，本次有效）", remaining);
            } else {
                notify("%s已删除第 %d 号试炼之地%s；其余 %d 座已按原顺序重新编号，正在按新列表重排预演。",
                    interrupted ? "已停止当前施工并丢弃旧冻结图纸；" : "",
                    index + 1, saved ? "" : "（保存失败，本次有效）", remaining);
            }
        } else {
            if (debugMode.get()) {
                debugInfo("%s已删除第 %d 号试炼之地：起点区块 (%d,%d)%s；列表已空，旧冻结图纸已作废。",
                    interrupted ? "已停止当前施工并丢弃旧冻结图纸；" : "",
                    index + 1, removed.startChunkX(), removed.startChunkZ(), saved ? "" : "（保存失败，本次有效）");
            } else {
                notify("%s已删除第 %d 号试炼之地%s；列表已空，旧冻结图纸已作废。",
                    interrupted ? "已停止当前施工并丢弃旧冻结图纸；" : "",
                    index + 1, saved ? "" : "（保存失败，本次有效）");
            }
        }
        rebuildManualPlan();
    }

    private void clearChamberList() {
        if (!isActive()) {
            notify("请先开启模块再修改试炼之地列表。");
            return;
        }
        if (!canEditTrialList()) {
            notify("正在施工或暂停中，不能修改试炼之地列表；先停掉本模块再改。");
            return;
        }
        String scope = currentScope();
        int removed = chamberStore.clear(scope);
        boolean saved = chamberStore.saveIfDirty();
        predicted.clear();
        resetNetwork();
        stage = Stage.RECORDING;
        notify("已清空 %d 座试炼之地列表%s；请到 1 号试炼之地重新记录。",
            removed, saved ? "" : "（保存失败，本次有效）");
        ManualDockStore.Anchors a = dockStore.anchors(scope);
        if (a.hasStart() && a.hasEnd() && !a.samePoint()) {
            rebuildManualPlan();
        }
    }

    // ==================== 手动接驳点（8.2p13） ====================

    /** 设置页卡片状态：普通界面不显示坐标，只显示是否已选择与脚下方块名。 */
    private String manualPointStatus(boolean selected) {
        return selected ? "已选择 · 脚下：" + floorShortName() : "未选择";
    }

    private String floorShortName() {
        String id = floorBlock.get() == null ? "minecraft:sea_lantern" : floorBlock.get().trim();
        return "minecraft:sea_lantern".equals(id) ? "海晶灯" : id;
    }

    private String manualRouteSummary() {
        ManualDockStore.Anchors a = dockStore.anchors(currentScope());
        boolean s = a.hasStart();
        boolean e = a.hasEnd();
        if (!s && !e) {
            return "自动接驳（不启用手动点，完全沿用现在）";
        }
        if (s && e) {
            return "P0 手动出发 → 试炼之地 / 宝库 → P1 手动接入" + (a.samePoint() ? "（两点不能相同）" : "");
        }
        return s ? "P0 手动出发 → 试炼之地 / 宝库 → 自动接入"
            : "自动起点 / 宝库 → P1 手动接入";
    }

    private boolean onConfiguredFloor(BlockPos pos) {
        if (mc.world == null || pos == null) {
            return false;
        }
        String want = floorBlock.get() == null ? "" : floorBlock.get().trim();
        String actual = Registries.BLOCK.getId(mc.world.getBlockState(pos).getBlock()).toString();
        return !want.isEmpty() && want.equals(actual);
    }

    private void recordManualAnchor(boolean start) {
        String label = start ? "手动出发点" : "手动接入点";
        if (!isActive()) {
            notify("请先开启模块再记录%s。", label);
            return;
        }
        if (mc.world == null || mc.player == null) {
            notify("世界或玩家不可用，无法记录%s。", label);
            return;
        }
        String scope = currentScope();
        if (scope == null) {
            notify("当前作用域不可用，无法记录%s。", label);
            return;
        }
        BlockPos under = mc.player.getBlockPos().down();
        if (!onConfiguredFloor(under)) {
            notify("请先站在%s（当前地板方块）上，再点「记录脚下地板」。", floorShortName());
            return;
        }
        boolean changed = start
            ? dockStore.setStart(scope, under.getX(), under.getY(), under.getZ())
            : dockStore.setEnd(scope, under.getX(), under.getY(), under.getZ());
        boolean saved = dockStore.saveIfDirty();
        if (!changed) {
            notify("这个位置已经是当前%s。", label);
        } else if (debugMode.get()) {
            debugInfo("已记录%s (%d,%d,%d)，脚下方块 %s%s。", label,
                under.getX(), under.getY(), under.getZ(), floorShortName(), saved ? "" : "（保存失败，本次有效）");
        } else {
            notify("已记录%s。", label);
        }
        ManualDockStore.Anchors a = dockStore.anchors(scope);
        if (a.samePoint()) {
            notify("注意：手动出发点和手动接入点不能是同一盏灯；请重新记录其中一个。");
        }
        rebuildManualPlan();
    }

    private void recordManualStart() {
        recordManualAnchor(true);
    }

    private void recordManualEnd() {
        recordManualAnchor(false);
    }

    private void clearManualAnchor(boolean start) {
        String label = start ? "手动出发点" : "手动接入点";
        if (!isActive()) {
            notify("请先开启模块再清除%s。", label);
            return;
        }
        String scope = currentScope();
        if (scope == null) {
            notify("当前作用域不可用，无法清除%s。", label);
            return;
        }
        boolean changed = start ? dockStore.clearStart(scope) : dockStore.clearEnd(scope);
        if (!changed) {
            notify("当前没有%s可清除。", label);
            return;
        }
        boolean saved = dockStore.saveIfDirty();
        notify("已清除%s%s。", label, saved ? "" : "（保存失败，本次有效）");
        rebuildManualPlan();
    }

    private void clearManualStart() {
        clearManualAnchor(true);
    }

    private void clearManualEnd() {
        clearManualAnchor(false);
    }

    /**
     * 用手动记录列表重建全局图纸与预演：每座内部按实际最短路线，跨号隧道接到下一号入口。
     * 8.2p2 起记录 1~10 座中任意数量都能从 1 号开始，内部链和跨号隧道按顺序实际施工。
     */
    private void rebuildManualPlan() {
        if (mc.world == null) {
            return;
        }
        resetNetwork();
        VaultCorridorCheckpointStore.delete();
        stage = Stage.RECORDING;
        planChambers = 0;
        String scope = currentScope();
        if (scope == null) {
            return;
        }
        manualAnchors = dockStore.anchors(scope);
        List<TrialChamberRecord> records = chamberStore.chambers(scope);
        boolean hasManualStart = manualAnchors.hasStart();
        boolean hasManualEnd = manualAnchors.hasEnd();
        boolean directManual = records.isEmpty() && hasManualStart && hasManualEnd && !manualAnchors.samePoint();
        if (records.isEmpty() && !directManual) {
            if (manualAnchors.samePoint()) {
                notify("手动出发点和手动接入点不能是同一盏灯；请重新记录其中一个。");
            } else if (hasManualStart && !hasManualEnd) {
                notify("只设置了手动出发点，还没有连接目标；请记录试炼之地，或同时设置手动接入点直接接驳两段旧隧道。");
            } else if (!hasManualStart && hasManualEnd) {
                notify("只设置了手动接入点，还没有起点；请先记录试炼之地，或同时设置手动出发点直接接驳两段旧隧道。");
            }
            return;
        }
        if (manualAnchors.samePoint()) {
            notify("手动出发点和手动接入点不能是同一盏灯；请重新记录其中一个。");
            return;
        }
        ReconciledChambers reconciled = new ReconciledChambers(List.of(), 0, false);
        List<UsableChamber> usable = List.of();
        if (!records.isEmpty()) {
            Long seed = currentSeed();
            if (seed == null) {
                notify("没有可用的世界种子；请先在「种子」里填好并点「应用种子」。");
                return;
            }
            Long storedSeed = chamberStore.seed(scope);
            if (storedSeed == null || storedSeed.longValue() != seed.longValue()) {
                notify("当前种子与已记录的试炼之地列表不一致；请恢复原种子或点「清空列表」重新记录。");
                return;
            }

            // 8.2p10：先实扫纠正旧记录；未核对完的旧记录只留在存档里等待，绝不进入输入节点。
            reconciled = reconcileLegacyChambers(scope);
            usable = reconciled.usable();
            records = usable.stream().map(UsableChamber::record).toList();
            if (reconciled.waitingForField() > 0) {
                legacyRecheckTicks = 40;
            }
            if (records.isEmpty()) {
                if (hasManualStart && hasManualEnd) {
                    // 旧记录已全部失效，但两盏手动灯都还在：仍允许直连，不伪造旧宝库路线。
                    directManual = true;
                } else {
                    if (reconciled.waitingForField() > 0) {
                        notify("已记录的旧试炼之地含未核实的推演点，需加载对应区域完成现场实扫核对后才会出图纸；当前不生成路线。");
                    } else {
                        notify("已记录的试炼之地都已失效（现场没有真实不祥宝库），不生成路线。");
                    }
                    return;
                }
            }
        }

        List<TrialChainPlan.ChamberInput> inputs = new ArrayList<>();
        for (UsableChamber chamberEntry : usable) {
            TrialChamberRecord r = chamberEntry.record();
            List<CorridorNetwork.Node> available = new ArrayList<>();
            List<CorridorNetwork.Node> connected = new ArrayList<>();
            ConnectionInspection inspected = inspectConnections(scope, r, true);
            for (int vi = 0; vi < r.vaults().size(); vi++) {
                TrialChamberRecord.Vault v = r.vaults().get(vi);
                if (store.isAbandoned(scope, v.x(), v.y(), v.z())) {
                    continue;
                }
                if (inspected.connected()[vi]) {
                    connected.add(v.node());
                } else {
                    available.add(v.node());
                }
            }
            if (available.isEmpty() && connected.isEmpty()) {
                continue;
            }
            // 内部全部连完的试炼之地不是“没用了”，而是现成的接驳站：只接入，不重挖内部。
            boolean dockingOnly = available.isEmpty();
            List<CorridorNetwork.Node> candidates = dockingOnly ? connected : available;
            if (dockingOnly) {
                for (CorridorNetwork.Node v : connected) {
                    dockingStationKeys.add(BlockPos.asLong(v.x(), v.y(), v.z()));
                }
            }
            CorridorNetwork.Node preferred = null;
            CorridorNetwork.Node recordEntry = new CorridorNetwork.Node(r.entryX(), r.entryY(), r.entryZ());
            if (candidates.contains(recordEntry)) {
                preferred = recordEntry;
            }
            inputs.add(new TrialChainPlan.ChamberInput(chamberEntry.number(), candidates,
                r.confirmX(), r.confirmY(), r.confirmZ(), preferred,
                r.anchorX(), r.anchorY(), r.anchorZ(), dockingOnly));
        }
        store.saveIfDirty();
        if (inputs.isEmpty() && !directManual) {
            notify("已记录的试炼之地里没有可接入的宝库（可能都已经放弃）。");
            return;
        }
        boolean hasPendingVaults = inputs.stream().anyMatch(input -> !input.dockingOnly());
        List<CorridorNetwork.Node> physicalVaults = recordedVaultNodes();
        TrialChainPlan.Plan plan = TrialChainPlan.build(inputs, physicalVaults,
            manualAnchors.startNode(), manualAnchors.endNode());
        if (plan.isEmpty()) {
            if (hasManualStart && !hasManualEnd && inputs.isEmpty()) {
                notify("只设置了手动出发点，没有待连接宝库或手动接入点；请记录试炼之地，或设置手动接入点直连。");
            } else if (!hasManualStart && hasManualEnd && inputs.isEmpty()) {
                notify("只设置了手动接入点，没有自动起点或待连接宝库；请记录试炼之地，或设置手动出发点直连。");
            } else if (hasManualStart || hasManualEnd) {
                notify("手动接驳路线规划失败：可能被宝库/障碍挡住或两盏灯位置不可达，请调整手动点或补记录宝库。");
            } else {
                notify("全局链为空，无法预演。");
            }
            return;
        }
        CorridorNetwork.Node plannedRoot = plan.nodes().get(plan.rootIndex());
        BlockPos plannedAnchor = new BlockPos(plan.anchorX(), plan.anchorY(), plan.anchorZ());
        int plannedRootX = plannedRoot.x();
        int plannedRootY = plannedRoot.y();
        int plannedRootZ = plannedRoot.z();
        TrialChamberRecord firstRecord = plannedRoot.isVault() ? records.stream()
            .filter(r -> r.entryX() == plannedRootX && r.entryY() == plannedRootY && r.entryZ() == plannedRootZ)
            .findFirst().orElse(null) : null;
        // 首选入口还在时沿用记录时的真实站位，保证和成本比较/预演使用同一锚点；
        // 首选入口已被连完/放弃而换了根节点时，旧锚点不可再用：按新根在真实世界里找落脚点，
        // 并把“首选入口=新根、锚点=新站位”回填给纯逻辑规划器重新排一次，避免排序与施工图纸起点头不一致。
        boolean recordedAnchorStillApplies = plannedRoot.isManualStart() || (firstRecord != null
            && plannedAnchor.getX() == firstRecord.anchorX()
            && plannedAnchor.getY() == firstRecord.anchorY()
            && plannedAnchor.getZ() == firstRecord.anchorZ());
        if (!recordedAnchorStillApplies && plannedRoot.isVault()) {
            BlockPos rootPos = new BlockPos(plannedRoot.x(), plannedRoot.y(), plannedRoot.z());
            BlockPos safe = safeStandNear(rootPos);
            if (safe != null && !safe.equals(rootPos) && !safe.equals(plannedAnchor)) {
                TrialChainPlan.ChamberInput original = inputs.get(0);
                TrialChainPlan.ChamberInput pinned = new TrialChainPlan.ChamberInput(
                    original.number(), original.vaults(),
                    original.confirmX(), original.confirmY(), original.confirmZ(),
                    plannedRoot, safe.getX(), safe.getY(), safe.getZ(), original.dockingOnly());
                List<TrialChainPlan.ChamberInput> adjusted = new ArrayList<>(inputs);
                adjusted.set(0, pinned);
                TrialChainPlan.Plan replanned = TrialChainPlan.build(adjusted, physicalVaults,
                    manualAnchors.startNode(), manualAnchors.endNode());
                if (!replanned.isEmpty()) {
                    plan = replanned;
                    plannedRoot = plan.nodes().get(plan.rootIndex());
                    plannedAnchor = new BlockPos(plan.anchorX(), plan.anchorY(), plan.anchorZ());
                }
            }
        }
        nodes = new ArrayList<>(plan.nodes());
        steps = new ArrayList<>(plan.steps());
        rootIndex = plan.rootIndex();
        planChambers = plan.chamberCount();
        rootMarked = false;
        startedOnce = false;
        renderReady = false;
        planAnchor = plannedAnchor;
        if (steps.isEmpty()) {
            planFrozen = true;
            stage = Stage.READY;
            renderReady = true;
            if (hasPendingVaults) {
                notify("全局链只有 1 个可连宝库，没有需要开挖的通道。");
            } else {
                notify("当前只有内部已连完的接驳站，没有待挖宝库；继续记录下一座尚有可用宝库的试炼之地即可从它接入。");
            }
            return;
        }
        buildManualPreview(planAnchor);
        if (!planFrozen) {
            notify("全局预演有段没规划成功，请检查列表/种子/站位。");
            return;
        }
        stage = Stage.READY;
        renderReady = true;
        if (debugMode.get()) {
            debugInfo("全局预演：%d 座试炼之地、%d 个节点（含接驳点）、%d 段；起点 (%d,%d,%d)。",
                planChambers, nodes.size(), steps.size(),
                planAnchor.getX(), planAnchor.getY(), planAnchor.getZ());
        } else {
            notify("全局预演：%d 座试炼之地、%d 个节点（含接驳点）、%d 段。",
                planChambers, nodes.size(), steps.size());
        }
        saveCheckpoint(true);
    }

    // ==================== 冻结图纸断点快照（8.2p7） ====================

    /** 已记录试炼之地列表的内容指纹：列表/宝库坐标/入口/锚点任何改动都会使旧快照失效。 */
    private String chamberSignature(String scope, List<TrialChamberRecord> records) {
        StringBuilder sb = new StringBuilder();
        for (TrialChamberRecord r : records) {
            sb.append(r.startChunkX()).append(',').append(r.startChunkZ()).append('|')
                .append(r.entryX()).append(',').append(r.entryY()).append(',').append(r.entryZ()).append('|')
                .append(r.anchorX()).append(',').append(r.anchorY()).append(',').append(r.anchorZ()).append('|');
            for (TrialChamberRecord.Vault v : r.vaults()) {
                sb.append(v.x()).append(',').append(v.y()).append(',').append(v.z()).append(';');
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /** 图纸指纹 = 试炼之地列表 + 手动接驳点；没有手动点时保持旧指纹逐字不变，旧断点仍可恢复。 */
    private String planSignature(String scope, List<TrialChamberRecord> records) {
        String base = chamberSignature(scope, records);
        ManualDockStore.Anchors a = dockStore.anchors(scope);
        if (a.isEmpty()) {
            return base;
        }
        return base + "|manualStart:" + pointSig(a.start()) + "|manualEnd:" + pointSig(a.end());
    }

    private static String pointSig(ManualDockStore.Point p) {
        return p == null ? "-" : p.x() + "," + p.y() + "," + p.z();
    }

    /**
     * 保存当前冻结图纸与施工进度。每 tick 仅在关键字段变化时写盘；关闭模块时强制保存。
     * 路线只在“建造/用户修改列表”时计算一次，重开模块只恢复本快照，不再按剩余宝库重算。
     */
    private void saveCheckpoint(boolean force) {
        if (mc.world == null || !planFrozen || !renderReady || plannedRoutes.isEmpty()) {
            return;
        }
        if (stage == Stage.DONE || stage == Stage.RECORDING) {
            return;
        }
        String scope = currentScope();
        Long seed = currentSeed();
        if (scope == null || seed == null) {
            return;
        }
        List<TrialChamberRecord> records = chamberStore.chambers(scope);
        ManualDockStore.Anchors anchors = dockStore.anchors(scope);
        if (records.isEmpty() && !(anchors.hasStart() && anchors.hasEnd())) {
            return;
        }
        String chamberSig = planSignature(scope, records);
        boolean routeActive = route != null && targetNode != null && !faces.isEmpty()
            && faceIndex >= 0 && faceIndex < faces.size();
        String stateSig = scope + "|" + seed + "|" + chamberSig + "|" + planAnchor + "|" + rootIndex
            + "|" + nodes.hashCode() + "|" + plannedRoutes.hashCode() + "|" + dockingStationKeys.hashCode()
            + "|" + startedOnce + "|" + rootMarked + "|" + stepIndex + "|" + faceIndex
            + "|" + cleanedEdge + "|" + routeActive;
        if (!force && stateSig.equals(lastCheckpointSignature)) {
            return;
        }
        VaultCorridorCheckpointStore.Data data = new VaultCorridorCheckpointStore.Data(
            scope, seed, chamberSig, planAnchor.getX(), planAnchor.getY(), planAnchor.getZ(),
            rootIndex, planChambers, nodes, steps, plannedRoutes, new ArrayList<>(dockingStationKeys),
            startedOnce, rootMarked, stepIndex, faceIndex, cleanedEdge, routeActive);
        if (VaultCorridorCheckpointStore.save(data)) {
            lastCheckpointSignature = stateSig;
        }
    }

    /** 恢复上次冻结的原图纸与工作面；校验失败返回 false，之后才允许重新规划。 */
    private boolean restoreCheckpoint(VaultCorridorCheckpointStore.Data cp) {
        String scope = currentScope();
        Long seed = currentSeed();
        if (scope == null || seed == null || !scope.equals(cp.scope()) || seed.longValue() != cp.seed()) {
            return false;
        }
        manualAnchors = dockStore.anchors(scope);
        List<TrialChamberRecord> records = chamberStore.chambers(scope);
        if (!planSignature(scope, records).equals(cp.signature())) {
            return false;
        }
        ManualDockStore.Anchors anchors = dockStore.anchors(scope);
        if (records.isEmpty() && !(anchors.hasStart() && anchors.hasEnd())) {
            return false;
        }
        // 含未核实推演点的旧记录不允许用旧 checkpoint 直接复活假图纸；必须先经现场实扫纠正。
        for (TrialChamberRecord r : records) {
            if (!r.fullyFieldVerified()) {
                return false;
            }
        }
        if (cp.steps().size() != cp.routes().size()) {
            return false;
        }
        for (int i = 0; i < cp.steps().size(); i++) {
            CorridorNetwork.Step st = cp.steps().get(i);
            if (st.to() < 0 || st.to() >= cp.nodes().size() || cp.routes().get(i) == null) {
                return false;
            }
        }
        nodes = new ArrayList<>(cp.nodes());
        steps = new ArrayList<>(cp.steps());
        plannedRoutes.clear();
        plannedRoutes.addAll(cp.routes());
        dockingStationKeys.clear();
        dockingStationKeys.addAll(cp.dockingKeys());
        rootIndex = cp.rootIndex();
        planChambers = cp.planChambers();
        planAnchor = new BlockPos(cp.anchorX(), cp.anchorY(), cp.anchorZ());
        planFrozen = true;
        renderReady = true;
        previewFloors.clear();
        previewShell.clear();
        previewTunnels.clear();
        previewKeys.clear();
        int totalFaces = 0;
        for (CorridorGeometry.Route r : plannedRoutes) {
            totalFaces += r.faces().size();
            addRouteBoxes(r);
        }
        plannedFloorCount = totalFaces * 3;
        startedOnce = cp.startedOnce();
        rootMarked = cp.rootMarked();
        stepIndex = cp.stepIndex();
        faceIndex = cp.faceIndex();
        cleanedEdge = cp.cleanedEdge();
        route = null;
        faces = new ArrayList<>();
        targetNode = null;
        routeDimension = null;
        if (!startedOnce) {
            stage = Stage.READY;
            lastCheckpointSignature = "";
            if (debugMode.get()) {
                debugInfo("已恢复上次冻结的全局图纸：%d 座试炼之地、%d 个节点、%d 段，起点 (%d,%d,%d)；路线不会重新计算，点「开始」继续。",
                    planChambers, nodes.size(), steps.size(),
                    planAnchor.getX(), planAnchor.getY(), planAnchor.getZ());
            } else {
                notify("已恢复上次冻结的全局图纸：%d 座试炼之地、%d 个节点、%d 段；路线不会重新计算，点「开始」继续。",
                    planChambers, nodes.size(), steps.size());
            }
            return true;
        }
        boolean routeActive = cp.routeActive() && stepIndex < steps.size() && stepIndex < plannedRoutes.size();
        if (routeActive) {
            CorridorGeometry.Route savedRoute = plannedRoutes.get(stepIndex);
            if (savedRoute == null || faceIndex < 0 || faceIndex >= savedRoute.faces().size()) {
                routeActive = false;
            } else {
                int to = steps.get(stepIndex).to();
                route = savedRoute;
                faces = savedRoute.faces();
                targetNode = nodes.get(to);
                routeDimension = mc.world.getRegistryKey();
            }
        }
        if (!routeActive && !cleanedEdge && stepIndex < steps.size()) {
            targetNode = nodes.get(steps.get(stepIndex).to());
        }
        stage = Stage.PAUSED;
        if (routeActive) {
            manualReason = "已按上次原图纸恢复施工：第 " + (stepIndex + 1) + "/" + steps.size()
                + " 段、第 " + (faceIndex + 1) + "/" + faces.size() + " 面，点「继续」沿原路接着挖";
        } else {
            manualReason = "已按上次原图纸恢复施工进度：第 " + Math.min(stepIndex + 1, steps.size()) + "/" + steps.size()
                + " 段，点「继续」从保存的工作面接着挖";
        }
        manualBrief = "已按上次原图纸恢复施工进度，沿原路接着挖";
        lastCheckpointSignature = "";
        if (debugMode.get()) {
            debugInfo("已按上次冻结的原图纸恢复：%d 座、%d 段，当前进度第 %d/%d 段%s。路线不再重算；点「继续」接着挖。",
                planChambers, steps.size(), Math.min(stepIndex + 1, steps.size()), steps.size(),
                routeActive ? "、第 " + (faceIndex + 1) + "/" + faces.size() + " 面" : "");
        } else {
            notify("已按上次冻结的原图纸恢复施工进度；路线不再重算，点「继续」接着挖。");
        }
        return true;
    }

    /** 用给定的起点锚点算全局图纸并画预演（不再依赖当前区块是否加载）。 */
    private void buildManualPreview(BlockPos anchor) {
        previewFloors.clear();
        previewShell.clear();
        previewTunnels.clear();
        previewKeys.clear();
        plannedRoutes.clear();
        planFrozen = false;
        if (anchor == null || rootIndex < 0 || rootIndex >= nodes.size()) {
            return;
        }
        planAnchor = anchor;
        CorridorPlan.Plan plan = CorridorPlan.plan(nodes, steps, rootIndex,
            anchor.getX(), anchor.getY(), anchor.getZ(), recordedVaultNodes());
        plannedRoutes.addAll(plan.routes());
        planFrozen = plan.frozen();
        int totalFaces = plan.faceCount();
        int skipped = plan.skipped();
        for (CorridorGeometry.Route r : plan.routes()) {
            addRouteBoxes(r);
        }
        if (totalFaces > 0) {
            int floorCount = totalFaces * 3;
            int digCount = totalFaces * 6;
            plannedFloorCount = floorCount;
            notify("预先渲染：节点 %d（含接驳点）｜通道 %d 面｜约挖 %d 块｜海晶灯 %d 个｜预计 %d 分钟%s",
                nodes.size(), totalFaces, digCount, floorCount, Math.max(1, digCount / 120),
                skipped > 0 ? "｜" + skipped + " 段极端同点垂差暂未画" : "");
            debugInfo("图纸起点 (%d,%d,%d)。", planAnchor.getX(), planAnchor.getY(), planAnchor.getZ());
        } else {
            plannedFloorCount = 0;
            notify("预先渲染：没有可画的通道。");
        }
    }

    // ==================== 组网 ====================

    private void buildNetwork() {
        if (networkBuilt) {
            return;
        }
        networkBuilt = true;

        String scope = currentScope();
        List<CorridorNetwork.Node> list = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (VaultEspLogic.Hit hit : hits.values()) {
            long key = BlockPos.asLong(hit.x(), hit.y(), hit.z());
            if (store.isConnected(scope, hit.x(), hit.y(), hit.z())
                || store.isAbandoned(scope, hit.x(), hit.y(), hit.z())) {
                continue;
            }
            if (seen.add(key)) {
                list.add(new CorridorNetwork.Node(hit.x(), hit.y(), hit.z()));
            }
        }
        for (TrialChamberVaultPredictor.PredictedVault v : predicted.values()) {
            if (store.isConnected(scope, v.x(), v.y(), v.z())
                || store.isAbandoned(scope, v.x(), v.y(), v.z())) {
                continue;
            }
            if (seen.add(v.key())) {
                list.add(new CorridorNetwork.Node(v.x(), v.y(), v.z()));
            }
        }
        nodes = list;

        if (nodes.isEmpty()) {
            notify("收工：范围内没有可连的不祥宝库（已连 %d，放弃 %d）。",
                store.connectedCount(scope), store.abandonedCount(scope));
            stage = Stage.DONE;
            pendingDisable = true;
            return;
        }

        rootIndex = CorridorNetwork.chooseChainRoot(nodes,
            mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ());
        if (rootIndex < 0) {
            notify("组网失败：没有可用起点。");
            stage = Stage.DONE;
            return;
        }
        steps = CorridorNetwork.chainOrder(nodes, this::edgeWeight, rootIndex);
        CorridorNetwork.Node root = nodes.get(rootIndex);
        if (steps.isEmpty()) {
            markConnected(root);
            notify("范围内只有 1 个可连宝库，已标记为起点并收工。");
            stage = Stage.DONE;
            pendingDisable = true;
            return;
        }
        buildPreview();
        stage = Stage.READY;

        renderReady = true;
        if (debugMode.get()) {
            debugInfo("组网：%d 个宝库（预测 %d）、一条链 %d 段；起点 %d,%d,%d。",
                nodes.size(), predicted.size(), steps.size(), root.x(), root.y(), root.z());
        } else {
            notify("组网：%d 个宝库（预测 %d）、一条链 %d 段。",
                nodes.size(), predicted.size(), steps.size());
        }
        notify("渲染完成：点「开始」出发；预先渲染只影响蓝色规划线，不影响宝库显示。");
    }

    private double edgeWeight(CorridorNetwork.Node a, CorridorNetwork.Node b) {
        double d = Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z());
        int minX = Math.min(a.x(), b.x());
        int maxX = Math.max(a.x(), b.x());
        int minZ = Math.min(a.z(), b.z());
        int maxZ = Math.max(a.z(), b.z());
        for (CorridorNetwork.Node c : nodes) {
            if (c.equals(a) || c.equals(b)) {
                continue;
            }
            if (c.x() >= minX && c.x() <= maxX && c.z() >= minZ && c.z() <= maxZ) {
                d += 1000;
            }
        }
        return d;
    }

    // ==================== 预演绘制 ====================

    /**
     * 预演就是施工图纸：从根锚点开始，每段挖完的落脚点（{@link CorridorGeometry.Route#exitStand()}）
     * 直接给下一段当起点，全部一次算死存进 {@link #plannedRoutes}。
     *
     * <p>男中音施工只读这份图纸，不再拿玩家站位重新规划，蓝框和实际挖的格才对得上。
     */
    private void buildPreview() {
        previewFloors.clear();
        previewShell.clear();
        previewTunnels.clear();
        previewKeys.clear();
        plannedRoutes.clear();
        planFrozen = false;
        planAnchor = null;
        if (rootIndex < 0 || rootIndex >= nodes.size()) {
            return;
        }

        CorridorNetwork.Node root = nodes.get(rootIndex);
        planAnchor = choosePlanAnchor(root);
        if (planAnchor == null) {
            notify("预先渲染：起点区块还没加载，等走到附近点「开始」时再定图纸。");
            return;
        }

        CorridorPlan.Plan plan = CorridorPlan.plan(nodes, steps, rootIndex,
            planAnchor.getX(), planAnchor.getY(), planAnchor.getZ(), recordedVaultNodes());
        plannedRoutes.addAll(plan.routes());
        planFrozen = plan.frozen();
        int totalFaces = plan.faceCount();
        int skipped = plan.skipped();
        for (CorridorGeometry.Route r : plan.routes()) {
            addRouteBoxes(r);
        }

        if (totalFaces > 0) {
            int floorCount = totalFaces * 3;
            int digCount = totalFaces * 6;
            notify("预先渲染：宝库 %d｜通道 %d 面｜约挖 %d 块｜海晶灯 %d 个｜预计 %d 分钟%s",
                nodes.size(), totalFaces, digCount, floorCount, Math.max(1, digCount / 120),
                skipped > 0 ? "｜" + skipped + " 段极端同点垂差暂未画" : "");
            debugInfo("图纸起点 (%d,%d,%d)。", planAnchor.getX(), planAnchor.getY(), planAnchor.getZ());
        } else {
            notify("预先渲染：没有可画的通道。");
        }
    }

    /**
     * 图纸起点：优先用宝库旁边的真实落脚点；区块没加载/找不到空位时退回玩家脚下，
     * 保证它一定是个能站人的格子，而不是嵌在墙里的宝库方块。
     */
    private BlockPos choosePlanAnchor(CorridorNetwork.Node root) {
        if (mc.world == null) {
            return null;
        }
        BlockPos center = new BlockPos(root.x(), root.y(), root.z());
        if (!mc.world.getChunkManager().isChunkLoaded(center.getX() >> 4, center.getZ() >> 4)) {
            return null;
        }
        BlockPos stand = safeStandNear(center);
        if (!stand.equals(center)) {
            return stand;
        }
        return mc.player == null ? null : mc.player.getBlockPos();
    }

    /** 当前路线逐面外壳目标（只算一次；faces 引用变化自动重算）。 */
    private List<CorridorShellPlanner.Target> shellTargetsFor(int index) {
        if (shellPlanFaces != faces) {
            shellPlanFaces = faces;
            shellPlan = CorridorShellPlanner.plan(faces);
        }
        if (index < 0 || index >= shellPlan.size()) return List.of();
        return shellPlan.get(index).targets();
    }

    /** 预览加入整段路线的原地板/通道/外壳；外壳每格单独一个方框。 */
    private void addRouteBoxes(CorridorGeometry.Route r) {
        if (r == null) return;
        for (CorridorGeometry.Face face : r.faces()) addFaceBoxes(face);
        for (CorridorShellPlanner.FaceTargets ft : CorridorShellPlanner.plan(r.faces())) {
            for (CorridorShellPlanner.Target t : ft.targets()) {
                String key = "S" + t.x() + "," + t.y() + "," + t.z();
                if (previewKeys.add(key)) {
                    previewShell.add(new double[]{t.x(), t.y(), t.z(), t.x() + 1, t.y() + 1, t.z() + 1});
                }
            }
        }
    }

    /** 画一个面：方框来自 {@link VaultPreviewLogic#faceBoxes}，和 Builder 要挖的格同一套。 */
    private void addFaceBoxes(CorridorGeometry.Face face) {
        for (VaultPreviewLogic.Box box : VaultPreviewLogic.faceBoxes(face)) {
            if (box.floor()) {
                addFloorBox(box.x1(), box.y1(), box.z1(), box.x2(), box.y2(), box.z2());
            } else {
                addTunnelBox(box.x1(), box.y1(), box.z1(), box.x2(), box.y2(), box.z2());
            }
        }
    }

    private void addFloorBox(int x1, int y1, int z1, int x2, int y2, int z2) {
        String key = "F" + x1 + "," + y1 + "," + z1 + "," + x2 + "," + y2 + "," + z2;
        if (previewKeys.add(key)) {
            previewFloors.add(new double[]{x1, y1, z1, x2, y2, z2});
        }
    }

    private void addTunnelBox(int x1, int y1, int z1, int x2, int y2, int z2) {
        String key = "T" + x1 + "," + y1 + "," + z1 + "," + x2 + "," + y2 + "," + z2;
        if (previewKeys.add(key)) {
            previewTunnels.add(new double[]{x1, y1, z1, x2, y2, z2});
        }
    }

    // ==================== 出发 / 走位 ====================

    private boolean gateOk() {
        if (mc.player == null) {
            return false;
        }
        return countFloor() >= minFloor.get() && hasUsablePickaxe();
    }

    private String gateReason() {
        if (mc.player == null) {
            return "玩家不可用";
        }
        int floors = countFloor();
        if (floors < minFloor.get()) {
            return "海晶灯不够：背包 " + floors + "，最少 " + minFloor.get();
        }
        if (!hasUsablePickaxe()) {
            return "背包里没有能用的镐";
        }
        return "材料不足";
    }

    private int countFloor() {
        Identifier id = Identifier.tryParse(floorBlock.get());
        if (id == null) {
            return 0;
        }
        net.minecraft.item.Item item = Registries.BLOCK.get(id).asItem();
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack st = mc.player.getInventory().getStack(i);
            if (!st.isEmpty() && st.getItem() == item) {
                n += st.getCount();
            }
        }
        return n;
    }

    private boolean hasUsablePickaxe() {
        for (int i = 0; i < 36; i++) {
            ItemStack st = mc.player.getInventory().getStack(i);
            if (st.isIn(ItemTags.PICKAXES) && st.getDamage() < st.getMaxDamage() - 1) {
                return true;
            }
        }
        return false;
    }

    private void startTravel() {
        if (rootIndex < 0 || rootIndex >= nodes.size()) {
            return;
        }
        if (!gateOk()) {
            pauseManual(gateReason());
            return;
        }
        if (!PathManagers.get().isAvailable()) {
            pauseManual("没有检测到男中音，走到起点需要纯走路寻路");
            return;
        }
        CorridorNetwork.Node root = nodes.get(rootIndex);
        if (!planFrozen && planAnchor != null) {
            buildManualPreview(planAnchor);
        }
        // 走预演定死的同一个锚点，不再每次重新挑落脚点，否则第一段就从别处起算。
        travelGoal = planAnchor != null ? planAnchor
            : safeStandNear(new BlockPos(root.x(), root.y(), root.z()));
        travelTicks = 0;
        startedOnce = true;
        if (mc.player.getBlockPos().getSquaredDistance(travelGoal) <= 9.0) {
            beginEdge();
            return;
        }
        // 8.2p14：男中音只负责走路，不再允许它挖掘/放置/垫脚。
        PathManagers.get().beginWalkOnly();
        walkOnly = true;
        PathManagers.get().moveToNear(travelGoal, 2);
        stage = Stage.TRAVEL;
        if (debugMode.get()) {
            debugInfo("男中音只走路前往起点附近 %d,%d,%d；不调用它的挖掘/放置。",
                travelGoal.getX(), travelGoal.getY(), travelGoal.getZ());
        } else {
            notify("男中音只负责走路前往起点附近；不调用它的挖掘/放置。");
        }
    }

    /**
     * 起点宝库本体是墙里的方块，不能让男中音把 GoalNear 定在宝库里。
     * 已加载时在周围 3 格找脚/头两格空气、脚下实心的落脚点；未加载就先去原点。
     */
    private BlockPos safeStandNear(BlockPos center) {
        if (mc.world == null || mc.player == null) return center;
        if (!mc.world.getChunkManager().isChunkLoaded(center.getX() >> 4, center.getZ() >> 4)) {
            return center;
        }
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    BlockPos p = center.add(dx, dy, dz);
                    if (!mc.world.getChunkManager().isChunkLoaded(p.getX() >> 4, p.getZ() >> 4)) continue;
                    BlockState feet = mc.world.getBlockState(p);
                    BlockState head = mc.world.getBlockState(p.up());
                    BlockState below = mc.world.getBlockState(p.down());
                    if (!feet.isAir() || !head.isAir()) continue;
                    if (below.isAir() || below.isOf(Blocks.VAULT)) continue;
                    double d = p.getSquaredDistance(mc.player.getBlockPos());
                    if (d < bestDist) {
                        bestDist = d;
                        best = p;
                    }
                }
            }
        }
        return best == null ? center : best;
    }

    private void tickTravel() {
        travelTicks++;
        double dist = mc.player.getBlockPos().getSquaredDistance(travelGoal);
        if (dist <= 9.0) {
            stopTravel();
            beginEdge();
            return;
        }
        if (!PathManagers.get().isPathing()) {
            // 男中音可能正在放垫脚方块/等落点，不能 2 秒就判死；给 30 秒宽限。
            if (travelTicks > 20 * 30) {
                if (dist <= 16.0) {
                    stopTravel();
                    beginEdge();
                    return;
                }
                stopTravel();
                pauseManual("走不到起点 " + travelGoal.toShortString()
                    + "（男中音没路，先手动靠近或清掉挡路方块后点「继续」）");
                return;
            }
        }
        if (travelTicks > 20 * 180) {
            stopTravel();
            pauseManual("走到起点超时");
        }
    }

    /** 结束男中音隧道模式，恢复它原来的挖掘/放置设置。 */
    private void stopTravel() {
        PathManagers.get().stop();
        PathManagers.get().endTunnelTravel();
        PathManagers.get().endWalkOnly();
        tunnelTravel = false;
        walkOnly = false;
    }

    /**
     * 图内走位：只沿已经挖好的通道走，不挖不放。
     *
     * <p>面与面之间、回走到分支点都该这么走。以前这里开的是隧道模式（allowBreak/allowPlace
     * 全开），男中音为了到位会自己开路，挖到蓝框外面去，看起来就像"没按预演施工"。
     */
    /**
     * 去新一段的起点：允许挖、放、垫脚。
     *
     * <p>起点旁边常常有蜡烛、铜格栅之类的装饰，只走不挖根本过不去，男中音会一直卡着。
     * 段内面与面之间已经挖通，才用 {@link #travelWalk(BlockPos)} 的只走不挖。
     */
    private boolean travelTunnel(BlockPos goal) {
        if (!PathManagers.get().isAvailable()) {
            pauseManual("没有检测到男中音，走到起点也需要它");
            return false;
        }
        // 8.2p14：段间转场也只走路；不再让男中音开路、挖装饰或垫脚。
        PathManagers.get().beginWalkOnly();
        walkOnly = true;
        PathManagers.get().moveToPrecise(goal);
        return true;
    }

    private boolean travelWalk(BlockPos goal) {
        if (!PathManagers.get().isAvailable()) {
            pauseManual("没有检测到男中音，图内走位也需要它");
            return false;
        }
        PathManagers.get().beginWalkOnly();
        walkOnly = true;
        PathManagers.get().moveToPrecise(goal);
        return true;
    }

    /** 取预演算好的图纸；没有就返回 null，由调用方决定退化方案。 */
    private CorridorGeometry.Route plannedRoute(int index) {
        if (index < 0 || index >= plannedRoutes.size()) {
            return null;
        }
        return plannedRoutes.get(index);
    }

    private void beginEdge() {
        suffixRepairAttempts = 0;
        repairTriedObstacles.clear();
        if (!rootMarked && rootIndex >= 0 && rootIndex < nodes.size()) {
            markConnected(nodes.get(rootIndex));
            rootMarked = true;
        }
        if (stepIndex >= steps.size()) {
            finishAll();
            return;
        }
        CorridorNetwork.Step step = steps.get(stepIndex);
        CorridorNetwork.Node target = nodes.get(step.to());
        if (!gateOk()) {
            pauseManual(gateReason());
            return;
        }
        CorridorGeometry.Route planned = plannedRoute(stepIndex);
        if (planned == null) {
            // 图纸缺失（预演就规划失败）：只能按现场站位补一张，从这一段起不再是严格照图。
            BlockPos start = mc.player.getBlockPos();
            planned = target.isManualEnd()
                ? CorridorGeometry.planRouteToLantern(start.getX(), start.getY(), start.getZ(),
                    target.x(), target.y(), target.z())
                : CorridorGeometry.planRoute(start.getX(), start.getY(), start.getZ(),
                    target.x(), target.y(), target.z());
            if (planned == null) {
                targetNode = target;
                route = null;
                faces = new ArrayList<>();
                pauseManual("这一段规划失败（同 XZ 垂差等极端情况），请手动挖通/换站位后点「继续」");
                return;
            }
            planFrozen = false;
            if (debugMode.get()) {
                debugInfo("第 %d 段没有预演图纸，改为按现站位 (%d,%d,%d) 规划；后面的段会跟着现场站位走，不再严格贴蓝框。",
                    stepIndex + 1, start.getX(), start.getY(), start.getZ());
            } else {
                notify("第 %d 段没有预演图纸，改为按现场站位规划；后面的段会跟着现场站位走，不再严格贴蓝框。",
                    stepIndex + 1);
            }
        }
        if (planned.faces().isEmpty()) {
            markConnected(target);
            currentNode = step.to();
            stepIndex++;
            beginEdge();
            return;
        }

        targetNode = target;
        route = planned;
        routeDimension = mc.world.getRegistryKey();
        faces = planned.faces();
        faceIndex = 0;
        faceRetryCount = 0;
        buildSettleTicks = 0;
        repositionForFace = false;
        stage = Stage.POSITION;
        positionTicks = 0;
        int[] stand = CorridorGeometry.standPos(faces.get(0));
        positionGoal = new BlockPos(stand[0], stand[1], stand[2]);
        if (!travelTunnel(positionGoal)) return;
        if (debugMode.get()) {
            debugInfo("第 %d/%d 段：→ (%d,%d,%d)，%d 面。", stepIndex + 1, steps.size(),
                target.x(), target.y(), target.z(), faces.size());
        } else {
            notify("开始第 %d/%d 段施工（%d 面）。", stepIndex + 1, steps.size(), faces.size());
        }
    }

    private void tickPosition() {
        positionTicks++;
        BlockPos p = mc.player.getBlockPos();
        boolean exact = repositionForFace;
        double dist = p.getSquaredDistance(positionGoal);
        if (exact ? p.equals(positionGoal) : dist <= 4) {
            stopTravel();
            onPositionReached();
            return;
        }
        if (!PathManagers.get().isPathing() && positionTicks > 20 * 30) {
            if (!exact && dist <= 9) {
                stopTravel();
                onPositionReached();
                return;
            }
            stopTravel();
            pauseManual(exact ? "走不到这一面的挖掘位 " + positionGoal.toShortString()
                : "走不到这一面的起点 " + positionGoal.toShortString());
            return;
        }
        if (positionTicks > 20 * 120) {
            PathManagers.get().stop();
            pauseManual("走位超时 " + positionGoal.toShortString());
        }
    }

    private void onPositionReached() {
        PathManagers.get().endTunnelTravel();
        tunnelTravel = false;
        if (repositionForFace) {
            repositionForFace = false;
            startFace();
            return;
        }
        stage = Stage.DIG;
        startFace();
    }

    // ==================== 施工 ====================

    private void startFace() {
        if (faceIndex >= faces.size()) {
            endEdge();
            return;
        }
        buildSettleTicks = 0;
        CorridorGeometry.Face face = faces.get(faceIndex);
        int[] stand = CorridorGeometry.standPos(face);
        BlockPos goal = new BlockPos(stand[0], stand[1], stand[2]);
        if (!mc.player.getBlockPos().equals(goal)) {
            repositionForFace = true;
            positionGoal = goal;
            positionTicks = 0;
            stage = Stage.POSITION;
            if (!travelWalk(goal)) return;
            return;
        }
        if (!faceAreaLoaded(face)) {
            chunkWaitTicks = 0;
            stage = Stage.WAIT_CHUNK;
            return;
        }
        // 8.2p14：施工始终走自写挖掘/空中放置；Baritone 只用于走路。
        digger.start(face, options(), shellTargetsFor(faceIndex));
        stage = Stage.DIG;
    }

    /** 长隧道跨界时：目标面所在区块没加载就先等，不能把未加载当空气跳过。 */
    private void tickWaitChunk() {
        if (faceIndex >= faces.size()) {
            endEdge();
            return;
        }
        CorridorGeometry.Face face = faces.get(faceIndex);
        if (faceAreaLoaded(face)) {
            chunkWaitTicks = 0;
            startFace();
            return;
        }
        chunkWaitTicks++;
        if (chunkWaitTicks == 1) {
            if (debugMode.get()) {
                debugInfo("等区块加载：第 %d/%d 面 (%d,%d,%d)。",
                    faceIndex + 1, faces.size(), face.plane(), face.footY(), face.center());
            } else {
                notify("等区块加载：第 %d/%d 面。", faceIndex + 1, faces.size());
            }
        }
        if (chunkWaitTicks > 20 * 20) {
            pauseManual("目标面区块 20 秒还没加载，往前走近一点后点「继续」");
        }
    }

    private boolean faceAreaLoaded(CorridorGeometry.Face face) {
        if (mc.world == null) {
            return false;
        }
        List<int[]> cells = new ArrayList<>(16);
        cells.addAll(CorridorGeometry.faceBlocks(face));
        cells.addAll(CorridorGeometry.stepHeadroomBlocks(face));
        cells.addAll(CorridorGeometry.floorBlocks(face));
        for (CorridorShellPlanner.Target t : shellTargetsFor(faceIndex)) {
            cells.add(new int[]{t.x(), t.y(), t.z()});
        }
        for (int[] b : cells) {
            if (!mc.world.getChunkManager().isChunkLoaded(b[0] >> 4, b[2] >> 4)) {
                return false;
            }
        }
        return true;
    }

    /** 当前面收工：到站就标记宝库已连，然后推进到下一面或下一段。 */
    private void completeFace() {
        faceRetryCount = 0;
        buildSettleTicks = 0;
        faceIndex++;
        if (faceIndex >= faces.size()) {
            endEdge();
        } else {
            startFace();
        }
    }

    private void tickDig() {
        CorridorDigger.Result result = digger.tick();
        switch (result) {
            case RUNNING -> {
            }
            case PAUSED -> {
                if (digger.isPaused()) {
                    pauseManual(digger.pauseReason());
                } else {
                    long now = System.currentTimeMillis();
                    if (now - lastPauseNoticeMs > 4000) {
                        lastPauseNoticeMs = now;
                        String rawPause = digger.pauseReason().isEmpty() ? "界面打开" : digger.pauseReason();
                        if (debugMode.get()) {
                            debugInfo("暂停：%s", rawPause);
                        } else {
                            notify("暂停：%s", CorridorAnnouncements.briefReason(rawPause));
                        }
                    }
                }
            }
            case FAILED -> {
                if (debugMode.get()) {
                    debugInfo("停止：%s", digger.failReason());
                } else {
                    notify("停止：%s", CorridorAnnouncements.briefReason(digger.failReason()));
                }
                stage = Stage.DONE;
                digger.stop();
                PathManagers.get().stop();
            }
            case NEED_BACK -> {
                CorridorGeometry.Face face = faces.get(faceIndex);
                int maxRetries = autoRetries.get();
                if (!FaceRetryLogic.shouldRetry(faceRetryCount, maxRetries)) {
                    pauseFace("自写回退回读未完成（可能是保护方块挡住或地板/背排未铺好）", face);
                    return;
                }
                faceRetryCount++;
                if (debugMode.get()) {
                    debugInfo("第 %d/%d 面回读未完成，退回重挖 %d/%d（%s）。", faceIndex + 1, faces.size(),
                        faceRetryCount, maxRetries, faceIssue(face));
                } else {
                    notify("第 %d/%d 面回读未完成，正在退回重挖。", faceIndex + 1, faces.size());
                }
                int[] stand = CorridorGeometry.standPos(face);
                repositionForFace = true;
                positionGoal = new BlockPos(stand[0], stand[1], stand[2]);
                positionTicks = 0;
                stage = Stage.POSITION;
                if (!travelWalk(positionGoal)) return;
            }
            case FACE_DONE -> completeFace();
            default -> {
            }
        }
    }

    private void tickBuild() {
        buildTicks++;
        if (buildTicks <= 2) {
            return;
        }
        if (PathManagers.get().isBuilding()) {
            if (PathManagers.get().isBuildPaused()) {
                PathManagers.get().stopBuilding();
                PathManagers.get().endTunnelTravel();
                retryFace("男中音施工暂停（材料不够或放不下）");
                return;
            }
            if (buildTicks > 20 * 120) {
                PathManagers.get().stopBuilding();
                PathManagers.get().endTunnelTravel();
                retryFace("男中音施工超时");
            }
            return;
        }
        PathManagers.get().endTunnelTravel();
        CorridorGeometry.Face face = faces.get(faceIndex);
        FaceRetryLogic.Decision decision = FaceRetryLogic.decide(faceComplete(face),
            buildSettleTicks, faceRetryCount, autoRetries.get());
        switch (decision) {
            case COMPLETE -> {
                buildSettleTicks = 0;
                completeFace();
            }
            case WAIT -> buildSettleTicks++;
            case RETRY -> retryFace("男中音施工结束但面没完成");
            case PAUSE -> retryFace("男中音施工结束但面没完成");
        }
    }

    /** 当前面自动重试一次；到上限才暂停等人。 */
    private void retryFace(String reason) {
        CorridorGeometry.Face face = faces.get(faceIndex);
        // 保护方块挡住旧路当前面：不拆旧路，保留已施工前缀，从工作面绕障重算尾段接回同一目标。
        if (tryRepairBlockedSuffix(reason)) {
            startFace();
            return;
        }
        int max = autoRetries.get();
        if (!FaceRetryLogic.shouldRetry(faceRetryCount, max)) {
            pauseFace(reason, face);
            return;
        }
        faceRetryCount++;
        buildSettleTicks = 0;
        if (debugMode.get()) {
            debugInfo("第 %d/%d 面自动重试 %d/%d：%s（%s）。", faceIndex + 1, faces.size(),
                faceRetryCount, max, reason, faceIssue(face));
        } else {
            notify("第 %d/%d 面暂未完成，正在自动重试。", faceIndex + 1, faces.size());
        }
        startFace();
    }

    /** 当前面试图挖开/铺地板时真正挡住的宝库方块（目标本体右列脚格除外），返回几何规划键。 */
    private Set<Long> blockingVaults(CorridorGeometry.Face face) {
        Set<Long> out = new HashSet<>();
        if (mc.world == null) {
            return out;
        }
        for (int[] b : CorridorGeometry.faceBlocks(face)) collectBlockingVault(face, b, out);
        for (int[] b : CorridorGeometry.stepHeadroomBlocks(face)) collectBlockingVault(face, b, out);
        for (int[] b : CorridorGeometry.floorBlocks(face)) collectBlockingVault(face, b, out);
        for (int[] b : CorridorGeometry.backRowBlocks(face)) collectBlockingVault(face, b, out);
        return out;
    }

    private void collectBlockingVault(CorridorGeometry.Face face, int[] b, Set<Long> out) {
        BlockPos pos = new BlockPos(b[0], b[1], b[2]);
        if (allowedTargetCell(face, pos)) {
            return;
        }
        // 8.2p12：外侧拐角补地板位上的真实宝库可原样当地板支撑，不算挡路。
        if (CorridorGeometry.isCornerFloorCell(face, b[0], b[1], b[2])) {
            return;
        }
        if (mc.world.getBlockState(pos).getBlock() instanceof VaultBlock) {
            out.add(CorridorGeometry.vaultKey(b[0], b[1], b[2]));
        }
    }

    /**
     * 保留已施工前缀，只重算被挡面之后的尾段：
     * 从上一面出口（或本段起点）出发，带着已施工前缀的 footprint 和全部宝库实体障碍重新规划到同一目标；
     * 新尾段出口必须仍是原出口，才能保证后续段锚点不变。成功后原位替换当前 plannedRoutes[stepIndex]。
     */
    private boolean tryRepairBlockedSuffix(String reason) {
        if (route == null || targetNode == null || !targetNode.isVault() || faceIndex < 0 || faceIndex >= faces.size()
            || stepIndex < 0 || stepIndex >= plannedRoutes.size() || plannedRoutes.get(stepIndex) == null
            || suffixRepairAttempts >= 3) {
            return false;
        }
        Set<Long> blockers = blockingVaults(faces.get(faceIndex));
        if (blockers.isEmpty()) {
            return false;
        }
        for (long key : blockers) {
            if (!repairTriedObstacles.add(key)) {
                return false; // 同一批阻挡物已尝试绕一次仍未过，交给原重试/暂停逻辑，避免死循环
            }
        }
        int oldTotal = faces.size();
        int oldSuffix = oldTotal - faceIndex;
        int[] frontier = faceIndex == 0
            ? new int[]{route.startX(), route.startY(), route.startZ()}
            : CorridorGeometry.exitStand(faces.get(faceIndex - 1));
        Set<Long> protectedKeys = new HashSet<>();
        for (CorridorNetwork.Node v : recordedVaultNodes()) {
            protectedKeys.add(CorridorGeometry.vaultKey(v.x(), v.y(), v.z()));
        }
        protectedKeys.addAll(blockers);
        List<CorridorGeometry.Footprint> previous = new ArrayList<>();
        for (int i = 0; i < stepIndex && i < plannedRoutes.size(); i++) {
            CorridorGeometry.Route earlier = plannedRoutes.get(i);
            if (earlier != null) previous.add(CorridorGeometry.footprint(earlier));
        }
        if (faceIndex > 0) {
            CorridorGeometry.Route prefixRoute = new CorridorGeometry.Route(List.of(),
                List.copyOf(faces.subList(0, faceIndex)),
                route.startX(), route.startZ(), route.startY(),
                route.vaultX(), route.vaultY(), route.vaultZ());
            previous.add(CorridorGeometry.footprint(prefixRoute));
        }
        CorridorGeometry.Face previousFace = faceIndex > 0 ? faces.get(faceIndex - 1) : null;
        CorridorGeometry.Route suffix = CorridorGeometry.planRoute(frontier[0], frontier[1], frontier[2],
            targetNode.x(), targetNode.y(), targetNode.z(), previous, protectedKeys, previousFace);
        CorridorGeometry.Route spliced = CorridorGeometry.spliceSuffix(route, faceIndex, suffix);
        if (spliced == null) {
            if (debugMode.get()) {
                debugInfo("第 %d 面被保护宝库挡住，但从工作面绕障后无法在原出口接回目标 (%d,%d,%d)，保留旧路暂停。",
                    faceIndex + 1, targetNode.x(), targetNode.y(), targetNode.z());
            } else {
                notify("第 %d 面被保护宝库挡住，从工作面绕障后无法接回原路线，已保留旧路暂停。",
                    faceIndex + 1);
            }
            return false;
        }
        suffixRepairAttempts++;
        plannedRoutes.set(stepIndex, spliced);
        route = spliced;
        faces = spliced.faces();
        faceRetryCount = 0;
        buildSettleTicks = 0;
        lastCheckpointSignature = "";
        if (debugMode.get()) {
            debugInfo("第 %d 面被保护宝库挡住（%s）：保留已施工的前 %d 面，从工作面绕障重排尾段 %d 面 → %d 面，仍接回原目标 (%d,%d,%d)，后续 %d 段原锚点不变。",
                faceIndex + 1, reason, faceIndex, oldSuffix, suffix.faces().size(),
                targetNode.x(), targetNode.y(), targetNode.z(), steps.size() - stepIndex - 1);
        } else {
            notify("第 %d 面被保护宝库挡住：已保留前面已施工的通道，自动绕障重排后续路线。", faceIndex + 1);
        }
        return true;
    }

    private void pauseFace(String reason, CorridorGeometry.Face face) {
        int max = autoRetries.get();
        String retried = max <= 0 ? "" : "自动重试 " + faceRetryCount + " 次仍未完成，";
        String detail = "第 " + (faceIndex + 1) + "/" + faces.size() + " 面" + retried
            + "（" + reason + "；" + faceIssue(face) + "），处理完点「继续」";
        String brief = "第 " + (faceIndex + 1) + "/" + faces.size() + " 面"
            + (max <= 0 ? "未完成" : "自动重试后仍未完成")
            + "，请检查材料、背包空间或站位";
        pauseManual(detail, brief);
    }

    /** 报出当前面第一个不满足的格子，方便自动重试失败/暂停时定位。 */
    private String faceIssue(CorridorGeometry.Face face) {
        if (mc.world == null) {
            return "世界不可用";
        }
        for (int[] b : CorridorGeometry.faceBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (isProtected(pos)) {
                if (!allowedTargetCell(face, pos)) {
                    return "被保护方块挡住 " + pos.toShortString() + " " + blockId(pos);
                }
                continue;
            }
            if (!mc.world.getBlockState(pos).isAir()) {
                return "没挖开 " + pos.toShortString() + " " + blockId(pos);
            }
        }
        for (int[] b : CorridorGeometry.stepHeadroomBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (isProtected(pos)) {
                if (!allowedTargetCell(face, pos)) {
                    return "头顶净空被保护方块挡住 " + pos.toShortString() + " " + blockId(pos);
                }
                continue;
            }
            if (!mc.world.getBlockState(pos).isAir()) {
                return "头顶净空没挖开 " + pos.toShortString() + " " + blockId(pos);
            }
        }
        for (int[] b : CorridorGeometry.floorBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (isProtected(pos)) {
                if (!allowedTargetCell(face, pos) && !allowedCornerVaultSupport(face, pos)) {
                    return "地板位置被保护方块挡住 " + pos.toShortString() + " " + blockId(pos);
                }
                continue;
            }
            if (!isPlacedFloor(pos)) {
                return "缺地板 " + pos.toShortString();
            }
        }
        for (CorridorShellPlanner.Target t : shellTargetsFor(faceIndex)) {
            BlockPos pos = new BlockPos(t.x(), t.y(), t.z());
            BlockState st = mc.world.getBlockState(pos);
            if (Registries.BLOCK.getId(st.getBlock()).toString().equals(shellBlock.get().trim())) continue;
            if (isProtected(pos)) continue;
            boolean empty = st.getCollisionShape(mc.world, pos).isEmpty();
            if (!st.isReplaceable() || !empty) {
                if (replaceShellSolid.get() && !(st.getBlock() instanceof VaultBlock)) {
                    return "外壳格待挖待换 " + pos.toShortString();
                }
                continue;
            }
            return "缺外壳 " + pos.toShortString();
        }
        return "格子已满足但仍判定未完成";
    }

    private String blockId(BlockPos pos) {
        if (mc.world == null) {
            return "?";
        }
        return Registries.BLOCK.getId(mc.world.getBlockState(pos).getBlock()).toString();
    }

    /** 施工结束后按和自写放置器一样的标准回读校验，避免男中音说做完了其实漏了。 */
    private boolean faceComplete(CorridorGeometry.Face face) {
        if (mc.world == null) {
            return false;
        }
        for (int[] b : CorridorGeometry.faceBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (isProtected(pos)) {
                if (!allowedTargetCell(face, pos)) return false;
                continue;
            }
            if (!mc.world.getBlockState(pos).isAir()) return false;
        }
        for (int[] b : CorridorGeometry.stepHeadroomBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (isProtected(pos)) {
                if (!allowedTargetCell(face, pos)) return false;
                continue;
            }
            if (!mc.world.getBlockState(pos).isAir()) return false;
        }
        for (int[] b : CorridorGeometry.floorBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (isProtected(pos)) {
                if (!allowedTargetCell(face, pos) && !allowedCornerVaultSupport(face, pos)) return false;
                continue;
            }
            if (!isPlacedFloor(pos)) return false;
        }
        for (CorridorShellPlanner.Target t : shellTargetsFor(faceIndex)) {
            BlockPos pos = new BlockPos(t.x(), t.y(), t.z());
            BlockState st = mc.world.getBlockState(pos);
            if (Registries.BLOCK.getId(st.getBlock()).toString().equals(shellBlock.get().trim())) continue;
            if (isProtected(pos)) continue;
            boolean empty = st.getCollisionShape(mc.world, pos).isEmpty();
            if (!st.isReplaceable() || !empty) {
                if (replaceShellSolid.get() && !(st.getBlock() instanceof VaultBlock)) return false;
                continue;
            }
            return false;
        }
        return true;
    }

    /** 只有当前目标的宝库本体允许占着右列格不被挖；其他保护方块出现在通道里都要暂停。 */
    private boolean allowedTargetCell(CorridorGeometry.Face face, BlockPos pos) {
        return targetNode != null && targetNode.isVault()
            && pos.getX() == targetNode.x() && pos.getY() == targetNode.y() && pos.getZ() == targetNode.z()
            && face.hasVaultOnRight(targetNode.x(), targetNode.z());
    }

    /** 8.2p12：直角转弯外侧补地板位若已是真实不祥/普通宝库方块，保留本体当作地板支撑，不挖不换。 */
    private boolean allowedCornerVaultSupport(CorridorGeometry.Face face, BlockPos pos) {
        return mc.world != null
            && CorridorGeometry.isCornerFloorCell(face, pos.getX(), pos.getY(), pos.getZ())
            && mc.world.getBlockState(pos).getBlock() instanceof VaultBlock;
    }

    private boolean isProtected(BlockPos pos) {
        if (vaultKeys().contains(pos.asLong())) {
            return true;
        }
        if (mc.world == null) {
            return false;
        }
        BlockState state = mc.world.getBlockState(pos);
        return state.getBlock() instanceof VaultBlock
            || VaultGuardLogic.isForbiddenBlock(Registries.BLOCK.getId(state.getBlock()).toString());
    }

    private void endEdge() {
        if (targetNode != null) {
            if (targetNode.isManualEnd()) {
                cleanedEdge = false;
                if (debugMode.get()) {
                    debugInfo("已接入手动海晶灯接驳点 (%d,%d,%d)；旧隧道原地保留，不重挖、不清理、不记账宝库。",
                        targetNode.x(), targetNode.y(), targetNode.z());
                } else {
                    notify("已接入手动海晶灯接驳点；旧隧道原地保留，不重挖、不清理。");
                }
                advanceEdge();
                return;
            }
            if (!targetNode.isVault()) {
                cleanedEdge = false;
                advanceEdge();
                return;
            }
            if (mc.world != null
                && mc.world.getChunkManager().isChunkLoaded(targetNode.x() >> 4, targetNode.z() >> 4)
                && !(mc.world.getBlockState(new BlockPos(targetNode.x(), targetNode.y(), targetNode.z()))
                    .getBlock() instanceof VaultBlock)) {
                abandon(targetNode, "目标宝库已不存在（被破坏或挖掉），跳过");
                cleanedEdge = false;
                advanceEdge();
                return;
            }
            boolean dockingStation = dockingStationKeys.contains(
                BlockPos.asLong(targetNode.x(), targetNode.y(), targetNode.z()));
            if (dockingStation) {
                // 接驳站内部早已连完：跨号隧道到达右列脚格即算接入成功，不重复记账也不重挖/清理它周围。
                if (debugMode.get()) {
                    debugInfo("已接入接驳站 (%d,%d,%d)；它内部此前已连完，不重复挖内部。",
                        targetNode.x(), targetNode.y(), targetNode.z());
                } else {
                    notify("已接入接驳站；它内部此前已连完，不重复挖内部。");
                }
            } else {
                markConnected(targetNode);
            }
            if (!dockingStation && cleanAround.get() && !cleanedEdge
                && PathManagers.get().buildCleanupAround(targetNode.x(), targetNode.y(), targetNode.z(),
                    options().floorBlockId())) {
                // 宝库旁边还挂着蜡烛、花盆、铜格栅，先把 26 邻格清干净再走。
                cleanedEdge = true;
                cleanTicks = 0;
                stage = Stage.CLEAN;
                if (debugMode.get()) {
                    debugInfo("清理宝库周围：%d,%d,%d（只留宝库本体和容器）。",
                        targetNode.x(), targetNode.y(), targetNode.z());
                } else {
                    notify("清理宝库周围（只留宝库本体和容器）。");
                }
                return;
            }
        }
        cleanedEdge = false;
        advanceEdge();
    }

    private void advanceEdge() {
        currentNode = steps.get(stepIndex).to();
        stepIndex++;
        route = null;
        faces = new ArrayList<>();
        faceIndex = 0;
        if (stepIndex >= steps.size()) {
            finishAll();
        } else {
            beginEdge();
        }
    }

    /** 等男中音把宝库 26 邻格清完；清不动也不堵路，超时就跳过。 */
    private void tickClean() {
        cleanTicks++;
        if (cleanTicks <= 2) {
            return;
        }
        if (PathManagers.get().isBuildPaused()) {
            PathManagers.get().stopBuilding();
            notify("清理宝库周围被男中音暂停（材料或空间不够），先继续挖下一段。");
            cleanedEdge = false;
            advanceEdge();
            return;
        }
        if (PathManagers.get().isBuilding()) {
            if (cleanTicks > 20 * 90) {
                PathManagers.get().stopBuilding();
                notify("清理宝库周围超时，先继续挖下一段。");
                cleanedEdge = false;
                advanceEdge();
            }
            return;
        }
        cleanedEdge = false;
        advanceEdge();
    }

    private void markConnected(CorridorNetwork.Node node) {
        if (node == null || !node.isVault()) {
            return;
        }
        predicted.remove(BlockPos.asLong(node.x(), node.y(), node.z()));
        if (store.markConnected(currentScope(), node.x(), node.y(), node.z())) {
            store.saveIfDirty();
            if (debugMode.get()) {
                debugInfo("已连上 (%d,%d,%d)，继续往前。", node.x(), node.y(), node.z());
            } else {
                notify("已连上一个宝库，继续往前。");
            }
        }
    }

    private void abandon(CorridorNetwork.Node node, String reason) {
        if (node == null) {
            return;
        }
        if (store.markAbandoned(currentScope(), node.x(), node.y(), node.z())) {
            store.saveIfDirty();
            if (debugMode.get()) {
                debugInfo("放弃 (%d,%d,%d)：%s。", node.x(), node.y(), node.z(), reason);
            } else {
                notify("目标宝库已不存在（被破坏或挖掉），已跳过并记为放弃。");
            }
        }
    }

    private boolean hasUnconnectedHits() {
        String scope = currentScope();
        for (VaultEspLogic.Hit hit : hits.values()) {
            if (!store.isConnected(scope, hit.x(), hit.y(), hit.z())
                && !store.isAbandoned(scope, hit.x(), hit.y(), hit.z())) {
                return true;
            }
        }
        return false;
    }

    private void finishAll() {
        VaultCorridorCheckpointStore.delete();
        lastCheckpointSignature = "";
        String scope = currentScope();
        String back = planAnchor != null
            ? (debugMode.get()
                ? "；通道是通的，可原路走回起点 (" + planAnchor.getX() + "," + planAnchor.getY() + "," + planAnchor.getZ() + ")"
                : "；通道是通的，可原路走回起点")
            : "";
        notify("收工：已连 %d 个宝库，放弃 %d 个%s。",
            store.connectedCount(scope), store.abandonedCount(scope), back);
        stage = Stage.DONE;
        pendingDisable = true;
        digger.stop();
        PathManagers.get().stop();
    }

    private CorridorDigger.Options options() {
        return new CorridorDigger.Options(reach.get(), pickPercent.get(), stuckTicks.get(),
            autoWalk.get(), stepMode.get(), floorBlock.get(), minFloor.get(), vaultKeys(),
            targetNode != null && targetNode.isVault() ? targetNode : null,
            shellBlock.get().trim(), replaceShellSolid.get());
    }

    private Set<Long> vaultKeys() {
        Set<Long> keys = new HashSet<>();
        String scope = currentScope();
        if (scope != null) {
            for (TrialChamberRecord record : chamberStore.chambers(scope)) {
                for (TrialChamberRecord.Vault v : record.vaults()) {
                    // 已现场确认消失的“放弃”记录是空格，不再当墙；真实存在过的已连/未处理宝库继续保护。
                    if (store.isAbandoned(scope, v.x(), v.y(), v.z())) {
                        continue;
                    }
                    keys.add(BlockPos.asLong(v.x(), v.y(), v.z()));
                }
            }
        }
        for (CorridorNetwork.Node node : nodes) {
            if (node.isVault()) {
                keys.add(BlockPos.asLong(node.x(), node.y(), node.z()));
            }
        }
        return keys;
    }

    /** 当前作用域记录过的全部宝库坐标（含已连/已放弃），供规划器当作不可穿越的实体障碍。 */
    private List<CorridorNetwork.Node> recordedVaultNodes() {
        List<CorridorNetwork.Node> out = new ArrayList<>();
        String scope = currentScope();
        if (scope == null) {
            return out;
        }
        for (TrialChamberRecord record : chamberStore.chambers(scope)) {
            for (TrialChamberRecord.Vault v : record.vaults()) {
                if (store.isAbandoned(scope, v.x(), v.y(), v.z())) {
                    continue;
                }
                out.add(new CorridorNetwork.Node(v.x(), v.y(), v.z()));
            }
        }
        return out;
    }

    // ==================== 已连的现场证据（8.2p6） ====================

    private record ConnectionInspection(boolean[] connected, boolean complete) {
    }

    /**
     * 只看已加载世界里的真实施工痕迹判断哪些宝库已经连上：
     * 四个可能来向中任一处存在完整到达面（3×2 空气 + 海晶灯地板/背排）即现场已连；
     * 一座试炼之地恰好缺一个到达面时，把缺的那个认作链式施工的根宝库，整座内部完工。
     * 未加载格无法读取时，才用本地旧记录作暂时缓存；区块加载后若现场无证据会清掉旧缓存。
     */
    private ConnectionInspection inspectConnections(String scope, List<int[]> vaults, boolean refreshCache) {
        int n = vaults.size();
        boolean[] connected = new boolean[n];
        if (n == 0) {
            return new ConnectionInspection(connected, false);
        }
        VaultConnectionEvidence.ChamberEvidence raw =
            VaultConnectionEvidence.inspect(vaults, this::evidenceCell);
        int present = 0;
        for (int i = 0; i < n; i++) {
            VaultConnectionEvidence.Evidence state = raw.arrivals().get(i);
            if (state == VaultConnectionEvidence.Evidence.PRESENT) {
                present++;
            }
            boolean knownConnected = raw.connected().get(i);
            if (!knownConnected && state == VaultConnectionEvidence.Evidence.UNKNOWN && scope != null) {
                int[] v = vaults.get(i);
                knownConnected = store.isConnected(scope, v[0], v[1], v[2]);
            }
            connected[i] = knownConnected;
        }
        boolean complete = raw.complete();
        if (!complete) {
            boolean all = present > 0;
            for (boolean c : connected) {
                if (!c) {
                    all = false;
                    break;
                }
            }
            // 只有“现场已确认一部分 + 其余在未加载区且有此前已确认缓存”才能全连。
            if (all && present > 0) {
                complete = true;
            }
        }
        if (complete) {
            for (int i = 0; i < n; i++) {
                connected[i] = true;
            }
        }
        if (scope != null && refreshCache) {
            for (int i = 0; i < n; i++) {
                int[] v = vaults.get(i);
                VaultConnectionEvidence.Evidence state = raw.arrivals().get(i);
                if (connected[i]) {
                    // 直接看到到达面、或由“整座只缺根”推断出的根，都写回为已观测缓存。
                    store.markConnected(scope, v[0], v[1], v[2]);
                } else if (state == VaultConnectionEvidence.Evidence.ABSENT) {
                    // 区块已加载且现场明确没有到达面：旧白名单记录不能再冒充已连。
                    store.unmarkConnected(scope, v[0], v[1], v[2]);
                }
            }
        }
        return new ConnectionInspection(connected, complete);
    }

    private ConnectionInspection inspectConnections(String scope, TrialChamberRecord record, boolean refreshCache) {
        List<int[]> coords = new ArrayList<>(record.vaults().size());
        for (TrialChamberRecord.Vault v : record.vaults()) {
            coords.add(new int[]{v.x(), v.y(), v.z()});
        }
        return inspectConnections(scope, coords, refreshCache);
    }

    private VaultConnectionEvidence.Cell evidenceCell(int x, int y, int z) {
        if (mc.world == null) {
            return VaultConnectionEvidence.Cell.UNKNOWN;
        }
        if (!mc.world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) {
            return VaultConnectionEvidence.Cell.UNKNOWN;
        }
        BlockState state = mc.world.getBlockState(new BlockPos(x, y, z));
        if (state == null) {
            return VaultConnectionEvidence.Cell.UNKNOWN;
        }
        if (state.isAir()) {
            return VaultConnectionEvidence.Cell.AIR;
        }
        String id = Registries.BLOCK.getId(state.getBlock()).toString();
        String wanted = floorBlock.get() == null ? "" : floorBlock.get().trim();
        if (id.equals(wanted) || id.equals("minecraft:sea_lantern")) {
            return VaultConnectionEvidence.Cell.FLOOR;
        }
        return VaultConnectionEvidence.Cell.OTHER;
    }

    private String currentScope() {
        if (mc.world == null) {
            return null;
        }
        String server = mc.getCurrentServerEntry() != null
            ? mc.getCurrentServerEntry().address : "单人";
        return server + "|" + mc.world.getRegistryKey().getValue();
    }

    // ==================== 渲染 ====================

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.world == null || mc.player == null) {
            return;
        }
        String scope = currentScope();
        renderVaults(event, scope);

        if (preview.get()) {
            renderPreview(event);
        }
        if (renderFace.get() && route != null && faceIndex >= 0 && faceIndex < faces.size()) {
            CorridorGeometry.Face face = faces.get(faceIndex);
            for (int[] b : CorridorGeometry.faceBlocks(face)) {
                event.renderer.box(new BlockPos(b[0], b[1], b[2]),
                    faceColor.get(), faceColor.get(), ShapeMode.Lines, 0);
            }
        }
    }

    /** 宝库方块与起点 3×3×3 白框。 */
    private void renderVaults(Render3DEvent event, String scope) {
        if (!renderVault.get()) {
            return;
        }
        Set<Long> drawn = new HashSet<>();
        if (scope != null) {
            for (TrialChamberRecord record : chamberStore.chambers(scope)) {
                for (TrialChamberRecord.Vault v : record.vaults()) {
                    long key = BlockPos.asLong(v.x(), v.y(), v.z());
                    if (!drawn.add(key)) {
                        continue;
                    }
                    BlockPos pos = new BlockPos(v.x(), v.y(), v.z());
                    SettingColor color;
                    if (store.isConnected(scope, v.x(), v.y(), v.z())) {
                        color = connectedColor.get();
                    } else if (store.isAbandoned(scope, v.x(), v.y(), v.z())) {
                        color = abandonedColor.get();
                    } else if (targetNode != null
                        && targetNode.x() == v.x() && targetNode.y() == v.y() && targetNode.z() == v.z()) {
                        color = targetColor.get();
                    } else if (rootIndex >= 0 && rootIndex < nodes.size()
                        && nodes.get(rootIndex).x() == v.x()
                        && nodes.get(rootIndex).y() == v.y()
                        && nodes.get(rootIndex).z() == v.z()) {
                        color = startColor.get();
                    } else {
                        color = vaultColor.get();
                    }
                    event.renderer.box(pos, color, color, ShapeMode.Sides, 0);
                }
            }
        }

        if (rootIndex >= 0 && rootIndex < nodes.size()) {
            CorridorNetwork.Node root = nodes.get(rootIndex);
            event.renderer.box(root.x() - 1, root.y(), root.z() - 1,
                root.x() + 2, root.y() + 3, root.z() + 2,
                startColor.get(), startColor.get(), ShapeMode.Lines, 0);
        }
    }

    /**
     * 预先渲染只画方框线，并按实际世界状态剔除已完成的格子：
     * 海晶灯已经铺上的地板格不画；2 格高都已经挖成空气的通道格也不画。
     */
    private void renderPreview(Render3DEvent event) {
        if (renderFloor.get()) {
            renderPreviewFloors(event);
        }
        if (renderRoute.get()) {
            renderPreviewTunnels(event);
            renderPreviewShell(event);
            renderManualAnchors(event);
        }
    }

    /** 外壳目标预览：默认跳过的实心格不画，已完成的不画，其余用琥珀色小方框。 */
    private void renderPreviewShell(Render3DEvent event) {
        if (mc.world == null) return;
        SettingColor color = new SettingColor(251, 191, 36, 220);
        for (double[] box : previewShell) {
            BlockPos pos = new BlockPos((int) box[0], (int) box[1], (int) box[2]);
            BlockState st = mc.world.getBlockState(pos);
            if (Registries.BLOCK.getId(st.getBlock()).toString().equals(shellBlock.get().trim())) continue;
            boolean collisionEmpty = st.getCollisionShape(mc.world, pos).isEmpty();
            if (!st.isReplaceable() || !collisionEmpty) {
                if (!replaceShellSolid.get() || isProtected(pos)) continue;
            }
            event.renderer.box(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1,
                color, color, ShapeMode.Lines, 0);
        }
    }

    /** 手动点标记：出发点绿色框、接入点琥珀色框，标在脚下那格地板方块上（原地不挖）。 */
    private void renderManualAnchors(Render3DEvent event) {
        if (manualAnchors == null) {
            return;
        }
        if (manualAnchors.start() != null) {
            ManualDockStore.Point p = manualAnchors.start();
            SettingColor color = new SettingColor(52, 211, 153, 255);
            event.renderer.box(p.x(), p.y(), p.z(), p.x() + 1, p.y() + 1, p.z() + 1,
                color, color, ShapeMode.Lines, 0);
        }
        if (manualAnchors.end() != null) {
            ManualDockStore.Point p = manualAnchors.end();
            SettingColor color = new SettingColor(251, 191, 36, 255);
            event.renderer.box(p.x(), p.y(), p.z(), p.x() + 1, p.y() + 1, p.z() + 1,
                color, color, ShapeMode.Lines, 0);
        }
    }

    private void renderPreviewFloors(Render3DEvent event) {
        for (double[] box : previewFloors) {
            int x1 = (int) Math.floor(box[0]);
            int y1 = (int) Math.floor(box[1]);
            int z1 = (int) Math.floor(box[2]);
            int x2 = (int) Math.ceil(box[3]);
            int y2 = (int) Math.ceil(box[4]);
            int z2 = (int) Math.ceil(box[5]);
            if (allBoxFloor(x1, y1, z1, x2, y2, z2)) {
                continue;
            }
            // 每个 3x1x3 地板条只画一个整体线框（不再逐格堆小方块）。
            event.renderer.box(x1, y1, z1, x2, y2, z2,
                floorColor.get(), floorColor.get(), ShapeMode.Lines, 0);
        }
    }

    private void renderPreviewTunnels(Render3DEvent event) {
        for (double[] box : previewTunnels) {
            int x1 = (int) Math.floor(box[0]);
            int y1 = (int) Math.floor(box[1]);
            int z1 = (int) Math.floor(box[2]);
            int x2 = (int) Math.ceil(box[3]);
            int y2 = (int) Math.ceil(box[4]);
            int z2 = (int) Math.ceil(box[5]);
            if (allBoxAir(x1, y1, z1, x2, y2, z2)) {
                continue;
            }
            // 3x2 面画一个整体线框，台阶头顶净空等 1 格盒照画；不再拆成 6 个小方块。
            event.renderer.box(x1, y1, z1, x2, y2, z2,
                routeColor.get(), routeColor.get(), ShapeMode.Lines, 0);
        }
    }

    private boolean allBoxFloor(int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int x = x1; x < x2; x++) {
            for (int y = y1; y < y2; y++) {
                for (int z = z1; z < z2; z++) {
                    if (!isPlacedFloor(new BlockPos(x, y, z))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private boolean allBoxAir(int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int x = x1; x < x2; x++) {
            for (int y = y1; y < y2; y++) {
                for (int z = z1; z < z2; z++) {
                    if (!isAirAt(x, y, z)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private boolean isPlacedFloor(BlockPos pos) {
        if (mc.world == null) {
            return false;
        }
        if (!mc.world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
            return false;
        }
        String actual = Registries.BLOCK.getId(mc.world.getBlockState(pos).getBlock()).toString();
        return VaultPreviewLogic.hidePlacedFloor(options().floorBlockId(), actual);
    }

    private boolean isAirAt(int x, int y, int z) {
        if (mc.world == null || !mc.world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) {
            return false;
        }
        return mc.world.getBlockState(new BlockPos(x, y, z)).isAir();
    }
}
