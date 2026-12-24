package com.fo.addon;

import com.fo.addon.vault.CorridorNetwork;
import com.fo.addon.vault.CorridorNetwork.Node;
import com.fo.addon.vault.CorridorNetwork.Step;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 宝库连廊组网测试：一条链串完，不回头、不分叉。 */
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
    void rootIsNearestToPlayer() {
        assertEquals(0, CorridorNetwork.chooseChainRoot(line(), 0, 64, 0));
        assertEquals(2, CorridorNetwork.chooseChainRoot(line(), 30, 64, 0));
        assertEquals(1, CorridorNetwork.chooseChainRoot(line(), 8, 64, 0));
    }

    @Test
    void rootUsesVerticalDistanceToo() {
        List<Node> tall = new ArrayList<>();
        tall.add(new Node(0, 64, 0));
        tall.add(new Node(0, 94, 0));
        assertEquals(0, CorridorNetwork.chooseChainRoot(tall, 0, 64, 0),
            "同层宝库优先，不能选正上方 30 格的宝库当起点");
        assertEquals(1, CorridorNetwork.chooseChainRoot(tall, 0, 94, 0));
    }

    @Test
    void sameLayerNodesAreConnectedBeforeChangingLayer() {
        List<Node> nodes = List.of(
            new Node(0, 64, 0),    // 0 root，中间层
            new Node(5, 80, 0),    // 1 顶层
            new Node(5, 50, 0),    // 2 底层
            new Node(20, 66, 0),   // 3 与 root 同层（高差 2）
            new Node(25, 65, 0));  // 4 与 root 同层（高差 1）
        List<Step> steps = CorridorNetwork.chainOrder(nodes, MANHATTAN, 0);
        List<Integer> order = new ArrayList<>();
        order.add(0);
        for (Step s : steps) {
            order.add(s.to());
        }
        // 先把同层 3、4 连完，再下到底层 2，再一次长坡上到顶层 1
        assertEquals(List.of(0, 3, 4, 2, 1), order);
    }

    @Test
    void realChamberChainClimbsOnceInsteadOfDescendingAgain() {
        // 取日志 05:40 的 6 个宝库坐标：root Y=-34、目标有 -7/-29/-28/-37。
        // 旧顺序先去 -7 再降回 -37，横穿整个试炼之地；新顺序同层优先，（根层 -37/-34 → -29/-28 → -7）。
        List<Node> nodes = List.of(
            new Node(56141, -34, 103492), // 0 root
            new Node(56116, -7, 103504),  // 1
            new Node(56151, -7, 103523),  // 2
            new Node(56167, -37, 103456), // 3 与 root 同层
            new Node(56179, -29, 103439), // 4
            new Node(56216, -28, 103485)); // 5
        List<Step> steps = CorridorNetwork.chainOrder(nodes, MANHATTAN, 0);
        List<Integer> order = new ArrayList<>();
        order.add(0);
        for (Step s : steps) {
            order.add(s.to());
        }
        assertEquals(List.of(0, 3, 4, 5, 2, 1), order,
            "应该先连同层的 -37，再逐层向上，不再出现从 -7 降回 -37 的大斜坡");
    }

    @Test
    void chainCoversEveryNodeExactlyOnce() {
        List<Node> nodes = line();
        List<Step> steps = CorridorNetwork.chainOrder(nodes, MANHATTAN, 0);
        assertEquals(nodes.size() - 1, steps.size());
        Set<Integer> reached = new HashSet<>();
        reached.add(steps.get(0).from());
        for (Step s : steps) {
            reached.add(s.to());
        }
        assertEquals(nodes.size(), reached.size());
    }

    @Test
    void chainNeverGoesBack() {
        List<Step> steps = CorridorNetwork.chainOrder(line(), MANHATTAN, 0);
        for (int i = 1; i < steps.size(); i++) {
            assertEquals(steps.get(i - 1).to(), steps.get(i).from(), "每一步都接在上一段终点，不回头");
        }
        // 线上从 0 出发，最近邻必然 0 → 10 → 30
        assertEquals(1, steps.get(0).to());
        assertEquals(2, steps.get(1).to());
    }

    @Test
    void chainHasNoBranchFromMiddle() {
        List<Node> nodes = new ArrayList<>();
        nodes.add(new Node(0, 64, 0));
        nodes.add(new Node(10, 64, 0));
        nodes.add(new Node(0, 64, 10));
        List<Step> steps = CorridorNetwork.chainOrder(nodes, MANHATTAN, 0);
        assertEquals(2, steps.size());
        // 两条都想从中心出发是 Y 字；链式必须串起来：0 → 一个 → 另一个
        assertEquals(0, steps.get(0).from());
        assertEquals(steps.get(0).to(), steps.get(1).from());
    }

    @Test
    void chainHonoursPenaltyWeight() {
        List<Node> nodes = new ArrayList<>();
        nodes.add(new Node(0, 64, 0));
        nodes.add(new Node(6, 64, 0));    // 近
        nodes.add(new Node(60, 64, 0));   // 远，但边权被压到最小
        CorridorNetwork.Weigher weigher = (a, b) -> {
            double d = MANHATTAN.weight(a, b);
            return b.x() == 60 ? 0.5 : d;
        };
        List<Step> steps = CorridorNetwork.chainOrder(nodes, weigher, 0);
        assertEquals(2, steps.get(0).to(), "惩罚权重最低的应该先连");
    }

    @Test
    void emptyNetworkProducesNoSteps() {
        assertTrue(CorridorNetwork.chainOrder(List.of(), MANHATTAN, 0).isEmpty());
        assertTrue(CorridorNetwork.chainOrder(line(), MANHATTAN, -1).isEmpty());
        assertEquals(-1, CorridorNetwork.chooseChainRoot(List.of(), 0, 64, 0));
    }
}
