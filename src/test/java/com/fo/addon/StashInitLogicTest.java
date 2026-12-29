package com.fo.addon;

import com.fo.addon.utils.StashInitLogic;
import com.fo.addon.utils.StashMoveLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 扫描初始化 + 腔室自动加载的纯逻辑（8.7p1）。 */
class StashInitLogicTest {

    // ==================== 标记物品 → 箱子角色 ====================

    @Test
    void 红石块是存储箱() {
        assertEquals(StashInitLogic.MarkRole.STORE, StashInitLogic.roleOfMarker("minecraft:redstone_block"));
    }

    @Test
    void 红石粉是取货箱() {
        assertEquals(StashInitLogic.MarkRole.LOOT, StashInitLogic.roleOfMarker("minecraft:redstone"));
    }

    @Test
    void 珍珠是珍珠箱() {
        assertEquals(StashInitLogic.MarkRole.PEARL, StashInitLogic.roleOfMarker("minecraft:ender_pearl"));
    }

    @Test
    void 别的物品不认() {
        assertEquals(StashInitLogic.MarkRole.NONE, StashInitLogic.roleOfMarker("minecraft:stone"));
        assertEquals(StashInitLogic.MarkRole.NONE, StashInitLogic.roleOfMarker(""));
    }

    // ==================== 腔室往下数几格 ====================

    @Test
    void 有活板门认下方一格() {
        assertEquals(1, StashInitLogic.chamberDownSteps(true));
        assertEquals("检测到活板门，认告示牌下方一格", StashInitLogic.chamberAnnounce(true));
    }

    @Test
    void 没活板门认下方两格() {
        assertEquals(2, StashInitLogic.chamberDownSteps(false));
        assertEquals("未检测到活板门，认告示牌下方两格", StashInitLogic.chamberAnnounce(false));
    }

    // ==================== 珍珠箱分区 ====================

    @Test
    void 两个锚点都没有不分区() {
        assertEquals(StashMoveLogic.Zone.UNKNOWN, StashInitLogic.pearlZone(1, 1, false, false));
    }

    @Test
    void 只有取货锚点归待搬运区() {
        assertEquals(StashMoveLogic.Zone.SOURCE, StashInitLogic.pearlZone(99, 1, true, false));
    }

    @Test
    void 只有存储锚点归存储区() {
        assertEquals(StashMoveLogic.Zone.STORE, StashInitLogic.pearlZone(1, 99, false, true));
    }

    @Test
    void 两个锚点都有离谁近归谁() {
        assertEquals(StashMoveLogic.Zone.SOURCE, StashInitLogic.pearlZone(2, 9, true, true));
        assertEquals(StashMoveLogic.Zone.STORE, StashInitLogic.pearlZone(9, 2, true, true));
        // 一样近归待搬运区（<=）
        assertEquals(StashMoveLogic.Zone.SOURCE, StashInitLogic.pearlZone(5, 5, true, true));
    }

    // ==================== 告示牌含本号名字 ====================

    @Test
    void 牌面含名字忽略大小写() {
        assertTrue(StashInitLogic.signContainsName("搬运端 JialeBot6666 专用", "jialebot6666"));
        assertTrue(StashInitLogic.signContainsName("jialebot6666", "JIALEBOT6666"));
    }

    @Test
    void 牌面有别的字也行只要含名字() {
        assertTrue(StashInitLogic.signContainsName("珍珠腔室\njialebot6666\n请勿动", "jialebot6666"));
    }

    @Test
    void 不含名字或名字为空不认() {
        assertFalse(StashInitLogic.signContainsName("别人的腔室", "jialebot6666"));
        assertFalse(StashInitLogic.signContainsName("jialebot6666", ""));
        assertFalse(StashInitLogic.signContainsName(null, "jialebot6666"));
        assertFalse(StashInitLogic.signContainsName("jialebot6666", null));
    }
}