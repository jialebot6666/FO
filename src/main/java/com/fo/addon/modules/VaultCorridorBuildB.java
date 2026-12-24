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

public abstract class VaultCorridorBuildB extends VaultCorridorBuildA {
    protected VaultCorridorBuildB(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

String blockId(BlockPos pos) {
    if (mc.world == null) {
        return "?";
    }
    return Registries.BLOCK.getId(mc.world.getBlockState(pos).getBlock()).toString();
}

/** 施工结束后按和自写放置器一样的标准回读校验，避免男中音说做完了其实漏了。 */
boolean faceComplete(CorridorGeometry.Face face) {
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
boolean allowedTargetCell(CorridorGeometry.Face face, BlockPos pos) {
    return targetNode != null && targetNode.isVault()
        && pos.getX() == targetNode.x() && pos.getY() == targetNode.y() && pos.getZ() == targetNode.z()
        && face.hasVaultOnRight(targetNode.x(), targetNode.z());
}

/** 8.2p12：直角转弯外侧补地板位若已是真实不祥/普通宝库方块，保留本体当作地板支撑，不挖不换。 */
boolean allowedCornerVaultSupport(CorridorGeometry.Face face, BlockPos pos) {
    return mc.world != null
        && CorridorGeometry.isCornerFloorCell(face, pos.getX(), pos.getY(), pos.getZ())
        && mc.world.getBlockState(pos).getBlock() instanceof VaultBlock;
}

boolean isProtected(BlockPos pos) {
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

void endEdge() {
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

void advanceEdge() {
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
void tickClean() {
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

void abandon(CorridorNetwork.Node node, String reason) {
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
}
