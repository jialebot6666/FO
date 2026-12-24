package com.fo.addon;

import com.fo.addon.utils.StrongholdRingPure;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 26.1 要塞同心环：数量 / 环半径 / 黄金样本 / 去重。 */
class StrongholdRingPureTest {

    private static final long SEED = -7346913998703726680L;

    @Test
    void 固定一百二十八座() {
        List<StrongholdRingPure.Ring> rings = StrongholdRingPure.rings(SEED, 128, 32, 3);
        assertEquals(128, rings.size());
        for (int i = 0; i < rings.size(); i++) {
            assertEquals(i, rings.get(i).index());
        }
    }

    @Test
    void 第一环三座且半径约一百二十八() {
        List<StrongholdRingPure.Ring> rings = StrongholdRingPure.rings(SEED, 128, 32, 3);
        for (int i = 0; i < 3; i++) {
            double distance = Math.hypot(rings.get(i).chunkX(), rings.get(i).chunkZ());
            assertTrue(distance > 80 && distance < 180, "第 " + i + " 座半径异常: " + distance);
        }
    }

    @Test
    void 第二环六座且半径约三百二十() {
        List<StrongholdRingPure.Ring> rings = StrongholdRingPure.rings(SEED, 128, 32, 3);
        for (int i = 3; i <= 8; i++) {
            double distance = Math.hypot(rings.get(i).chunkX(), rings.get(i).chunkZ());
            assertTrue(distance > 260 && distance < 380, "第 " + i + " 座半径异常: " + distance);
        }
    }

    @Test
    void 黄金样本与官方公式一致() {
        List<StrongholdRingPure.Ring> rings = StrongholdRingPure.rings(SEED, 128, 32, 3);
        assertEquals(88, rings.get(0).chunkX());
        assertEquals(69, rings.get(0).chunkZ());
        assertEquals(-155, rings.get(1).chunkX());
        assertEquals(62, rings.get(1).chunkZ());
        assertEquals(23, rings.get(2).chunkX());
        assertEquals(-161, rings.get(2).chunkZ());
        assertEquals(1298, rings.get(127).chunkX());
        assertEquals(692, rings.get(127).chunkZ());
    }

    @Test
    void 同一世界种子结果确定() {
        List<StrongholdRingPure.Ring> a = StrongholdRingPure.rings(SEED, 128, 32, 3);
        List<StrongholdRingPure.Ring> b = StrongholdRingPure.rings(SEED, 128, 32, 3);
        for (int i = 0; i < a.size(); i++) {
            assertEquals(a.get(i).chunkX(), b.get(i).chunkX());
            assertEquals(a.get(i).chunkZ(), b.get(i).chunkZ());
            assertEquals(a.get(i).biomeSeed(), b.get(i).biomeSeed());
        }
    }

    @Test
    void 不同世界种子位置不同() {
        List<StrongholdRingPure.Ring> a = StrongholdRingPure.rings(SEED, 128, 32, 3);
        List<StrongholdRingPure.Ring> b = StrongholdRingPure.rings(SEED + 1, 128, 32, 3);
        assertNotEquals(a.get(0).chunkX() + "," + a.get(0).chunkZ(),
            b.get(0).chunkX() + "," + b.get(0).chunkZ());
    }

    @Test
    void 没有重复位置() {
        List<StrongholdRingPure.Ring> rings = StrongholdRingPure.rings(SEED, 128, 32, 3);
        Set<String> seen = new HashSet<>();
        for (StrongholdRingPure.Ring ring : rings) {
            assertTrue(seen.add(ring.chunkX() + "," + ring.chunkZ()),
                "重复位置: " + ring.chunkX() + "," + ring.chunkZ());
        }
    }
}
