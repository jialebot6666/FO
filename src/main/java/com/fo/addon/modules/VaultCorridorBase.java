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

public abstract class VaultCorridorBase extends VaultCorridorConfig {
    protected VaultCorridorBase(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// 预先渲染统一只画方框线，不填色，避免挡住视野。

// ==================== 扫描状态 ====================

Map<Long, VaultEspLogic.Hit> hits = new HashMap<>();
Set<Long> seenInPass = new HashSet<>();
List<long[]> pendingChunks = new ArrayList<>();
int pendingCursor;
long nextPassAtMs;
boolean passCompleteOnce;
boolean rootMarked;
long nextGateNoticeMs;
Object lastDimension;

// ==================== 种子推演 ====================

AncientSeedStore seedStore = new AncientSeedStore();
Long manualSeed;
Map<Long, TrialChamberVaultPredictor.PredictedVault> predicted = new LinkedHashMap<>();
long lastPredictAtMs;
int lastPredictX = Integer.MIN_VALUE;
int lastPredictZ = Integer.MIN_VALUE;
int lastPredictRadius = -1;
int predictedNotified;
CompletableFuture<List<TrialChamberVaultPredictor.PredictedVault>> predictFuture;
long predictToken;
long predictionAppliedToken = -1;

// ==================== 组网 / 施工状态 ====================

CorridorDigger digger = new CorridorDigger();
VaultCorridorStore store = new VaultCorridorStore();
TrialChamberStore chamberStore = new TrialChamberStore();
ManualDockStore dockStore = new ManualDockStore();
/** 本份全局图纸里被识别为“内部已完工接驳站”的宝库坐标；到站不重复记账/清理。 */
Set<Long> dockingStationKeys = new HashSet<>();
TrialChamberListSetting trialList;
ManualDockSetting manualDock;
ManualDockStore.Anchors manualAnchors = ManualDockStore.Anchors.NONE;

Stage stage = Stage.RECORDING;
List<CorridorNetwork.Node> nodes = new ArrayList<>();
List<CorridorNetwork.Step> steps = new ArrayList<>();
int rootIndex = -1;
/** 当前全局图纸里实际参与的试炼之地座数（已连完/放弃的空号会跳过）。 */
int planChambers;
int stepIndex;
int currentNode = -1;

CorridorGeometry.Route route;
List<CorridorGeometry.Face> faces = new ArrayList<>();
int faceIndex;
CorridorNetwork.Node targetNode;
Object routeDimension;

/**
 * 预演时一次算死的整份图纸，按 stepIndex 对齐；施工只照它挖，不再按玩家位置重算。
 * 元素可能是 null（这一段规划失败），那时会退化成现场规划并置 planFrozen=false。
 */
List<CorridorGeometry.Route> plannedRoutes = new ArrayList<>();
List<CorridorGeometry.Face> shellPlanFaces;
List<CorridorShellPlanner.FaceTargets> shellPlan = List.of();
List<double[]> previewShell = new ArrayList<>();
/** 图纸第一段的起点（预演时定死，施工沿用）。 */
BlockPos planAnchor;
boolean planFrozen;
String lastCheckpointSignature = "";

BlockPos travelGoal;
int travelTicks;
BlockPos positionGoal;
int positionTicks;
int buildTicks;
int faceRetryCount;
int buildSettleTicks;
int plannedFloorCount;
int chunkWaitTicks;
boolean repositionForFace;
boolean cleanedEdge;
int cleanTicks;
int legacyRecheckTicks;
int suffixRepairAttempts;
Set<Long> repairTriedObstacles = new HashSet<>();

List<double[]> previewFloors = new ArrayList<>();
List<double[]> previewTunnels = new ArrayList<>();
Set<String> previewKeys = new HashSet<>();
boolean networkBuilt;
boolean renderReady;
boolean startedOnce;
boolean tunnelTravel;
boolean walkOnly;
boolean pendingDisable;
long lastPauseNoticeMs;
String manualReason = "";
String manualBrief = "";

// ==================== 已连的现场证据（8.2p6） ====================

record ConnectionInspection(boolean[] connected, boolean complete) {
}
}
