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
        assertEquals(0, CorridorNetwork.chooseChainRoot(line(), 0, 0));
        assertEquals(2, CorridorNetwork.chooseChainRoot(line(), 30, 0));
        assertEquals(1, CorridorNetwork.chooseChainRoot(line(), 8, 0));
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
        assertEquals(-1, CorridorNetwork.chooseChainRoot(List.of(), 0, 0));
    }
}