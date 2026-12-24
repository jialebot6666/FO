package com.fo.addon.utils;

import com.seedfinding.mccore.rand.ChunkRand;
import com.seedfinding.mccore.util.pos.CPos;
import com.seedfinding.mccore.version.MCVersion;

/**
 * 26.1 结构放置的纯 Java 实现。
 *
 * <p>算法来源：Mojang 1.21.11/26.1 服务端反编译源码
 * {@code RandomSpreadStructurePlacement#getStartChunk} 与
 * {@code StructurePlacement#applyFrequencyReduction}，已逐行对拍。
 *
 * <p>为什么不直接用 seedfinding 的 {@code RegionStructure#getInRegion}：
 * 它的版本配置表有误（例如 {@code Village(MCVersion.v1_21)} 的间距是 32，而 26.1 的
 * {@code villages.json} 是 34），并且不会替调用方处理频率归约与多结构权重。
 */
public final class StructurePlacementPure {

    /** 官方 1.21.11 的 {@code ARBITRARY_SALT}，legacy_type_2 固定用它。 */
    public static final int ARBITRARY_SALT = 10387320;

    public enum FrequencyMethod {
        DEFAULT,
        LEGACY_TYPE_1,
        LEGACY_TYPE_2,
        LEGACY_TYPE_3
    }

    /**
     * @param spacing     区域边长（区块）
     * @param separation  区域内的最小间隔（区块）
     * @param salt        盐值
     * @param triangular  true = 三角分布，false = 线性分布
     * @param frequency   生成概率（1.0 = 每个起始区块都生成）
     * @param method      概率归约方式
     */
    public record Config(int spacing, int separation, int salt, boolean triangular,
                         float frequency, FrequencyMethod method) {

        public Config(int spacing, int separation, int salt, boolean triangular) {
            this(spacing, separation, salt, triangular, 1.0F, FrequencyMethod.DEFAULT);
        }

        public boolean hasFrequency() {
            return frequency < 1.0F;
        }
    }

    private StructurePlacementPure() {
    }

    /** 在指定区域里算出结构起始区块（官方 {@code getStartChunk} 的逆向：直接按区域算）。 */
    public static CPos getInRegion(long seed, int regionX, int regionZ, Config config) {
        return getInRegion(new ChunkRand(), seed, regionX, regionZ, config);
    }

    /** 同上，但复用调用方的 {@link ChunkRand}（大范围搜索时避免每个区域都新建对象）。 */
    public static CPos getInRegion(ChunkRand rand, long seed, int regionX, int regionZ, Config config) {
        int spacing = config.spacing();
        int limit = spacing - config.separation();
        if (limit <= 0) {
            return new CPos(regionX * spacing, regionZ * spacing);
        }

        rand.setRegionSeed(seed, regionX, regionZ, config.salt(), MCVersion.v1_21);

        int offsetX;
        int offsetZ;
        if (config.triangular()) {
            offsetX = (rand.nextInt(limit) + rand.nextInt(limit)) / 2;
            offsetZ = (rand.nextInt(limit) + rand.nextInt(limit)) / 2;
        } else {
            offsetX = rand.nextInt(limit);
            offsetZ = rand.nextInt(limit);
        }
        return new CPos(regionX * spacing + offsetX, regionZ * spacing + offsetZ);
    }

    /**
     * 官方 {@code applyFrequencyReduction}：只有通过概率抽签的起始区块才会真正生成结构。
     * 频率为 1.0 时直接通过，不消耗随机数。
     */
    public static boolean passesFrequency(long seed, int chunkX, int chunkZ, Config config) {
        return passesFrequency(new ChunkRand(), seed, chunkX, chunkZ, config);
    }

    /** 同上，但复用调用方的 {@link ChunkRand}（逐区块搜索时避免每个区块都新建对象）。 */
    public static boolean passesFrequency(ChunkRand rand, long seed, int chunkX, int chunkZ, Config config) {
        if (!config.hasFrequency()) {
            return true;
        }
        return switch (config.method()) {
            case DEFAULT -> {
                // setRegionSeed(seed, salt, chunkX, chunkZ)（注意前两个参数是 salt 与区块坐标）
                rand.setRegionSeed(seed, config.salt(), chunkX, chunkZ, MCVersion.v1_21);
                yield rand.nextFloat() < config.frequency();
            }
            case LEGACY_TYPE_1 -> {
                int sx = chunkX >> 4;
                int sz = chunkZ >> 4;
                rand.setSeed((long) (sx ^ sz << 4) ^ seed);
                rand.nextInt();
                yield rand.nextInt((int) (1.0F / config.frequency())) == 0;
            }
            case LEGACY_TYPE_2 -> {
                // 官方固定用 10387320，不是结构自己的 salt
                rand.setRegionSeed(seed, chunkX, chunkZ, ARBITRARY_SALT, MCVersion.v1_21);
                yield rand.nextFloat() < config.frequency();
            }
            case LEGACY_TYPE_3 -> {
                rand.setCarverSeed(seed, chunkX, chunkZ, MCVersion.v1_21);
                yield rand.nextDouble() < config.frequency();
            }
        };
    }

    /**
     * 官方 {@code StructurePlacementCalculator#canGenerate}：以 (centerChunkX, centerChunkZ) 为中心、
     * 边长 2*chunkCount+1 的方形区域内，是否存在该放置的起始区块（只看放置，不看群系）。
     */
    public static boolean hasStartWithin(long seed, int centerChunkX, int centerChunkZ,
                                         int chunkCount, Config config) {
        int spacing = config.spacing();
        int minRx = Math.floorDiv(centerChunkX - chunkCount, spacing);
        int maxRx = Math.floorDiv(centerChunkX + chunkCount, spacing);
        int minRz = Math.floorDiv(centerChunkZ - chunkCount, spacing);
        int maxRz = Math.floorDiv(centerChunkZ + chunkCount, spacing);

        for (int rx = minRx; rx <= maxRx; rx++) {
            for (int rz = minRz; rz <= maxRz; rz++) {
                CPos pos = getInRegion(seed, rx, rz, config);
                if (Math.abs(pos.getX() - centerChunkX) <= chunkCount
                    && Math.abs(pos.getZ() - centerChunkZ) <= chunkCount) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 官方多结构权重的第一步：用区块级 carver 随机数抽一个 [0, bound) 的值。
     * {@code StructureSet} 里结构数大于 1 时，官方就是 {@code setCarverSeed} 后 {@code nextInt(总权重)}。
     */
    public static int carverRoll(long seed, int chunkX, int chunkZ, int bound) {
        return carverRoll(new ChunkRand(), seed, chunkX, chunkZ, bound);
    }

    /** 同上，复用调用方的 {@link ChunkRand}。 */
    public static int carverRoll(ChunkRand rand, long seed, int chunkX, int chunkZ, int bound) {
        rand.setCarverSeed(seed, chunkX, chunkZ, MCVersion.v1_21);
        return rand.nextInt(bound);
    }

    /** 区域索引起点（按 floorDiv，供调用方枚举用）。 */
    public static int minRegion(int chunkCoord, int radiusChunks, int spacing) {
        return Math.floorDiv(chunkCoord - radiusChunks, spacing);
    }

    /** 区域索引终点（按 floorDiv，供调用方枚举用）。 */
    public static int maxRegion(int chunkCoord, int radiusChunks, int spacing) {
        return Math.floorDiv(chunkCoord + radiusChunks, spacing);
    }
}
