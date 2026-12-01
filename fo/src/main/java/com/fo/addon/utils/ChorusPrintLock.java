package com.fo.addon.utils;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongConsumer;

/**
 * 紫颂花种植位置锁。
 *
 * <p>紫颂花种下去后由随机刻决定什么时候长成紫颂植株，客户端看到的状态会在「花 → 植株 → 空气」
 * 之间反复变化。打印机如果只看「这一格该不该有花」，就会在花刚长成植株时判成「缺花」又补一朵，
 * 白白浪费紫颂花。所以每成功种下一格，就按位置锁一段时间，锁没到期一律跳过。
 *
 * <p>纯逻辑，不依赖 MC：坐标用 {@code BlockPos.asLong()} 打包成 long。
 * 不用后台线程，过期条目在查询/遍历时顺手清掉（FO 规范：模块里不起 Thread）。
 */
public final class ChorusPrintLock {

    /** 默认最多记多少条，防止长时间挂机内存一直涨。 */
    public static final int DEFAULT_MAX_ENTRIES = 4096;

    /** key = 打包坐标，value = 解锁时间戳（毫秒）。 */
    private final Map<Long, Long> lockedUntilMs = new HashMap<>();
    private final int maxEntries;

    public ChorusPrintLock() {
        this(DEFAULT_MAX_ENTRIES);
    }

    public ChorusPrintLock(int maxEntries) {
        this.maxEntries = Math.max(1, maxEntries);
    }

    /**
     * 种成功后锁住这格。
     *
     * @param packedPos   打包坐标（末地石那一格）
     * @param nowMs       当前时间
     * @param cooldownMs  锁多久；≤0 表示不锁
     */
    public void lock(long packedPos, long nowMs, long cooldownMs) {
        if (cooldownMs <= 0) return;
        lockedUntilMs.put(packedPos, nowMs + cooldownMs);
        evictIfNeeded(nowMs);
    }

    /** 这格是否还在锁定期内；顺手把这条的过期记录删掉。 */
    public boolean isLocked(long packedPos, long nowMs) {
        Long until = lockedUntilMs.get(packedPos);
        if (until == null) return false;
        if (nowMs >= until) {
            lockedUntilMs.remove(packedPos);
            return false;
        }
        return true;
    }

    /** 还剩多少毫秒解锁；不在锁定期返回 0。 */
    public long remainingMs(long packedPos, long nowMs) {
        Long until = lockedUntilMs.get(packedPos);
        if (until == null) return 0L;
        long left = until - nowMs;
        if (left <= 0) {
            lockedUntilMs.remove(packedPos);
            return 0L;
        }
        return left;
    }

    public int size() {
        return lockedUntilMs.size();
    }

    public void clear() {
        lockedUntilMs.clear();
    }

    /** 清掉所有已过期条目。 */
    public void prune(long nowMs) {
        lockedUntilMs.entrySet().removeIf(e -> nowMs >= e.getValue());
    }

    /** 遍历还在锁定期内的位置（渲染用），顺带清掉过期的。 */
    public void forEachLocked(long nowMs, LongConsumer action) {
        var it = lockedUntilMs.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (nowMs >= entry.getValue()) {
                it.remove();
                continue;
            }
            action.accept(entry.getKey());
        }
    }

    /** 超过上限时先清过期的，还超就按「最早解锁的」淘汰。 */
    private void evictIfNeeded(long nowMs) {
        if (lockedUntilMs.size() <= maxEntries) return;
        prune(nowMs);
        while (lockedUntilMs.size() > maxEntries) {
            long oldestKey = 0L;
            long oldestUntil = Long.MAX_VALUE;
            for (var e : lockedUntilMs.entrySet()) {
                if (e.getValue() < oldestUntil) {
                    oldestUntil = e.getValue();
                    oldestKey = e.getKey();
                }
            }
            lockedUntilMs.remove(oldestKey);
        }
    }
}
