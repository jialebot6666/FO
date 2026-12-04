package com.fo.addon;

import com.fo.addon.utils.PickaxeBoxLogic;
import com.fo.addon.utils.PickaxeBoxLogic.BoxCandidate;
import com.fo.addon.utils.PickaxeBoxLogic.PickCandidate;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PickaxeBoxLogicTest {

    @Test
    void 选时运镐数量最多的盒() {
        int best = PickaxeBoxLogic.selectBestBox(List.of(
            new BoxCandidate(10, 1, 1500),
            new BoxCandidate(20, 3, 900),
            new BoxCandidate(30, 2, 2000)
        ));
        assertEquals(20, best);
    }

    @Test
    void 数量相同比总剩余耐久() {
        int best = PickaxeBoxLogic.selectBestBox(List.of(
            new BoxCandidate(10, 2, 1000),
            new BoxCandidate(20, 2, 1200),
            new BoxCandidate(30, 2, 800)
        ));
        assertEquals(20, best);
    }

    @Test
    void 数量和耐久都相同取槽位靠前() {
        int best = PickaxeBoxLogic.selectBestBox(List.of(
            new BoxCandidate(30, 2, 1000),
            new BoxCandidate(10, 2, 1000),
            new BoxCandidate(20, 2, 1000)
        ));
        assertEquals(10, best);
    }

    @Test
    void 没有镐盒返回负一() {
        assertEquals(-1, PickaxeBoxLogic.selectBestBox(List.of()));
        assertEquals(-1, PickaxeBoxLogic.selectBestBox(List.of(
            new BoxCandidate(10, 0, 0)
        )));
    }

    @Test
    void 盒内选剩余耐久最高的镐() {
        int best = PickaxeBoxLogic.selectBestPickSlot(List.of(
            new PickCandidate(0, 1000, 990),
            new PickCandidate(5, 2500, 2000),
            new PickCandidate(9, 1000, 900)
        ));
        assertEquals(5, best);
    }

    @Test
    void 盒内耐久相同取槽位靠前() {
        int best = PickaxeBoxLogic.selectBestPickSlot(List.of(
            new PickCandidate(8, 1000, 500),
            new PickCandidate(2, 1000, 500)
        ));
        assertEquals(2, best);
    }

    @Test
    void 每把都低于四才修复() {
        assertTrue(PickaxeBoxLogic.shouldRepair(List.of(
            new PickCandidate(0, 1000, 970),
            new PickCandidate(1, 2500, 2450)
        )));
        assertFalse(PickaxeBoxLogic.shouldRepair(List.of(
            new PickCandidate(0, 1000, 970),
            new PickCandidate(1, 1000, 950)
        )));
        assertFalse(PickaxeBoxLogic.shouldRepair(List.of()));
    }

    @Test
    void 还有未修满的镐() {
        assertTrue(PickaxeBoxLogic.hasDamagedPick(List.of(
            new PickCandidate(0, 1000, 0),
            new PickCandidate(1, 1000, 1)
        )));
        assertFalse(PickaxeBoxLogic.hasDamagedPick(List.of(
            new PickCandidate(0, 1000, 0)
        )));
    }

    @Test
    void 满盒轮换时选剩余耐久最低的待修镐() {
        int slot = PickaxeBoxLogic.selectRepairSlot(List.of(
            new PickCandidate(0, 1000, 0),    // 已修满，跳过
            new PickCandidate(3, 2500, 2450),
            new PickCandidate(7, 1000, 970)
        ));
        assertEquals(7, slot);
        assertEquals(-1, PickaxeBoxLogic.selectRepairSlot(List.of(
            new PickCandidate(0, 1000, 0)
        )));
    }
}
