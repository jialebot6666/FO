package com.fo.addon.vault;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 整份施工图纸：从根锚点出发，每一段挖完的落脚点直接当下一段的起点，一次算死。
 *
 * <p>预演画格和男中音施工都只读这份图纸，不再各自拿不同起点重新规划，
 * 蓝框和实际挖出来的通道才对得上。
 */
public final class CorridorPlan {

    /**
     * routes 按 step 下标对齐，可能含 null（这一段规划失败）。
     * 含 null 时调用方只能退化成现场规划。
     */
    public record Plan(List<CorridorGeometry.Route> routes, int startX, int startY, int startZ) {

        public CorridorGeometry.Route route(int index) {
            if (index < 0 || index >= routes.size()) {
                return null;
            }
            return routes.get(index);
        }

        public boolean frozen() {
            return !routes.isEmpty() && !routes.contains(null);
        }

        public int faceCount() {
            int n = 0;
            for (CorridorGeometry.Route r : routes) {
                if (r != null) {
                    n += r.faces().size();
                }
            }
            return n;
        }

        public int skipped() {
            int n = 0;
            for (CorridorGeometry.Route r : routes) {
                if (r == null) {
                    n++;
                }
            }
            return n;
        }
    }

    private CorridorPlan() {
    }

    /**
     * 按施工顺序串图纸。链式组网下 from 永远是上一步的 to，所以就是一条单向接力；
     * 每段的锚点仍是它第一次被算出来时的落脚点，不跟着玩家当前位置走。
     */
    public static Plan plan(List<CorridorNetwork.Node> nodes, List<CorridorNetwork.Step> steps,
                            int rootIndex, int startX, int startY, int startZ) {
        return plan(nodes, steps, rootIndex, startX, startY, startZ, List.of(), CorridorGeometry.Spec.DEFAULT);
    }

    /** 带宝库实体避让的整份图纸；{@code physicalVaults} 必须与预演/实际施工时使用的全集一致。 */
    public static Plan plan(List<CorridorNetwork.Node> nodes, List<CorridorNetwork.Step> steps,
                            int rootIndex, int startX, int startY, int startZ,
                            Collection<CorridorNetwork.Node> physicalVaults) {
        return plan(nodes, steps, rootIndex, startX, startY, startZ, physicalVaults,
            CorridorGeometry.Spec.DEFAULT);
    }

    /** 带通道宽高的整份图纸：默认 3×2，可调 2×3。 */
    public static Plan plan(List<CorridorNetwork.Node> nodes, List<CorridorNetwork.Step> steps,
                            int rootIndex, int startX, int startY, int startZ,
                            Collection<CorridorNetwork.Node> physicalVaults,
                            CorridorGeometry.Spec spec) {
        CorridorGeometry.Spec shape = spec == null ? CorridorGeometry.Spec.DEFAULT : spec;
        List<CorridorGeometry.Route> routes = new ArrayList<>(steps.size());
        if (rootIndex < 0 || rootIndex >= nodes.size()) {
            return new Plan(routes, startX, startY, startZ);
        }

        Map<Integer, int[]> anchors = new HashMap<>();
        anchors.put(rootIndex, new int[]{startX, startY, startZ});
        List<CorridorGeometry.Footprint> previous = new ArrayList<>();
        CorridorGeometry.Face previousFace = null;
        Set<Long> vaultKeys = new HashSet<>();
        if (physicalVaults != null) {
            for (CorridorNetwork.Node v : physicalVaults) {
                if (v != null && v.isVault()) vaultKeys.add(CorridorGeometry.vaultKey(v.x(), v.y(), v.z()));
            }
        }
        if (nodes != null) {
            for (CorridorNetwork.Node v : nodes) {
                if (v != null && v.isVault()) vaultKeys.add(CorridorGeometry.vaultKey(v.x(), v.y(), v.z()));
            }
        }

        for (CorridorNetwork.Step step : steps) {
            int[] from = anchors.get(step.from());
            if (step.to() < 0 || step.to() >= nodes.size()) {
                routes.add(null);
                continue;
            }
            CorridorNetwork.Node target = nodes.get(step.to());
            CorridorGeometry.Route route = null;
            if (from != null && target != null && !target.isManualStart()) {
                route = target.isManualEnd()
                    ? CorridorGeometry.planRouteToLantern(from[0], from[1], from[2],
                        target.x(), target.y(), target.z(), previous, vaultKeys, previousFace, shape)
                    : CorridorGeometry.planRoute(from[0], from[1], from[2],
                        target.x(), target.y(), target.z(), previous, vaultKeys, previousFace, shape);
            }
            if (route == null || route.faces().isEmpty()) {
                routes.add(null);
                continue;
            }
            routes.add(route);
            anchors.put(step.to(), route.exitStand());
            previous.add(CorridorGeometry.footprint(route));
            previousFace = route.lastFace();
        }
        return new Plan(routes, startX, startY, startZ);
    }
}
