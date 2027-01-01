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

public abstract class VaultCorridorManual extends VaultCorridorTrial {
    protected VaultCorridorManual(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/**
 * 用手动记录列表重建全局图纸与预演：每座内部按实际最短路线，跨号隧道接到下一号入口。
 * 8.2p2 起记录 1~10 座中任意数量都能从 1 号开始，内部链和跨号隧道按顺序实际施工。
 */
void rebuildManualPlan() {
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
        manualAnchors.startNode(), manualAnchors.endNode(), corridorSpec());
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
                manualAnchors.startNode(), manualAnchors.endNode(), corridorSpec());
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

/**
 * 保存当前冻结图纸与施工进度。每 tick 仅在关键字段变化时写盘；关闭模块时强制保存。
 * 路线只在“建造/用户修改列表”时计算一次，重开模块只恢复本快照，不再按剩余宝库重算。
 */
void saveCheckpoint(boolean force) {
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
        + "|" + cleanedEdge + "|" + routeActive
        + "|" + midStartActive + ":" + midStartStep + ":" + midStartFace;
    if (!force && stateSig.equals(lastCheckpointSignature)) {
        return;
    }
    VaultCorridorCheckpointStore.Data data = new VaultCorridorCheckpointStore.Data(
        scope, seed, chamberSig, planAnchor.getX(), planAnchor.getY(), planAnchor.getZ(),
        rootIndex, planChambers, nodes, steps, plannedRoutes, new ArrayList<>(dockingStationKeys),
        startedOnce, rootMarked, stepIndex, faceIndex, cleanedEdge, routeActive,
        midStartActive, midStartStep, midStartFace);
    if (VaultCorridorCheckpointStore.save(data)) {
        lastCheckpointSignature = stateSig;
    }
}

/** 恢复上次冻结的原图纸与工作面；校验失败返回 false，之后才允许重新规划。 */
boolean restoreCheckpoint(VaultCorridorCheckpointStore.Data cp) {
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
    // 通道宽高改过以后，旧尺寸的冻结图纸/断点不再续用，重新预演。
    CorridorGeometry.Spec wantSpec = corridorSpec();
    for (CorridorGeometry.Route r : cp.routes()) {
        if (r == null) continue;
        for (CorridorGeometry.Face f : r.faces()) {
            if (f.width() != wantSpec.width() || f.height() != wantSpec.height()) {
                return false;
            }
        }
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
    midStartActive = cp.midStartActive();
    midStartStep = cp.midStartStep();
    midStartFace = cp.midStartFace();
    rootIndex = cp.rootIndex();
    planChambers = cp.planChambers();
    planAnchor = new BlockPos(cp.anchorX(), cp.anchorY(), cp.anchorZ());
    planFrozen = true;
    renderReady = true;
    previewFloors.clear();
    previewTunnels.clear();
    previewKeys.clear();
    int totalFaces = 0;
    for (CorridorGeometry.Route r : plannedRoutes) {
        totalFaces += r.faces().size();
        addRouteBoxes(r);
    }
    plannedFloorCount = totalFaces * corridorSpec().width();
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
void buildManualPreview(BlockPos anchor) {
    previewFloors.clear();
    previewTunnels.clear();
    previewKeys.clear();
    plannedRoutes.clear();
    planFrozen = false;
    if (anchor == null || rootIndex < 0 || rootIndex >= nodes.size()) {
        return;
    }
    planAnchor = anchor;
    CorridorPlan.Plan plan = CorridorPlan.plan(nodes, steps, rootIndex,
        anchor.getX(), anchor.getY(), anchor.getZ(), recordedVaultNodes(), corridorSpec());
    plannedRoutes.addAll(plan.routes());
    planFrozen = plan.frozen();
    int totalFaces = plan.faceCount();
    int skipped = plan.skipped();
    for (CorridorGeometry.Route r : plan.routes()) {
        addRouteBoxes(r);
    }
    if (totalFaces > 0) {
        int floorCount = totalFaces * corridorSpec().width();
        int digCount = totalFaces * corridorSpec().width() * corridorSpec().height();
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
}
