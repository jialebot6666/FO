package com.fo.addon;

import com.fo.addon.vault.CorridorNetwork;
import com.fo.addon.vault.CorridorNetwork.Edge;
import com.fo.addon.vault.CorridorNetwork.Node;
import com.fo.addon.vault.CorridorNetwork.Step;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 宝库连廊组网测试：MST、起点评分、DFS 施工顺序。 */
public class CorridorNetworkTest {

    private static List<Node> line() {
        List<Node> nodes = new ArrayList<>();
        nodes.add(new Node(0, 64, 0));
        nodes.add(new Node(10, 64, 0));
        nodes.add(new Node(30, 64, 0));
        return nodes;
    }

    private static final CorridorNetwork.Weigher MANHATTAN = (a, b) ->
        Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z());

    @Test
    void mstConnectsAllNodesWithTwoEdges() {
        List<Edge> edges = CorridorNetwork.mst(line(), MANHATTAN);
        assertEquals(2, edges.size());
        double total = edges.stream().mapToDouble(Edge::weight).sum();
        assertEquals(30, total);
    }

    @Test
    void rootPrefersNearAndCentral() {
        List<Node> nodes = line();
        List<Edge> edges = CorridorNetwork.mst(nodes, MANHATTAN);
        // 玩家在 0 附近，距离权重压过居中权重，最近的端点胜出
        assertEquals(0, CorridorNetwork.chooseRoot(nodes, edges, 0, 0));
        // 玩家在 30 附近，应该从 30 那头起步
        assertEquals(2, CorridorNetwork.chooseRoot(nodes, edges, 30, 0));
    }

    @Test
    void dfsVisitsEveryEdgeOnce() {
        List<Node> nodes = line();
        List<Edge> edges = CorridorNetwork.mst(nodes, MANHATTAN);
        List<Step> steps = CorridorNetwork.dfsOrder(nodes, edges, 0);
        assertEquals(2, steps.size());
        assertEquals(0, steps.get(0).from());
        assertEquals(1, steps.get(0).to());
        assertEquals(1, steps.get(1).from());
        assertEquals(2, steps.get(1).to());
    }

    @Test
    void dfsOnBranchVisitsAllBranches() {
        List<Node> nodes = new ArrayList<>();
        nodes.add(new Node(0, 64, 0));   // 0 中心
        nodes.add(new Node(10, 64, 0));  // 1 右
        nodes.add(new Node(0, 64, 10));  // 2 前
        List<Edge> edges = CorridorNetwork.mst(nodes, MANHATTAN);
        List<Step> steps = CorridorNetwork.dfsOrder(nodes, edges, 0);
        assertEquals(2, steps.size());
        assertTrue(steps.stream().allMatch(s -> s.from() == 0), "两条分支都应从中心出发");
    }
}
