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

public abstract class VaultCorridorPlan extends VaultCorridorManual {
    protected VaultCorridorPlan(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 组网 ====================

void buildNetwork() {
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

double edgeWeight(CorridorNetwork.Node a, CorridorNetwork.Node b) {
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
void buildPreview() {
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
BlockPos choosePlanAnchor(CorridorNetwork.Node root) {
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
List<CorridorShellPlanner.Target> shellTargetsFor(int index) {
    if (shellPlanFaces != faces) {
        shellPlanFaces = faces;
        shellPlan = CorridorShellPlanner.plan(faces);
    }
    if (index < 0 || index >= shellPlan.size()) return List.of();
    return shellPlan.get(index).targets();
}
}
