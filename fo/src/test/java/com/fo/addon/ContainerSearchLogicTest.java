package com.fo.addon;

import com.fo.addon.utils.ContainerSearchLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContainerSearchLogicTest {

    @Test
    void defaultsMatchSpec() {
        assertEquals(64, ContainerSearchLogic.DEFAULT_RADIUS);
        assertEquals(10, ContainerSearchLogic.RESCAN_INTERVAL_TICKS);
    }

    @Test
    void isActiveRequiresHighlightingAndNonBlankQuery() {
        assertTrue(ContainerSearchLogic.isActive(true, "末影箱"));
        assertTrue(ContainerSearchLogic.isActive(true, "@minecraft"));
        assertFalse(ContainerSearchLogic.isActive(false, "末影箱"));
        assertFalse(ContainerSearchLogic.isActive(true, ""));
        assertFalse(ContainerSearchLogic.isActive(true, "   "));
        assertFalse(ContainerSearchLogic.isActive(true, null));
        assertFalse(ContainerSearchLogic.isActive(false, null));
    }

    @Test
    void needsRescanOnActivationQueryChangeOrInterval() {
        // 刚激活必须扫
        assertTrue(ContainerSearchLogic.needsRescan(false, "", "箱", 100, 0, 10));
        // 同一搜索词、未到间隔：不扫
        assertFalse(ContainerSearchLogic.needsRescan(true, "箱", "箱", 105, 100, 10));
        // 同一搜索词、刚好到间隔：扫
        assertTrue(ContainerSearchLogic.needsRescan(true, "箱", "箱", 110, 100, 10));
        // 搜索词变了：立刻扫
        assertTrue(ContainerSearchLogic.needsRescan(true, "箱", "桶", 101, 100, 10));
        // null 查询词当作空串比较
        assertFalse(ContainerSearchLogic.needsRescan(true, null, null, 101, 100, 10));
        assertTrue(ContainerSearchLogic.needsRescan(true, null, "x", 101, 100, 10));
        // 间隔下限 1，避免 0/负数导致每 tick 狂扫
        assertTrue(ContainerSearchLogic.needsRescan(true, "箱", "箱", 101, 100, 0));
        assertFalse(ContainerSearchLogic.needsRescan(true, "箱", "箱", 100, 100, 0));
    }

    @Test
    void otherChestOffsetMatchesVanillaLeftRight() {
        // 朝北：左半东侧(+X)，右半西侧(-X)
        assertArrayEquals(new int[]{1, 0, 0}, ContainerSearchLogic.otherChestOffset(ContainerSearchLogic.FACING_NORTH, ContainerSearchLogic.CHEST_LEFT));
        assertArrayEquals(new int[]{-1, 0, 0}, ContainerSearchLogic.otherChestOffset(ContainerSearchLogic.FACING_NORTH, ContainerSearchLogic.CHEST_RIGHT));
        // 朝南：左半西侧(-X)，右半东侧(+X)
        assertArrayEquals(new int[]{-1, 0, 0}, ContainerSearchLogic.otherChestOffset(ContainerSearchLogic.FACING_SOUTH, ContainerSearchLogic.CHEST_LEFT));
        assertArrayEquals(new int[]{1, 0, 0}, ContainerSearchLogic.otherChestOffset(ContainerSearchLogic.FACING_SOUTH, ContainerSearchLogic.CHEST_RIGHT));
        // 朝西：左半北侧(-Z)，右半南侧(+Z)
        assertArrayEquals(new int[]{0, 0, -1}, ContainerSearchLogic.otherChestOffset(ContainerSearchLogic.FACING_WEST, ContainerSearchLogic.CHEST_LEFT));
        assertArrayEquals(new int[]{0, 0, 1}, ContainerSearchLogic.otherChestOffset(ContainerSearchLogic.FACING_WEST, ContainerSearchLogic.CHEST_RIGHT));
        // 朝东：左半南侧(+Z)，右半北侧(-Z)
        assertArrayEquals(new int[]{0, 0, 1}, ContainerSearchLogic.otherChestOffset(ContainerSearchLogic.FACING_EAST, ContainerSearchLogic.CHEST_LEFT));
        assertArrayEquals(new int[]{0, 0, -1}, ContainerSearchLogic.otherChestOffset(ContainerSearchLogic.FACING_EAST, ContainerSearchLogic.CHEST_RIGHT));
        // 非法朝向
        assertNull(ContainerSearchLogic.otherChestOffset(-1, ContainerSearchLogic.CHEST_LEFT));
        assertNull(ContainerSearchLogic.otherChestOffset(99, ContainerSearchLogic.CHEST_RIGHT));
    }
}