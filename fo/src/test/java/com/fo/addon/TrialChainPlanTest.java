package com.fo.addon;

import com.fo.addon.vault.CorridorNetwork.Node;
import com.fo.addon.vault.CorridorNetwork.Step;
import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorPlan;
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
    void buildsChamberEntriesByShortestTotalRoute() {
        Plan plan = TrialChainPlan.build(List.of(first(), second()));

        assertEquals(List.of(B, A, C, E, D, F), plan.nodes(),
            "1号从首选入口B起连A再上C；2号改选不穿过其他宝库且总路线最短的入口E，再按实时规划连D、F");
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
        assertEquals(11, plan.anchorX(), "换根后锚点必须跟着新根走，不能再用旧宝库旁的站位");
        assertEquals(64, plan.anchorY());
        assertEquals(0, plan.anchorZ());
        CorridorPlan.Plan routes = CorridorPlan.plan(plan.nodes(), plan.steps(),
            plan.rootIndex(), plan.anchorX(), plan.anchorY(), plan.anchorZ(), plan.nodes());
        assertTrue(routes.frozen(), "换根后的锚点与可用宝库之间必须真的能规划出路线");
    }

    @Test
    void flatRouteDetoursAroundOtherVaultInsteadOfDiggingThroughIt() {
        ChamberInput input = new ChamberInput(1, List.of(A, B), 0, 64, 0, A, -1, 64, -1);
        Plan plan = TrialChainPlan.build(List.of(input));
        assertEquals(List.of(A, B), plan.nodes());
        CorridorPlan.Plan routes = CorridorPlan.plan(plan.nodes(), plan.steps(),
            plan.rootIndex(), plan.anchorX(), plan.anchorY(), plan.anchorZ(), plan.nodes());
        assertTrue(routes.frozen(), "平层 L 形会穿过 A，必须改走让行车道而不是返回空图纸");
        CorridorGeometry.Route route = routes.routes().get(0);
        assertTrue(route.length() > 10, "绕障路线必然比直接穿过 A 的 10 面更长");
        assertEquals(B.x(), route.vaultX());
        assertEquals(B.y(), route.vaultY());
        assertEquals(B.z(), route.vaultZ());
        assertTrue(route.lastFace().hasVaultOnRight(B.x(), B.z()));
        for (CorridorGeometry.Face face : route.faces()) {
            for (int[] cell : CorridorGeometry.faceBlocks(face)) {
                assertFalse(cell[0] == A.x() && cell[1] == A.y() && cell[2] == A.z(),
                    "已连/未访问的宝库 A 不能被当成通道空气");
            }
        }
        // 目标宝库本身只允许留在最后一面的右列脚格。
        int targetHits = 0;
        for (int i = 0; i < route.faces().size(); i++) {
            CorridorGeometry.Face face = route.faces().get(i);
            for (List<int[]> cells : List.of(CorridorGeometry.faceBlocks(face),
                CorridorGeometry.stepHeadroomBlocks(face), CorridorGeometry.floorBlocks(face),
                CorridorGeometry.backRowBlocks(face))) {
                for (int[] cell : cells) {
                    if (cell[0] == B.x() && cell[1] == B.y() && cell[2] == B.z()) {
                        assertEquals(route.faces().size() - 1, i, "目标宝库只能出现在最后一面");
                        assertTrue(face.hasVaultOnRight(B.x(), B.z()));
                        targetHits++;
                    }
                }
            }
        }
        assertEquals(1, targetHits, "目标宝库的脚格只在最后一面出现一次");
    }

    @Test
    void physicalVaultsFilteredFromInputsAreStillAvoided() {
        // A 已被记成已连，所以不在可用输入里；但新的隧道仍不能从它身体里穿过去。
        Node aboveA = new Node(0, 66, 0);
        ChamberInput input = new ChamberInput(1, List.of(aboveA, B), 0, 66, 0, aboveA, -1, 66, -1);
        Plan plan = TrialChainPlan.build(List.of(input), List.of(A, aboveA, B));
        CorridorPlan.Plan routes = CorridorPlan.plan(plan.nodes(), plan.steps(),
            plan.rootIndex(), plan.anchorX(), plan.anchorY(), plan.anchorZ(), List.of(A, aboveA, B));
        assertTrue(routes.frozen());
        for (CorridorGeometry.Route route : routes.routes()) {
            for (CorridorGeometry.Face face : route.faces()) {
                for (int[] cell : CorridorGeometry.faceBlocks(face)) {
                    assertFalse(cell[0] == A.x() && cell[1] == A.y() && cell[2] == A.z(),
                        "已连宝库 A 也必须当作实体障碍");
                }
            }
        }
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

    @Test
    void descendingMultiChamberChainIsRealizableWithoutStacking() {
        // 1号在高处，2号下降，3号再下降：旧版下降坡铺得太长，2号路线会压在3号路线正上方
        Node oneA = new Node(0, 96, 0);
        Node oneB = new Node(10, 96, 5);
        Node oneC = new Node(0, 96, 10);
        Node twoA = new Node(10, 64, 0);
        Node twoB = new Node(20, 64, 5);
        Node twoC = new Node(30, 64, 10);
        Node threeA = new Node(10, 32, 0);
        Node threeB = new Node(20, 32, 5);
        ChamberInput first = new ChamberInput(1, List.of(oneA, oneB, oneC),
            0, 96, 0, oneA, 1, 96, 1);
        ChamberInput second = new ChamberInput(2, List.of(twoA, twoB, twoC),
            20, 64, 5, twoA, 20, 64, 5);
        ChamberInput third = new ChamberInput(3, List.of(threeA, threeB),
            15, 32, 2, threeA, 15, 32, 2);
        Plan chain = TrialChainPlan.build(List.of(first, second, third));
        CorridorPlan.Plan plan = CorridorPlan.plan(chain.nodes(), chain.steps(),
            chain.rootIndex(), chain.anchorX(), chain.anchorY(), chain.anchorZ());
        assertTrue(plan.frozen(), "多号递减链的每一段都必须能规划");
        List<CorridorGeometry.Footprint> footprints = new java.util.ArrayList<>();
        for (CorridorGeometry.Route route : plan.routes()) {
            assertTrue(route != null, "每段路线都不该为空");
            footprints.add(CorridorGeometry.footprint(route));
        }
        for (int i = 0; i < footprints.size(); i++) {
            for (int j = i + 1; j < footprints.size(); j++) {
                assertFalse(footprints.get(i).conflicts(footprints.get(j)),
                    "第 " + (i + 1) + " 段与第 " + (j + 1) + " 段不能叠在一起");
            }
        }
    }

    @Test
    void completedChamberIsStillRecordableAsDockingEndpoint() {
        // 2 号内部已全部连完：它没有待挖宝库，但仍是 1→2 跨号隧道的合法接驳终点。
        Node stationNear = new Node(20, 64, 0);
        Node stationFar = new Node(40, 64, 0);
        ChamberInput first = new ChamberInput(1, List.of(A), 0, 64, 0, A, 1, 64, 0);
        ChamberInput completed = new ChamberInput(2, List.of(stationFar, stationNear),
            20, 64, 0, stationNear, 21, 64, 0, true);
        List<Node> physical = List.of(A, stationFar, stationNear);

        Plan plan = TrialChainPlan.build(List.of(first, completed), physical);
        assertEquals(List.of(A, stationNear), plan.nodes(), "已连完的 2 号仍要进入全局链，并选路线更近的接驳点");
        assertEquals(1, plan.steps().size());
        assertEquals(2, plan.chamberCount());
        assertEquals(0, plan.entries().get(1).vaultCount(), "接驳站没有需要新挖的内部宝库");

        CorridorPlan.Plan routes = CorridorPlan.plan(plan.nodes(), plan.steps(),
            plan.rootIndex(), plan.anchorX(), plan.anchorY(), plan.anchorZ(), physical);
        assertTrue(routes.frozen(), "1 号到已连完 2 号的跨号隧道必须可实际施工");
        CorridorGeometry.Route cross = routes.routes().get(0);
        assertEquals(20, cross.length());
        assertEquals(stationNear.x(), cross.vaultX());
        assertEquals(stationNear.y(), cross.vaultY());
        assertEquals(stationNear.z(), cross.vaultZ());
        assertTrue(cross.lastFace().hasVaultOnRight(stationNear.x(), stationNear.z()));
    }

    @Test
    void completedChamberCanBeIntermediateOrStartingDockingStation() {
        Node station = new Node(20, 64, 0);
        Node later = new Node(60, 64, 0);
        ChamberInput first = new ChamberInput(1, List.of(A), 0, 64, 0, A, 1, 64, 0);
        ChamberInput completed = new ChamberInput(2, List.of(station), 20, 64, 0, station, 21, 64, 0, true);
        ChamberInput third = new ChamberInput(3, List.of(later), 60, 64, 0, later, 61, 64, 0);
        List<Node> physical = List.of(A, station, later);

        Plan through = TrialChainPlan.build(List.of(first, completed, third), physical);
        assertEquals(List.of(A, station, later), through.nodes(), "接驳站可作中继：1→接驳站→3");
        assertEquals(2, through.steps().size());
        assertEquals(3, through.chamberCount());
        assertEquals(List.of(1, 0, 1), through.entries().stream().map(Entry::vaultCount).toList());
        CorridorPlan.Plan throughRoutes = CorridorPlan.plan(through.nodes(), through.steps(),
            through.rootIndex(), through.anchorX(), through.anchorY(), through.anchorZ(), physical);
        assertTrue(throughRoutes.frozen(), "先接入接驳站、再从接驳站出口继续去 3 号，两段都必须可规划");
        assertEquals(station, through.nodes().get(1));
        assertEquals(later, through.nodes().get(2));

        ChamberInput thirdNumberedAsTwo = new ChamberInput(2, List.of(later), 60, 64, 0, later, 61, 64, 0);
        Plan fromCompleted = TrialChainPlan.build(List.of(completed, thirdNumberedAsTwo), physical);
        assertEquals(List.of(station, later), fromCompleted.nodes(), "已连完的试炼之地也能当起点接驳站接向新宝库");
        assertTrue(CorridorPlan.plan(fromCompleted.nodes(), fromCompleted.steps(),
            fromCompleted.rootIndex(), fromCompleted.anchorX(), fromCompleted.anchorY(), fromCompleted.anchorZ(),
            physical).frozen());
    }
}
