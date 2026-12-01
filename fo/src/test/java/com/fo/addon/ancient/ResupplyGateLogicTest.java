package com.fo.addon.ancient;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fo.addon.ancient.core.ResupplyGateLogic;
import org.junit.jupiter.api.Test;

class ResupplyGateLogicTest {

    private static ResupplyGateLogic.Need decide(boolean autoPack, int apples,
                                                 boolean autoBottles, int bottles,
                                                 int fireworks, int totems, boolean totemGaveUp,
                                                 boolean foodOk, boolean repair) {
        return ResupplyGateLogic.decide(autoPack, apples, 64,
            autoBottles, bottles, 32,
            fireworks, 32,
            totems, 5, totemGaveUp,
            foodOk, repair);
    }

    @Test
    void 什么都不缺就直接飞下一个() {
        ResupplyGateLogic.Need need =
            decide(true, 10, true, 64, 64, 8, false, true, false);
        assertFalse(need.shouldLand());
        assertFalse(need.needsStorage());
    }

    @Test
    void 苹果攒够门槛才存盒() {
        assertFalse(decide(true, 63, true, 64, 64, 8, false, true, false).pack());
        assertTrue(decide(true, 64, true, 64, 64, 8, false, true, false).pack());
    }

    @Test
    void 关掉自动存盒就不因为苹果落地() {
        assertFalse(decide(false, 64, true, 64, 64, 8, false, true, false).pack());
    }

    @Test
    void 烟花掉到门槛以下要补() {
        ResupplyGateLogic.Need need =
            decide(true, 0, true, 64, 31, 8, false, true, false);
        assertTrue(need.supply());
        assertTrue(need.shouldLand());
        assertTrue(need.needsStorage());
    }

    @Test
    void 图腾不够要补_但试过补不到就不再为它落地() {
        assertTrue(decide(true, 0, true, 64, 64, 4, false, true, false).supply());
        assertFalse(decide(true, 0, true, 64, 64, 4, true, true, false).supply());
    }

    @Test
    void 食物不够也要补() {
        assertTrue(decide(true, 0, true, 64, 64, 8, false, false, false).supply());
    }

    @Test
    void 只要修装备也得落地_但不散存储会话() {
        ResupplyGateLogic.Need need =
            decide(true, 0, true, 64, 64, 8, false, true, true);
        assertTrue(need.shouldLand());
        assertFalse(need.needsStorage());
        assertTrue(need.repair());
    }
}
