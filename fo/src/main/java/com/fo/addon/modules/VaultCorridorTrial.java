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

public abstract class VaultCorridorTrial extends VaultCorridorScan {
    protected VaultCorridorTrial(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void recordCurrentChamber() {
    if (!isActive()) {
        notify("请先开启模块再记录试炼之地。");
        return;
    }
    if (mc.player == null || mc.world == null) {
        return;
    }
    if (!canEditTrialList()) {
        notify("正在施工或暂停中，不能修改试炼之地列表；先停掉本模块再改。");
        return;
    }
    String scope = currentScope();
    if (scope == null) {
        return;
    }
    Long seed = currentSeed();
    if (seed == null) {
        notify("当前没有可用的世界种子；先在「种子」里填好并点「应用种子」。");
        return;
    }
    // 记录前先修复旧格式的未核实记录（若有）。这些记录不再被当成真实目标。
    ReconciledChambers reconciled = reconcileLegacyChambers(scope);
    int recordNumber = chamberStore.count(scope) + 1;
    if (recordNumber > TrialChamberStore.MAX_CHAMBERS) {
        notify("最多记录 10 座试炼之地；要重选请点「清空列表」。");
        return;
    }
    Long storedSeed = chamberStore.seed(scope);
    if (recordNumber > 1 && (storedSeed == null || storedSeed.longValue() != seed.longValue())) {
        notify("当前种子与已记录列表不一致；请恢复原种子或清空列表重新记录。");
        return;
    }

    BlockPos playerPos = mc.player.getBlockPos();
    TrialChamberVaultPredictor.Chamber chamber = TrialChamberVaultPredictor.findChamberAt(
        seed, playerPos.getX(), playerPos.getY(), playerPos.getZ(), 64.0);
    if (chamber == null) {
        notify("附近没有找到试炼之地；请站到试炼之地里面并加载区块后再点「确定当前位置」。");
        return;
    }
    List<TrialChamberRecord> existing = chamberStore.chambers(scope);
    for (int i = 0; i < existing.size(); i++) {
        if (existing.get(i).isSameStructure(chamber.startChunkX(), chamber.startChunkZ())) {
            notify("这座已经是 %d 号试炼之地，不用重复记录。", i + 1);
            if (reconciled.changed()) {
                rebuildManualPlan();
            }
            return;
        }
    }

    // 8.2p10：种子推演只用来认结构的起点区块/大致包围盒，不再作为宝库坐标来源。
    // 必须扫描现场世界里真实的不祥宝库方块；整块扫描范围全部加载才允许记录，避免半份假表。
    ChamberSiteScan site = scanChamberSite(chamber.minX(), chamber.minZ(), chamber.maxX(), chamber.maxZ());
    if (!site.fullyLoaded()) {
        notify("这座试炼之地的区块还没全部加载完；请在里面和四周走一圈，等区块加载好后再点「确定当前位置」。");
        return;
    }
    List<TrialChamberRecord.Vault> actualVaults = site.actual();
    if (actualVaults.isEmpty()) {
        notify("现场没有扫描到真实的不祥宝库（种子/结构版本可能对不上），没有记录。");
        return;
    }
    int predictedHits = TrialChamberFieldScan.countPredictedMatches(chamber.vaults(), actualVaults);
    if (predictedHits < chamber.vaults().size()) {
        debugInfo("种子推演 %d 个位置只命中 %d 个真实宝库，与现场不一致；已忽略推演点，仅按现场实扫到的 %d 个真实不祥宝库记录和规划。",
            chamber.vaults().size(), predictedHits, actualVaults.size());
    }

    List<TrialChamberRecord.Vault> available = new ArrayList<>();
    List<TrialChamberRecord.Vault> connected = new ArrayList<>();
    List<int[]> evidenceCoords = new ArrayList<>(actualVaults.size());
    for (TrialChamberRecord.Vault v : actualVaults) {
        evidenceCoords.add(new int[]{v.x(), v.y(), v.z()});
    }
    ConnectionInspection inspected = inspectConnections(scope, evidenceCoords, true);
    store.saveIfDirty();
    for (int vi = 0; vi < actualVaults.size(); vi++) {
        TrialChamberRecord.Vault v = actualVaults.get(vi);
        if (store.isAbandoned(scope, v.x(), v.y(), v.z())) {
            continue;
        }
        if (inspected.connected()[vi]) {
            connected.add(v);
        } else {
            available.add(v);
        }
    }
    if (available.isEmpty() && connected.isEmpty()) {
        notify("这座试炼之地的宝库都已经放弃，没有可用的接驳点，不能记录。");
        return;
    }
    // 内部已连完的试炼之地依然有价值：它是上一座跨号隧道可以接入的现成网络（接驳站）。
    // 此时不再要求“必须还有没连的宝库”，而是在已连宝库里就近选一个接驳点。
    boolean dockingOnly = available.isEmpty();
    List<TrialChamberRecord.Vault> candidates = dockingOnly ? connected : available;
    TrialChamberRecord.Vault entry = nearestVault(candidates, playerPos.getX(), playerPos.getY(), playerPos.getZ());
    BlockPos entryPos = new BlockPos(entry.x(), entry.y(), entry.z());
    BlockPos anchor = safeStandNear(entryPos);
    if (anchor == null || anchor.equals(entryPos)) {
        anchor = playerPos;
    }

    List<TrialChamberRecord.Vault> vaults = actualVaults;
    TrialChamberRecord record = new TrialChamberRecord(
        chamber.startChunkX(), chamber.startChunkZ(),
        chamber.minX(), chamber.minY(), chamber.minZ(), chamber.maxX(), chamber.maxY(), chamber.maxZ(),
        playerPos.getX(), playerPos.getY(), playerPos.getZ(),
        entry.x(), entry.y(), entry.z(),
        anchor.getX(), anchor.getY(), anchor.getZ(),
        vaults.size(), vaults.size(), vaults);

    TrialChamberStore.AddResult result = chamberStore.add(scope, seed, record);
    if (result != TrialChamberStore.AddResult.ADDED) {
        switch (result) {
            case DUPLICATE -> notify("这座试炼之地已经记录过了。");
            case FULL -> notify("最多记录 10 座试炼之地。");
            case SEED_MISMATCH -> notify("当前种子与已记录列表不一致，没有记录。");
            default -> { }
        }
        return;
    }
    boolean saved = chamberStore.saveIfDirty();
    if (dockingOnly) {
        if (debugMode.get()) {
            debugInfo("已记录 %d 号试炼之地为接驳站：起点区块 (%d,%d)，现场实扫确认 %d 个真实不祥宝库（内部已连完 %d 个）%s；无需重挖内部，将由上一号跨号隧道接入。",
                recordNumber, chamber.startChunkX(), chamber.startChunkZ(), vaults.size(), connected.size(),
                saved ? "" : "（保存失败，本次有效）");
        } else {
            notify("已记录 %d 号试炼之地为接驳站：现场实扫确认 %d 个真实不祥宝库（内部已连完 %d 个）%s；无需重挖内部，将由上一号跨号隧道接入。",
                recordNumber, vaults.size(), connected.size(), saved ? "" : "（保存失败，本次有效）");
        }
    } else {
        if (debugMode.get()) {
            debugInfo("已记录 %d 号试炼之地：起点区块 (%d,%d)，现场实扫确认 %d 个真实不祥宝库%s。",
                recordNumber, chamber.startChunkX(), chamber.startChunkZ(), vaults.size(),
                saved ? "" : "（保存失败，本次有效）");
        } else {
            notify("已记录 %d 号试炼之地：现场实扫确认 %d 个真实不祥宝库%s。",
                recordNumber, vaults.size(), saved ? "" : "（保存失败，本次有效）");
        }
    }
    rebuildManualPlan();
    if (recordNumber >= TrialChamberStore.MAX_CHAMBERS) {
        notify("已满 10 号；点「开始」会按 1→10 顺序把内部链和跨号隧道一次施工完。");
    } else {
        notify("请前往 %d 号试炼之地并加载区块；到了之后再点「确定当前位置」。", recordNumber + 1);
    }
}

static TrialChamberRecord.Vault nearestVault(List<TrialChamberRecord.Vault> vaults,
                                                     int x, int y, int z) {
    TrialChamberRecord.Vault best = vaults.get(0);
    double bestDist = Double.MAX_VALUE;
    for (TrialChamberRecord.Vault v : vaults) {
        double dx = v.x() - x;
        double dy = v.y() - y;
        double dz = v.z() - z;
        double d = dx * dx + dy * dy + dz * dz;
        if (d < bestDist) {
            bestDist = d;
            best = v;
        }
    }
    return best;
}

// ==================== 现场实扫真实宝库（8.2p10） ====================

record ChamberSiteScan(boolean fullyLoaded, List<TrialChamberRecord.Vault> actual) {
}

record UsableChamber(int number, TrialChamberRecord record) {
}

record ReconciledChambers(List<UsableChamber> usable, int waitingForField, boolean changed) {
}

/**
 * 以世界客户端收到的真实方块为唯一依据，扫描预测包围盒（水平外扩 16 格）内的不祥宝库。
 * 只有扫描范围覆盖到的每个区块都已加载且不是 EmptyChunk 时才算完整；
 * 否则返回 not loaded，调用方不得用不完整结果当整座宝库表。
 */
ChamberSiteScan scanChamberSite(TrialChamberRecord record) {
    return scanChamberSite(record.minX(), record.minZ(), record.maxX(), record.maxZ());
}

ChamberSiteScan scanChamberSite(int minX, int minZ, int maxX, int maxZ) {
    if (mc.world == null) {
        return new ChamberSiteScan(false, List.of());
    }
    TrialChamberFieldScan.Box box = TrialChamberFieldScan.box(minX, minZ, maxX, maxZ);
    for (int cx = box.minChunkX(); cx <= box.maxChunkX(); cx++) {
        for (int cz = box.minChunkZ(); cz <= box.maxChunkZ(); cz++) {
            if (!mc.world.getChunkManager().isChunkLoaded(cx, cz)) {
                return new ChamberSiteScan(false, List.of());
            }
            Chunk chunk = mc.world.getChunk(cx, cz);
            if (chunk == null || chunk instanceof EmptyChunk) {
                return new ChamberSiteScan(false, List.of());
            }
        }
    }

    List<TrialChamberRecord.Vault> found = new ArrayList<>();
    int bottomY = mc.world.getBottomY();
    for (int cx = box.minChunkX(); cx <= box.maxChunkX(); cx++) {
        for (int cz = box.minChunkZ(); cz <= box.maxChunkZ(); cz++) {
            Chunk chunk = mc.world.getChunk(cx, cz);
            if (chunk == null || chunk instanceof EmptyChunk) {
                return new ChamberSiteScan(false, List.of());
            }
            ChunkSection[] sections = chunk.getSectionArray();
            for (int i = 0; i < sections.length; i++) {
                ChunkSection section = sections[i];
                if (section == null || section.isEmpty()) {
                    continue;
                }
                // 和 ESP 同款调色板级廉价过滤：整段没有宝库方块就不逐格看。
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
                            int wx = (cx << 4) + x;
                            int wz = (cz << 4) + z;
                            if (!box.contains(wx, wz)) {
                                continue;
                            }
                            int wy = baseY + y;
                            BlockPos pos = new BlockPos(wx, wy, wz);
                            // 二次确认世界坐标确实是同一个不祥宝库，防 section 索引错位。
                            BlockState worldState;
                            try {
                                worldState = mc.world.getBlockState(pos);
                            } catch (RuntimeException e) {
                                continue;
                            }
                            if (isOminous(worldState)) {
                                found.add(new TrialChamberRecord.Vault(wx, wy, wz));
                            }
                        }
                    }
                }
            }
        }
    }
    return new ChamberSiteScan(true, TrialChamberFieldScan.sortedDistinct(found));
}

/**
 * 旧版本在“推演只命中一部分”时仍把整张推演表存进记录，导致路线指向不存在的宝库。
 * 每次重建图纸前先处理这类旧记录：
 * - 范围已全部加载：用现场真实扫描结果替换整张表；实扫为 0 则移除失效记录并落盘；
 * - 范围未加载完：保留原记录待以后核对，但本次绝不拿未核实推演点参与规划。
 * 已全部现场核对的记录（新格式，或旧版整座 100% 命中）即使在未加载区块也可信。
 */
ReconciledChambers reconcileLegacyChambers(String scope) {
    return reconcileLegacyChambers(scope, false);
}

ReconciledChambers reconcileLegacyChambers(String scope, boolean quietWaiting) {
    List<TrialChamberRecord> stored = chamberStore.chambers(scope);
    List<TrialChamberRecord> persisted = new ArrayList<>();
    List<UsableChamber> usable = new ArrayList<>();
    int waiting = 0;
    boolean changed = false;
    for (int index = 0; index < stored.size(); index++) {
        TrialChamberRecord r = stored.get(index);
        int number = index + 1;
        if (r.fullyFieldVerified()) {
            persisted.add(r);
            usable.add(new UsableChamber(number, r));
            continue;
        }
        ChamberSiteScan site = scanChamberSite(r);
        TrialChamberFieldScan.Action action = TrialChamberFieldScan.decide(r, site.fullyLoaded(), site.actual().size());
        switch (action) {
            case WAIT_FOR_CHUNKS -> {
                persisted.add(r);
                waiting++;
                if (!quietWaiting) {
                    if (debugMode.get()) {
                        debugInfo("旧记录含未核实的种子推演点，扫描范围还没全部加载：这座暂不参与规划；请到该试炼之地（起点区块 %d,%d）加载四周区块后重建预演。",
                            r.startChunkX(), r.startChunkZ());
                    } else {
                        notify("有旧试炼之地记录需加载现场区块核对，这座暂不参与规划；请到该试炼之地加载四周区块，加载齐后会自动重建预演。");
                    }
                }
            }
            case REPLACE_WITH_ACTUAL -> {
                TrialChamberRecord fixed = r.withActualVaults(site.actual());
                persisted.add(fixed);
                usable.add(new UsableChamber(number, fixed));
                changed = true;
                if (debugMode.get()) {
                    debugInfo("现场实扫纠正旧记录（起点区块 %d,%d）：原推演 %d 个、当时只验证 %d 个；真实扫描到 %d 个不祥宝库，已丢弃未命中的推演点并只按真实位置规划。",
                        r.startChunkX(), r.startChunkZ(), r.vaultCount(), r.verifiedCount(), fixed.vaultCount());
                } else {
                    notify("已按现场实扫纠正旧试炼之地记录：真实不祥宝库 %d 个，只按真实位置规划。", fixed.vaultCount());
                }
            }
            case REMOVE_INVALID -> {
                changed = true;
                if (debugMode.get()) {
                    debugInfo("现场实扫该区域没有真实不祥宝库（起点区块 %d,%d），已移除失效旧记录，不再生成假路线。",
                        r.startChunkX(), r.startChunkZ());
                } else {
                    notify("现场实扫该区域没有真实不祥宝库，已移除失效旧试炼之地记录，不再生成假路线。");
                }
            }
            default -> {
                persisted.add(r);
                usable.add(new UsableChamber(number, r));
            }
        }
    }
    if (changed) {
        boolean replaced = chamberStore.replaceChambers(scope, persisted);
        boolean saved = chamberStore.saveIfDirty();
        if (replaced && !saved) {
            notify("现场纠正后的试炼之地列表保存失败，本次运行仍按实扫结果生效。");
        }
    }
    return new ReconciledChambers(List.copyOf(usable), waiting, changed);
}

void removeLastChamber() {
    int count = chamberStore.count(currentScope());
    if (count == 0) {
        if (!isActive()) {
            notify("请先开启模块再修改试炼之地列表。");
        } else if (!canEditTrialList()) {
            notify("正在施工或暂停中，不能修改试炼之地列表；先停掉本模块再改。");
        } else {
            notify("列表是空的，没有可删除的试炼之地。");
        }
        return;
    }
    removeChamberAt(count - 1);
}

/** 删除任意编号（界面1基编号）的试炼之地；剩余按原记录顺序自动前移重排，并丢弃旧冻结图纸重算预演。 */
void removeChamberAt(int index) {
    if (!isActive()) {
        notify("请先开启模块再修改试炼之地列表。");
        return;
    }
    // 任意号删除随时可用：若正在施工/断点暂停，先停当前机器与旧图纸，再按剩余列表重排。
    // （记录新号与清空列表仍受施工锁保护，避免误触；删除是显式选择要移除的目标。）
    boolean interrupted = startedOnce || stage == Stage.TRAVEL || stage == Stage.POSITION
        || stage == Stage.DIG || stage == Stage.BUILD || stage == Stage.CLEAN || stage == Stage.WAIT_CHUNK;
    String scope = currentScope();
    TrialChamberRecord removed = chamberStore.removeAt(scope, index);
    if (removed == null) {
        notify("列表里没有第 %d 号试炼之地，无法删除。", index + 1);
        return;
    }
    boolean saved = chamberStore.saveIfDirty();
    int remaining = chamberStore.count(scope);
    if (remaining > 0) {
        if (debugMode.get()) {
            debugInfo("%s已删除第 %d 号试炼之地：起点区块 (%d,%d)%s；其余 %d 座已按原顺序重新编号，正在按新列表重排预演。",
                interrupted ? "已停止当前施工并丢弃旧冻结图纸；" : "",
                index + 1, removed.startChunkX(), removed.startChunkZ(), saved ? "" : "（保存失败，本次有效）", remaining);
        } else {
            notify("%s已删除第 %d 号试炼之地%s；其余 %d 座已按原顺序重新编号，正在按新列表重排预演。",
                interrupted ? "已停止当前施工并丢弃旧冻结图纸；" : "",
                index + 1, saved ? "" : "（保存失败，本次有效）", remaining);
        }
    } else {
        if (debugMode.get()) {
            debugInfo("%s已删除第 %d 号试炼之地：起点区块 (%d,%d)%s；列表已空，旧冻结图纸已作废。",
                interrupted ? "已停止当前施工并丢弃旧冻结图纸；" : "",
                index + 1, removed.startChunkX(), removed.startChunkZ(), saved ? "" : "（保存失败，本次有效）");
        } else {
            notify("%s已删除第 %d 号试炼之地%s；列表已空，旧冻结图纸已作废。",
                interrupted ? "已停止当前施工并丢弃旧冻结图纸；" : "",
                index + 1, saved ? "" : "（保存失败，本次有效）");
        }
    }
    rebuildManualPlan();
}

void clearChamberList() {
    if (!isActive()) {
        notify("请先开启模块再修改试炼之地列表。");
        return;
    }
    if (!canEditTrialList()) {
        notify("正在施工或暂停中，不能修改试炼之地列表；先停掉本模块再改。");
        return;
    }
    String scope = currentScope();
    int removed = chamberStore.clear(scope);
    boolean saved = chamberStore.saveIfDirty();
    predicted.clear();
    resetNetwork();
    stage = Stage.RECORDING;
    notify("已清空 %d 座试炼之地列表%s；请到 1 号试炼之地重新记录。",
        removed, saved ? "" : "（保存失败，本次有效）");
    ManualDockStore.Anchors a = dockStore.anchors(scope);
    if (a.hasStart() && a.hasEnd() && !a.samePoint()) {
        rebuildManualPlan();
    }
}
}
