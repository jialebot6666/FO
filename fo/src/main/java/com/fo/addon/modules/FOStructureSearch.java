package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.ancient.core.XaeroWaypointBridge;
import com.fo.addon.utils.StructureBiomeSampler;
import com.fo.addon.utils.StructureBiomeSampler.Dim;
import com.fo.addon.utils.StructureBiomeTags;
import com.fo.addon.utils.StructurePlacementPure;
import com.fo.addon.utils.StructurePlacementPure.FrequencyMethod;
import com.fo.addon.utils.StrongholdRingPure;
import com.fo.addon.utils.XaeroWaypointLedger;
import com.seedfinding.mccore.rand.ChunkRand;
import com.seedfinding.mccore.util.pos.CPos;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * FO 结构搜索。
 *
 * <p>按 Mojang 1.21.11/26.1 官方算法重写（7.3p1）：
 * <ul>
 *   <li>放置层：{@link StructurePlacementPure}，含四种频率归约、floorDiv 区域、多结构权重；</li>
 *   <li>群系层：{@link StructureBiomeSampler} + {@link StructureBiomeTags}，用客户端内置注册表实时采样，
 *       不再依赖 seedfinding 的 1.16 群系名；</li>
 *   <li>要塞：{@link StrongholdRingPure} 的 128 座同心环 + 原版 {@code locateBiome} 修正；</li>
 *   <li>航点：只写当前维度，避免把下界坐标画进主世界地图。</li>
 * </ul>
 *
 * <p>历史：移植自 Tanghulu 的 {@code StructureFinder}（GPLv3）。旧实现用 seedfinding
 * {@code MCVersion.v1_21} 的结构类，但它的版本表停留在 1.16 口径（村庄间距 32、要塞逐区块判定、
 * 下界要塞与堡垒不互斥），已全部弃用。
 */
public class FOStructureSearch extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgStructures = settings.createGroup("结构选择");

    private final Setting<String> seedSetting = sgGeneral.add(new StringSetting.Builder()
        .name("种子")
        .description("世界种子；留空时读单人存档种子。")
        .defaultValue("-7346913998703726680")
        .build());

    private final Setting<Integer> radiusSetting = sgGeneral.add(new IntSetting.Builder()
        .name("搜索半径")
        .description("以玩家为中心的搜索半径（区块）。")
        .defaultValue(100)
        .min(10).max(20000)
        .sliderMin(10).sliderMax(20000)
        .build());

    private final Setting<Boolean> showDistance = sgGeneral.add(new BoolSetting.Builder()
        .name("结果包含距离")
        .description("聊天结果里附带距离。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> xaeroSync = sgGeneral.add(new BoolSetting.Builder()
        .name("同步Xaero航点")
        .description("把当前维度的结果写入 Xaero 小地图，重复搜索自动去重。")
        .defaultValue(true)
        .build());

    private final Setting<XaeroWaypointBridge.Preference> waypointChannelSetting =
        sgGeneral.add(new EnumSetting.Builder<XaeroWaypointBridge.Preference>()
            .name("路径点写入方式")
            .description("玩家路径点集（默认）：等同自己按 B 加的点；官方接口不占自己的路径点列表。")
            .defaultValue(XaeroWaypointBridge.Preference.WAYPOINT_SET)
            .visible(xaeroSync::get)
            .build());

    private final Setting<Integer> maxWaypoints = sgGeneral.add(new IntSetting.Builder()
        .name("每种结构航点上限")
        .description("同步到 Xaero 时每种结构最多写几个最近的点；0 表示不写航点。")
        .defaultValue(3)
        .min(0).max(50)
        .sliderMin(0).sliderMax(10)
        .build());

    private final Setting<Boolean> btnStart = sgGeneral.add(new BoolSetting.Builder()
        .name("开始搜索")
        .description("开启后立即搜索一次。")
        .defaultValue(false)
        .onChanged(v -> {
            if (v) {
                onStartButton();
            }
        })
        .build());

    private final Setting<Boolean> findVillage = sgStructures.add(new BoolSetting.Builder().name("村庄").defaultValue(false).build());
    private final Setting<Boolean> findShipwreck = sgStructures.add(new BoolSetting.Builder().name("沉船").defaultValue(false).build());
    private final Setting<Boolean> findBuriedTreasure = sgStructures.add(new BoolSetting.Builder().name("埋藏的宝藏").defaultValue(false).build());
    private final Setting<Boolean> findOceanRuin = sgStructures.add(new BoolSetting.Builder().name("海底废墟").defaultValue(false).build());
    private final Setting<Boolean> findPillagerOutpost = sgStructures.add(new BoolSetting.Builder().name("掠夺者前哨站").defaultValue(false).build());
    private final Setting<Boolean> findDesertPyramid = sgStructures.add(new BoolSetting.Builder().name("沙漠神殿").defaultValue(false).build());
    private final Setting<Boolean> findIgloo = sgStructures.add(new BoolSetting.Builder().name("雪屋").defaultValue(false).build());
    private final Setting<Boolean> findJunglePyramid = sgStructures.add(new BoolSetting.Builder().name("丛林神庙").defaultValue(false).build());
    private final Setting<Boolean> findMansion = sgStructures.add(new BoolSetting.Builder().name("林地府邸").defaultValue(false).build());
    private final Setting<Boolean> findMineshaft = sgStructures.add(new BoolSetting.Builder().name("废弃矿井").defaultValue(false).build());
    private final Setting<Boolean> findMonument = sgStructures.add(new BoolSetting.Builder().name("海底神殿").defaultValue(false).build());
    private final Setting<Boolean> findRuinedPortal = sgStructures.add(new BoolSetting.Builder().name("废弃传送门").defaultValue(false).build());
    private final Setting<Boolean> findStronghold = sgStructures.add(new BoolSetting.Builder().name("要塞").defaultValue(false).build());
    private final Setting<Boolean> findSwampHut = sgStructures.add(new BoolSetting.Builder().name("沼泽小屋").defaultValue(false).build());
    private final Setting<Boolean> findNetherFortress = sgStructures.add(new BoolSetting.Builder().name("下界要塞").defaultValue(false).build());
    private final Setting<Boolean> findBastionRemnant = sgStructures.add(new BoolSetting.Builder().name("堡垒遗迹").defaultValue(false).build());
    private final Setting<Boolean> findNetherFossil = sgStructures.add(new BoolSetting.Builder().name("下界化石").defaultValue(false).build());
    private final Setting<Boolean> findEndCity = sgStructures.add(new BoolSetting.Builder().name("末地城").defaultValue(false).build());

    private static final int PER_CHUNK_RADIUS_CAP = 512;

    private static final StructurePlacementPure.Config VILLAGE_PLACEMENT =
        new StructurePlacementPure.Config(34, 8, 10387312, false);

    private static final Spec VILLAGE = new Spec("村庄", Dim.OVERWORLD, VILLAGE_PLACEMENT,
        StructureBiomeTags.VILLAGE, false);
    private static final Spec SHIPWRECK = new Spec("沉船", Dim.OVERWORLD,
        new StructurePlacementPure.Config(24, 4, 165745295, false), StructureBiomeTags.SHIPWRECK, false);
    private static final Spec BURIED_TREASURE = new Spec("埋藏的宝藏", Dim.OVERWORLD,
        new StructurePlacementPure.Config(1, 0, 0, false, 0.01F, FrequencyMethod.LEGACY_TYPE_2),
        StructureBiomeTags.BURIED_TREASURE, false);
    private static final Spec OCEAN_RUIN = new Spec("海底废墟", Dim.OVERWORLD,
        new StructurePlacementPure.Config(20, 8, 14357621, false), StructureBiomeTags.OCEAN_RUIN, false);
    private static final Spec PILLAGER_OUTPOST = new Spec("掠夺者前哨站", Dim.OVERWORLD,
        new StructurePlacementPure.Config(32, 8, 165745296, false, 0.2F, FrequencyMethod.LEGACY_TYPE_1),
        StructureBiomeTags.PILLAGER_OUTPOST, true);
    private static final Spec DESERT_PYRAMID = new Spec("沙漠神殿", Dim.OVERWORLD,
        new StructurePlacementPure.Config(32, 8, 14357617, false), StructureBiomeTags.DESERT_PYRAMID, false);
    private static final Spec IGLOO = new Spec("雪屋", Dim.OVERWORLD,
        new StructurePlacementPure.Config(32, 8, 14357618, false), StructureBiomeTags.IGLOO, false);
    private static final Spec JUNGLE_TEMPLE = new Spec("丛林神庙", Dim.OVERWORLD,
        new StructurePlacementPure.Config(32, 8, 14357619, false), StructureBiomeTags.JUNGLE_TEMPLE, false);
    private static final Spec MANSION = new Spec("林地府邸", Dim.OVERWORLD,
        new StructurePlacementPure.Config(80, 20, 10387319, true), StructureBiomeTags.WOODLAND_MANSION, false);
    private static final Spec MINESHAFT = new Spec("废弃矿井", Dim.OVERWORLD,
        new StructurePlacementPure.Config(1, 0, 0, false, 0.004F, FrequencyMethod.LEGACY_TYPE_3),
        StructureBiomeTags.MINESHAFT, false);
    private static final Spec MONUMENT = new Spec("海底神殿", Dim.OVERWORLD,
        new StructurePlacementPure.Config(32, 5, 10387313, true), StructureBiomeTags.OCEAN_MONUMENT, false);
    private static final Spec RUINED_PORTAL = new Spec("废弃传送门", Dim.OVERWORLD,
        new StructurePlacementPure.Config(40, 15, 34222645, false), StructureBiomeTags.RUINED_PORTAL, false);
    private static final Spec SWAMP_HUT = new Spec("沼泽小屋", Dim.OVERWORLD,
        new StructurePlacementPure.Config(32, 8, 14357620, false), StructureBiomeTags.SWAMP_HUT, false);
    private static final Spec NETHER_FOSSIL = new Spec("下界化石", Dim.NETHER,
        new StructurePlacementPure.Config(2, 1, 14357921, false), StructureBiomeTags.NETHER_FOSSIL, false);
    private static final Spec END_CITY = new Spec("末地城", Dim.END,
        new StructurePlacementPure.Config(20, 11, 10387313, true), StructureBiomeTags.END_CITY, false);

    private static final StructurePlacementPure.Config NETHER_COMPLEX_PLACEMENT =
        new StructurePlacementPure.Config(27, 4, 30084232, false);
    private static final StructurePlacementPure.Config EXCLUSION_VILLAGE_PLACEMENT = VILLAGE_PLACEMENT;

    private volatile boolean searching;
    private volatile int searchGeneration;
    private final XaeroWaypointLedger waypointLedger = new XaeroWaypointLedger();

    public FOStructureSearch() {
        super(AddonTemplate.CATEGORY, "FO 结构搜索",
            "按世界种子搜索 18 种原版结构位置，结果输出聊天并同步 Xaero 航点。");
    }

    @Override
    public void onDeactivate() {
        ++searchGeneration;
        searching = false;
        // 关闭模块：只清理本模块记录过、且属于当前服务器+维度的航点。
        // 先抬代次再清理，保证后台结果不会在清理后又写回来。
        if (mc.world != null) {
            int removed = waypointLedger.clearScope(currentScope(), XaeroWaypointBridge::removeWaypointAt);
            int left = waypointLedger.size();
            if (removed > 0) {
                info("已移除 " + removed + " 个本模块写入的 Xaero 航点。");
            }
            if (left > 0) {
                info("另有 " + left + " 个航点属于其它服务器/维度，未动；回到对应世界再开关一次模块即可清理。");
            }
        }
    }

    private void startSearch() {
        if (searching) {
            warning("搜索正在进行中。");
            return;
        }
        if (mc.player == null || mc.world == null) {
            error("请先进入世界。");
            return;
        }
        Long seed = parseSeed(seedSetting.get());
        if (seed == null) {
            return;
        }
        int radius = radiusSetting.get();
        int generation = ++searchGeneration;
        BlockPos playerPos = mc.player.getBlockPos();
        int pcx = playerPos.getX() >> 4;
        int pcz = playerPos.getZ() >> 4;

        Dim currentDim = currentDim();
        int owPcx = pcx;
        int owPcz = pcz;
        int netherPcx = Math.floorDiv(pcx, 8);
        int netherPcz = Math.floorDiv(pcz, 8);
        if (currentDim == Dim.NETHER) {
            owPcx = clampChunk((long) pcx * 8L);
            owPcz = clampChunk((long) pcz * 8L);
            netherPcx = pcx;
            netherPcz = pcz;
        }

        searching = true;
        info("开始搜索结构位置，半径 " + radius + " 区块...");

        final int fOwPcx = owPcx;
        final int fOwPcz = owPcz;
        final int fNetherPcx = netherPcx;
        final int fNetherPcz = netherPcz;

        CompletableFuture.runAsync(() -> {
            List<Loc> found = new ArrayList<>();
            List<String> notes = new ArrayList<>();
            try {
                StructureBiomeSampler biomes = new StructureBiomeSampler(seed);
                ChunkRand rand = new ChunkRand();

                if (currentDim != Dim.END) {
                    searchEnabledOverworldStructures(found, seed, biomes, rand,
                        fOwPcx, fOwPcz, radius, generation);
                    searchNetherStructures(found, seed, biomes, rand,
                        fNetherPcx, fNetherPcz, radius, generation);
                    if (findEndCity.get()) {
                        notes.add("末地城只在末地有坐标，当前维度已跳过；需要时请到末地再搜。");
                    }
                } else {
                    if (anyNonEndStructureEnabled()) {
                        notes.add("当前在末地，主世界/下界结构与末地坐标不对应，已只搜末地城。");
                    }
                    if (findEndCity.get()) {
                        searchSpread(found, END_CITY, seed, biomes, rand,
                            pcx, pcz, radius, generation);
                    }
                }
            } catch (Throwable t) {
                searching = false;
                String msg = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                mc.execute(() -> {
                    if (generation == searchGeneration) {
                        error("搜索失败: " + msg);
                    }
                });
                return;
            }
            searching = false;
            mc.execute(() -> {
                if (generation != searchGeneration || !isActive()) {
                    return;
                }
                for (String note : notes) {
                    info(note);
                }
                showResults(found);
            });
        });
    }

    private void searchEnabledOverworldStructures(List<Loc> out, long seed, StructureBiomeSampler biomes,
                                                  ChunkRand rand, int pcx, int pcz, int radius, int generation) {
        if (findVillage.get()) {
            searchSpread(out, VILLAGE, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findShipwreck.get()) {
            searchSpread(out, SHIPWRECK, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findBuriedTreasure.get()) {
            searchPerChunk(out, BURIED_TREASURE, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findOceanRuin.get()) {
            searchSpread(out, OCEAN_RUIN, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findPillagerOutpost.get()) {
            searchSpread(out, PILLAGER_OUTPOST, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findDesertPyramid.get()) {
            searchSpread(out, DESERT_PYRAMID, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findIgloo.get()) {
            searchSpread(out, IGLOO, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findJunglePyramid.get()) {
            searchSpread(out, JUNGLE_TEMPLE, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findMansion.get()) {
            searchSpread(out, MANSION, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findMineshaft.get()) {
            searchPerChunk(out, MINESHAFT, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findMonument.get()) {
            searchSpread(out, MONUMENT, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findRuinedPortal.get()) {
            searchSpread(out, RUINED_PORTAL, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findStronghold.get()) {
            searchStrongholds(out, seed, biomes, pcx, pcz, radius, generation);
        }
        if (findSwampHut.get()) {
            searchSpread(out, SWAMP_HUT, seed, biomes, rand, pcx, pcz, radius, generation);
        }
    }

    private void searchNetherStructures(List<Loc> out, long seed, StructureBiomeSampler biomes,
                                        ChunkRand rand, int pcx, int pcz, int radius, int generation) {
        if (findNetherFortress.get() || findBastionRemnant.get()) {
            searchNetherComplexes(out, seed, biomes, rand, pcx, pcz, radius, generation);
        }
        if (findNetherFossil.get()) {
            searchSpread(out, NETHER_FOSSIL, seed, biomes, rand, pcx, pcz, radius, generation);
        }
    }

    private void searchSpread(List<Loc> out, Spec spec, long seed, StructureBiomeSampler biomes,
                              ChunkRand rand, int pcx, int pcz, int radius, int generation) {
        StructurePlacementPure.Config config = spec.config();
        int spacing = Math.max(1, config.spacing());
        int minRx = StructurePlacementPure.minRegion(pcx, radius, spacing);
        int maxRx = StructurePlacementPure.maxRegion(pcx, radius, spacing);
        int minRz = StructurePlacementPure.minRegion(pcz, radius, spacing);
        int maxRz = StructurePlacementPure.maxRegion(pcz, radius, spacing);
        double radiusSq = (double) radius * radius;

        for (int rx = minRx; rx <= maxRx; rx++) {
            for (int rz = minRz; rz <= maxRz; rz++) {
                if (generation != searchGeneration) {
                    return;
                }
                CPos pos = StructurePlacementPure.getInRegion(rand, seed, rx, rz, config);
                int dx = pos.getX() - pcx;
                int dz = pos.getZ() - pcz;
                if ((double) dx * dx + (double) dz * dz > radiusSq) {
                    continue;
                }
                if (!StructurePlacementPure.passesFrequency(rand, seed, pos.getX(), pos.getZ(), config)) {
                    continue;
                }
                if (spec.villageExclusion()
                    && StructurePlacementPure.hasStartWithin(seed, pos.getX(), pos.getZ(), 10,
                    EXCLUSION_VILLAGE_PLACEMENT)) {
                    continue;
                }
                if (!biomes.isIn(spec.dim(), pos.getX() * 16 + 8, pos.getZ() * 16 + 8, spec.biomes())) {
                    continue;
                }
                out.add(new Loc(pos.getX() * 16, pos.getZ() * 16, spec.name(),
                    Math.hypot(dx * 16.0, dz * 16.0), spec.dim()));
            }
        }
    }

    private void searchPerChunk(List<Loc> out, Spec spec, long seed, StructureBiomeSampler biomes,
                                ChunkRand rand, int pcx, int pcz, int radius, int generation) {
        int effectiveRadius = Math.min(radius, PER_CHUNK_RADIUS_CAP);
        StructurePlacementPure.Config config = spec.config();
        double radiusSq = (double) effectiveRadius * effectiveRadius;
        int minX = pcx - effectiveRadius;
        int maxX = pcx + effectiveRadius;
        int minZ = pcz - effectiveRadius;
        int maxZ = pcz + effectiveRadius;

        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                if (generation != searchGeneration) {
                    return;
                }
                int dx = cx - pcx;
                int dz = cz - pcz;
                if ((double) dx * dx + (double) dz * dz > radiusSq) {
                    continue;
                }
                if (!StructurePlacementPure.passesFrequency(rand, seed, cx, cz, config)) {
                    continue;
                }
                if (!biomes.isIn(spec.dim(), cx * 16 + 8, cz * 16 + 8, spec.biomes())) {
                    continue;
                }
                out.add(new Loc(cx * 16, cz * 16, spec.name(), Math.hypot(dx * 16.0, dz * 16.0), spec.dim()));
            }
        }
    }

    /**
     * 下界要塞 + 堡垒遗迹：同一个 structure_set，权重 2:3，落点互斥。
     * 官方先按权重抽一个，抽中的结构群系不合法才移除并重抽，所以这里的顺序必须与权重一致。
     */
    private void searchNetherComplexes(List<Loc> out, long seed, StructureBiomeSampler biomes,
                                       ChunkRand rand, int pcx, int pcz, int radius, int generation) {
        boolean wantFortress = findNetherFortress.get();
        boolean wantBastion = findBastionRemnant.get();
        StructurePlacementPure.Config config = NETHER_COMPLEX_PLACEMENT;
        int spacing = config.spacing();
        int minRx = StructurePlacementPure.minRegion(pcx, radius, spacing);
        int maxRx = StructurePlacementPure.maxRegion(pcx, radius, spacing);
        int minRz = StructurePlacementPure.minRegion(pcz, radius, spacing);
        int maxRz = StructurePlacementPure.maxRegion(pcz, radius, spacing);
        double radiusSq = (double) radius * radius;

        for (int rx = minRx; rx <= maxRx; rx++) {
            for (int rz = minRz; rz <= maxRz; rz++) {
                if (generation != searchGeneration) {
                    return;
                }
                CPos pos = StructurePlacementPure.getInRegion(rand, seed, rx, rz, config);
                int dx = pos.getX() - pcx;
                int dz = pos.getZ() - pcz;
                if ((double) dx * dx + (double) dz * dz > radiusSq) {
                    continue;
                }

                // 官方 setCarverSeed 后 nextInt(2 + 3)：0/1 = 下界要塞，2/3/4 = 堡垒遗迹
                int roll = StructurePlacementPure.carverRoll(rand, seed, pos.getX(), pos.getZ(), 5);
                boolean fortressFirst = roll < 2;

                String biome = biomes.biomeAt(Dim.NETHER, pos.getX() * 16 + 8, pos.getZ() * 16 + 8);
                boolean fortressValid = StructureBiomeTags.NETHER_FORTRESS.contains(biome);
                boolean bastionValid = StructureBiomeTags.BASTION_REMNANT.contains(biome);

                String name = null;
                if (fortressFirst) {
                    if (fortressValid) {
                        if (wantFortress) {
                            name = "下界要塞";
                        }
                    } else if (bastionValid && wantBastion) {
                        name = "堡垒遗迹";
                    }
                } else {
                    if (bastionValid) {
                        if (wantBastion) {
                            name = "堡垒遗迹";
                        }
                    } else if (fortressValid && wantFortress) {
                        name = "下界要塞";
                    }
                }
                if (name != null) {
                    out.add(new Loc(pos.getX() * 16, pos.getZ() * 16, name,
                        Math.hypot(dx * 16.0, dz * 16.0), Dim.NETHER));
                }
            }
        }
    }

    /** 要塞：128 座同心环，每座在原版 ±112 格内用 locateBiome 修到最近的合法群系。 */
    private void searchStrongholds(List<Loc> out, long seed, StructureBiomeSampler biomes,
                                   int pcx, int pcz, int radius, int generation) {
        List<StrongholdRingPure.Ring> rings =
            StrongholdRingPure.rings(seed, 128, 32, 3);
        double radiusSq = (double) radius * radius;

        for (StrongholdRingPure.Ring ring : rings) {
            if (generation != searchGeneration) {
                return;
            }
            // locateBiome 最多把位置挪 7 区块（112 格），名义位置远到半径外就不用再查群系了
            if (Math.hypot(ring.chunkX() - pcx, ring.chunkZ() - pcz) > radius + 8) {
                continue;
            }
            int centerX = ring.chunkX() * 16 + 8;
            int centerZ = ring.chunkZ() * 16 + 8;
            BlockPos located = null;
            try {
                Random random = Random.create(ring.biomeSeed());
                located = biomes.locateBiome(Dim.OVERWORLD, centerX, 0, centerZ, 112,
                    StructureBiomeSampler.inTag(StructureBiomeTags.STRONGHOLD_BIASED), random);
            } catch (Throwable ignored) {
                // 群系定位失败就退回名义位置
            }
            int chunkX = located != null ? located.getX() >> 4 : ring.chunkX();
            int chunkZ = located != null ? located.getZ() >> 4 : ring.chunkZ();
            int dx = chunkX - pcx;
            int dz = chunkZ - pcz;
            if ((double) dx * dx + (double) dz * dz > radiusSq) {
                continue;
            }
            out.add(new Loc(chunkX * 16, chunkZ * 16, "要塞",
                Math.hypot(dx * 16.0, dz * 16.0), Dim.OVERWORLD));
        }
    }

    private void showResults(List<Loc> locations) {
        if (locations.isEmpty()) {
            warning("在指定范围内未找到任何结构。");
            return;
        }
        locations.sort(Comparator.comparingDouble(Loc::distance));

        Dim currentDim = currentDim();
        int cap = maxWaypoints.get();
        if (xaeroSync.get() && cap > 0) {
            if (!XaeroWaypointBridge.isXaeroPresent()) {
                warning(XaeroWaypointBridge.statusText());
            } else {
                XaeroWaypointBridge.Preference pref = waypointChannelSetting.get();
                XaeroWaypointBridge.Channel channel = XaeroWaypointBridge.pick(pref);
                if (channel == XaeroWaypointBridge.Channel.NONE) {
                    warning(XaeroWaypointBridge.statusText() + "，无法写入航点；聊天坐标仍可使用。");
                    if (pref != XaeroWaypointBridge.Preference.AUTO) {
                        warning("当前「路径点写入方式」为「" + pref + "」，可改回「自动」再试。");
                    }
                } else {
                    String scope = currentScope();
                    Map<String, Integer> perType = new HashMap<>();
                    int count = 0;
                    int otherDim = 0;
                    for (Loc l : locations) {
                        if (l.dim() != currentDim) {
                            ++otherDim;
                            continue;
                        }
                        int used = perType.getOrDefault(l.name(), 0);
                        if (used >= cap) {
                            continue;
                        }
                        perType.put(l.name(), used + 1);
                        String group = l.name() + "（FO）";
                        if (XaeroWaypointBridge.addWaypoint(pref,
                            l.x(), 64, l.z(), shortName(l.name()) + (used + 1), group, "GOLD")) {
                            waypointLedger.record(l.x(), l.z(), scope);
                            ++count;
                        }
                    }
                    if (count > 0) {
                        String channelName = channel == XaeroWaypointBridge.Channel.OFFICIAL
                            ? "官方第三方接口（不占用你自己的路径点列表）"
                            : "玩家路径点集（会出现在你自己的路径点列表里）";
                        info("已写入 " + count + " 个结构航点到 Xaero，通道: " + channelName);
                    } else if (otherDim == locations.size()) {
                        warning("结果都不在当前维度，未写入 Xaero 航点；聊天坐标仍可使用。");
                    } else {
                        warning("Xaero 航点写入失败，聊天坐标仍可使用。");
                    }
                    if (otherDim > 0 && otherDim < locations.size()) {
                        info("另有 " + otherDim + " 个结果在其他维度，未写入航点。");
                    }
                }
            }
        }

        int shown = Math.min(locations.size(), 20);
        for (int i = 0; i < shown; i++) {
            Loc l = locations.get(i);
            String dimLabel = switch (l.dim()) {
                case OVERWORLD -> "";
                case NETHER -> "（下界）";
                case END -> "（末地）";
            };
            info(l.name() + dimLabel + "：X=" + l.x() + " Z=" + l.z()
                + (showDistance.get() ? String.format("，距离 %.0f 米", l.distance()) : ""));
        }
        info("搜索完成，共 " + locations.size() + " 个结果；已显示最近 " + shown + " 个。");
    }

    private boolean anyNonEndStructureEnabled() {
        return findVillage.get() || findShipwreck.get() || findBuriedTreasure.get()
            || findOceanRuin.get() || findPillagerOutpost.get() || findDesertPyramid.get()
            || findIgloo.get() || findJunglePyramid.get() || findMansion.get()
            || findMineshaft.get() || findMonument.get() || findRuinedPortal.get()
            || findStronghold.get() || findSwampHut.get() || findNetherFortress.get()
            || findBastionRemnant.get() || findNetherFossil.get();
    }

    private Dim currentDim() {
        if (mc.world == null) {
            return Dim.OVERWORLD;
        }
        if (mc.world.getRegistryKey() == World.NETHER) {
            return Dim.NETHER;
        }
        if (mc.world.getRegistryKey() == World.END) {
            return Dim.END;
        }
        return Dim.OVERWORLD;
    }

    /** 当前作用域：服务器地址（单人则「单人:主世界种子」）+ 维度，避免跨服/跨维度误删航点。 */
    private String currentScope() {
        if (mc.world == null) {
            return null;
        }
        String server = mc.getCurrentServerEntry() != null
            ? mc.getCurrentServerEntry().address
            : "单人:" + (mc.getServer() != null ? mc.getServer().getOverworld().getSeed() : "?");
        return server + "|" + mc.world.getRegistryKey().getValue();
    }

    private void onStartButton() {
        btnStart.set(false);
        startSearch();
    }

    private static String shortName(String name) {
        return switch (name) {
            case "埋藏的宝藏" -> "宝藏";
            case "掠夺者前哨站" -> "前哨";
            case "林地府邸" -> "府邸";
            case "废弃传送门" -> "传送门";
            case "废弃矿井" -> "矿井";
            case "堡垒遗迹" -> "堡垒";
            case "下界化石" -> "化石";
            case "海底废墟" -> "废墟";
            default -> name;
        };
    }

    private Long parseSeed(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            if (mc.getServer() != null) {
                return mc.getServer().getOverworld().getSeed();
            }
            error("没有种子：请填写世界种子。");
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return (long) raw.trim().hashCode();
        }
    }

    private static int clampChunk(long chunk) {
        return (int) Math.max(Integer.MIN_VALUE / 4L, Math.min(Integer.MAX_VALUE / 4L, chunk));
    }

    private record Spec(String name, Dim dim, StructurePlacementPure.Config config,
                        Set<String> biomes, boolean villageExclusion) {
    }

    private record Loc(int x, int z, String name, double distance, Dim dim) {
    }
}
