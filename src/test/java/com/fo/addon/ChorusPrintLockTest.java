package com.fo.addon;

import com.fo.addon.utils.ChorusPrintLock;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 紫颂花位置锁：上锁、到期、容量淘汰、清空。 */
class ChorusPrintLockTest {

    private static final long MIN = 60_000L;

    @Test
    void 种下后锁住且到期前不解锁() {
        ChorusPrintLock lock = new ChorusPrintLock();
        long now = 1_000_000L;

        lock.lock(42L, now, 3 * MIN);

        assertTrue(lock.isLocked(42L, now));
        assertTrue(lock.isLocked(42L, now + 3 * MIN - 1));
        assertEquals(1, lock.size());
    }

    @Test
    void 正好到期就解锁并清掉记录() {
        ChorusPrintLock lock = new ChorusPrintLock();
        long now = 0L;

        lock.lock(7L, now, 180_000L);

        assertFalse(lock.isLocked(7L, 180_000L));
        assertEquals(0, lock.size(), "过期条目应在查询时顺手删掉");
    }

    @Test
    void 空表查任何位置都不锁() {
        ChorusPrintLock lock = new ChorusPrintLock();

        assertFalse(lock.isLocked(123L, 0L));
        assertEquals(0, lock.size());
    }

    @Test
    void 同一位置重复上锁按最后一次刷新时间() {
        ChorusPrintLock lock = new ChorusPrintLock();
        long now = 0L;

        lock.lock(9L, now, 60_000L);
        lock.lock(9L, now + 30_000L, 60_000L);

        assertTrue(lock.isLocked(9L, now + 80_000L));
        assertEquals(1, lock.size(), "同一位置只应有一条记录");
        assertFalse(lock.isLocked(9L, now + 90_000L));
    }

    @Test
    void 冷却为零或负数不记录() {
        ChorusPrintLock lock = new ChorusPrintLock();

        lock.lock(1L, 0L, 0L);
        lock.lock(2L, 0L, -100L);

        assertEquals(0, lock.size());
    }

    @Test
    void 剩余时间随查询递减() {
        ChorusPrintLock lock = new ChorusPrintLock();
        long now = 0L;

        lock.lock(5L, now, 180_000L);

        assertEquals(180_000L, lock.remainingMs(5L, now));
        assertEquals(120_000L, lock.remainingMs(5L, now + 60_000L));
        assertEquals(0L, lock.remainingMs(5L, now + 180_000L));
        assertEquals(0L, lock.remainingMs(6L, now));
    }

    @Test
    void 超容量淘汰最早解锁的位置() {
        ChorusPrintLock lock = new ChorusPrintLock(2);
        long now = 0L;

        lock.lock(1L, now, 60_000L);
        lock.lock(2L, now, 120_000L);
        lock.lock(3L, now, 180_000L);

        assertEquals(2, lock.size());
        assertFalse(lock.isLocked(1L, now), "最早解锁的 1 号应被淘汰");
        assertTrue(lock.isLocked(2L, now));
        assertTrue(lock.isLocked(3L, now));
    }

    @Test
    void 清空后全部解锁() {
        ChorusPrintLock lock = new ChorusPrintLock();
        lock.lock(11L, 0L, 180_000L);
        lock.lock(12L, 0L, 180_000L);

        lock.clear();

        assertEquals(0, lock.size());
        assertFalse(lock.isLocked(11L, 0L));
        assertFalse(lock.isLocked(12L, 0L));
    }

    @Test
    void 遍历只回未过期的位置顺带清理() {
        ChorusPrintLock lock = new ChorusPrintLock();
        long now = 0L;
        lock.lock(21L, now, 60_000L);
        lock.lock(22L, now, 180_000L);

        List<Long> seen = new ArrayList<>();
        lock.forEachLocked(now + 90_000L, seen::add);

        assertEquals(List.of(22L), seen);
        assertEquals(1, lock.size(), "过期条目应被遍历顺手清掉");
    }

    @Test
    void 清理过期条目不影响未到期的() {
        ChorusPrintLock lock = new ChorusPrintLock();
        long now = 0L;
        lock.lock(31L, now, 10_000L);
        lock.lock(32L, now, 200_000L);

        lock.prune(now + 20_000L);

        assertEquals(1, lock.size());
        assertFalse(lock.isLocked(31L, now + 20_000L));
        assertTrue(lock.isLocked(32L, now + 20_000L));
    }
}
