package com.fo.addon.utils;

import java.util.List;

/**
 * 空域扫描的统计与判定（纯逻辑，可单测）。
 *
 * <p>模块只负责逐格读方块、把结果丢进来；层统计、最开阔层、危险航段全部在这里算，
 * 这样这些规则可以被单测锁死，不用进游戏验证。
 *
 * <p>「危险」的判据只有一条：航线点与最近幽匿尖啸体的距离小于安全距离。
 * 尖啸体是监守者的唯一来源，烟花在它 8 格内炸就等于按门铃。
 */
public final class AirspaceScanLogic {

    private AirspaceScanLogic() {
    }

    /** 层数数组：索引 0 对应 minY。 */
    public static int[] layers(int minY, int maxY) {
        int count = maxY - minY + 1;
        return new int[Math.max(0, count)];
    }

    /** 空气最多的那一层（返回 y）；全 0 时返回 minY。 */
    public static int bestLayer(int[] airByLayer, int minY) {
        if (airByLayer == null || airByLayer.length == 0) return minY;
        int bestIndex = 0;
        int bestValue = airByLayer[0];
        for (int i = 1; i < airByLayer.length; i++) {
            if (airByLayer[i] > bestValue) {
                bestValue = airByLayer[i];
                bestIndex = i;
            }
        }
        return minY + bestIndex;
    }

    /** 可用空域总量（空气格数）。 */
    public static int openVolume(int[] airByLayer) {
        if (airByLayer == null) return 0;
        int total = 0;
        for (int value : airByLayer) total += value;
        return total;
    }

    /** 两个坐标的直线距离是否小于安全距离。 */
    public static boolean withinSafeDistance(double x1, double y1, double z1,
                                             double x2, double y2, double z2, double safe) {
        double dx = x1 - x2;
        double dy = y1 - y2;
        double dz = z1 - z2;
        double safeSquared = Math.max(0.0, safe) * Math.max(0.0, safe);
        return dx * dx + dy * dy + dz * dz < safeSquared;
    }

    /**
     * 一条航线上有多少「危险航段」——连续的危险点算一段。
     *
     * @param points   航线点（只用到坐标）
     * @param hazards  危险源坐标，每项 {x, y, z}
     * @param safe     安全距离
     */
    public static int countDangerSegments(List<FlightRoutePoint> points, List<double[]> hazards, double safe) {
        if (points == null || points.isEmpty() || hazards == null || hazards.isEmpty()) return 0;
        int segments = 0;
        boolean inDanger = false;
        for (FlightRoutePoint point : points) {
            boolean dangerous = false;
            for (double[] hazard : hazards) {
                if (hazard == null || hazard.length < 3) continue;
                if (withinSafeDistance(point.x, point.y, point.z, hazard[0], hazard[1], hazard[2], safe)) {
                    dangerous = true;
                    break;
                }
            }
            if (dangerous && !inDanger) segments++;
            inDanger = dangerous;
        }
        return segments;
    }

    /** 某个坐标周围最近的危险源距离；没有危险源返回 Double.MAX_VALUE。 */
    public static double nearestHazardDistance(double x, double y, double z, List<double[]> hazards) {
        if (hazards == null || hazards.isEmpty()) return Double.MAX_VALUE;
        double best = Double.MAX_VALUE;
        for (double[] hazard : hazards) {
            if (hazard == null || hazard.length < 3) continue;
            double dx = x - hazard[0];
            double dy = y - hazard[1];
            double dz = z - hazard[2];
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < best) best = d;
        }
        return best;
    }
}
