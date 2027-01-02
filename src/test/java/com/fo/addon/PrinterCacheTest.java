package com.fo.addon;

import com.fo.addon.printer.PrinterCache;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 半砖缓存修复测试：GGBOY 原版进缓存永不过期；FO 版到“缓存延迟”后自动移出重新检测。
 */
public class PrinterCacheTest {

    @Test
    void emptyCacheNeverSkips() {
        PrinterCache cache = new PrinterCache();
        assertFalse(cache.shouldSkip(new BlockPos(0, 64, 0), 100, 5));
        assertEquals(0, cache.size());
    }

    @Test
    void skipsWithinDelayThenExpires() {
        PrinterCache cache = new PrinterCache();
        BlockPos pos = new BlockPos(1, 64, 2);
        cache.mark(pos, 10);

        // 缓存延迟 3 tick：tick 10、11、12 跳过（elapsed 0/1/2 < 3）
        assertTrue(cache.shouldSkip(pos, 10, 3));
        assertTrue(cache.shouldSkip(pos, 11, 3));
        assertTrue(cache.shouldSkip(pos, 12, 3));
        assertTrue(cache.contains(pos));

        // tick 13：elapsed 3 >= 3 → 到期，移出缓存并可重新检测
        assertFalse(cache.shouldSkip(pos, 13, 3));
        assertFalse(cache.contains(pos));
        assertEquals(0, cache.size());
    }

    @Test
    void delayOneOnlySkipsSameTick() {
        PrinterCache cache = new PrinterCache();
        BlockPos pos = new BlockPos(0, 0, 0);
        cache.mark(pos, 5);
        assertTrue(cache.shouldSkip(pos, 5, 1));
        assertFalse(cache.shouldSkip(pos, 6, 1));
        assertEquals(0, cache.size());
    }

    @Test
    void remarkRefreshesTimer() {
        PrinterCache cache = new PrinterCache();
        BlockPos pos = new BlockPos(0, 0, 0);
        cache.mark(pos, 10);
        assertTrue(cache.shouldSkip(pos, 12, 5));
        cache.mark(pos, 12); // 再次尝试，重新计时
        assertTrue(cache.shouldSkip(pos, 15, 5));
        assertFalse(cache.shouldSkip(pos, 17, 5));
    }

    @Test
    void differentPositionsIndependentAndClear() {
        PrinterCache cache = new PrinterCache();
        BlockPos a = new BlockPos(0, 0, 0);
        BlockPos b = new BlockPos(0, 0, 1);
        cache.mark(a, 10);
        assertTrue(cache.shouldSkip(a, 10, 5));
        assertFalse(cache.shouldSkip(b, 10, 5));
        cache.clear();
        assertEquals(0, cache.size());
        assertFalse(cache.shouldSkip(a, 10, 5));
    }
}
