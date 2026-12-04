package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.List;

/**
 * FO 下界岩采集的固定点几何（纯逻辑，可单测）。
 *
 * <p>固定点按方形螺旋排：第 1 个是原点，之后每圈按「东 → 北 → 西 → 南」推进，
 * 相邻点间距 = Nuker 半径 × 2（默认 4 → 8 格），球体相切不留大缝。
 */
public final class NetherrackPointLogic {

    /** 相对原点的 XZ 偏移（单位：格） */
    public record Offset(int dx, int dz) {
    }

    private NetherrackPointLogic() {
    }

    /**
     * 生成方形螺旋偏移表。
     *
     * @param count   最多生成几个点（含原点）
     * @param spacing 相邻点间距（格）
     */
    public static List<Offset> spiral(int count, int spacing) {
        List<Offset> out = new ArrayList<>();
        if (count <= 0) return out;
        int step = Math.max(1, spacing);
        out.add(new Offset(0, 0));
        if (count == 1) return out;

        int x = 0;
        int z = 0;
        int dx = 1;
        int dz = 0;
        int segmentLength = 1;
        int segmentPassed = 0;
        int segmentCount = 0;

        while (out.size() < count) {
            x += dx;
            z += dz;
            out.add(new Offset(x * step, z * step));
            segmentPassed++;
            if (segmentPassed == segmentLength) {
                segmentPassed = 0;
                int oldDx = dx;
                dx = -dz;
                dz = oldDx;
                segmentCount++;
                if (segmentCount % 2 == 0) {
                    segmentLength++;
                }
            }
        }
        return out;
    }

    /**
     * 固定点是否可用。
     *
     * @param floorCenterSolid 脚底中心方块为实体（不要求整块 3×3 都是实体）
     * @param space3x2Clear  上方 3×3×2 只含空气/下界岩（可清）
     * @param lavaFree       3×3×3 范围内无岩浆/流体
     * @param yInRange       Y 在 40~100
     */
    public static boolean isValidPoint(boolean floorCenterSolid, boolean space3x2Clear,
                                       boolean lavaFree, boolean yInRange) {
        return floorCenterSolid && space3x2Clear && lavaFree && yInRange;
    }
}
