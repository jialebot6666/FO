package com.fo.addon.vault;

import java.util.ArrayList;
import java.util.List;

/**
 * 多座试炼之地的手动全局链规划（纯逻辑，可单测）：
 *
 * <pre>
 * 1 号入口 → 1 号内部其余宝库（同层优先）
 *   → 1→2 跨号隧道（目标 = 2 号入口，2 号里离 1 号出口最近的宝库）
 *   → 2 号内部其余宝库（同层优先，从 2 号入口起算）
 *   → …
 * </pre>
 *
 * <p>输出的 {@link Plan#nodes()} 已按访问顺序排好，{@link Plan#steps()} 就是相邻两点的
 * {@code i -> i+1}；喂给现有 {@link CorridorPlan#plan} 时，1 号入口当根锚点，
 * 后续每一段自动从上一段实际出口接上。
 */
public final class TrialChainPlan {

    /**
     * 一座试炼之地的规划输入。
     *
     * @param number          用户看到的编号（1~10）
     * @param vaults          已被过滤掉的可用宝库（未连、未放弃），不能为空
     * @param confirmX/Y/Z    玩家确认该号时的位置（首选入口缺失时回退用）
     * @param preferredEntry  确认时的首选入口宝库（可能为 null 或不在 vaults 里）
     * @param anchorX/Y/Z     该号作为全局 1 号时的安全站位（仅第一座使用）
     */
    public record ChamberInput(int number, List<CorridorNetwork.Node> vaults,
                               int confirmX, int confirmY, int confirmZ,
                               CorridorNetwork.Node preferredEntry,
                               int anchorX, int anchorY, int anchorZ) {
        public ChamberInput {
            vaults = List.copyOf(vaults);
        }
    }

    /** 实际参与全局链的一座试炼之地的入口信息。 */
    public record Entry(int chamberNumber, CorridorNetwork.Node entry, int nodeIndex, int vaultCount) {
    }

    public record Plan(List<CorridorNetwork.Node> nodes, List<CorridorNetwork.Step> steps,
                       int rootIndex, int anchorX, int anchorY, int anchorZ,
                       List<Entry> entries) {

        public Plan {
            nodes = List.copyOf(nodes);
            steps = List.copyOf(steps);
            entries = List.copyOf(entries);
        }

        public int chamberCount() {
            return entries.size();
        }

        public boolean isEmpty() {
            return nodes.isEmpty();
        }

        public static Plan empty() {
            return new Plan(List.of(), List.of(), -1, 0, 0, 0, List.of());
        }
    }

    private TrialChainPlan() {
    }

    public static Plan build(List<ChamberInput> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return Plan.empty();
        }
        List<CorridorNetwork.Node> allVaults = new ArrayList<>();
        for (ChamberInput input : inputs) {
            if (input != null) {
                allVaults.addAll(input.vaults());
            }
        }
        List<CorridorNetwork.Node> visit = new ArrayList<>();
        List<Entry> entries = new ArrayList<>();
        CorridorNetwork.Node previousExit = null;
        int anchorX = 0;
        int anchorY = 0;
        int anchorZ = 0;
        boolean first = true;

        for (ChamberInput input : inputs) {
            if (input == null || input.vaults().isEmpty()) {
                continue;
            }
            List<CorridorNetwork.Node> vaults = input.vaults();
            CorridorNetwork.Node entry;
            if (first) {
                entry = chooseFirstEntry(input);
                anchorX = input.anchorX();
                anchorY = input.anchorY();
                anchorZ = input.anchorZ();
            } else {
                entry = nearest(vaults, previousExit);
            }
            int localRoot = vaults.indexOf(entry);
            if (localRoot < 0) {
                entry = vaults.get(0);
                localRoot = 0;
            }
            CorridorNetwork.Weigher weigher = (a, b) -> edgeWeight(a, b, allVaults);
            List<CorridorNetwork.Step> internal = CorridorNetwork.chainOrder(vaults, weigher, localRoot);

            int entryNodeIndex = visit.size();
            visit.add(entry);
            entries.add(new Entry(input.number(), entry, entryNodeIndex, vaults.size()));
            int localCurrent = localRoot;
            for (CorridorNetwork.Step step : internal) {
                if (step.from() != localCurrent) {
                    continue;
                }
                visit.add(vaults.get(step.to()));
                localCurrent = step.to();
            }
            // 防御：极端情况下 chainOrder 没覆盖全部（不应发生），按原顺序补齐，保证不漏。
            for (int i = 0; i < vaults.size(); i++) {
                if (i == localRoot) continue;
                CorridorNetwork.Node n = vaults.get(i);
                if (!visit.subList(entryNodeIndex, visit.size()).contains(n)) {
                    visit.add(n);
                }
            }
            previousExit = visit.get(visit.size() - 1);
            first = false;
        }

        if (visit.isEmpty()) {
            return Plan.empty();
        }
        List<CorridorNetwork.Step> steps = new ArrayList<>();
        for (int i = 0; i + 1 < visit.size(); i++) {
            steps.add(new CorridorNetwork.Step(i, i + 1, -1));
        }
        return new Plan(visit, steps, 0, anchorX, anchorY, anchorZ, entries);
    }

    private static CorridorNetwork.Node chooseFirstEntry(ChamberInput input) {
        CorridorNetwork.Node preferred = input.preferredEntry();
        if (preferred != null && input.vaults().contains(preferred)) {
            return preferred;
        }
        return nearest(input.vaults(), new CorridorNetwork.Node(input.confirmX(), input.confirmY(), input.confirmZ()));
    }

    private static CorridorNetwork.Node nearest(List<CorridorNetwork.Node> vaults, CorridorNetwork.Node from) {
        CorridorNetwork.Node best = vaults.get(0);
        double bestDist = Double.MAX_VALUE;
        for (CorridorNetwork.Node v : vaults) {
            double dx = v.x() - from.x();
            double dy = v.y() - from.y();
            double dz = v.z() - from.z();
            double d = dx * dx + dy * dy + dz * dz;
            if (d < bestDist) {
                bestDist = d;
                best = v;
            }
        }
        return best;
    }

    /** 和模块原来的边权一致：曼哈顿距离 + 其他宝库落在包围盒里的惩罚（避免路线穿过别的宝库）。 */
    private static double edgeWeight(CorridorNetwork.Node a, CorridorNetwork.Node b,
                                     List<CorridorNetwork.Node> all) {
        double d = Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z());
        int minX = Math.min(a.x(), b.x());
        int maxX = Math.max(a.x(), b.x());
        int minZ = Math.min(a.z(), b.z());
        int maxZ = Math.max(a.z(), b.z());
        for (CorridorNetwork.Node c : all) {
            if (c.equals(a) || c.equals(b)) {
                continue;
            }
            if (c.x() >= minX && c.x() <= maxX && c.z() >= minZ && c.z() <= maxZ) {
                d += 1000;
            }
        }
        return d;
    }
}
