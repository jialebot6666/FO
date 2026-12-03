package com.fo.addon;

import com.fo.addon.utils.MiningStats;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 自动挖矿统计纯逻辑单测：价值折算、正负采样、存盒/丢钻、效率与格式化。 */
public class MiningStatsTest {

    @Test
    void diamondValueCountsBlockAsNine() {
        assertEquals(23, MiningStats.diamondValue(5, 2));
        assertEquals(0, MiningStats.diamondValue(0, 0));
    }

    @Test
    void sampleAddsPositiveAndIgnoresNegative() {
        MiningStats s = new MiningStats();
        s.reset(false, 0, 0);
        s.sample(10);
        assertEquals(10, s.mined());
        s.sample(4); // 存盒/掉钻造成的下降不算倒退
        assertEquals(10, s.mined());
        s.sample(7);
        assertEquals(13, s.mined());
    }

    @Test
    void storageResetsBaseline() {
        MiningStats s = new MiningStats();
        s.reset(false, 0, 0);
        s.sample(20);
        s.noteStorage(2);
        s.sample(3);
        assertEquals(21, s.mined());
    }

    @Test
    void droppedDiamondsDoNotDoubleCountWhenPickedBack() {
        MiningStats s = new MiningStats();
        s.reset(false, 0, 0);
        s.sample(20);
        s.noteDrop(6);   // 丢 6 颗，背包价值降到 14
        s.sample(17);    // 捡回 3 颗：先还待回收额度
        assertEquals(20, s.mined());
        s.sample(20);    // 再捡回 3 颗：仍还额度
        assertEquals(20, s.mined());
        s.sample(22);    // 新挖 2 颗才计数
        assertEquals(22, s.mined());
    }

    @Test
    void blocksAndBoxesCounted() {
        MiningStats s = new MiningStats();
        s.reset(false, 0, 0);
        s.addBlock();
        s.addBlock();
        s.addBox();
        assertEquals(2, s.blocks());
        assertEquals(1, s.boxes());
    }

    @Test
    void efficiencyAndDuration() {
        MiningStats s = new MiningStats();
        s.reset(false, 0, 0);
        s.sample(72000); // 1 小时挖 72000 价值
        assertEquals(72000.0, s.efficiency(72000), 0.001);
        assertEquals("1小时0分", MiningStats.formatDuration(72000));
        assertEquals("1分5秒", MiningStats.formatDuration(1300));
        assertEquals("30秒", MiningStats.formatDuration(600));
    }

    @Test
    void hudAndChatContainModeSpecificText() {
        MiningStats s = new MiningStats();
        s.reset(false, 0, 0);
        s.sample(128);
        s.addBlock();
        s.addBox();
        List<String> hud = s.hudLines(72000, "时运镐 1203/1561");
        assertTrue(hud.get(1).contains("钻石 128 颗"));
        assertTrue(hud.get(1).contains("合成 1 块"));
        assertTrue(hud.get(3).contains("存盒 1 次"));
        assertTrue(s.chatLine(72000, "时运镐 1203/1561").contains("效率 128.0 颗/小时"));

        MiningStats debris = new MiningStats();
        debris.reset(true, 0, 0);
        debris.sample(32);
        assertTrue(debris.hudLines(72000, "时运镐 --").get(1).contains("远古残骸 32 个"));
    }
}
