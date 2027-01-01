package com.fo.addon;

import com.fo.addon.vault.VaultCorridorPanelLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 盾构机独立面板的纯文案/进度计算。 */
public class VaultCorridorPanelLogicTest {
    @Test
    void stageLabelsAreChinese() {
        assertEquals("等待开始", VaultCorridorPanelLogic.stageLabel("READY"));
        assertEquals("已暂停", VaultCorridorPanelLogic.stageLabel("PAUSED"));
        assertEquals("全部完成", VaultCorridorPanelLogic.stageLabel("DONE"));
        assertEquals("未开始", VaultCorridorPanelLogic.stageLabel(null));
    }

    @Test
    void sizeTextShowsWidthAndHeight() {
        assertEquals("3 宽 × 2 高", VaultCorridorPanelLogic.sizeText(3, 2));
        assertEquals("2 宽 × 3 高", VaultCorridorPanelLogic.sizeText(2, 3));
    }

    @Test
    void progressIsClamped() {
        assertEquals(0.0, VaultCorridorPanelLogic.progress(0, 0));
        assertEquals(0.5, VaultCorridorPanelLogic.progress(10, 5));
        assertEquals(1.0, VaultCorridorPanelLogic.progress(10, 12));
        assertEquals(0.0, VaultCorridorPanelLogic.progress(10, -3));
    }

    @Test
    void progressTextShowsSegmentAndFace() {
        assertEquals("第 2/5 段 · 第 3/40 面", VaultCorridorPanelLogic.progressText(1, 5, 2, 40));
        assertEquals("尚未生成图纸", VaultCorridorPanelLogic.progressText(0, 0, 0, 0));
    }
}
