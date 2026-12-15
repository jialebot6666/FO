package com.fo.addon.vault;

import com.fo.addon.ancient.core.AncientGeometry;
import com.fo.addon.ancient.core.AncientJigsawSimulator;
import com.fo.addon.ancient.core.AncientGeometry.BoundingBox;
import com.fo.addon.ancient.core.AncientPool;
import com.fo.addon.ancient.core.AncientRandom;
import com.fo.addon.ancient.core.AncientResourceSource;
import com.fo.addon.ancient.core.AncientTemplate;
import com.fo.addon.utils.StructurePlacementPure;
import com.seedfinding.mccore.util.pos.CPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 26.1 试炼之地「起点不详宝库」种子推演（纯逻辑，可单测）。
 *
 * <p>26.1 的 trial_chambers 是 jigsaw 结构：起点池 {@code chamber/end} 里只有
 * {@code corridor/end_1} 和 {@code corridor/end_2} 两个模板，两个模板都带一个
 * {@code reward/ominous_vault} 拼图。也就是说，<b>每座试炼之地的起点走廊里必有一个不详宝库</b>。
 *
 * <p>{@link #predictAt} 只推起点这一件，用于快速验证；{@link #predictAllAt}
 * 用 20 层 jigsaw 模拟把整座试炼之地拼出来，收集所有模板里的不祥宝库，
 * 因此未加载区块里的其他宝库也能算。
 *
 * <p>结构位置用 {@link StructurePlacementPure}（已用 26.1 官方 jar 对拍过 random_spread）。
 */
public final class TrialChamberVaultPredictor {

    public static final int SPACING = 34;
    public static final int SEPARATION = 12;
    public static final int SALT = 94251327;
    public static final int START_MIN_Y = -40;
    public static final int START_MAX_Y = -20;
    public static final String START_POOL = "minecraft:trial_chambers/chamber/end";
    public static final String VAULT_POOL = "minecraft:trial_chambers/reward/ominous_vault";

    /** mod 内置 26.1 试炼之地结构模板根。 */
    public static final String STRUCTURE_PREFIX = "fo/trial/v26/structure/";
    /** mod 内置 26.1 试炼之地拼图池根。 */
    public static final String POOL_PREFIX = "fo/trial/v26/template_pool/";

    private static final StructurePlacementPure.Config PLACEMENT =
        new StructurePlacementPure.Config(SPACING, SEPARATION, SALT, false);

    /** 全量模拟很重；同一个种子/起点区块只算一次。 */
    private record CacheKey(long seed, int chunkX, int chunkZ) {
    }

    private static final Map<CacheKey, List<PredictedVault>> ALL_CACHE = new ConcurrentHashMap<>();

    private TrialChamberVaultPredictor() {
    }

    public record PredictedVault(int x, int y, int z, int startChunkX, int startChunkZ) {
        public long key() {
            return net.minecraft.util.math.BlockPos.asLong(x, y, z);
        }
    }

    public static AncientResourceSource structures() {
        return AncientResourceSource.classpath(
            TrialChamberVaultPredictor.class.getClassLoader(), STRUCTURE_PREFIX);
    }

    public static AncientResourceSource pools() {
        return AncientResourceSource.classpath(
            TrialChamberVaultPredictor.class.getClassLoader(), POOL_PREFIX);
    }

    /** 扫描玩家附近半径内的试炼之地，返回每个起点的预测不详宝库。 */
    public static List<PredictedVault> predict(long seed, int centerX, int centerZ, int radius) {
        return predict(seed, centerX, centerZ, radius, structures(), pools());
    }

    public static List<PredictedVault> predict(long seed, int centerX, int centerZ, int radius,
                                               AncientResourceSource structureSource,
                                               AncientResourceSource poolSource) {
        List<PredictedVault> out = new ArrayList<>();
        int chunkRadius = (int) Math.ceil(radius / 16.0);
        int centerChunkX = centerX >> 4;
        int centerChunkZ = centerZ >> 4;
        int minRegionX = Math.floorDiv(centerChunkX - chunkRadius, SPACING);
        int maxRegionX = Math.floorDiv(centerChunkX + chunkRadius, SPACING);
        int minRegionZ = Math.floorDiv(centerChunkZ - chunkRadius, SPACING);
        int maxRegionZ = Math.floorDiv(centerChunkZ + chunkRadius, SPACING);

        for (int rx = minRegionX; rx <= maxRegionX; rx++) {
            for (int rz = minRegionZ; rz <= maxRegionZ; rz++) {
                CPos start = StructurePlacementPure.getInRegion(seed, rx, rz, PLACEMENT);
                PredictedVault vault = predictAt(seed, start.getX(), start.getZ(),
                    structureSource, poolSource);
                if (vault == null) {
                    continue;
                }
                double dx = vault.x() - centerX;
                double dz = vault.z() - centerZ;
                if (dx * dx + dz * dz > (radius + 8.0) * (radius + 8.0)) {
                    continue;
                }
                out.add(vault);
            }
        }
        return out;
    }

    /**
     * 扫描附近所有试炼之地，返回整座结构里全部不详宝库（不只起点）。
     * 结果按种子 + 起点区块缓存，避免每 5 秒重复跑 20 层模拟。
     */
    public static List<PredictedVault> predictAll(long seed, int centerX, int centerZ, int radius) {
        return predictAll(seed, centerX, centerZ, radius, structures(), pools());
    }

    public static List<PredictedVault> predictAll(long seed, int centerX, int centerZ, int radius,
                                                  AncientResourceSource structureSource,
                                                  AncientResourceSource poolSource) {
        List<PredictedVault> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        int chunkRadius = (int) Math.ceil(radius / 16.0);
        int centerChunkX = centerX >> 4;
        int centerChunkZ = centerZ >> 4;
        int minRegionX = Math.floorDiv(centerChunkX - chunkRadius, SPACING);
        int maxRegionX = Math.floorDiv(centerChunkX + chunkRadius, SPACING);
        int minRegionZ = Math.floorDiv(centerChunkZ - chunkRadius, SPACING);
        int maxRegionZ = Math.floorDiv(centerChunkZ + chunkRadius, SPACING);

        for (int rx = minRegionX; rx <= maxRegionX; rx++) {
            for (int rz = minRegionZ; rz <= maxRegionZ; rz++) {
                CPos start = StructurePlacementPure.getInRegion(seed, rx, rz, PLACEMENT);
                // 起点在扫描半径内，就把整座试炼之地算出的宝库全部收下；
                // 不能再按玩家到宝库的距离过滤，否则同一座结构里较远的宝库会被丢掉。
                if (!startWithinRadius(start.getX(), start.getZ(), centerX, centerZ, radius)) {
                    continue;
                }
                for (PredictedVault vault : predictAllAt(seed, start.getX(), start.getZ(),
                    structureSource, poolSource)) {
                    if (seen.add(vault.key())) out.add(vault);
                }
            }
        }
        return out;
    }

    /**
     * 试炼之地起点区块是否落在以 (centerX, centerZ) 为圆心、radius 为半径的扫描范围内。
     * 口径与区块扫描一致：按区块中心判断，而不是按宝库方块距离判断
     * （后者会把同一座结构里较远的宝库丢掉）。
     */
    public static boolean startWithinRadius(int startChunkX, int startChunkZ,
                                            int centerX, int centerZ, int radius) {
        long dx = ((long) startChunkX << 4) + 8 - centerX;
        long dz = ((long) startChunkZ << 4) + 8 - centerZ;
        return dx * dx + dz * dz <= (long) radius * radius;
    }

    /** 推某一个结构起点区块里的全部不详宝库；模拟失败返回空列表。 */
    public static List<PredictedVault> predictAllAt(long seed, int chunkX, int chunkZ,
                                                    AncientResourceSource structureSource,
                                                    AncientResourceSource poolSource) {
        CacheKey cacheKey = new CacheKey(seed, chunkX, chunkZ);
        List<PredictedVault> cached = ALL_CACHE.get(cacheKey);
        if (cached != null) return cached;

        List<PredictedVault> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        List<AncientJigsawSimulator.Piece> pieces;
        try {
            pieces = AncientJigsawSimulator.simulateTrial(seed, chunkX, chunkZ,
                structureSource, poolSource);
        } catch (RuntimeException e) {
            ALL_CACHE.put(cacheKey, List.of());
            return List.of();
        }
        for (AncientJigsawSimulator.Piece piece : pieces) {
            String location = piece.location();
            if (!location.startsWith("minecraft:trial_chambers/")) continue;
            AncientTemplate template = AncientTemplate.load(location, structureSource);
            if (template == null) continue;
            for (Map<String, Object> block : template.blocks) {
                int stateIdx = block.get("state") instanceof Number n ? n.intValue() : 0;
                if (stateIdx < 0 || stateIdx >= template.palette.size()) continue;
                Map<String, Object> state = template.palette.get(stateIdx);
                if (!"minecraft:vault".equals(state.get("Name"))) continue;
                Map<?, ?> props = state.get("Properties") instanceof Map<?, ?> m ? m : Map.of();
                if (!"true".equals(props.get("ominous"))) continue;
                int[] local = new int[]{0, 0, 0};
                if (block.get("pos") instanceof List<?> pl) {
                    for (int i = 0; i < 3 && i < pl.size(); i++) {
                        local[i] = ((Number) pl.get(i)).intValue();
                    }
                }
                int[] rotated = AncientGeometry.transform(local, piece.rotation);
                int x = piece.position[0] + rotated[0];
                int y = piece.position[1] + rotated[1];
                int z = piece.position[2] + rotated[2];
                long key = net.minecraft.util.math.BlockPos.asLong(x, y, z);
                if (seen.add(key)) {
                    out.add(new PredictedVault(x, y, z, chunkX, chunkZ));
                }
            }
        }
        List<PredictedVault> result = List.copyOf(out);
        ALL_CACHE.put(cacheKey, result);
        return result;
    }

    /** 推某一个结构起点区块（chunkX/chunkZ）里的起点不详宝库；没有返回 null。 */
    public static PredictedVault predictAt(long seed, int chunkX, int chunkZ,
                                           AncientResourceSource structureSource,
                                           AncientResourceSource poolSource) {
        AncientRandom rng = new AncientRandom(0);
        rng.setLargeFeatureSeed(seed, chunkX, chunkZ);

        // JigsawStructure.getStructurePosition：先抽 start_height，再 BlockRotation.random，再抽起点池元素
        int startY = START_MIN_Y + rng.nextInt(START_MAX_Y - START_MIN_Y + 1);
        int rotation = rng.nextInt(4);
        AncientPool startPool = AncientPool.load(START_POOL, poolSource);
        if (startPool.elements.isEmpty()) {
            return null;
        }
        AncientPool.PoolElement startElement =
            startPool.elements.get(rng.nextInt(startPool.elements.size()));
        AncientTemplate startTemplate = AncientTemplate.load(startElement.location, structureSource);
        if (startTemplate == null) {
            return null;
        }

        // 起点件 ground_level_delta = 1，结构位置 y = startY，件坐标 y = startY - 1
        int[] startPos = {chunkX * 16, startY - 1, chunkZ * 16};
        BoundingBox startBb = templateBoundingBox(startPos, rotation, startTemplate.size);

        for (AncientTemplate.JigsawBlock sourceJigsaw : startTemplate.jigsawBlocks) {
            if (!VAULT_POOL.equals(sourceJigsaw.pool())) {
                continue;
            }
            int[] rotated = AncientGeometry.transform(sourceJigsaw.pos(), rotation);
            int[] sourceWorld = {
                startPos[0] + rotated[0], startPos[1] + rotated[1], startPos[2] + rotated[2]
            };
            String sourceOrientation =
                AncientGeometry.rotateOrientation(sourceJigsaw.orientation(), rotation);
            int[] sourceDir = AncientGeometry.DIR_VEC.get(
                AncientGeometry.getFront(sourceOrientation));
            if (sourceDir == null) {
                continue;
            }
            int[] attachPos = {
                sourceWorld[0] + sourceDir[0],
                sourceWorld[1] + sourceDir[1],
                sourceWorld[2] + sourceDir[2]
            };

            AncientPool targetPool = AncientPool.load(VAULT_POOL, poolSource);
            if (targetPool.elements.isEmpty()) {
                continue;
            }
            AncientPool.PoolElement targetElement = targetPool.elements.get(0);
            AncientTemplate targetTemplate = AncientTemplate.load(targetElement.location, structureSource);
            if (targetTemplate == null) {
                continue;
            }
            AncientTemplate.JigsawBlock targetJigsaw = null;
            for (AncientTemplate.JigsawBlock jb : targetTemplate.jigsawBlocks) {
                if (jb.name().equals(sourceJigsaw.target())) {
                    targetJigsaw = jb;
                    break;
                }
            }
            if (targetJigsaw == null) {
                continue;
            }

            for (int targetRotation = 0; targetRotation < 4; targetRotation++) {
                String targetOrientation =
                    AncientGeometry.rotateOrientation(targetJigsaw.orientation(), targetRotation);
                if (!AncientGeometry.canAttach(sourceOrientation, sourceJigsaw.target(),
                    sourceJigsaw.joint(), targetOrientation, targetJigsaw.name())) {
                    continue;
                }

                int[] targetRawPos = {
                    attachPos[0] - targetJigsaw.pos()[0],
                    attachPos[1] - targetJigsaw.pos()[1],
                    attachPos[2] - targetJigsaw.pos()[2]
                };
                BoundingBox rawBb = templateBoundingBox(targetRawPos, targetRotation, targetTemplate.size);
                int sourceJigsawLocalY = sourceWorld[1] - startBb.minY;
                int deltaY = sourceJigsawLocalY - targetJigsaw.pos()[1] + sourceDir[1];
                // 起点件和宝库件都是 rigid：目标包围盒的 minY 对齐 sourceBb.minY + deltaY
                int targetBoxY = startBb.minY + deltaY;
                int yOffset = targetBoxY - rawBb.minY;
                int[] targetPos = {
                    targetRawPos[0], targetRawPos[1] + yOffset, targetRawPos[2]
                };

                int[] vault = findOminousVault(targetTemplate, targetPos, targetRotation);
                if (vault != null) {
                    return new PredictedVault(vault[0], vault[1], vault[2], chunkX, chunkZ);
                }
            }
        }
        return null;
    }

    private static int[] findOminousVault(AncientTemplate template, int[] piecePos, int rotation) {
        for (Map<String, Object> block : template.blocks) {
            int stateIdx = block.get("state") instanceof Number n ? n.intValue() : 0;
            if (stateIdx < 0 || stateIdx >= template.palette.size()) {
                continue;
            }
            Map<String, Object> state = template.palette.get(stateIdx);
            if (!"minecraft:vault".equals(state.get("Name"))) {
                continue;
            }
            Map<?, ?> props = state.get("Properties") instanceof Map<?, ?> m ? m : Map.of();
            if (!"true".equals(props.get("ominous"))) {
                continue;
            }
            int[] local = new int[]{0, 0, 0};
            if (block.get("pos") instanceof List<?> pl) {
                for (int i = 0; i < 3 && i < pl.size(); i++) {
                    local[i] = ((Number) pl.get(i)).intValue();
                }
            }
            int[] rotated = AncientGeometry.transform(local, rotation);
            return new int[]{
                piecePos[0] + rotated[0], piecePos[1] + rotated[1], piecePos[2] + rotated[2]
            };
        }
        return null;
    }

    private static BoundingBox templateBoundingBox(int[] position, int rotation, int[] size) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (int x : new int[]{0, size[0] - 1}) {
            for (int y : new int[]{0, size[1] - 1}) {
                for (int z : new int[]{0, size[2] - 1}) {
                    int[] p = AncientGeometry.transform(new int[]{x, y, z}, rotation);
                    minX = Math.min(minX, p[0]);
                    minY = Math.min(minY, p[1]);
                    minZ = Math.min(minZ, p[2]);
                    maxX = Math.max(maxX, p[0]);
                    maxY = Math.max(maxY, p[1]);
                    maxZ = Math.max(maxZ, p[2]);
                }
            }
        }
        return new BoundingBox(minX, minY, minZ, maxX, maxY, maxZ)
            .moved(position[0], position[1], position[2]);
    }
}
