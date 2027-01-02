package com.fo.addon.printer;

import net.minecraft.util.math.BlockPos;

import java.util.HashMap;
import java.util.Map;

/**
 * 半砖缓存（修复 GGBOY Printer 原版“只存不删、cacheDelay 没被使用”的 bug）。
 *
 * <p>记录某个位置“尝试放置时的 tick”；在缓存延迟（tick）内跳过它，
 * 到期后自动移出缓存重新检测。默认缓存开关是关的，不开不会生效。
 */
public final class PrinterCache {
    private final Map<BlockPos, Long> marks = new HashMap<>();

    /** 是否仍在缓存期内（true=跳过该位置）。到期会顺手把记录删掉。 */
    public boolean shouldSkip(BlockPos pos, long nowTick, int delayTicks) {
        Long marked = marks.get(pos);
        if (marked == null) return false;
        if (nowTick - marked >= delayTicks) {
            marks.remove(pos);
            return false;
        }
        return true;
    }

    public boolean contains(BlockPos pos) {
        return marks.containsKey(pos);
    }

    public void mark(BlockPos pos, long nowTick) {
        marks.put(pos, nowTick);
    }

    public void clear() {
        marks.clear();
    }

    public int size() {
        return marks.size();
    }
}
