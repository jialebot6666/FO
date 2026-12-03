package com.fo.addon;

import com.fo.addon.utils.StructurePlacementPure;
import com.fo.addon.utils.StructurePlacementPure.Config;
import com.fo.addon.utils.StructurePlacementPure.FrequencyMethod;
import com.seedfinding.mccore.rand.ChunkRand;
import com.seedfinding.mccore.util.pos.CPos;
import com.seedfinding.mccore.version.MCVersion;
import com.seedfinding.mcfeature.structure.BuriedTreasure;
import com.seedfinding.mcfeature.structure.Mineshaft;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 26.1 结构放置：村庄 / 宝藏 / 矿井 / 前哨站 / 下界复合结构 / 频率归约。 */
class StructurePlacementPureTest {

    private static final long SEED = -7346913998703726680L;
    private static final Config VILLAGE =
        new StructurePlacementPure.Config(34, 8, 10387312, false);

    @Test
    void 村庄区域零与官方一致() {
        CPos pos = StructurePlacementPure.getInRegion(SEED, 0, 0, VILLAGE);
        assertEquals(18, pos.getX());
        assertEquals(10, pos.getZ());
    }

    @Test
    void 村庄负区域与官方一致() {
        CPos pos = StructurePlacementPure.getInRegion(SEED, -2, -2, VILLAGE);
        assertEquals(-64, pos.getX());
        assertEquals(-46, pos.getZ());
    }

    @Test
    void 结果落在区域内() {
        for (int rx = -3; rx <= 3; rx++) {
            for (int rz = -3; rz <= 3; rz++) {
                CPos pos = StructurePlacementPure.getInRegion(SEED, rx, rz, VILLAGE);
                assertTrue(pos.getX() >= rx * 34 && pos.getX() < rx * 34 + 26);
                assertTrue(pos.getZ() >= rz * 34 && pos.getZ() < rz * 34 + 26);
            }
        }
    }

    @Test
    void 三角分布仍在区间内() {
        Config endCity = new StructurePlacementPure.Config(20, 11, 10387313, true);
        for (int rx = -2; rx <= 2; rx++) {
            for (int rz = -2; rz <= 2; rz++) {
                CPos pos = StructurePlacementPure.getInRegion(SEED, rx, rz, endCity);
                assertTrue(pos.getX() >= rx * 20 && pos.getX() < rx * 20 + 9);
                assertTrue(pos.getZ() >= rz * 20 && pos.getZ() < rz * 20 + 9);
            }
        }
    }

    /** 埋藏的宝藏：与 seedfinding（官方 legacy_type_2 实现）逐区块对拍，必须 0 差异。 */
    @Test
    void 埋藏宝藏与官方实现完全一致() {
        BuriedTreasure treasure = new BuriedTreasure(MCVersion.v1_21);
        Config config = new Config(1, 0, 0, false, 0.01F, FrequencyMethod.LEGACY_TYPE_2);
        ChunkRand reuse = new ChunkRand();
        int mismatches = 0;
        int hits = 0;

        for (int x = -80; x <= 80; x++) {
            for (int z = -80; z <= 80; z++) {
                boolean expected = treasure.getInRegion(SEED, x, z, new ChunkRand()) != null;
                boolean actual = StructurePlacementPure.passesFrequency(reuse, SEED, x, z, config);
                if (expected) {
                    ++hits;
                }
                if (expected != actual) {
                    ++mismatches;
                }
            }
        }
        assertEquals(0, mismatches, "与 seedfinding 不一致的区块数");
        assertTrue(hits > 100, "样本里应有足够多的宝藏，否则测试没有意义: " + hits);
    }

    /** 废弃矿井：与 seedfinding（官方 legacy_type_3 实现）逐区块对拍，必须 0 差异。 */
    @Test
    void 废弃矿井与官方实现完全一致() {
        Mineshaft mineshaft = new Mineshaft(MCVersion.v1_21);
        Config config = new Config(1, 0, 0, false, 0.004F, FrequencyMethod.LEGACY_TYPE_3);
        ChunkRand reuse = new ChunkRand();
        int mismatches = 0;
        int hits = 0;

        for (int x = -120; x <= 120; x++) {
            for (int z = -120; z <= 120; z++) {
                var data = mineshaft.at(x, z);
                boolean expected = mineshaft.canStart(data, SEED, new ChunkRand());
                boolean actual = StructurePlacementPure.passesFrequency(reuse, SEED, x, z, config);
                if (expected) {
                    ++hits;
                }
                if (expected != actual) {
                    ++mismatches;
                }
            }
        }
        assertEquals(0, mismatches, "与 seedfinding 不一致的区块数");
        assertTrue(hits > 50, "样本里应有足够多的矿井，否则测试没有意义: " + hits);
    }

    @Test
    void 前哨站二十概率只放行约两成() {
        Config config = new Config(32, 8, 165745296, false, 0.2F, FrequencyMethod.LEGACY_TYPE_1);
        ChunkRand rand = new ChunkRand();
        int passed = 0;
        int total = 400 * 400;
        for (int x = -200; x < 200; x++) {
            for (int z = -200; z < 200; z++) {
                if (StructurePlacementPure.passesFrequency(rand, SEED, x, z, config)) {
                    ++passed;
                }
            }
        }
        double ratio = (double) passed / total;
        assertTrue(ratio > 0.17 && ratio < 0.23, "legacy_type_1 通过率异常: " + ratio);
    }

    @Test
    void 默认频率归约只放行约一半() {
        Config config = new Config(32, 8, 12345, false, 0.5F, FrequencyMethod.DEFAULT);
        ChunkRand rand = new ChunkRand();
        int passed = 0;
        int total = 20000;
        for (int x = 0; x < 200; x++) {
            for (int z = 0; z < 100; z++) {
                if (StructurePlacementPure.passesFrequency(rand, SEED, x, z, config)) {
                    ++passed;
                }
            }
        }
        double ratio = (double) passed / total;
        assertTrue(ratio > 0.45 && ratio < 0.55, "DEFAULT 通过率异常: " + ratio);
    }

    /** 前哨站排除区：被排除的点必须真的在 10 区块内存在村庄起始区块。 */
    @Test
    void 前哨站排除区与村庄一致() {
        Config outpost = new Config(32, 8, 165745296, false, 0.2F, FrequencyMethod.LEGACY_TYPE_1);
        Config village = VILLAGE;
        ChunkRand rand = new ChunkRand();
        int plain = 0;
        int kept = 0;

        for (int rx = -8; rx <= 8; rx++) {
            for (int rz = -8; rz <= 8; rz++) {
                CPos pos = StructurePlacementPure.getInRegion(SEED, rx, rz, outpost);
                if (!StructurePlacementPure.passesFrequency(rand, SEED, pos.getX(), pos.getZ(), outpost)) {
                    continue;
                }
                ++plain;
                if (StructurePlacementPure.hasStartWithin(SEED, pos.getX(), pos.getZ(), 10, village)) {
                    continue;
                }
                ++kept;
            }
        }
        assertTrue(plain > 20, "样本太少: " + plain);
        assertTrue(kept < plain, "排除区没有生效");
        assertTrue(kept > 0 && kept < plain, "排除区过度生效: " + kept + "/" + plain);
    }

    /** 下界复合结构：权重 2:3，且一个起始区块只归属一种结构。 */
    @Test
    void 下界要塞与堡垒权重为二比三() {
        Config nether = new Config(27, 4, 30084232, false);
        int fortress = 0;
        int bastion = 0;
        for (int rx = -40; rx <= 40; rx++) {
            for (int rz = -40; rz <= 40; rz++) {
                CPos pos = StructurePlacementPure.getInRegion(SEED, rx, rz, nether);
                int roll = StructurePlacementPure.carverRoll(SEED, pos.getX(), pos.getZ(), 5);
                if (roll < 2) {
                    ++fortress;
                } else {
                    ++bastion;
                }
            }
        }
        double ratio = (double) fortress / bastion;
        assertTrue(fortress > 1000 && bastion > 1000, "样本太少");
        assertTrue(ratio > 0.6 && ratio < 0.74, "权重比例异常: " + ratio);
    }

    @Test
    void 间隔为零时不会死循环() {
        Config cfg = new Config(1, 0, 0, false);
        CPos pos = StructurePlacementPure.getInRegion(SEED, 5, 7, cfg);
        assertEquals(5, pos.getX());
        assertEquals(7, pos.getZ());
    }
}
