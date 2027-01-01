package com.fo.addon.vault;

import java.util.List;

/**
 * 盾构机「中途任意点启动」的纯逻辑：
 * 把玩家当前站位吸附到冻结图纸里最近的一个路线面（按该面的施工站位判断），
 * 并给出该面的段/面下标与总进度，方便面板显示和单测。
 */
public final class VaultCorridorMidStartLogic {
    private VaultCorridorMidStartLogic() {
    }

    /** 吸附结果：第 step 段第 face 面（均为 0 基），距离玩家多远，之前/总共有多少面。 */
    public record Snap(int step, int face, int distance, int facesBefore, int totalFaces) {
        /** 从选中面起（含该面）还要挖的路线面数。 */
        public int facesRemaining() {
            return Math.max(0, totalFaces - facesBefore);
        }

        /** 选中面之前的路线占总面数比例（0~100）。 */
        public int percentBefore() {
            if (totalFaces <= 0) return 0;
            return Math.max(0, Math.min(100, (int) Math.round(facesBefore * 100.0 / totalFaces)));
        }
    }

    /**
     * 在 routes 里找离 (px,py,pz) 最近的面站位（{@link CorridorGeometry#standPos}）。
     * 距离超过 maxDistance 或没有可用面时返回 null；同距离优先取靠前的路线顺序。
     */
    public static Snap snap(List<CorridorGeometry.Route> routes, int px, int py, int pz, int maxDistance) {
        if (routes == null || routes.isEmpty() || maxDistance < 0) {
            return null;
        }
        long maxSq = (long) maxDistance * maxDistance;
        Snap best = null;
        long bestSq = Long.MAX_VALUE;
        int before = 0;
        int total = totalFaces(routes);
        for (int step = 0; step < routes.size(); step++) {
            CorridorGeometry.Route route = routes.get(step);
            if (route == null) continue;
            List<CorridorGeometry.Face> faces = route.faces();
            for (int faceIndex = 0; faceIndex < faces.size(); faceIndex++) {
                int[] stand = CorridorGeometry.standPos(faces.get(faceIndex));
                long dx = (long) stand[0] - px;
                long dy = (long) stand[1] - py;
                long dz = (long) stand[2] - pz;
                long sq = dx * dx + dy * dy + dz * dz;
                if (sq <= maxSq && sq < bestSq) {
                    bestSq = sq;
                    best = new Snap(step, faceIndex, (int) Math.round(Math.sqrt(sq)), before + faceIndex, total);
                }
            }
            before += faces.size();
        }
        return best;
    }

    public static int totalFaces(List<CorridorGeometry.Route> routes) {
        if (routes == null) return 0;
        int total = 0;
        for (CorridorGeometry.Route route : routes) {
            if (route != null) total += route.faces().size();
        }
        return total;
    }

    /** 指定段/面是否存在于当前图纸里。 */
    public static boolean validFace(List<CorridorGeometry.Route> routes, int step, int face) {
        if (routes == null || step < 0 || step >= routes.size()) return false;
        CorridorGeometry.Route route = routes.get(step);
        return route != null && face >= 0 && face < route.faces().size();
    }

    /** 指定段/面的施工站位方块坐标；越界返回 null。 */
    public static int[] standOf(List<CorridorGeometry.Route> routes, int step, int face) {
        if (!validFace(routes, step, face)) return null;
        return CorridorGeometry.standPos(routes.get(step).faces().get(face));
    }
}
