package com.fo.addon.utils;

import java.util.Set;

/**
 * 26.1（MC 1.21.11）原版 {@code data/minecraft/tags/worldgen/biome/has_structure/*} 的展开结果。
 *
 * <p>为什么内置而不是运行时读标签：{@code BuiltinRegistries.createWrapperLookup()} 只注册对象，
 * 不加载数据包标签，{@code RegistryEntry#isIn(TagKey)} 在这里永远为 false。
 * 名单由客户端 1.21.11 jar 里的标签 JSON 递归展开得到，测试
 * {@code StructureBiomeTagsTest} 会校验关键结构的数量和代表性群系。
 *
 * <p>凡是同一个 structure_set 里有多个变体（村庄、沉船、海底废墟、废弃矿井、废弃传送门），
 * 这里给的是并集 —— 因为对“这个区块有没有结构”而言，变体只影响名字，不影响存在性。
 */
public final class StructureBiomeTags {

    /** village_plains + village_desert + village_savanna + village_snowy + village_taiga */
    public static final Set<String> VILLAGE = Set.of(
        "desert", "meadow", "plains", "savanna", "snowy_plains", "taiga"
    );

    /** shipwreck + shipwreck_beached */
    public static final Set<String> SHIPWRECK = Set.of(
        "beach", "cold_ocean", "deep_cold_ocean", "deep_frozen_ocean", "deep_lukewarm_ocean",
        "deep_ocean", "frozen_ocean", "lukewarm_ocean", "ocean", "snowy_beach", "warm_ocean"
    );

    public static final Set<String> BURIED_TREASURE = Set.of(
        "beach", "snowy_beach"
    );

    /** ocean_ruin_cold + ocean_ruin_warm */
    public static final Set<String> OCEAN_RUIN = Set.of(
        "cold_ocean", "deep_cold_ocean", "deep_frozen_ocean", "deep_lukewarm_ocean", "deep_ocean",
        "frozen_ocean", "lukewarm_ocean", "ocean", "warm_ocean"
    );

    public static final Set<String> PILLAGER_OUTPOST = Set.of(
        "cherry_grove", "desert", "frozen_peaks", "grove", "jagged_peaks", "meadow", "plains",
        "savanna", "snowy_plains", "snowy_slopes", "stony_peaks", "taiga"
    );

    public static final Set<String> DESERT_PYRAMID = Set.of(
        "desert"
    );

    public static final Set<String> IGLOO = Set.of(
        "snowy_plains", "snowy_slopes", "snowy_taiga"
    );

    public static final Set<String> JUNGLE_TEMPLE = Set.of(
        "bamboo_jungle", "jungle"
    );

    public static final Set<String> WOODLAND_MANSION = Set.of(
        "dark_forest", "pale_garden"
    );

    /** mineshaft + mineshaft_mesa */
    public static final Set<String> MINESHAFT = Set.of(
        "badlands", "bamboo_jungle", "beach", "birch_forest", "cherry_grove", "cold_ocean",
        "dark_forest", "deep_cold_ocean", "deep_frozen_ocean", "deep_lukewarm_ocean", "deep_ocean",
        "desert", "dripstone_caves", "eroded_badlands", "flower_forest", "forest", "frozen_ocean",
        "frozen_peaks", "frozen_river", "grove", "ice_spikes", "jagged_peaks", "jungle",
        "lukewarm_ocean", "lush_caves", "mangrove_swamp", "meadow", "mushroom_fields", "ocean",
        "old_growth_birch_forest", "old_growth_pine_taiga", "old_growth_spruce_taiga",
        "pale_garden", "plains", "river", "savanna", "savanna_plateau", "snowy_beach",
        "snowy_plains", "snowy_slopes", "snowy_taiga", "sparse_jungle", "stony_peaks",
        "stony_shore", "sunflower_plains", "swamp", "taiga", "warm_ocean", "windswept_forest",
        "windswept_gravelly_hills", "windswept_hills", "windswept_savanna", "wooded_badlands"
    );

    public static final Set<String> OCEAN_MONUMENT = Set.of(
        "deep_cold_ocean", "deep_frozen_ocean", "deep_lukewarm_ocean", "deep_ocean"
    );

    /** ruined_portal_standard/desert/jungle/swamp/mountain/ocean 的并集 */
    public static final Set<String> RUINED_PORTAL = Set.of(
        "badlands", "bamboo_jungle", "beach", "birch_forest", "cherry_grove", "cold_ocean",
        "dark_forest", "deep_cold_ocean", "deep_frozen_ocean", "deep_lukewarm_ocean", "deep_ocean",
        "desert", "dripstone_caves", "eroded_badlands", "flower_forest", "forest", "frozen_ocean",
        "frozen_peaks", "frozen_river", "grove", "ice_spikes", "jagged_peaks", "jungle",
        "lukewarm_ocean", "lush_caves", "mangrove_swamp", "meadow", "mushroom_fields", "ocean",
        "old_growth_birch_forest", "old_growth_pine_taiga", "old_growth_spruce_taiga",
        "pale_garden", "plains", "river", "savanna", "savanna_plateau", "snowy_beach",
        "snowy_plains", "snowy_slopes", "snowy_taiga", "sparse_jungle", "stony_peaks",
        "stony_shore", "sunflower_plains", "swamp", "taiga", "warm_ocean", "windswept_forest",
        "windswept_gravelly_hills", "windswept_hills", "windswept_savanna", "wooded_badlands"
    );

    /** stronghold_biased_to */
    public static final Set<String> STRONGHOLD_BIASED = Set.of(
        "badlands", "bamboo_jungle", "birch_forest", "cherry_grove", "dark_forest", "desert",
        "dripstone_caves", "eroded_badlands", "flower_forest", "forest", "frozen_peaks", "grove",
        "ice_spikes", "jagged_peaks", "jungle", "lush_caves", "meadow", "mushroom_fields",
        "old_growth_birch_forest", "old_growth_pine_taiga", "old_growth_spruce_taiga",
        "pale_garden", "plains", "savanna", "savanna_plateau", "snowy_plains", "snowy_slopes",
        "snowy_taiga", "sparse_jungle", "stony_peaks", "sunflower_plains", "taiga",
        "windswept_forest", "windswept_gravelly_hills", "windswept_hills", "windswept_savanna",
        "wooded_badlands"
    );

    public static final Set<String> SWAMP_HUT = Set.of(
        "swamp"
    );

    public static final Set<String> NETHER_FORTRESS = Set.of(
        "basalt_deltas", "crimson_forest", "nether_wastes", "soul_sand_valley", "warped_forest"
    );

    public static final Set<String> BASTION_REMNANT = Set.of(
        "crimson_forest", "nether_wastes", "soul_sand_valley", "warped_forest"
    );

    public static final Set<String> NETHER_FOSSIL = Set.of(
        "soul_sand_valley"
    );

    public static final Set<String> END_CITY = Set.of(
        "end_highlands", "end_midlands"
    );

    private StructureBiomeTags() {
    }
}
