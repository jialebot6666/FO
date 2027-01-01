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
import com.fo.addon.vault.VaultCorridorMidStartLogic;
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
 * FO 不详宝库盾构机（8.0p4）：一条 3 宽 2 高（可调 2 宽 3 高）的高速，把 128 格内的不祥宝库串成一棵树。
 *
 * <p>核心行为（v6 方案 + 8.0p2 修复）：
 * <ul>
 *   <li>宝库永远在前进方向的右手列，宝库那一格永远不挖；</li>
 *   <li>挖到宝库那一层不停，跳过宝库格，标记已连，继续往前；</li>
 *   <li>每面按配置的宽高挖空气、铺海晶灯地板，一面一验，验完才前进；</li>
 *   <li>地板放不下、走不到、液体封不住——暂停等人，不自动换下一个宝库；</li>
 *   <li>预先渲染默认开，只画蓝色规划线；渲染完成后点「开始」才出发；</li>
 *   <li>男中音去起点/去当前面允许挖、放，海晶灯+默认方块垫脚；</li>
 *   <li>26.1 全量种子推演补齐未加载区块里的整座试炼之地宝库；</li>
 *   <li>全部连完自动关闭模块。</li>
 * </ul>
 */
public class FOVaultCorridor extends VaultCorridorBuildB {

public FOVaultCorridor() {
    super(AddonTemplate.CATEGORY, "FO 不详宝库盾构机",
        "手动记录 1~10 座试炼之地，可调宽高通道把不详宝库串成一条链，地板铺海晶灯。");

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

@Override
public void onActivate() {
    store = VaultCorridorStore.load();
    chamberStore = TrialChamberStore.load();
    dockStore = ManualDockStore.load();
    loadSeed();
    resetAll();
    lastCorridorWidth = corridorWidth.get();
    lastCorridorHeight = corridorHeight.get();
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

// ==================== tick ====================

@EventHandler
void onTick(TickEvent.Post event) {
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

void handleSettings() {
    int cw = corridorWidth.get();
    int ch = corridorHeight.get();
    if (lastCorridorWidth >= 0 && (cw != lastCorridorWidth || ch != lastCorridorHeight)) {
        lastCorridorWidth = cw;
        lastCorridorHeight = ch;
        predicted.clear();
        resetNetwork();
        stage = Stage.RECORDING;
        rebuildManualPlan();
        notify("通道尺寸已改为 %d 宽 × %d 高，旧图纸已作废并重新预演。", cw, ch);
    } else {
        lastCorridorWidth = cw;
        lastCorridorHeight = ch;
    }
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
            BlockPos startAnchor = planAnchor;
            boolean midStart = midStartActive;
            if (midStart) {
                int[] midStand = VaultCorridorMidStartLogic.standOf(plannedRoutes, midStartStep, midStartFace);
                if (midStand == null) {
                    midStartActive = false;
                    midStartStep = -1;
                    midStartFace = -1;
                    midStart = false;
                } else {
                    startAnchor = new BlockPos(midStand[0], midStand[1], midStand[2]);
                }
            }
            if (startAnchor == null
                || mc.player.getBlockPos().getSquaredDistance(startAnchor) > 32.0 * 32.0) {
                if (debugMode.get()) {
                    debugInfo(midStart ? "请回到中途启动点 (%d,%d,%d) 附近再点「开始」。"
                            : "请回到 1 号试炼之地起点 (%d,%d,%d) 附近再点「开始」。",
                        startAnchor == null ? 0 : startAnchor.getX(),
                        startAnchor == null ? 0 : startAnchor.getY(),
                        startAnchor == null ? 0 : startAnchor.getZ());
                } else {
                    notify(midStart ? "请回到中途启动点附近再点「开始」。"
                        : "请回到 1 号试炼之地起点附近再点「开始」。");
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

// ==================== 中途任意点启动（8.10p3） ====================

/** 站在预演路线附近记录中途启动点：自动对齐到最近路线面，只从该面往前挖。 */
void recordMidStart() {
    if (midStartActive) {
        notify("已设置中途启动点；想换点请先点「取消中途启动点」再重新记录。");
        return;
    }
    if (!renderReady || !planFrozen || plannedRoutes.isEmpty()) {
        notify("还没有冻结图纸：先记录试炼之地等预演完成，再记录中途启动点。");
        return;
    }
    if (startedOnce) {
        notify("已经出发过了，不能再设置中途启动点。");
        return;
    }
    if (mc.player == null) {
        notify("玩家不可用，无法记录中途启动点。");
        return;
    }
    BlockPos p = mc.player.getBlockPos();
    VaultCorridorMidStartLogic.Snap snap = VaultCorridorMidStartLogic.snap(
        plannedRoutes, p.getX(), p.getY(), p.getZ(), 16);
    if (snap == null) {
        notify("附近 16 格内没有找到预演路线面；请走到路线附近再点记录。");
        return;
    }
    midStartActive = true;
    midStartStep = snap.step();
    midStartFace = snap.face();
    saveCheckpoint(true);
    int stepCount = plannedRoutes.size();
    int faceCount = plannedRoutes.get(midStartStep).faces().size();
    if (debugMode.get()) {
        int[] stand = VaultCorridorMidStartLogic.standOf(plannedRoutes, midStartStep, midStartFace);
        debugInfo("已记录中途启动点：第 %d/%d 段第 %d/%d 面（站位 %d,%d,%d），前面 %d 面不挖，只向前挖（约 %d%%）。",
            midStartStep + 1, stepCount, midStartFace + 1, faceCount,
            stand == null ? 0 : stand[0], stand == null ? 0 : stand[1], stand == null ? 0 : stand[2],
            snap.facesBefore(), snap.percentBefore());
    } else {
        notify("已记录中途启动点：第 %d/%d 段第 %d/%d 面，前面 %d 面不挖，只向前挖。",
            midStartStep + 1, stepCount, midStartFace + 1, faceCount, snap.facesBefore());
    }
}

/** 取消中途启动点，回到正常从图纸起点开始。 */
void clearMidStart() {
    if (!midStartActive) {
        notify("当前没有设置中途启动点。");
        return;
    }
    midStartActive = false;
    midStartStep = -1;
    midStartFace = -1;
    saveCheckpoint(true);
    notify("已取消中途启动点。");
}

/** 给手动暂停的详细原因（仅调试模式显示）带上当前工作面/走位坐标，正常模式由 briefReason 去掉坐标。 */
String currentWorkLabel() {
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

void resumeManual() {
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

void resumeCurrentFace() {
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

// ==================== 渲染 ====================

@EventHandler
void onRender(Render3DEvent event) {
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
void renderVaults(Render3DEvent event, String scope) {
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
void renderPreview(Render3DEvent event) {
    if (renderFloor.get()) {
        renderPreviewFloors(event);
    }
    if (renderRoute.get()) {
        renderPreviewTunnels(event);
        renderManualAnchors(event);
    }
    renderMidStartMarker(event);
}

/** 中途启动点高亮：黄框标出选中路线面与它的施工站位格子。 */
void renderMidStartMarker(Render3DEvent event) {
    if (!midStartActive || !VaultCorridorMidStartLogic.validFace(plannedRoutes, midStartStep, midStartFace)) {
        return;
    }
    CorridorGeometry.Face f = plannedRoutes.get(midStartStep).faces().get(midStartFace);
    int[] cols = f.columns();
    int lo = cols[0];
    int hi = cols[cols.length - 1];
    double x1;
    double x2;
    double z1;
    double z2;
    if (f.axis() == CorridorGeometry.Axis.X) {
        x1 = f.plane();
        x2 = f.plane() + 1;
        z1 = lo;
        z2 = hi + 1;
    } else {
        z1 = f.plane();
        z2 = f.plane() + 1;
        x1 = lo;
        x2 = hi + 1;
    }
    SettingColor color = new SettingColor(255, 235, 59, 255);
    event.renderer.box(x1, f.footY(), z1, x2, f.footY() + f.height(), z2,
        color, color, ShapeMode.Lines, 0);
    int[] stand = CorridorGeometry.standPos(f);
    event.renderer.box(stand[0], stand[1], stand[2], stand[0] + 1, stand[1] + 1, stand[2] + 1,
        color, color, ShapeMode.Lines, 0);
}

/** 手动点标记：出发点绿色框、接入点琥珀色框，标在脚下那格地板方块上（原地不挖）。 */
void renderManualAnchors(Render3DEvent event) {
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
}
