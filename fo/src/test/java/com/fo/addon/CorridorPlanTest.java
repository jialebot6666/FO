package com.fo.addon;

import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorNetwork;
import com.fo.addon.vault.CorridorPlan;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 整份图纸测试：预演和施工共用同一串 Route，接力点不跳变。 */
public class CorridorPlanTest {

    private static final List<CorridorNetwork.Node> NODES = List.of(
        new CorridorNetwork.Node(0, 64, 0),
        new CorridorNetwork.Node(10, 64, 5),
        new CorridorNetwork.Node(20, 70, 8));

    private static final List<CorridorNetwork.Step> STEPS = List.of(
        new CorridorNetwork.Step(0, 1, 0),
        new CorridorNetwork.Step(1, 2, 1));

    @Test
    void chainsEveryStepFromPreviousExitStand() {
        CorridorPlan.Plan plan = CorridorPlan.plan(NODES, STEPS, 0, 2, 64, 2);
        assertTrue(plan.frozen(), "三段都能规划，图纸应该冻结");
        assertEquals(2, plan.routes().size());

        CorridorGeometry.Route first = plan.route(0);
        CorridorGeometry.Route second = plan.route(1);
        assertNotNull(first);
        assertNotNull(second);

        // 第一段从锚点起算
        assertArrayEquals(new int[]{2, 64, 2}, new int[]{first.startX(), first.startY(), first.startZ()});
        // 第二段的起点必须等于第一段挖完的落脚点，而不是宝库方块本身
        assertArrayEquals(first.exitStand(), new int[]{second.startX(), second.startY(), second.startZ()});
        // 第二段第一面的站位也必须是这个接力点
        int[] stand = CorridorGeometry.standPos(second.faces().get(0));
        assertArrayEquals(stand, first.exitStand());
    }

    @Test
    void exitStandUsesNewFootHeightAfterStep() {
        CorridorGeometry.Face up = new CorridorGeometry.Face(
            CorridorGeometry.Axis.X, 1, 5, 4, 66, 65);
        assertArrayEquals(new int[]{5, 66, 4}, CorridorGeometry.exitStand(up),
            "上台阶后玩家站进新面、脚在新地板 footY 上");
        CorridorGeometry.Face flat = new CorridorGeometry.Face(
            CorridorGeometry.Axis.X, 1, 5, 4, 64, 64);
        assertArrayEquals(new int[]{5, 64, 4}, CorridorGeometry.exitStand(flat));
        CorridorGeometry.Face down = new CorridorGeometry.Face(
            CorridorGeometry.Axis.Z, 1, 7, 3, 63, 64);
        assertArrayEquals(new int[]{3, 63, 7}, CorridorGeometry.exitStand(down),
            "下台阶落点在新面里，不能指到上一面的地板块");
    }

    @Test
    void changingAnchorChangesTheBlueprint() {
        CorridorPlan.Plan nearVault = CorridorPlan.plan(NODES, STEPS, 0, 2, 64, 2);
        CorridorPlan.Plan fromPlayer = CorridorPlan.plan(NODES, STEPS, 0, 4, 62, 6);
        CorridorGeometry.Route a = nearVault.route(0);
        CorridorGeometry.Route b = fromPlayer.route(0);
        assertNotNull(a);
        assertNotNull(b);
        // 起点一换，第一段的面（中心列/脚高/长度）就不一样了 —— 这正是以前蓝框和实挖对不上的原因
        assertFalse(a.faces().equals(b.faces()), "不同起点应该算出不同图纸");
    }

    @Test
    void missingAnchorLeavesNullRouteAndUnfreezes() {
        CorridorPlan.Plan plan = CorridorPlan.plan(NODES, STEPS, 2, 20, 70, 8);
        assertNull(plan.route(0), "根节点不在 from 链上时第一段没锚点");
        assertFalse(plan.frozen());
        assertEquals(2, plan.skipped());
    }

    @Test
    void everyRouteKeepsVaultOnRightColumn() {
        CorridorPlan.Plan plan = CorridorPlan.plan(NODES, STEPS, 0, 2, 64, 2);
        for (int i = 0; i < STEPS.size(); i++) {
            CorridorGeometry.Route r = plan.route(i);
            assertNotNull(r);
            CorridorNetwork.Node target = NODES.get(STEPS.get(i).to());
            CorridorGeometry.Face last = r.lastFace();
            assertTrue(last.hasVaultOnRight(target.x(), target.z()),
                "第 " + (i + 1) + " 段最后一面的宝库必须在右列");
        }
    }

    @Test
    void planRoutesAreContiguousAlongTheChain() {
        CorridorPlan.Plan plan = CorridorPlan.plan(NODES, STEPS, 0, 2, 64, 2);
        List<int[]> exits = new ArrayList<>();
        for (CorridorGeometry.Route r : plan.routes()) {
            assertNotNull(r);
            exits.add(r.exitStand());
        }
        // 每段出口就是下一段入口，中间不重新拿玩家位置算
        for (int i = 1; i < exits.size(); i++) {
            CorridorGeometry.Route next = plan.route(i);
            assertArrayEquals(exits.get(i - 1), new int[]{next.startX(), next.startY(), next.startZ()});
        }
    }

    @Test
    void heightChangesUseFeasibleRoutesWithoutStacking() {
        List<CorridorNetwork.Node> nodes = List.of(
            new CorridorNetwork.Node(0, 64, 0),
            new CorridorNetwork.Node(10, 88, 5),
            new CorridorNetwork.Node(20, 64, 8),
            new CorridorNetwork.Node(30, 40, 2));
        List<CorridorNetwork.Step> steps = List.of(
            new CorridorNetwork.Step(0, 1, 0),
            new CorridorNetwork.Step(1, 2, 1),
            new CorridorNetwork.Step(2, 3, 2));
        CorridorPlan.Plan plan = CorridorPlan.plan(nodes, steps, 0, 0, 64, 0);
        assertTrue(plan.frozen(), "有高差的多段链也应全部规划成功");
        List<CorridorGeometry.Footprint> footprints = new ArrayList<>();
        for (int i = 0; i < plan.routes().size(); i++) {
            CorridorGeometry.Route route = plan.route(i);
            assertNotNull(route, "第 " + (i + 1) + " 段不该为空");
            footprints.add(CorridorGeometry.footprint(route));
        }
        for (int i = 0; i < footprints.size(); i++) {
            for (int j = i + 1; j < footprints.size(); j++) {
                assertFalse(footprints.get(i).conflicts(footprints.get(j)),
                    "第 " + (i + 1) + " 段与第 " + (j + 1) + " 段通道叠层冲突");
            }
        }
    }
}
