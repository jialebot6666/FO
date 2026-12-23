package com.fo.addon;

import com.fo.addon.vault.AirPlaceLogic;
import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorGeometry.Axis;
import com.fo.addon.vault.CorridorGeometry.Face;
import com.fo.addon.vault.CorridorShellPlanner;
import com.fo.addon.vault.CorridorShellPlanner.FaceTargets;
import com.fo.addon.vault.CorridorShellPlanner.Kind;
import com.fo.addon.vault.CorridorShellPlanner.Target;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 8.2p14：平地11 / 阶梯106、99 / 转弯122；以及自写空中放置纯逻辑。 */
public class CorridorShellPlannerTest {

    private static List<Face> straight(int[][] profile) {
        List<Face> out = new ArrayList<>();
        for (int i = 0; i < profile.length; i++) {
            out.add(new Face(Axis.X, 1, i + 1, -1, profile[i][0], profile[i][1]));
        }
        return out;
    }

    private static int count(List<FaceTargets> p, Kind kind) {
        return p.stream().flatMap(f -> f.targets().stream()).mapToInt(t -> t.kind() == kind ? 1 : 0).sum();
    }

    private static int total(List<FaceTargets> p) {
        return p.stream().mapToInt(f -> f.targets().size()).sum();
    }

    @Test
    void flatSingleFaceHasElevenShellCellsExcludingOriginalThreeFloor() {
        List<Face> faces = List.of(new Face(Axis.X, 1, 1, 0, 64, 64));
        List<FaceTargets> p = CorridorShellPlanner.plan(faces);
        assertEquals(1, p.size());
        assertEquals(11, total(p));
        assertEquals(11, count(p, Kind.NORMAL));
        Set<String> coords = new HashSet<>();
        for (Target t : p.get(0).targets()) {
            assertTrue(coords.add(t.x() + "," + t.y() + "," + t.z()), "外壳格不能重复");
            // 原地板3格在 y=63、横向中心三列，不属于外壳。
            if (t.y() == 63) assertTrue(t.z() == -2 || t.z() == 2, "y=63 只有左右底沿两格是外壳，主地板3格不算");
        }
        // 5 宽顶盖/底排 = x? 沿X面：横向是z，共5列；外壳新增11=底沿2+墙4+顶盖5。
        assertEquals(5, p.get(0).targets().stream().filter(t -> t.y() == 66).count());
    }

    @Test
    void flatMultiFaceRepeatsElevenEach() {
        int[][] prof = {{64, 64}, {64, 64}, {64, 64}};
        List<FaceTargets> p = CorridorShellPlanner.plan(straight(prof));
        assertEquals(List.of(11, 11, 11), p.stream().map(f -> f.targets().size()).toList());
        assertEquals(33, total(p));
    }

    @Test
    void upstairsRingAndRiserCountsMatchConfirmedDemo() {
        int[][] up = {{64, 64}, {64, 64}, {65, 64}, {66, 65}, {66, 66}, {66, 66}, {66, 66}, {66, 66}};
        List<FaceTargets> p = CorridorShellPlanner.plan(straight(up));
        assertEquals(List.of(14, 15, 15, 15, 14, 11, 11, 11),
            p.stream().map(f -> f.targets().size()).toList());
        assertEquals(106, total(p));
        assertEquals(55, count(p, Kind.NORMAL));
        assertEquals(45, count(p, Kind.TALL));
        assertEquals(6, count(p, Kind.COLLAR));
        // 灯檐应在落差过渡面：第1面3格、第5面3格。
        assertEquals(3, p.get(0).targets().stream().filter(t -> t.kind() == Kind.COLLAR).count());
        assertEquals(3, p.get(4).targets().stream().filter(t -> t.kind() == Kind.COLLAR).count());
    }

    @Test
    void downstairsRingAndRiserCountsMatchConfirmedDemo() {
        int[][] down = {{68, 68}, {67, 68}, {66, 67}, {66, 66}, {66, 66}, {66, 66}, {66, 66}, {66, 66}};
        List<FaceTargets> p = CorridorShellPlanner.plan(straight(down));
        assertEquals(List.of(11, 15, 15, 14, 11, 11, 11, 11),
            p.stream().map(f -> f.targets().size()).toList());
        assertEquals(99, total(p));
        assertEquals(66, count(p, Kind.NORMAL));
        assertEquals(30, count(p, Kind.TALL));
        assertEquals(3, count(p, Kind.COLLAR));
        assertEquals(3, p.get(3).targets().stream().filter(t -> t.kind() == Kind.COLLAR).count());
    }

    @Test
    void rightAngleTurnUsesRealP13CornerAndTotal122() {
        CorridorGeometry.Route route = CorridorGeometry.planRoute(0, 64, 0, 8, 64, 4);
        assertTrue(route != null && route.faces().size() == 11);
        List<FaceTargets> p = CorridorShellPlanner.plan(route.faces());
        assertEquals(List.of(11, 8, 8, 24, 5, 11, 11, 11, 11, 11, 11),
            p.stream().map(f -> f.targets().size()).toList());
        assertEquals(122, total(p));
        assertEquals(103, count(p, Kind.NORMAL));
        assertEquals(19, count(p, Kind.ELBOW));
        assertEquals(19, p.get(3).targets().stream().filter(t -> t.kind() == Kind.ELBOW).count());
    }

    @Test
    void airPlaceReachAndDecisionAreConservativeAndDeterministic() {
        // 眼(0,0,0) 到方块(2,0,0) AABB最近点距离=2；到格中心距离=sqrt(6.75)≈2.598。
        assertEquals(2.0, AirPlaceLogic.eyeToBox(0, 0, 0, 2, 0, 0), 1e-9);
        assertEquals(Math.sqrt(6.75), AirPlaceLogic.eyeToCenter(0, 0, 0, 2, 0, 0), 1e-9);
        assertTrue(AirPlaceLogic.withinReach(0, 0, 0, 2, 0, 0, 4.5));
        assertTrue(AirPlaceLogic.withinReach(0, 0, 0, 2, 0, 0, 2.6));
        assertFalse(AirPlaceLogic.withinReach(0, 0, 0, 2, 0, 0, 2.5));
        // 原版服务端口径：默认4.5+1容差，比客户端格中心闸门宽松。
        assertTrue(AirPlaceLogic.withinServerReach(0, 0, 0, 2, 0, 0, 4.5));
        assertTrue(AirPlaceLogic.DEFAULT_REACH == 4.5 && AirPlaceLogic.DEFAULT_INTERACTION_RANGE == 4.5);
    }

    @Test
    void solidShellTargetSkippedByDefaultAndMinedWhenReplaceSwitchOn() {
        assertEquals(AirPlaceLogic.Action.ALREADY_DONE, AirPlaceLogic.decideShell(true, false, false, false));
        assertEquals(AirPlaceLogic.Action.PLACE, AirPlaceLogic.decideShell(false, true, true, false));
        assertEquals(AirPlaceLogic.Action.SKIP_SOLID, AirPlaceLogic.decideShell(false, false, false, false));
        assertEquals(AirPlaceLogic.Action.MINE_THEN_PLACE, AirPlaceLogic.decideShell(false, false, false, true));
        assertEquals(AirPlaceLogic.Action.MINE_THEN_PLACE, AirPlaceLogic.decideShell(false, false, true, true));
        // 实心或不可替换：关开关跳过；开开关挖换。空气/可替换无碰撞：永远直放。
        assertEquals(AirPlaceLogic.Action.PLACE, AirPlaceLogic.decideShell(false, true, true, true));
        assertTrue(AirPlaceLogic.countsAsSkippedSolid(AirPlaceLogic.Action.SKIP_SOLID));
        assertFalse(AirPlaceLogic.countsAsSkippedSolid(AirPlaceLogic.Action.PLACE));
    }

    @Test
    void yawPitchPointTowardTargetCenter() {
        // 目标在正前方偏上：pitch 应为负（抬头），yaw 有限。
        float yaw = AirPlaceLogic.yaw(0, 0, 0, 0.5, 2.5, 3.5);
        float pitch = AirPlaceLogic.pitch(0, 0, 0, 0.5, 2.5, 3.5);
        assertTrue(yaw > -90 && yaw < 0);
        assertTrue(pitch < 0);
        assertEquals(-45.0f, AirPlaceLogic.yaw(0, 0, 0, 1.0, 0.5, 1.0), 1e-4);
        assertEquals(-45.0f, AirPlaceLogic.pitch(0, 0, 0, 0.0, 1.0, 1.0), 1e-4);
    }
}
