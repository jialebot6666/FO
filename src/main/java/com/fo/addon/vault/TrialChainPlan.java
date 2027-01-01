package com.fo.addon.vault;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 多座试炼之地的手动全局链规划（纯逻辑，可单测）：
 *
 * <pre>
 * 1 号入口 → 1 号内部其余宝库（按实际路线最短）
 *   → 1→2 跨号隧道（目标 = 2 号入口，2 号里让「跨号隧道 + 2 号内部」总长最短的宝库）
 *   → 2 号内部其余宝库（按实际路线最短；若 2 号内部已全部连完，则只接到最近的接驳点）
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
     * @param vaults          普通试炼之地 = 待挖的可用宝库（未连、未放弃）；
     *                        接驳站（dockingOnly=true）= 已连完可接入的宝库坐标；两种情况都不能为空
     * @param confirmX/Y/Z    玩家确认该号时的位置（首选入口缺失时回退用）
     * @param preferredEntry  确认时的首选入口宝库（可能为 null 或不在 vaults 里）
     * @param anchorX/Y/Z     该号作为全局 1 号时的安全站位（仅第一座使用）
     * @param dockingOnly     true 表示这座内部已经连完，只作为跨号隧道的接驳终点/中继，不重挖内部
     */
    public record ChamberInput(int number, List<CorridorNetwork.Node> vaults,
                               int confirmX, int confirmY, int confirmZ,
                               CorridorNetwork.Node preferredEntry,
                               int anchorX, int anchorY, int anchorZ,
                               boolean dockingOnly) {
        public ChamberInput {
            vaults = List.copyOf(vaults);
        }

        /** 普通（还有待挖宝库的）试炼之地。 */
        public ChamberInput(int number, List<CorridorNetwork.Node> vaults,
                            int confirmX, int confirmY, int confirmZ,
                            CorridorNetwork.Node preferredEntry,
                            int anchorX, int anchorY, int anchorZ) {
            this(number, vaults, confirmX, confirmY, confirmZ, preferredEntry, anchorX, anchorY, anchorZ, false);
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
        return build(inputs, List.of(), null, null, CorridorGeometry.Spec.DEFAULT);
    }

    /**
     * @param physicalVaults 当前作用域里实际存在过的全部宝库（含已连/已放弃等被过滤掉的）；
     *                       规划时所有候选路线都不得挖到/穿过这些宝库，只有本段目标宝库的右列脚格例外。
     */
    public static Plan build(List<ChamberInput> inputs, Collection<CorridorNetwork.Node> physicalVaults) {
        return build(inputs, physicalVaults, null, null, CorridorGeometry.Spec.DEFAULT);
    }

    /**
     * 8.2p13：可带手动出发点 P0 / 手动接入点 P1。两个都为 null 时保持旧规划逐字不变。
     *
     * @param manualStart 手动出发点节点（kind=MANUAL_START，坐标为脚下地板方块）；null=自动起点
     * @param manualEnd   手动接入点节点（kind=MANUAL_END，坐标为脚下地板方块）；null=自动接驳
     */
    public static Plan build(List<ChamberInput> inputs, Collection<CorridorNetwork.Node> physicalVaults,
                             CorridorNetwork.Node manualStart, CorridorNetwork.Node manualEnd) {
        return build(inputs, physicalVaults, manualStart, manualEnd, CorridorGeometry.Spec.DEFAULT);
    }

    /** 带通道尺寸（宽×高）的规划：默认 3×2，可调 2×3。 */
    public static Plan build(List<ChamberInput> inputs, Collection<CorridorNetwork.Node> physicalVaults,
                             CorridorNetwork.Node manualStart, CorridorNetwork.Node manualEnd,
                             CorridorGeometry.Spec spec) {
        CorridorGeometry.Spec shape = spec == null ? CorridorGeometry.Spec.DEFAULT : spec;
        List<ChamberInput> safeInputs = inputs == null ? List.of() : inputs;
        CorridorNetwork.Node start = normalize(manualStart, CorridorNetwork.NodeKind.MANUAL_START);
        CorridorNetwork.Node end = normalize(manualEnd, CorridorNetwork.NodeKind.MANUAL_END);
        if (start == null && end == null) {
            return buildLegacy(safeInputs, physicalVaults, shape);
        }
        return buildManual(safeInputs, physicalVaults, start, end, shape);
    }

    private static CorridorNetwork.Node normalize(CorridorNetwork.Node node, CorridorNetwork.NodeKind kind) {
        return node == null ? null : new CorridorNetwork.Node(node.x(), node.y(), node.z(), kind);
    }

    private static Plan buildLegacy(List<ChamberInput> inputs, Collection<CorridorNetwork.Node> physicalVaults,
                                    CorridorGeometry.Spec spec) {
        if (inputs == null || inputs.isEmpty()) {
            return Plan.empty();
        }
        Set<Long> vaultKeys = new HashSet<>();
        if (physicalVaults != null) {
            for (CorridorNetwork.Node v : physicalVaults) {
                if (v != null && v.isVault()) vaultKeys.add(CorridorGeometry.vaultKey(v.x(), v.y(), v.z()));
            }
        }
        for (ChamberInput input : inputs) {
            if (input == null) continue;
            for (CorridorNetwork.Node v : input.vaults()) {
                if (v != null && v.isVault()) vaultKeys.add(CorridorGeometry.vaultKey(v.x(), v.y(), v.z()));
            }
        }
        List<CorridorNetwork.Node> visit = new ArrayList<>();
        List<Entry> entries = new ArrayList<>();
        int anchorX = 0;
        int anchorY = 0;
        int anchorZ = 0;
        int[] currentAnchor = null;
        boolean first = true;
        List<CorridorGeometry.Footprint> previous = new ArrayList<>();

        for (ChamberInput input : inputs) {
            if (input == null || input.vaults().isEmpty()) {
                continue;
            }
            List<CorridorNetwork.Node> vaults = input.vaults();
            if (first) {
                CorridorNetwork.Node entry = chooseFirstEntry(input);
                // preferredEntry==null 表示调用方没有指定旧入口，传入的 anchor 就是给选中的根准备的；
                // 只有“明确指定了首选入口但它已不可用，根因此换成了别的宝箱”时才必须弃用旧锚点。
                boolean keptPreferred = input.preferredEntry() == null || entry.equals(input.preferredEntry());
                if (keptPreferred) {
                    anchorX = input.anchorX();
                    anchorY = input.anchorY();
                    anchorZ = input.anchorZ();
                } else {
                    // 首选入口已连/已放弃后，根节点会换成别的宝库；旧锚点可能远在另一座宝库旁。
                    // 这里先给一个紧邻新根节点的安全候选（运行时会结合已加载真实方块再核准）。
                    anchorX = entry.x() + 1;
                    anchorY = entry.y();
                    anchorZ = entry.z();
                }
                currentAnchor = new int[]{anchorX, anchorY, anchorZ};
                entries.add(new Entry(input.number(), entry, visit.size(), input.dockingOnly() ? 0 : vaults.size()));
                visit.add(entry);
                if (input.dockingOnly()) {
                    // 内部已连完的 1 号：它本身就是起点接驳点，没有待挖宝库，但后续仍可从这里继续接号。
                    first = false;
                    continue;
                }

                List<CorridorNetwork.Node> remaining = new ArrayList<>(vaults);
                remaining.remove(entry);
                Order order = greedyOrder(currentAnchor, remaining, previous, vaultKeys, spec);
                if (order != null) {
                    visit.addAll(order.nodes());
                    currentAnchor = order.finalAnchor();
                    previous.addAll(order.added());
                } else {
                    // 极端规划失败时仍按原顺序补齐，至少让调用方看到完整列表。
                    visit.addAll(remaining);
                }
                first = false;
            } else if (input.dockingOnly()) {
                Docking docking = shortestDocking(vaults, currentAnchor, previous, vaultKeys, spec);
                if (docking == null) {
                    // 所有接驳候选都进不去时不伪造路线；允许前面的可规划部分继续生成。
                    continue;
                }
                entries.add(new Entry(input.number(), docking.node(), visit.size(), 0));
                visit.add(docking.node());
                currentAnchor = docking.exitStand();
                previous.addAll(docking.added());
            } else {
                ChamberOrder chosen = shortestChamber(vaults, currentAnchor, previous, vaultKeys, spec);
                if (chosen == null) {
                    CorridorNetwork.Node entry = nearest(vaults, node(currentAnchor));
                    entries.add(new Entry(input.number(), entry, visit.size(), vaults.size()));
                    visit.add(entry);
                    List<CorridorNetwork.Node> rest = new ArrayList<>(vaults);
                    rest.remove(entry);
                    visit.addAll(rest);
                } else {
                    entries.add(new Entry(input.number(), chosen.entry(), visit.size(), vaults.size()));
                    visit.add(chosen.entry());
                    visit.addAll(chosen.order());
                    currentAnchor = chosen.finalAnchor();
                    previous.addAll(chosen.added());
                }
            }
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

    private static Plan buildManual(List<ChamberInput> inputs, Collection<CorridorNetwork.Node> physicalVaults,
                                    CorridorNetwork.Node start, CorridorNetwork.Node end,
                                    CorridorGeometry.Spec spec) {
        if (start != null && end != null
            && start.x() == end.x() && start.y() == end.y() && start.z() == end.z()) {
            return Plan.empty();
        }
        Set<Long> vaultKeys = new HashSet<>();
        if (physicalVaults != null) {
            for (CorridorNetwork.Node v : physicalVaults) {
                if (v != null && v.isVault()) vaultKeys.add(CorridorGeometry.vaultKey(v.x(), v.y(), v.z()));
            }
        }
        for (ChamberInput input : inputs) {
            if (input == null) continue;
            for (CorridorNetwork.Node v : input.vaults()) {
                if (v != null && v.isVault()) vaultKeys.add(CorridorGeometry.vaultKey(v.x(), v.y(), v.z()));
            }
        }

        List<CorridorNetwork.Node> visit = new ArrayList<>();
        List<Entry> entries = new ArrayList<>();
        List<CorridorGeometry.Footprint> previous = new ArrayList<>();
        int anchorX = 0;
        int anchorY = 0;
        int anchorZ = 0;
        int[] currentAnchor = null;
        if (start != null) {
            visit.add(start);
            anchorX = start.x();
            anchorY = start.y() + 1;
            anchorZ = start.z();
            currentAnchor = new int[]{anchorX, anchorY, anchorZ};
        }
        boolean firstAutoChamber = start == null;
        boolean firstAfterManualStart = start != null;

        for (ChamberInput input : inputs) {
            if (input == null || input.vaults().isEmpty()) continue;
            List<CorridorNetwork.Node> vaults = new ArrayList<>();
            for (CorridorNetwork.Node v : input.vaults()) {
                if (v != null && v.isVault()) vaults.add(v);
            }
            if (vaults.isEmpty()) continue;
            // 手动接入点生效时，它是本次唯一终点；内部已连完的自动接驳站不再另选宝库接入。
            if (end != null && input.dockingOnly()) continue;

            if (firstAutoChamber) {
                CorridorNetwork.Node entry = chooseFirstEntry(input);
                boolean keptPreferred = input.preferredEntry() == null || entry.equals(input.preferredEntry());
                if (keptPreferred) {
                    anchorX = input.anchorX();
                    anchorY = input.anchorY();
                    anchorZ = input.anchorZ();
                } else {
                    anchorX = entry.x() + 1;
                    anchorY = entry.y();
                    anchorZ = entry.z();
                }
                currentAnchor = new int[]{anchorX, anchorY, anchorZ};
                entries.add(new Entry(input.number(), entry, visit.size(), input.dockingOnly() ? 0 : vaults.size()));
                visit.add(entry);
                firstAutoChamber = false;
                if (input.dockingOnly()) continue;
                List<CorridorNetwork.Node> remaining = new ArrayList<>(vaults);
                remaining.remove(entry);
                Order order = greedyOrder(currentAnchor, remaining, previous, vaultKeys, spec);
                if (order != null) {
                    visit.addAll(order.nodes());
                    currentAnchor = order.finalAnchor();
                    previous.addAll(order.added());
                } else {
                    visit.addAll(remaining);
                }
                continue;
            }

            if (input.dockingOnly()) {
                Docking docking = shortestDocking(vaults, currentAnchor, previous, vaultKeys, spec);
                if (docking == null) continue;
                entries.add(new Entry(input.number(), docking.node(), visit.size(), 0));
                visit.add(docking.node());
                currentAnchor = docking.exitStand();
                previous.addAll(docking.added());
                continue;
            }

            if (firstAfterManualStart) {
                firstAfterManualStart = false;
                // 手动出发点启用后，第一座试炼之地的入口宝库不再是“无到达面的根”，而是正常目标。
                CorridorNetwork.Node entry = chooseFirstEntry(input);
                CorridorGeometry.Route first = route(currentAnchor, entry, previous, vaultKeys, spec);
                if (first != null && !first.faces().isEmpty()) {
                    entries.add(new Entry(input.number(), entry, visit.size(), vaults.size()));
                    visit.add(entry);
                    previous.add(CorridorGeometry.footprint(first));
                    currentAnchor = first.exitStand();
                    List<CorridorNetwork.Node> remaining = new ArrayList<>(vaults);
                    remaining.remove(entry);
                    Order internal = greedyOrder(currentAnchor, remaining, previous, vaultKeys, spec);
                    if (internal != null) {
                        visit.addAll(internal.nodes());
                        currentAnchor = internal.finalAnchor();
                        previous.addAll(internal.added());
                    } else {
                        visit.addAll(remaining);
                    }
                    continue;
                }
            }

            ChamberOrder chosen = shortestChamber(vaults, currentAnchor, previous, vaultKeys, spec);
            if (chosen == null) {
                CorridorNetwork.Node entry = nearest(vaults, node(currentAnchor));
                entries.add(new Entry(input.number(), entry, visit.size(), vaults.size()));
                visit.add(entry);
                List<CorridorNetwork.Node> rest = new ArrayList<>(vaults);
                rest.remove(entry);
                visit.addAll(rest);
            } else {
                entries.add(new Entry(input.number(), chosen.entry(), visit.size(), vaults.size()));
                visit.add(chosen.entry());
                visit.addAll(chosen.order());
                currentAnchor = chosen.finalAnchor();
                previous.addAll(chosen.added());
            }
        }

        if (end != null) {
            if (currentAnchor == null) {
                return Plan.empty();
            }
            CorridorGeometry.Route route = route(currentAnchor, end, previous, vaultKeys, spec);
            if (route == null || route.faces().isEmpty()) {
                return Plan.empty();
            }
            visit.add(end);
            previous.add(CorridorGeometry.footprint(route));
            currentAnchor = route.exitStand();
        }
        // 只设了出发点、却没有宝库/接入点目标：不伪造路线。
        if (visit.size() < 2) {
            return Plan.empty();
        }
        List<CorridorNetwork.Step> steps = new ArrayList<>();
        for (int i = 0; i + 1 < visit.size(); i++) {
            steps.add(new CorridorNetwork.Step(i, i + 1, -1));
        }
        return new Plan(visit, steps, 0, anchorX, anchorY, anchorZ, entries);
    }

    private record Order(List<CorridorNetwork.Node> nodes, int[] finalAnchor, long cost,
                         List<CorridorGeometry.Footprint> added) {
    }

    private record ChamberOrder(CorridorNetwork.Node entry, List<CorridorNetwork.Node> order,
                                int[] finalAnchor, long cost, List<CorridorGeometry.Footprint> added) {
    }

    private record Docking(CorridorNetwork.Node node, int[] exitStand, List<CorridorGeometry.Footprint> added) {
    }

    /**
     * 接驳站：内部全部已连，只选一个能用跨号隧道接上的宝库当接入点，不排内部访问。
     * 候选全部来自已连记录，选实际规划面数最短的一条；目标宝库由几何规划器按普通到站处理（右列脚格豁免）。
     */
    private static Docking shortestDocking(List<CorridorNetwork.Node> vaults, int[] startAnchor,
                                           List<CorridorGeometry.Footprint> previous, Set<Long> vaultKeys,
                                           CorridorGeometry.Spec spec) {
        Docking best = null;
        int bestLength = Integer.MAX_VALUE;
        for (CorridorNetwork.Node candidate : vaults) {
            CorridorGeometry.Route route = route(startAnchor, candidate, previous, vaultKeys, spec);
            if (route == null || route.faces().isEmpty()) {
                continue;
            }
            int length = route.faces().size();
            if (best == null || length < bestLength) {
                bestLength = length;
                best = new Docking(candidate, route.exitStand(), List.of(CorridorGeometry.footprint(route)));
            }
        }
        return best;
    }

    /**
     * 从 currentAnchor 出发，每次选「实际路线最短」的下一座宝库（不再按同层优先），
     * 并把上一段实际出口落点作为下一段起点。先看真实规划的 face 数，避免直线距离骗人。
     */
    private static Order greedyOrder(int[] startAnchor, List<CorridorNetwork.Node> remaining,
                                     List<CorridorGeometry.Footprint> previous, Set<Long> vaultKeys,
                                     CorridorGeometry.Spec spec) {
        List<CorridorNetwork.Node> left = new ArrayList<>(remaining);
        List<CorridorNetwork.Node> order = new ArrayList<>();
        List<CorridorGeometry.Footprint> added = new ArrayList<>();
        List<CorridorGeometry.Footprint> trial = new ArrayList<>(previous);
        int[] current = startAnchor.clone();
        long cost = 0;
        while (!left.isEmpty()) {
            CorridorNetwork.Node bestNode = null;
            CorridorGeometry.Route bestRoute = null;
            int bestIndex = -1;
            int bestLength = Integer.MAX_VALUE;
            for (int i = 0; i < left.size(); i++) {
                CorridorNetwork.Node candidate = left.get(i);
                CorridorGeometry.Route route = route(current, candidate, trial, vaultKeys, spec);
                if (route == null || route.faces().isEmpty()) {
                    continue;
                }
                int length = route.faces().size();
                if (length < bestLength) {
                    bestLength = length;
                    bestNode = candidate;
                    bestRoute = route;
                    bestIndex = i;
                }
            }
            if (bestNode == null) {
                return null;
            }
            order.add(bestNode);
            cost += bestLength;
            CorridorGeometry.Footprint footprint = CorridorGeometry.footprint(bestRoute);
            trial.add(footprint);
            added.add(footprint);
            current = bestRoute.exitStand();
            left.remove(bestIndex);
        }
        return new Order(order, current, cost, added);
    }

    /** 2 号起：枚举本座入口候选，挑「跨号隧道 + 本座内部最短总和」最小的入口和顺序。 */
    private static ChamberOrder shortestChamber(List<CorridorNetwork.Node> vaults, int[] startAnchor,
                                                List<CorridorGeometry.Footprint> previous, Set<Long> vaultKeys,
                                                CorridorGeometry.Spec spec) {
        ChamberOrder best = null;
        for (CorridorNetwork.Node entry : vaults) {
            CorridorGeometry.Route first = route(startAnchor, entry, previous, vaultKeys, spec);
            if (first == null || first.faces().isEmpty()) {
                continue;
            }
            List<CorridorGeometry.Footprint> trial = new ArrayList<>(previous);
            CorridorGeometry.Footprint firstFootprint = CorridorGeometry.footprint(first);
            trial.add(firstFootprint);
            List<CorridorNetwork.Node> remaining = new ArrayList<>(vaults);
            remaining.remove(entry);
            Order internal = greedyOrder(first.exitStand(), remaining, trial, vaultKeys, spec);
            if (internal == null) {
                continue;
            }
            long total = first.faces().size() + internal.cost();
            if (best == null || total < best.cost()) {
                List<CorridorGeometry.Footprint> added = new ArrayList<>(1 + internal.added().size());
                added.add(firstFootprint);
                added.addAll(internal.added());
                best = new ChamberOrder(entry, internal.nodes(), internal.finalAnchor(), total, added);
            }
        }
        return best;
    }

    private static CorridorGeometry.Route route(int[] anchor, CorridorNetwork.Node target,
                                                List<CorridorGeometry.Footprint> previous, Set<Long> vaultKeys,
                                                CorridorGeometry.Spec spec) {
        if (target.isManualEnd()) {
            return CorridorGeometry.planRouteToLantern(anchor[0], anchor[1], anchor[2],
                target.x(), target.y(), target.z(), previous, vaultKeys, null, spec);
        }
        return CorridorGeometry.planRoute(anchor[0], anchor[1], anchor[2],
            target.x(), target.y(), target.z(), previous, vaultKeys, null, spec);
    }

    private static CorridorNetwork.Node node(int[] anchor) {
        return new CorridorNetwork.Node(anchor[0], anchor[1], anchor[2]);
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
