package com.fo.addon;

import com.fo.addon.utils.VaultNeighborClean;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 宝库 26 邻格清理规则：只留宝库本体和容器、禁行块。 */
public class VaultNeighborCleanTest {

    @Test
    void offsetsCover26NeighborsWithoutCenter() {
        List<int[]> offsets = VaultNeighborClean.offsets();
        assertEquals(26, offsets.size());
        Set<String> keys = new HashSet<>();
        for (int[] o : offsets) {
            keys.add(o[0] + "," + o[1] + "," + o[2]);
        }
        assertEquals(26, keys.size(), "不能有重复偏移");
        assertFalse(keys.contains("0,0,0"), "不含宝库本体");
        for (int[] o : offsets) {
            assertEquals(1, Math.max(Math.abs(o[0]), Math.max(Math.abs(o[1]), Math.abs(o[2]))),
                "切比雪夫距离必须是 1");
        }
    }

    @Test
    void candleAndDecorationsAreCleaned() {
        assertTrue(VaultNeighborClean.shouldDig(false, false, false, false), "蜡烛要挖");
    }

    @Test
    void vaultItselfIsNeverDug() {
        assertFalse(VaultNeighborClean.shouldDig(true, false, false, false));
        // 就算是宝库本体又刚好在禁行名单里，也不能挖
        assertFalse(VaultNeighborClean.shouldDig(true, true, false, false));
    }

    @Test
    void containersAndBedrockAreKept() {
        assertFalse(VaultNeighborClean.shouldDig(false, true, false, false), "箱子/刷怪笼/基岩不动");
    }

    @Test
    void airIsSkipped() {
        assertFalse(VaultNeighborClean.shouldDig(false, false, true, false));
    }

    @Test
    void corridorFloorIsKept() {
        assertFalse(VaultNeighborClean.shouldDig(false, false, false, true),
            "走廊自己铺的海晶灯不能当装饰清掉");
    }
}
