package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.List;

/**
 * 宝库周围清理（纯逻辑，可单测）：只保护宝库本体和禁行块，其余相邻格全部清掉。
 *
 * <p>蜡烛、花盆、灯笼、陶罐、铜格栅这些装饰贴在宝库边上，不在 3×2 通道剖面上，
 * 不专门清一次就永远留着。这里给出以宝库为中心的 26 邻格偏移，由调用方按世界方块
 * 逐个判定要不要挖。
 */
public final class VaultNeighborClean {

    private VaultNeighborClean() {
    }

    /** 以宝库为中心的 26 个相邻格偏移（切比雪夫距离 1，不含本体）。 */
    public static List<int[]> offsets() {
        List<int[]> out = new ArrayList<>(26);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) {
                        continue;
                    }
                    out.add(new int[]{dx, dy, dz});
                }
            }
        }
        return out;
    }

    /**
     * 清理场景：这一格要不要挖掉。
     *
     * <p>只用于「挖成空气」的判定，不用于铺地板（地板格即使是空气也得放方块）。
     * 宝库本体、禁行块、已经是空气的格、以及走廊自己铺的地板都不挖：
     * 宝库旁边 26 邻格里正好包含终点面铺的海晶灯和下一段起点脚下的支撑，
     * 清边时把它们挖掉会在通道里留坑。
     */
    public static boolean shouldDig(boolean isVault, boolean forbidden, boolean isAir, boolean corridorFloor) {
        return !isVault && !forbidden && !isAir && !corridorFloor;
    }
}
