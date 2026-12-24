package com.fo.addon.utils;

import com.mojang.datafixers.util.Pair;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.MultiNoiseBiomeSource;
import net.minecraft.world.biome.source.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.biome.source.TheEndBiomeSource;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.noise.NoiseConfig;

/**
 * 26.1 结构群系判定用的进程内采样器（纯 Java，零原生依赖）。
 *
 * <p>和 {@link MushroomBiomeSampler} 同一套范式：{@link BuiltinRegistries} 建
 * {@link NoiseConfig} + {@link MultiNoiseBiomeSource}，按世界种子采样。
 * 区别是这里同时支持主世界 / 下界 / 末地，并且返回群系的注册名（path），
 * 供 {@link StructureBiomeTags} 做标签判断。
 *
 * <p>y 口径：主世界固定取海平面 63（原版 Structure.Context 取地表高度，海平面附近的群系与地表一致；
 * 只有深暗之域这类洞穴群系会有偏差，而它不在矿井的合法群系列表里，影响可忽略）。
 * 下界 / 末地的群系分布与 y 基本无关，取 64。
 */
public final class StructureBiomeSampler {

    public enum Dim {
        OVERWORLD,
        NETHER,
        END
    }

    private static final int OVERWORLD_Y = 63;
    private static final int NETHER_Y = 64;
    private static final int END_Y = 64;

    private final long seed;
    private final RegistryWrapper.WrapperLookup registries;

    private MultiNoiseBiomeSource overworldSource;
    private MultiNoiseBiomeSource netherSource;
    private TheEndBiomeSource endSource;

    private NoiseConfig overworldNoise;
    private NoiseConfig netherNoise;
    private NoiseConfig endNoise;

    public StructureBiomeSampler(long seed) {
        this.seed = seed;
        this.registries = BuiltinRegistries.createWrapperLookup();
    }

    /** 该方块坐标处的群系注册名（例如 {@code plains}）；取不到时返回空串。 */
    public String biomeAt(Dim dim, int blockX, int blockZ) {
        int quartX = blockX >> 2;
        int quartZ = blockZ >> 2;
        RegistryEntry<Biome> entry = switch (dim) {
            case OVERWORLD -> overworldSource().getBiome(
                quartX, OVERWORLD_Y >> 2, quartZ, overworldNoise().getMultiNoiseSampler());
            case NETHER -> netherSource().getBiome(
                quartX, NETHER_Y >> 2, quartZ, netherNoise().getMultiNoiseSampler());
            case END -> endSource().getBiome(
                quartX, END_Y >> 2, quartZ, endNoise().getMultiNoiseSampler());
        };
        return entry.getKey().map(key -> key.getValue().getPath()).orElse("");
    }

    /** 方块坐标处的群系是否落在给定标签展开名单里。 */
    public boolean isIn(Dim dim, int blockX, int blockZ, Set<String> biomePaths) {
        return biomePaths.contains(biomeAt(dim, blockX, blockZ));
    }

    /**
     * 官方 {@code BiomeSource#locateBiome}：在半径内找最近的、满足断言的群系方块。
     * 要塞同心环用它做 ±112 格的群系修正，返回 null 表示半径内没有目标群系。
     *
     * <p><b>y 必须由调用方给</b>：原版要塞传的是 {@code y=0}，而群系会随 y 变化（深暗之域等），
     * 这里不能像 {@link #biomeAt} 那样用海平面近似。
     */
    public BlockPos locateBiome(Dim dim, int blockX, int blockY, int blockZ, int radius,
                                Predicate<RegistryEntry<Biome>> predicate, Random random) {
        Pair<BlockPos, RegistryEntry<Biome>> result = switch (dim) {
            case OVERWORLD -> overworldSource().locateBiome(
                blockX, blockY, blockZ, radius, predicate, random,
                overworldNoise().getMultiNoiseSampler());
            case NETHER -> netherSource().locateBiome(
                blockX, blockY, blockZ, radius, predicate, random,
                netherNoise().getMultiNoiseSampler());
            case END -> endSource().locateBiome(
                blockX, blockY, blockZ, radius, predicate, random,
                endNoise().getMultiNoiseSampler());
        };
        return result == null ? null : result.getFirst();
    }

    /** 该维度群系名的判定断言（给 locateBiome 用）。 */
    public static Predicate<RegistryEntry<Biome>> inTag(Set<String> biomePaths) {
        return entry -> entry.getKey()
            .map(key -> biomePaths.contains(key.getValue().getPath()))
            .orElse(false);
    }

    private MultiNoiseBiomeSource overworldSource() {
        if (overworldSource == null) {
            overworldSource = MultiNoiseBiomeSource.create(
                registries.getOrThrow(RegistryKeys.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                    .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        }
        return overworldSource;
    }

    private MultiNoiseBiomeSource netherSource() {
        if (netherSource == null) {
            netherSource = MultiNoiseBiomeSource.create(
                registries.getOrThrow(RegistryKeys.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                    .getOrThrow(MultiNoiseBiomeSourceParameterLists.NETHER));
        }
        return netherSource;
    }

    private TheEndBiomeSource endSource() {
        if (endSource == null) {
            endSource = TheEndBiomeSource.createVanilla(
                registries.getOrThrow(RegistryKeys.BIOME));
        }
        return endSource;
    }

    private NoiseConfig overworldNoise() {
        if (overworldNoise == null) {
            overworldNoise = createNoise(ChunkGeneratorSettings.OVERWORLD);
        }
        return overworldNoise;
    }

    private NoiseConfig netherNoise() {
        if (netherNoise == null) {
            netherNoise = createNoise(ChunkGeneratorSettings.NETHER);
        }
        return netherNoise;
    }

    private NoiseConfig endNoise() {
        if (endNoise == null) {
            endNoise = createNoise(ChunkGeneratorSettings.END);
        }
        return endNoise;
    }

    private NoiseConfig createNoise(net.minecraft.registry.RegistryKey<ChunkGeneratorSettings> key) {
        return NoiseConfig.create(
            registries.getOrThrow(RegistryKeys.CHUNK_GENERATOR_SETTINGS).getOrThrow(key).value(),
            registries.getOrThrow(RegistryKeys.NOISE_PARAMETERS),
            seed);
    }
}
