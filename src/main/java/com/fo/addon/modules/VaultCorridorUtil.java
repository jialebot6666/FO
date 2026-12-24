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

public abstract class VaultCorridorUtil extends VaultCorridorBase {
    protected VaultCorridorUtil(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 播报（8.2p11：默认不带坐标） ====================

/** 正常播报：始终显示；调试模式关闭时输出前再兜底去掉任何坐标片段。 */
void notify(String format, Object... args) {
    if (debugMode.get()) {
        info(format, args);
        return;
    }
    String message = args == null || args.length == 0
        ? format : String.format(Locale.ROOT, format, args);
    info("%s", CorridorAnnouncements.redactCoordinates(message));
}

/** 调试播报：只有打开「调试模式」才发到聊天栏；坐标和逐面详情只能走这里。 */
void debugInfo(String format, Object... args) {
    if (!debugMode.get()) {
        return;
    }
    info("[调试] " + format, args);
}

/** 暂停播报用：调试模式给详细原因；正常模式只给不含坐标的简短原因。 */
String pauseReasonForChat() {
    if (debugMode.get()) {
        return manualReason;
    }
    return manualBrief.isEmpty() ? CorridorAnnouncements.briefReason(manualReason) : manualBrief;
}

void pauseManual(String reason) {
    pauseManual(reason, null);
}

/**
 * @param reason 详细原因（调试模式显示，可含坐标/内部方块名）
 * @param brief  正常模式的简短安全原因（不含坐标）；null 时由 {@link CorridorAnnouncements#briefReason} 生成
 */
void pauseManual(String reason, String brief) {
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

static boolean isOminous(BlockState state) {
    return state != null
        && state.isOf(Blocks.VAULT)
        && Boolean.TRUE.equals(state.get(VaultBlock.OMINOUS));
}

Long currentSeed() {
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
void prunePredicted() {
    if (predicted.isEmpty()) {
        return;
    }
    predicted.values().removeIf(v -> {
        int cx = v.x() >> 4;
        int cz = v.z() >> 4;
        return mc.world.getChunkManager().isChunkLoaded(cx, cz) && !hits.containsKey(v.key());
    });
}

// ==================== 手动接驳点（8.2p13） ====================

/** 设置页卡片状态：普通界面不显示坐标，只显示是否已选择与脚下方块名。 */
String manualPointStatus(boolean selected) {
    return selected ? "已选择 · 脚下：" + floorShortName() : "未选择";
}

String floorShortName() {
    String id = floorBlock.get() == null ? "minecraft:sea_lantern" : floorBlock.get().trim();
    return "minecraft:sea_lantern".equals(id) ? "海晶灯" : id;
}

String manualRouteSummary() {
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

boolean onConfiguredFloor(BlockPos pos) {
    if (mc.world == null || pos == null) {
        return false;
    }
    String want = floorBlock.get() == null ? "" : floorBlock.get().trim();
    String actual = Registries.BLOCK.getId(mc.world.getBlockState(pos).getBlock()).toString();
    return !want.isEmpty() && want.equals(actual);
}

void recordManualAnchor(boolean start) {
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

void recordManualStart() {
    recordManualAnchor(true);
}

void recordManualEnd() {
    recordManualAnchor(false);
}

void clearManualAnchor(boolean start) {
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

void clearManualStart() {
    clearManualAnchor(true);
}

void clearManualEnd() {
    clearManualAnchor(false);
}

// ==================== 冻结图纸断点快照（8.2p7） ====================

/** 已记录试炼之地列表的内容指纹：列表/宝库坐标/入口/锚点任何改动都会使旧快照失效。 */
String chamberSignature(String scope, List<TrialChamberRecord> records) {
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
String planSignature(String scope, List<TrialChamberRecord> records) {
    String base = chamberSignature(scope, records);
    ManualDockStore.Anchors a = dockStore.anchors(scope);
    if (a.isEmpty()) {
        return base;
    }
    return base + "|manualStart:" + pointSig(a.start()) + "|manualEnd:" + pointSig(a.end());
}

static String pointSig(ManualDockStore.Point p) {
    return p == null ? "-" : p.x() + "," + p.y() + "," + p.z();
}

/** 预览加入整段路线的原地板/通道/外壳；外壳每格单独一个方框。 */
void addRouteBoxes(CorridorGeometry.Route r) {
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
void addFaceBoxes(CorridorGeometry.Face face) {
    for (VaultPreviewLogic.Box box : VaultPreviewLogic.faceBoxes(face)) {
        if (box.floor()) {
            addFloorBox(box.x1(), box.y1(), box.z1(), box.x2(), box.y2(), box.z2());
        } else {
            addTunnelBox(box.x1(), box.y1(), box.z1(), box.x2(), box.y2(), box.z2());
        }
    }
}

void addFloorBox(int x1, int y1, int z1, int x2, int y2, int z2) {
    String key = "F" + x1 + "," + y1 + "," + z1 + "," + x2 + "," + y2 + "," + z2;
    if (previewKeys.add(key)) {
        previewFloors.add(new double[]{x1, y1, z1, x2, y2, z2});
    }
}

void addTunnelBox(int x1, int y1, int z1, int x2, int y2, int z2) {
    String key = "T" + x1 + "," + y1 + "," + z1 + "," + x2 + "," + y2 + "," + z2;
    if (previewKeys.add(key)) {
        previewTunnels.add(new double[]{x1, y1, z1, x2, y2, z2});
    }
}

// ==================== 出发 / 走位 ====================

boolean gateOk() {
    if (mc.player == null) {
        return false;
    }
    return countFloor() >= minFloor.get() && hasUsablePickaxe();
}

String gateReason() {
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

int countFloor() {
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

boolean hasUsablePickaxe() {
    for (int i = 0; i < 36; i++) {
        ItemStack st = mc.player.getInventory().getStack(i);
        if (st.isIn(ItemTags.PICKAXES) && st.getDamage() < st.getMaxDamage() - 1) {
            return true;
        }
    }
    return false;
}

/**
 * 起点宝库本体是墙里的方块，不能让男中音把 GoalNear 定在宝库里。
 * 已加载时在周围 3 格找脚/头两格空气、脚下实心的落脚点；未加载就先去原点。
 */
BlockPos safeStandNear(BlockPos center) {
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

void markConnected(CorridorNetwork.Node node) {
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

boolean hasUnconnectedHits() {
    String scope = currentScope();
    for (VaultEspLogic.Hit hit : hits.values()) {
        if (!store.isConnected(scope, hit.x(), hit.y(), hit.z())
            && !store.isAbandoned(scope, hit.x(), hit.y(), hit.z())) {
            return true;
        }
    }
    return false;
}

void finishAll() {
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

CorridorDigger.Options options() {
    return new CorridorDigger.Options(reach.get(), pickPercent.get(), stuckTicks.get(),
        autoWalk.get(), stepMode.get(), floorBlock.get(), minFloor.get(), vaultKeys(),
        targetNode != null && targetNode.isVault() ? targetNode : null,
        shellBlock.get().trim(), replaceShellSolid.get());
}

Set<Long> vaultKeys() {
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
List<CorridorNetwork.Node> recordedVaultNodes() {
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

/**
 * 只看已加载世界里的真实施工痕迹判断哪些宝库已经连上：
 * 四个可能来向中任一处存在完整到达面（3×2 空气 + 海晶灯地板/背排）即现场已连；
 * 一座试炼之地恰好缺一个到达面时，把缺的那个认作链式施工的根宝库，整座内部完工。
 * 未加载格无法读取时，才用本地旧记录作暂时缓存；区块加载后若现场无证据会清掉旧缓存。
 */
ConnectionInspection inspectConnections(String scope, List<int[]> vaults, boolean refreshCache) {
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

ConnectionInspection inspectConnections(String scope, TrialChamberRecord record, boolean refreshCache) {
    List<int[]> coords = new ArrayList<>(record.vaults().size());
    for (TrialChamberRecord.Vault v : record.vaults()) {
        coords.add(new int[]{v.x(), v.y(), v.z()});
    }
    return inspectConnections(scope, coords, refreshCache);
}

VaultConnectionEvidence.Cell evidenceCell(int x, int y, int z) {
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

String currentScope() {
    if (mc.world == null) {
        return null;
    }
    String server = mc.getCurrentServerEntry() != null
        ? mc.getCurrentServerEntry().address : "单人";
    return server + "|" + mc.world.getRegistryKey().getValue();
}

void renderPreviewFloors(Render3DEvent event) {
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

void renderPreviewTunnels(Render3DEvent event) {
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

boolean allBoxFloor(int x1, int y1, int z1, int x2, int y2, int z2) {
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

boolean allBoxAir(int x1, int y1, int z1, int x2, int y2, int z2) {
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

boolean isPlacedFloor(BlockPos pos) {
    if (mc.world == null) {
        return false;
    }
    if (!mc.world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
        return false;
    }
    String actual = Registries.BLOCK.getId(mc.world.getBlockState(pos).getBlock()).toString();
    return VaultPreviewLogic.hidePlacedFloor(options().floorBlockId(), actual);
}

boolean isAirAt(int x, int y, int z) {
    if (mc.world == null || !mc.world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) {
        return false;
    }
    return mc.world.getBlockState(new BlockPos(x, y, z)).isAir();
}
    abstract void rebuildManualPlan();
    abstract void startFace();
    abstract void endEdge();
    abstract boolean faceComplete(CorridorGeometry.Face face);
    abstract boolean allowedTargetCell(CorridorGeometry.Face face, BlockPos pos);
    abstract boolean allowedCornerVaultSupport(CorridorGeometry.Face face, BlockPos pos);
    abstract boolean isProtected(BlockPos pos);
    abstract String blockId(BlockPos pos);
}
