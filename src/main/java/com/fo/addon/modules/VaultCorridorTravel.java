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
import com.fo.addon.vault.VaultCorridorMidStartLogic;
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

public abstract class VaultCorridorTravel extends VaultCorridorPlan {
    protected VaultCorridorTravel(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void startTravel() {
    if (rootIndex < 0 || rootIndex >= nodes.size()) {
        return;
    }
    if (!gateOk()) {
        pauseManual(gateReason());
        return;
    }
    if (!PathManagers.get().isAvailable()) {
        pauseManual("没有检测到男中音，去起点需要挖掘/垫脚寻路");
        return;
    }
    CorridorNetwork.Node root = nodes.get(rootIndex);
    if (!planFrozen && planAnchor != null) {
        buildManualPreview(planAnchor);
    }
    boolean mid = false;
    if (midStartActive) {
        int[] midStand = VaultCorridorMidStartLogic.standOf(plannedRoutes, midStartStep, midStartFace);
        if (midStand == null) {
            midStartActive = false;
            midStartStep = -1;
            midStartFace = -1;
            pauseManual("中途启动点已失效（图纸变了），请重新记录或清除后再开始");
            return;
        }
        // 中途启动：从选中的面开始，只向前挖；前面的段/面不碰。
        stepIndex = midStartStep;
        faceIndex = midStartFace;
        travelGoal = new BlockPos(midStand[0], midStand[1], midStand[2]);
        mid = true;
    } else {
        // 走预演定死的同一个锚点，不再每次重新挑落脚点，否则第一段就从别处起算。
        travelGoal = planAnchor != null ? planAnchor
            : safeStandNear(new BlockPos(root.x(), root.y(), root.z()));
    }
    travelTicks = 0;
    startedOnce = true;
    if (mc.player.getBlockPos().getSquaredDistance(travelGoal) <= 9.0) {
        beginEdge();
        return;
    }
    PathManagers.get().beginTunnelTravel();
    tunnelTravel = true;
    PathManagers.get().moveToNear(travelGoal, 2);
    stage = Stage.TRAVEL;
    if (mid) {
        if (debugMode.get()) {
            debugInfo("男中音挖掘/垫脚前往中途启动点附近 %d,%d,%d；只从这里往前挖。",
                travelGoal.getX(), travelGoal.getY(), travelGoal.getZ());
        } else {
            notify("男中音出发前往中途启动点附近；只从该面往前挖。");
        }
    } else if (debugMode.get()) {
        debugInfo("男中音挖掘/垫脚前往起点附近 %d,%d,%d；没路会自己用海晶灯和默认方块垫。",
            travelGoal.getX(), travelGoal.getY(), travelGoal.getZ());
    } else {
        notify("男中音出发前往起点附近；没路会自己用海晶灯和默认方块垫。");
    }
}

void tickTravel() {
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
void stopTravel() {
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
boolean travelTunnel(BlockPos goal) {
    if (!PathManagers.get().isAvailable()) {
        pauseManual("没有检测到男中音，走到起点也需要它");
        return false;
    }
    PathManagers.get().beginTunnelTravel();
    tunnelTravel = true;
    PathManagers.get().moveToPrecise(goal);
    return true;
}

boolean travelWalk(BlockPos goal) {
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
CorridorGeometry.Route plannedRoute(int index) {
    if (index < 0 || index >= plannedRoutes.size()) {
        return null;
    }
    return plannedRoutes.get(index);
}

void beginEdge() {
    suffixRepairAttempts = 0;
    repairTriedObstacles.clear();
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
                target.x(), target.y(), target.z(), corridorSpec())
            : CorridorGeometry.planRoute(start.getX(), start.getY(), start.getZ(),
                target.x(), target.y(), target.z(), corridorSpec());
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
        if (!rootMarked && stepIndex == 0 && faceIndex == 0 && rootIndex >= 0 && rootIndex < nodes.size()) {
            markConnected(nodes.get(rootIndex));
            rootMarked = true;
        }
        markConnected(target);
        currentNode = step.to();
        stepIndex++;
        faceIndex = 0;
        beginEdge();
        return;
    }

    // 8.10p3：保留调用方指定的起始面（中途启动）；普通推进/AdvanceEdge 时 faceIndex 已复位为 0。
    int startFace = faceIndex >= 0 && faceIndex < planned.faces().size() ? faceIndex : 0;
    if (!rootMarked && stepIndex == 0 && startFace == 0 && rootIndex >= 0 && rootIndex < nodes.size()) {
        markConnected(nodes.get(rootIndex));
        rootMarked = true;
    }
    targetNode = target;
    route = planned;
    routeDimension = mc.world.getRegistryKey();
    faces = planned.faces();
    faceIndex = startFace;
    faceRetryCount = 0;
    buildSettleTicks = 0;
    repositionForFace = false;
    stage = Stage.POSITION;
    positionTicks = 0;
    int[] stand = CorridorGeometry.standPos(faces.get(startFace));
    positionGoal = new BlockPos(stand[0], stand[1], stand[2]);
    if (!travelTunnel(positionGoal)) return;
    if (debugMode.get()) {
        debugInfo("第 %d/%d 段：→ (%d,%d,%d)，%d 面%s。", stepIndex + 1, steps.size(),
            target.x(), target.y(), target.z(), faces.size(),
            startFace > 0 ? "，从中途第 " + (startFace + 1) + " 面开始" : "");
    } else {
        notify("开始第 %d/%d 段施工（%d 面%s）。", stepIndex + 1, steps.size(), faces.size(),
            startFace > 0 ? "，从中途第 " + (startFace + 1) + " 面开始" : "");
    }
}

void tickPosition() {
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

void onPositionReached() {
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
}
