package com.fo.addon;

import com.fo.addon.modules.StashMover;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 自动搬运界面文本守护（前端全中文，枚举走 toString）。 */
class StashMoverUiTextTest {

    private static boolean hasChinese(String s) {
        for (char c : s.toCharArray()) {
            if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) return true;
        }
        return false;
    }

    private static boolean hasAsciiLetter(String s) {
        for (char c : s.toCharArray()) {
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) return true;
        }
        return false;
    }

    @Test
    void 模式名全中文() {
        for (StashMover.Mode m : StashMover.Mode.values()) {
            assertTrue(hasChinese(m.toString()), m + " 缺中文");
            assertFalse(hasAsciiLetter(m.toString()), m + " 含英文: " + m);
        }
    }

    @Test
    void 待搬运方式全中文() {
        for (StashMover.ChestMode m : StashMover.ChestMode.values()) {
            assertTrue(hasChinese(m.toString()), m + " 缺中文");
            assertFalse(hasAsciiLetter(m.toString()), m + " 含英文: " + m);
        }
    }

    @Test
    void 自杀方式全中文() {
        for (StashMover.SuicideMode m : StashMover.SuicideMode.values()) {
            assertTrue(hasChinese(m.toString()), m + " 缺中文");
            assertFalse(hasAsciiLetter(m.toString()), m + " 含英文: " + m);
        }
    }

    @Test
    void 私聊指令显示正确() {
        // 这一项本身就是服务器指令，允许 ASCII
        assertEquals("/m", StashMover.ChatCommand.SLASH_M.toString());
        assertEquals("/tell", StashMover.ChatCommand.TELL.toString());
    }

    @Test
    void 双号角色全中文() {
        for (StashMover.DualRole r : StashMover.DualRole.values()) {
            assertTrue(hasChinese(r.toString()), r + " 缺中文");
            assertFalse(hasAsciiLetter(r.toString()), r + " 含英文: " + r);
        }
    }

    @Test
    void 模式项齐全() {
        assertEquals(2, StashMover.Mode.values().length);
        assertEquals(2, StashMover.DualRole.values().length);
        assertEquals(3, StashMover.ChestMode.values().length);
        assertEquals(2, StashMover.SuicideMode.values().length);
    }

    @Test
    void 角色判定无自递归() throws Exception {
        // 8.7p2 回归：isDual() 必须直接比 mode，绝不能调 isDualMover()/isDualPuller()
        java.nio.file.Path file = java.nio.file.Paths.get("src/main/java/com/fo/addon/modules/StashMoverConfig.java");
        assertTrue(java.nio.file.Files.isRegularFile(file), "找不到源码: " + file.toAbsolutePath());
        String src = java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
        int i = src.indexOf("boolean isDual()");
        assertTrue(i >= 0, "找不到 isDual() 方法");
        String body = src.substring(i, src.indexOf('}', i));
        assertTrue(body.contains("mode.get()"), "isDual() 应直接比较 mode");
        assertFalse(body.contains("isDualMover("), "isDual() 不得调用 isDualMover()（会递归）");
        assertFalse(body.contains("isDualPuller("), "isDual() 不得调用 isDualPuller()（会递归）");
    }
}
