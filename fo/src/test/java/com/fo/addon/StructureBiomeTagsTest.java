package com.fo.addon;

import com.fo.addon.utils.StructureBiomeTags;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 26.1 原版 has_structure 标签展开结果的关键断言。 */
class StructureBiomeTagsTest {

    @Test
    void 村庄是五个变体的并集() {
        assertEquals(Set.of("desert", "meadow", "plains", "savanna", "snowy_plains", "taiga"),
            StructureBiomeTags.VILLAGE);
    }

    @Test
    void 前哨站包含樱树林与山地() {
        assertEquals(12, StructureBiomeTags.PILLAGER_OUTPOST.size());
        assertTrue(StructureBiomeTags.PILLAGER_OUTPOST.contains("cherry_grove"));
        assertTrue(StructureBiomeTags.PILLAGER_OUTPOST.contains("meadow"));
        assertTrue(StructureBiomeTags.PILLAGER_OUTPOST.contains("snowy_slopes"));
    }

    @Test
    void 下界要塞含玄武岩三角洲而堡垒不含() {
        assertEquals(5, StructureBiomeTags.NETHER_FORTRESS.size());
        assertEquals(4, StructureBiomeTags.BASTION_REMNANT.size());
        assertTrue(StructureBiomeTags.NETHER_FORTRESS.contains("basalt_deltas"));
        assertFalse(StructureBiomeTags.BASTION_REMNANT.contains("basalt_deltas"));
        assertTrue(StructureBiomeTags.BASTION_REMNANT.contains("crimson_forest"));
    }

    @Test
    void 矿井与废弃传送门覆盖五十三种群系() {
        assertEquals(53, StructureBiomeTags.MINESHAFT.size());
        assertEquals(53, StructureBiomeTags.RUINED_PORTAL.size());
        assertTrue(StructureBiomeTags.MINESHAFT.contains("lush_caves"));
        assertTrue(StructureBiomeTags.RUINED_PORTAL.contains("mangrove_swamp"));
    }

    @Test
    void 末地城只认高地与中地() {
        assertEquals(Set.of("end_highlands", "end_midlands"), StructureBiomeTags.END_CITY);
    }

    @Test
    void 名单里没有命名空间前缀且全为小写() {
        for (Set<String> tag : List.of(
            StructureBiomeTags.VILLAGE, StructureBiomeTags.SHIPWRECK,
            StructureBiomeTags.BURIED_TREASURE, StructureBiomeTags.OCEAN_RUIN,
            StructureBiomeTags.PILLAGER_OUTPOST, StructureBiomeTags.DESERT_PYRAMID,
            StructureBiomeTags.IGLOO, StructureBiomeTags.JUNGLE_TEMPLE,
            StructureBiomeTags.WOODLAND_MANSION, StructureBiomeTags.MINESHAFT,
            StructureBiomeTags.OCEAN_MONUMENT, StructureBiomeTags.RUINED_PORTAL,
            StructureBiomeTags.STRONGHOLD_BIASED, StructureBiomeTags.SWAMP_HUT,
            StructureBiomeTags.NETHER_FORTRESS, StructureBiomeTags.BASTION_REMNANT,
            StructureBiomeTags.NETHER_FOSSIL, StructureBiomeTags.END_CITY)) {
            for (String biome : tag) {
                assertTrue(biome.matches("[a-z_]+"), "群系名不规范: " + biome);
            }
        }
    }
}
