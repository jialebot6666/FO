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

public abstract class VaultCorridorScan extends VaultCorridorUtil {
    protected VaultCorridorScan(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

boolean canResume() {
    return route != null && targetNode != null && !faces.isEmpty()
        && faceIndex >= 0 && faceIndex < faces.size()
        && Objects.equals(routeDimension, mc.world == null ? null : mc.world.getRegistryKey())
        && !dockingStationKeys.contains(BlockPos.asLong(targetNode.x(), targetNode.y(), targetNode.z()));
}

void loadSeed() {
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
void resetPrediction() {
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

void resetAll() {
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

void resetScan() {
    hits.clear();
    seenInPass.clear();
    pendingChunks.clear();
    pendingCursor = 0;
    nextPassAtMs = 0;
    passCompleteOnce = false;
}

void resetNetwork() {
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

// ==================== 扫描 ====================

void scanTick() {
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

void startPass() {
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

void scanChunk(int cx, int cz) {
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

// ==================== 种子推演 ====================

void predictTick() {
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
void applyPrediction(long token, List<TrialChamberVaultPredictor.PredictedVault> list,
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

// ==================== 手动试炼之地（8.2p1） ====================

String trialHeader() {
    String scope = currentScope();
    int count = scope == null ? 0 : chamberStore.count(scope);
    return "已记录 " + count + " / " + TrialChamberStore.MAX_CHAMBERS + " 座试炼之地";
}

List<String> trialLines() {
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

String trialFooter() {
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

boolean canEditTrialList() {
    return !startedOnce && (stage == Stage.RECORDING || stage == Stage.READY);
}
}
