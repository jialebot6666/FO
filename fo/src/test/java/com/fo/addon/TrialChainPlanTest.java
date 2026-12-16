package com.fo.addon;

import com.fo.addon.vault.CorridorNetwork.Node;
import com.fo.addon.vault.CorridorNetwork.Step;
import com.fo.addon.vault.TrialChainPlan;
import com.fo.addon.vault.TrialChainPlan.ChamberInput;
import com.fo.addon.vault.TrialChainPlan.Entry;
import com.fo.addon.vault.TrialChainPlan.Plan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 多试炼之地全局链规划：入口选择、每座同层内部链、跨号接力顺序。 */
public class TrialChainPlanTest {

    private static final Node A = new Node(0, 64, 0);
    private static final Node B = new Node(10, 64, 0);
    private static final Node C = new Node(0, 72, 0);
    private static final Node D = new Node(20, 64, 0);
    private static final Node E = new Node(20, 72, 0);
    private static final Node F = new Node(20, 64, 10);

    private static ChamberInput first() {
        return new ChamberInput(1, List.of(A, B, C), 5, 64, 5, B, -1, 64, -1);
    }

    private static ChamberInput second() {
        return new ChamberInput(2, List.of(D, E, F), 20, 72, 0, D, 30, 72, 30);
    }

    @Test
    void buildsChamberEntriesAndSameLayerInternalOrder() {
        Plan plan = TrialChainPlan.build(List.of(first(), second()));

        assertEquals(List.of(B, A, C, E, D, F), plan.nodes(),
            "1号从首选入口B起同层先连A再换层到C；2号入口选离C最近的E，再同层D/F");
        assertEquals(2, plan.chamberCount());
        assertEquals(0, plan.rootIndex());
        assertEquals(-1, plan.anchorX());
        assertEquals(64, plan.anchorY());
        assertEquals(-1, plan.anchorZ());

        Entry one = plan.entries().get(0);
        assertEquals(1, one.chamberNumber());
        assertEquals(B, one.entry());
        assertEquals(0, one.nodeIndex());
        assertEquals(3, one.vaultCount());

        Entry two = plan.entries().get(1);
        assertEquals(2, two.chamberNumber());
        assertEquals(E, two.entry());
        assertEquals(3, two.nodeIndex());
        assertEquals(3, two.vaultCount());
    }

    @Test
    void stepsAreSequentialAndCoverEveryNodeOnce() {
        Plan plan = TrialChainPlan.build(List.of(first(), second()));
        assertEquals(plan.nodes().size() - 1, plan.steps().size());
        for (int i = 0; i < plan.steps().size(); i++) {
            Step step = plan.steps().get(i);
            assertEquals(i, step.from());
            assertEquals(i + 1, step.to());
        }
        assertEquals(plan.nodes().size(), plan.nodes().stream().distinct().count());
    }

    @Test
    void emptyChambersAreSkippedAndNextAnchorUsed() {
        ChamberInput empty = new ChamberInput(1, List.of(), 0, 64, 0, null, 1, 1, 1);
        ChamberInput next = new ChamberInput(2, List.of(A), 0, 64, 0, null, 7, 65, 7);
        Plan plan = TrialChainPlan.build(List.of(empty, next));
        assertEquals(1, plan.chamberCount());
        assertEquals(2, plan.entries().get(0).chamberNumber(), "空号不参与全局链");
        assertEquals(7, plan.anchorX());
        assertEquals(65, plan.anchorY());
        assertEquals(7, plan.anchorZ());
    }

    @Test
    void missingPreferredEntryFallsBackToNearestConfirmPosition() {
        Node far = new Node(999, 64, 999);
        ChamberInput input = new ChamberInput(1, List.of(A, B), 9, 64, 0, far, 0, 64, -1);
        Plan plan = TrialChainPlan.build(List.of(input));
        assertEquals(B, plan.entries().get(0).entry(), "首选入口不在可用宝库里，按确认位置选最近的B");
        assertEquals(2, plan.nodes().size());
    }

    @Test
    void singleVaultChambersStillChainTogether() {
        ChamberInput one = new ChamberInput(1, List.of(A), 0, 64, 0, A, 0, 64, -1);
        ChamberInput two = new ChamberInput(2, List.of(D), 20, 64, 0, D, 20, 64, -1);
        Plan plan = TrialChainPlan.build(List.of(one, two));
        assertEquals(List.of(A, D), plan.nodes());
        assertEquals(1, plan.steps().size());
        assertEquals(2, plan.chamberCount());
    }

    @Test
    void noInputsProduceEmptyPlan() {
        assertTrue(TrialChainPlan.build(List.of()).isEmpty());
        assertTrue(TrialChainPlan.build(List.of(new ChamberInput(1, List.of(), 0, 0, 0, null, 0, 0, 0)))
            .isEmpty());
        assertFalse(TrialChainPlan.build(List.of(first())).isEmpty());
    }
}
