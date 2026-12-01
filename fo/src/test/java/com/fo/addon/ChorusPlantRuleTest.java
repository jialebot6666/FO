package com.fo.addon;

import com.fo.addon.utils.ChorusPlantRule;
import com.fo.addon.utils.ChorusPlantRule.Result;
import org.junit.jupiter.api.Test;

import static com.fo.addon.utils.ChorusPlantRule.decide;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** 紫颂花种植判定：空气/水/占用/末地石/距离的优先级。 */
class ChorusPlantRuleTest {

    @Test
    void 空气上是末地石且在手长内就种() {
        assertEquals(Result.PLANT, decide(false, true, false, true, true, true));
    }

    @Test
    void 冷却中优先级最高() {
        assertEquals(Result.LOCKED, decide(true, true, false, true, true, true));
        assertEquals(Result.LOCKED, decide(true, false, true, false, false, false));
    }

    @Test
    void 上方已被方块占用就跳过() {
        assertEquals(Result.ABOVE_OCCUPIED, decide(false, false, false, true, true, true));
    }

    @Test
    void 上方是水且开了水中也种就种() {
        assertEquals(Result.PLANT, decide(false, true, true, true, true, true));
    }

    @Test
    void 上方是水但关了水中也种就跳过() {
        assertEquals(Result.ABOVE_WATER_DISABLED, decide(false, true, true, false, true, true));
    }

    @Test
    void 下方不是末地石就跳过() {
        assertEquals(Result.BELOW_NOT_END_STONE, decide(false, true, false, true, false, true));
    }

    @Test
    void 超出种植范围就跳过() {
        assertEquals(Result.OUT_OF_RANGE, decide(false, true, false, true, true, false));
    }

    @Test
    void 占用优先于下方材料判定() {
        assertEquals(Result.ABOVE_OCCUPIED, decide(false, false, false, true, false, true));
    }
}
