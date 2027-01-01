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

public abstract class VaultCorridorBuildA extends VaultCorridorTravel {
    protected VaultCorridorBuildA(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 施工 ====================

void startFace() {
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
    if (useBaritone.get()) {
        PathManagers.get().beginTunnelTravel();
        IPathManager.BuildOutcome outcome =
            PathManagers.get().buildFace(face, options().floorBlockId());
        if (outcome == IPathManager.BuildOutcome.STARTED) {
            buildTicks = 0;
            stage = Stage.BUILD;
            debugInfo("男中音施工：第 %d/%d 面 (%d,%d,%d)，交给 Builder 挖和铺。",
                faceIndex + 1, faces.size(), face.plane(), face.footY(), face.center());
            return;
        }
        PathManagers.get().endTunnelTravel();
        if (outcome == IPathManager.BuildOutcome.NOTHING_TO_DO) {
            // Builder 会跳过受保护方块；没有可下发的目标不等于这一面真的合格。
            // 必须按面完成标准回读：原本就挖好/铺好的才前进，被其他宝库、容器等挡住的走重试并暂停。
            if (faceComplete(face)) {
                completeFace();
            } else {
                retryFace("男中音没有可施工的目标，但这一面被保护方块挡住或尚未完成");
            }
            return;
        }
    }
    digger.start(face, options());
    stage = Stage.DIG;
}

/** 长隧道跨界时：目标面所在区块没加载就先等，不能把未加载当空气跳过。 */
void tickWaitChunk() {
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

boolean faceAreaLoaded(CorridorGeometry.Face face) {
    if (mc.world == null) {
        return false;
    }
    List<int[]> cells = new ArrayList<>(16);
    cells.addAll(CorridorGeometry.faceBlocks(face));
    cells.addAll(CorridorGeometry.stepHeadroomBlocks(face));
    cells.addAll(CorridorGeometry.floorBlocks(face));
    cells.addAll(CorridorGeometry.backRowBlocks(face));
    for (int[] b : cells) {
        if (!mc.world.getChunkManager().isChunkLoaded(b[0] >> 4, b[2] >> 4)) {
            return false;
        }
    }
    return true;
}

/** 当前面收工：到站就标记宝库已连，然后推进到下一面或下一段。 */
void completeFace() {
    faceRetryCount = 0;
    buildSettleTicks = 0;
    faceIndex++;
    if (faceIndex >= faces.size()) {
        endEdge();
    } else {
        startFace();
    }
}

void tickDig() {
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

void tickBuild() {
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
void retryFace(String reason) {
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
Set<Long> blockingVaults(CorridorGeometry.Face face) {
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

void collectBlockingVault(CorridorGeometry.Face face, int[] b, Set<Long> out) {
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
boolean tryRepairBlockedSuffix(String reason) {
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
        targetNode.x(), targetNode.y(), targetNode.z(), previous, protectedKeys, previousFace, corridorSpec());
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

void pauseFace(String reason, CorridorGeometry.Face face) {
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
String faceIssue(CorridorGeometry.Face face) {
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
    for (int[] b : CorridorGeometry.backRowBlocks(face)) {
        BlockPos pos = new BlockPos(b[0], b[1], b[2]);
        if (isProtected(pos)) {
            if (!allowedTargetCell(face, pos)) {
                return "背排支撑被保护方块挡住 " + pos.toShortString() + " " + blockId(pos);
            }
            continue;
        }
        if (!isPlacedFloor(pos)) {
            return "缺背排支撑 " + pos.toShortString();
        }
    }
    return "格子已满足但仍判定未完成";
}
}
