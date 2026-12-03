package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.VaultEspLogic;
import com.fo.addon.vault.CorridorDigger;
import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorNetwork;
import com.fo.addon.vault.VaultCorridorStore;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.block.VaultBlock;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.EmptyChunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * FO 宝库连廊（8.0p1）：一条 3 宽 2 高的高速，把 128 格内的不祥宝库串成一棵树。
 *
 * <p>核心行为（v6 方案）：
 * <ul>
 *   <li>宝库永远在前进方向的右手列，宝库那一格永远不挖；</li>
 *   <li>挖到宝库那一层不停，跳过宝库格，标记已连，继续往前；</li>
 *   <li>每面 3 宽 × 2 高，先挖面、再整层换海晶灯地板，一面一验，验完才前进；</li>
 *   <li>预演默认开，只画不挖；关掉预演先寻路到起点，再一格一格挖；</li>
 *   <li>全部连完自动关闭模块。</li>
 * </ul>
 */
public class FOVaultCorridor extends Module {

    private enum Stage {
        SCANNING, READY, TRAVEL, POSITION, DIG, DONE
    }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgDig = settings.createGroup("挖掘");
    private final SettingGroup sgRender = settings.createGroup("渲染");

    private final Setting<Integer> scanRadius = sgGeneral.add(new IntSetting.Builder()
        .name("扫描半径")
        .description("搜索宝库的范围（格）。默认 128，只扫已加载区块。")
        .defaultValue(128)
        .range(32, 500)
        .sliderRange(32, 500)
        .build());

    private final Setting<Double> rescanInterval = sgGeneral.add(new DoubleSetting.Builder()
        .name("重扫间隔")
        .description("多久重新扫描一遍已加载区块（秒）。")
        .defaultValue(2.0)
        .min(0.5)
        .max(10.0)
        .sliderMin(0.5)
        .sliderMax(10.0)
        .build());

    private final Setting<Boolean> preview = sgGeneral.add(new BoolSetting.Builder()
        .name("预演")
        .description("只画通道不挖；关掉预演立刻去起点开挖。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> resume = sgGeneral.add(new BoolSetting.Builder()
        .name("继续")
        .description("液体暂停后打开这一项，立即重扫当前面接着挖；会自动复位。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> clearAbandoned = sgGeneral.add(new BoolSetting.Builder()
        .name("清空放弃记录")
        .description("清掉当前服务器记下的放弃宝库，重新扫描组网；会自动复位。")
        .defaultValue(false)
        .build());

    private final Setting<String> floorBlock = sgDig.add(new StringSetting.Builder()
        .name("地板方块")
        .description("铺地板用的方块 id，必须是完整方块，默认海晶灯。")
        .defaultValue("minecraft:sea_lantern")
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
        .description("挖和放的最大距离，硬夹 4.5 格，超过服务端不认。")
        .defaultValue(4.5)
        .min(3.0)
        .max(5.0)
        .sliderMin(3.0)
        .sliderMax(5.0)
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

    private final Setting<SettingColor> vaultColor = sgRender.add(new ColorSetting.Builder()
        .name("宝库颜色")
        .description("还没连上的宝库颜色。")
        .defaultValue(new SettingColor(255, 210, 40, 220))
        .build());

    private final Setting<SettingColor> targetColor = sgRender.add(new ColorSetting.Builder()
        .name("当前目标")
        .description("正在挖向的宝库颜色。")
        .defaultValue(new SettingColor(255, 120, 30, 240))
        .build());

    private final Setting<SettingColor> startColor = sgRender.add(new ColorSetting.Builder()
        .name("起点颜色")
        .description("起点宝库的颜色，额外带一条光柱。")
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

    private final Setting<SettingColor> routeColor = sgRender.add(new ColorSetting.Builder()
        .name("路线颜色")
        .description("预演时的 3 宽 2 高通道轮廓。")
        .defaultValue(new SettingColor(80, 220, 255, 230))
        .build());

    private final Setting<SettingColor> floorColor = sgRender.add(new ColorSetting.Builder()
        .name("地板颜色")
        .description("预演时画的 3 格宽地板带。")
        .defaultValue(new SettingColor(0, 255, 200, 90))
        .build());

    private final Setting<SettingColor> faceColor = sgRender.add(new ColorSetting.Builder()
        .name("当前面颜色")
        .description("正在挖的那一面 3×2 方块框。")
        .defaultValue(new SettingColor(255, 255, 255, 200))
        .build());

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("渲染模式")
        .description("方块框的绘制方式。")
        .defaultValue(ShapeMode.Both)
        .build());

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

    // ==================== 组网 / 施工状态 ====================

    private final CorridorDigger digger = new CorridorDigger();
    private VaultCorridorStore store = new VaultCorridorStore();

    private Stage stage = Stage.SCANNING;
    private List<CorridorNetwork.Node> nodes = new ArrayList<>();
    private List<CorridorNetwork.Edge> edges = new ArrayList<>();
    private List<CorridorNetwork.Step> steps = new ArrayList<>();
    private int rootIndex = -1;
    private int stepIndex;
    private int currentNode = -1;

    private CorridorGeometry.Route route;
    private List<CorridorGeometry.Face> faces = new ArrayList<>();
    private int faceIndex;
    private CorridorNetwork.Node targetNode;

    private BlockPos travelGoal;
    private int travelTicks;
    private BlockPos positionGoal;
    private int positionTicks;
    private boolean returning;
    private boolean repositionForFace;

    private final List<double[]> previewLines = new ArrayList<>();
    private final List<double[]> previewTubes = new ArrayList<>();
    private final List<double[]> previewFloors = new ArrayList<>();
    private boolean networkBuilt;
    private boolean pendingDisable;
    private long lastPauseNoticeMs;

    public FOVaultCorridor() {
        super(AddonTemplate.CATEGORY, "FO 宝库连廊",
            "3 宽 2 高通道串起不详宝库，宝库在右列、路过不停，地板铺海晶灯。");
    }

    @Override
    public void onActivate() {
        store = VaultCorridorStore.load();
        resetAll();
        info("开始扫描半径 %d 格内的不详宝库；预演%s。", scanRadius.get(),
            preview.get() ? "开（只画不挖）" : "关（关掉预演就开挖）");
    }

    @Override
    public void onDeactivate() {
        digger.stop();
        PathManagers.get().stop();
        store.saveIfDirty();
        stage = Stage.SCANNING;
    }

    private void resetAll() {
        hits.clear();
        seenInPass.clear();
        pendingChunks.clear();
        pendingCursor = 0;
        nextPassAtMs = 0;
        passCompleteOnce = false;
        lastDimension = null;
        resetNetwork();
        stage = Stage.SCANNING;
        pendingDisable = false;
        lastPauseNoticeMs = 0;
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
        edges = new ArrayList<>();
        steps = new ArrayList<>();
        rootIndex = -1;
        stepIndex = 0;
        currentNode = -1;
        route = null;
        faces = new ArrayList<>();
        faceIndex = 0;
        targetNode = null;
        previewLines.clear();
        networkBuilt = false;
        travelGoal = null;
        travelTicks = 0;
        positionGoal = null;
        positionTicks = 0;
        returning = false;
        digger.stop();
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
            resetScan();
            resetNetwork();
            stage = Stage.SCANNING;
            info("维度变了，重新扫描。");
        }

        scanTick();

        switch (stage) {
            case SCANNING -> {
                if (passCompleteOnce) {
                    buildNetwork();
                }
            }
            case READY -> {
                if (!preview.get() && gateOk()) {
                    startTravel();
                }
            }
            case TRAVEL -> tickTravel();
            case POSITION -> tickPosition();
            case DIG -> tickDig();
            case DONE -> {
                if (pendingDisable) {
                    pendingDisable = false;
                    mc.execute(this::toggle);
                }
            }
            default -> {
            }
        }
    }

    private void handleSettings() {
        if (resume.get()) {
            resume.set(false);
            if (digger.isPaused() && route != null && faceIndex < faces.size()) {
                digger.start(faces.get(faceIndex), options());
                info("继续：重扫当前面，接着挖。");
            } else {
                info("当前没有暂停的挖掘。");
            }
        }
        if (clearAbandoned.get()) {
            clearAbandoned.set(false);
            int removed = store.clearAbandoned(currentScope());
            store.saveIfDirty();
            resetScan();
            resetNetwork();
            stage = Stage.SCANNING;
            info("已清空 %d 条放弃记录，重新扫描。", removed);
        }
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

    // ==================== 组网 ====================

    private void buildNetwork() {
        if (networkBuilt) {
            return;
        }
        networkBuilt = true;

        String scope = currentScope();
        List<CorridorNetwork.Node> list = new ArrayList<>();
        for (VaultEspLogic.Hit hit : hits.values()) {
            if (store.isConnected(scope, hit.x(), hit.y(), hit.z())) {
                continue;
            }
            if (store.isAbandoned(scope, hit.x(), hit.y(), hit.z())) {
                continue;
            }
            list.add(new CorridorNetwork.Node(hit.x(), hit.y(), hit.z()));
        }
        nodes = list;

        if (nodes.isEmpty()) {
            info("收工：范围内没有可连的不祥宝库（已连 %d，放弃 %d）。",
                store.connectedCount(scope), store.abandonedCount(scope));
            stage = Stage.DONE;
            pendingDisable = true;
            return;
        }

        edges = CorridorNetwork.mst(nodes, this::edgeWeight);
        rootIndex = CorridorNetwork.chooseRoot(nodes, edges,
            mc.player.getBlockX(), mc.player.getBlockZ());
        if (rootIndex < 0) {
            info("组网失败：没有可用起点。");
            stage = Stage.DONE;
            return;
        }
        steps = CorridorNetwork.dfsOrder(nodes, edges, rootIndex);
        buildPreviewLines();
        stage = Stage.READY;

        CorridorNetwork.Node root = nodes.get(rootIndex);
        info("组网：%d 个宝库、%d 条边；起点 %d,%d,%d。",
            nodes.size(), steps.size(), root.x(), root.y(), root.z());
        if (preview.get()) {
            info("预演模式：只画不挖；关掉「预演」就出发。");
        }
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

    private void buildPreviewLines() {
        previewLines.clear();
        previewTubes.clear();
        previewFloors.clear();
        int totalFaces = 0;
        for (CorridorNetwork.Step step : steps) {
            CorridorNetwork.Node a = nodes.get(step.from());
            CorridorNetwork.Node b = nodes.get(step.to());
            CorridorGeometry.Route r = CorridorGeometry.planRoute(a.x(), a.y(), a.z(), b.x(), b.y(), b.z());
            if (r == null || r.legs().isEmpty()) {
                continue;
            }
            totalFaces += r.faces().size();
            for (CorridorGeometry.Leg leg : r.legs()) {
                addLegBoxes(leg);
            }
            if (r.legs().size() >= 2) {
                CorridorGeometry.Leg first = r.legs().get(0);
                int cx = first.axis() == CorridorGeometry.Axis.X ? first.fixed() : first.to();
                int cz = first.axis() == CorridorGeometry.Axis.X ? first.to() : first.fixed();
                previewLines.add(new double[]{
                    a.x() + 0.5, a.y() + 0.5, a.z() + 0.5,
                    cx + 0.5, a.y() + 0.5, cz + 0.5
                });
                previewLines.add(new double[]{
                    cx + 0.5, a.y() + 0.5, cz + 0.5,
                    b.x() + 0.5, b.y() + 0.5, b.z() + 0.5
                });
            } else {
                previewLines.add(new double[]{
                    a.x() + 0.5, a.y() + 0.5, a.z() + 0.5,
                    b.x() + 0.5, b.y() + 0.5, b.z() + 0.5
                });
            }
        }
        if (totalFaces > 0) {
            int floorCount = totalFaces * 3;
            int digCount = totalFaces * 6;
            info("预演：宝库 %d｜通道 %d 面｜约挖 %d 块｜海晶灯 %d 个｜预计 %d 分钟",
                nodes.size(), totalFaces, digCount, floorCount, Math.max(1, digCount / 120));
        }
    }

    private void addLegBoxes(CorridorGeometry.Leg leg) {
        if (leg.length() <= 0) {
            return;
        }
        int x1;
        int x2;
        int z1;
        int z2;
        if (leg.axis() == CorridorGeometry.Axis.X) {
            int a = leg.from() + leg.dir();
            x1 = Math.min(a, leg.to());
            x2 = Math.max(a, leg.to()) + 1;
            z1 = leg.fixed() - 1;
            z2 = leg.fixed() + 2;
        } else {
            int a = leg.from() + leg.dir();
            z1 = Math.min(a, leg.to());
            z2 = Math.max(a, leg.to()) + 1;
            x1 = leg.fixed() - 1;
            x2 = leg.fixed() + 2;
        }
        int y1 = Math.min(leg.footY(), leg.endFootY());
        int y2 = Math.max(leg.footY(), leg.endFootY()) + 2;
        previewTubes.add(new double[]{x1, y1, z1, x2, y2, z2});
        previewFloors.add(new double[]{x1, y1 - 1.0, z1, x2, y1, z2});
    }

    // ==================== 出发 / 走位 ====================

    private boolean gateOk() {
        if (mc.player == null) {
            return false;
        }
        int floors = countFloor();
        if (floors < minFloor.get()) {
            if (System.currentTimeMillis() >= nextGateNoticeMs) {
                nextGateNoticeMs = System.currentTimeMillis() + 3000;
                info("海晶灯不够：背包 %d，最少 %d。", floors, minFloor.get());
            }
            return false;
        }
        if (!hasUsablePickaxe()) {
            if (System.currentTimeMillis() >= nextGateNoticeMs) {
                nextGateNoticeMs = System.currentTimeMillis() + 3000;
                info("背包里没有能用的镐。");
            }
            return false;
        }
        return true;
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
        CorridorNetwork.Node root = nodes.get(rootIndex);
        travelGoal = new BlockPos(root.x(), root.y(), root.z());
        travelTicks = 0;
        PathManagers.get().setAllowBreak(false);
        PathManagers.get().moveToNear(travelGoal, 2);
        stage = Stage.TRAVEL;
        info("先走到起点 %d,%d,%d（只走不挖）。", root.x(), root.y(), root.z());
    }

    private void tickTravel() {
        travelTicks++;
        double dist = mc.player.getBlockPos().getSquaredDistance(travelGoal);
        if (dist <= 9) {
            PathManagers.get().stop();
            beginEdge();
            return;
        }
        if (!PathManagers.get().isPathing() && travelTicks > 40) {
            if (dist <= 16) {
                PathManagers.get().stop();
                beginEdge();
                return;
            }
            PathManagers.get().stop();
            fail("走不到起点：没装 Baritone 或被地形挡住");
            return;
        }
        if (travelTicks > 20 * 120) {
            PathManagers.get().stop();
            fail("走到起点超时");
        }
    }

    private void beginEdge() {
        if (stepIndex >= steps.size()) {
            finishAll();
            return;
        }
        if (!rootMarked && rootIndex >= 0 && rootIndex < nodes.size()) {
            markConnected(nodes.get(rootIndex));
            rootMarked = true;
        }
        CorridorNetwork.Step step = steps.get(stepIndex);
        if (currentNode != -1 && step.from() != currentNode) {
            CorridorNetwork.Node back = nodes.get(step.from());
            returning = true;
            positionGoal = new BlockPos(back.x(), back.y(), back.z());
            positionTicks = 0;
            PathManagers.get().setAllowBreak(false);
            PathManagers.get().moveToNear(positionGoal, 2);
            stage = Stage.POSITION;
            return;
        }

        CorridorNetwork.Node target = nodes.get(step.to());
        if (!gateOk()) {
            stage = Stage.DONE;
            info("材料不够，已停在当前进度；补货后重新开启。");
            return;
        }
        BlockPos start = mc.player.getBlockPos();
        route = CorridorGeometry.planRoute(start.getX(), start.getY(), start.getZ(),
            target.x(), target.y(), target.z());
        if (route == null) {
            abandon(target, "坡度不够或高差超过 16 格");
            stepIndex++;
            beginEdge();
            return;
        }
        if (route.faces().isEmpty()) {
            markConnected(target);
            currentNode = step.to();
            stepIndex++;
            beginEdge();
            return;
        }

        targetNode = target;
        faces = route.faces();
        faceIndex = 0;
        returning = false;
        repositionForFace = false;
        stage = Stage.POSITION;
        positionTicks = 0;
        int[] stand = CorridorGeometry.standPos(faces.get(0));
        positionGoal = new BlockPos(stand[0], stand[1], stand[2]);
        PathManagers.get().setAllowBreak(false);
        PathManagers.get().moveToNear(positionGoal, 1);
        info("第 %d/%d 段：→ (%d,%d,%d)，%d 格。", stepIndex + 1, steps.size(),
            target.x(), target.y(), target.z(), faces.size());
    }

    private void tickPosition() {
        positionTicks++;
        BlockPos p = mc.player.getBlockPos();
        boolean exact = repositionForFace;
        double dist = p.getSquaredDistance(positionGoal);
        if (exact ? p.equals(positionGoal) : dist <= 4) {
            PathManagers.get().stop();
            onPositionReached();
            return;
        }
        if (!PathManagers.get().isPathing() && positionTicks > 30) {
            if (!exact && dist <= 9) {
                PathManagers.get().stop();
                onPositionReached();
                return;
            }
            PathManagers.get().stop();
            fail(exact ? "走不到这一面的挖掘位" : "走不到这一面的起点");
            return;
        }
        if (positionTicks > 20 * 40) {
            PathManagers.get().stop();
            fail("走位超时");
        }
    }

    private void onPositionReached() {
        if (returning) {
            returning = false;
            currentNode = steps.get(stepIndex).from();
            beginEdge();
            return;
        }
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
        CorridorGeometry.Face face = faces.get(faceIndex);
        int[] stand = CorridorGeometry.standPos(face);
        BlockPos goal = new BlockPos(stand[0], stand[1], stand[2]);
        if (!mc.player.getBlockPos().equals(goal)) {
            repositionForFace = true;
            positionGoal = goal;
            positionTicks = 0;
            stage = Stage.POSITION;
            PathManagers.get().setAllowBreak(false);
            PathManagers.get().moveToPrecise(goal);
            return;
        }
        digger.start(face, options());
        stage = Stage.DIG;
    }

    private void tickDig() {
        CorridorDigger.Result result = digger.tick();
        switch (result) {
            case RUNNING -> {
            }
            case PAUSED -> {
                long now = System.currentTimeMillis();
                if (now - lastPauseNoticeMs > 4000) {
                    lastPauseNoticeMs = now;
                    info("暂停：%s", digger.pauseReason());
                }
            }
            case FAILED -> {
                info("这一段失败：%s", digger.failReason());
                abandon(targetNode, digger.failReason());
                stepIndex++;
                route = null;
                faces = new ArrayList<>();
                faceIndex = 0;
                beginEdge();
            }
            case NEED_BACK -> {
                CorridorGeometry.Face face = faces.get(faceIndex);
                int[] stand = CorridorGeometry.standPos(face);
                repositionForFace = true;
                positionGoal = new BlockPos(stand[0], stand[1], stand[2]);
                positionTicks = 0;
                stage = Stage.POSITION;
                PathManagers.get().setAllowBreak(false);
                PathManagers.get().moveToPrecise(positionGoal);
            }
            case FACE_DONE -> {
                CorridorGeometry.Face face = faces.get(faceIndex);
                if (targetNode != null && face.hasVaultOnRight(targetNode.x(), targetNode.z())) {
                    markConnected(targetNode);
                }
                faceIndex++;
                if (faceIndex >= faces.size()) {
                    endEdge();
                } else {
                    startFace();
                }
            }
            default -> {
            }
        }
    }

    private void endEdge() {
        if (targetNode != null) {
            markConnected(targetNode);
        }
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

    private void markConnected(CorridorNetwork.Node node) {
        if (node == null) {
            return;
        }
        if (store.markConnected(currentScope(), node.x(), node.y(), node.z())) {
            store.saveIfDirty();
            info("已连上 (%d,%d,%d)，继续往前。", node.x(), node.y(), node.z());
        }
    }

    private void abandon(CorridorNetwork.Node node, String reason) {
        if (node == null) {
            return;
        }
        if (store.markAbandoned(currentScope(), node.x(), node.y(), node.z())) {
            store.saveIfDirty();
            info("放弃 (%d,%d,%d)：%s。", node.x(), node.y(), node.z(), reason);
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
        if (hasUnconnectedHits()) {
            info("这一轮挖完，扫描又发现新宝库，重新组网继续。");
            resetNetwork();
            stage = Stage.SCANNING;
            return;
        }
        String scope = currentScope();
        info("收工：已连 %d 个宝库，放弃 %d 个。",
            store.connectedCount(scope), store.abandonedCount(scope));
        stage = Stage.DONE;
        pendingDisable = true;
        digger.stop();
        PathManagers.get().stop();
    }

    private void fail(String reason) {
        info("停止：%s", reason);
        stage = Stage.DONE;
        digger.stop();
        PathManagers.get().stop();
    }

    private CorridorDigger.Options options() {
        return new CorridorDigger.Options(reach.get(), pickPercent.get(), stuckTicks.get(),
            autoWalk.get(), stepMode.get(), floorBlock.get(), minFloor.get(), vaultKeys());
    }

    private Set<Long> vaultKeys() {
        Set<Long> keys = new HashSet<>();
        for (VaultEspLogic.Hit hit : hits.values()) {
            keys.add(BlockPos.asLong(hit.x(), hit.y(), hit.z()));
        }
        for (CorridorNetwork.Node node : nodes) {
            keys.add(BlockPos.asLong(node.x(), node.y(), node.z()));
        }
        return keys;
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

        for (VaultEspLogic.Hit hit : hits.values()) {
            BlockPos pos = new BlockPos(hit.x(), hit.y(), hit.z());
            SettingColor color;
            if (store.isConnected(scope, hit.x(), hit.y(), hit.z())) {
                color = connectedColor.get();
            } else if (store.isAbandoned(scope, hit.x(), hit.y(), hit.z())) {
                color = abandonedColor.get();
            } else if (targetNode != null
                && targetNode.x() == hit.x() && targetNode.y() == hit.y() && targetNode.z() == hit.z()) {
                color = targetColor.get();
            } else if (rootIndex >= 0 && rootIndex < nodes.size()
                && nodes.get(rootIndex).x() == hit.x()
                && nodes.get(rootIndex).y() == hit.y()
                && nodes.get(rootIndex).z() == hit.z()) {
                color = startColor.get();
            } else {
                color = vaultColor.get();
            }
            event.renderer.box(pos, color, color, shapeMode.get(), 0);
        }

        if (rootIndex >= 0 && rootIndex < nodes.size()) {
            CorridorNetwork.Node root = nodes.get(rootIndex);
            event.renderer.line(root.x() + 0.5, root.y() + 0.5, root.z() + 0.5,
                root.x() + 0.5, root.y() + 8.5, root.z() + 0.5, startColor.get());
            event.renderer.box(root.x() - 1, root.y(), root.z() - 1,
                root.x() + 2, root.y() + 3, root.z() + 2,
                startColor.get(), startColor.get(), ShapeMode.Lines, 0);
        }

        for (double[] line : previewLines) {
            event.renderer.line(line[0], line[1], line[2], line[3], line[4], line[5], routeColor.get());
        }
        for (double[] box : previewTubes) {
            event.renderer.box(box[0], box[1], box[2], box[3], box[4], box[5],
                routeColor.get(), routeColor.get(), ShapeMode.Lines, 0);
        }
        for (double[] box : previewFloors) {
            event.renderer.box(box[0], box[1], box[2], box[3], box[4], box[5],
                floorColor.get(), floorColor.get(), ShapeMode.Sides, 0);
        }

        if (route != null && faceIndex < faces.size()) {
            CorridorGeometry.Face face = faces.get(faceIndex);
            for (int[] b : CorridorGeometry.faceBlocks(face)) {
                event.renderer.box(new BlockPos(b[0], b[1], b[2]),
                    faceColor.get(), faceColor.get(), ShapeMode.Lines, 0);
            }
        }
    }
}
