package com.fo.addon;

import com.fo.addon.utils.VaultPreviewLogic;
import com.fo.addon.vault.BaritoneBuildPlan;
import com.fo.addon.vault.CorridorGeometry;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 预演画格必须等于男中音 Builder 的施工格，一格不多一格不少。 */
public class VaultPreviewMatchesBuildTest {

    @Test
    void flatFacePreviewEqualsBuildCells() {
        CorridorGeometry.Face face = new CorridorGeometry.Face(
            CorridorGeometry.Axis.X, 1, 10, 5, 64, 64);
        assertFaceMatches(face);
    }

    @Test
    void zAxisFacePreviewEqualsBuildCells() {
        CorridorGeometry.Face face = new CorridorGeometry.Face(
            CorridorGeometry.Axis.Z, -1, 30, -2, 70, 70);
        assertFaceMatches(face);
    }

    @Test
    void climbingFacePreviewIncludesStepHeadroom() {
        CorridorGeometry.Face face = new CorridorGeometry.Face(
            CorridorGeometry.Axis.X, 1, 10, 5, 65, 64);
        assertFaceMatches(face);
        // 8.2p12 上台阶：通道 6 + 地板 3 + 背排 0（旧站位左右凸起不再生成）+ 头顶净空 12
        assertEquals(21, BaritoneBuildPlan.faceCells(face).size());
    }

    @Test
    void descendingFaceIncludesTopClearance() {
        CorridorGeometry.Face face = new CorridorGeometry.Face(
            CorridorGeometry.Axis.Z, 1, 30, -2, 63, 64);
        assertFaceMatches(face);
        // 下台阶：通道 6 + 地板 3 + 背排 3 + 新面顶上净空 6（两层 3 宽）
        assertEquals(18, BaritoneBuildPlan.faceCells(face).size());
    }

    @Test
    void climbingFaceDoesNotTargetPlayerStandCell() {
        CorridorGeometry.Face face = new CorridorGeometry.Face(
            CorridorGeometry.Axis.X, 1, 10, 5, 65, 64);
        boolean targetsPlayerCell = BaritoneBuildPlan.faceCells(face).stream()
            .anyMatch(c -> c.x() == 9 && c.y() == 64 && c.z() == 5);
        assertFalse(targetsPlayerCell, "上台阶背排中列是玩家站位，不能给 Builder/回退挖放目标");
        boolean targetsAnyOldPlaneFloor = BaritoneBuildPlan.faceCells(face).stream()
            .anyMatch(c -> c.x() == 9 && c.z() >= 4 && c.z() <= 6 && c.y() == 64 && c.floor());
        assertFalse(targetsAnyOldPlaneFloor, "上台阶旧站位的左右两格凸起也不能再作为地板目标");
    }

    @Test
    void everyFaceOfARealRouteMatches() {
        CorridorGeometry.Route route = CorridorGeometry.planRoute(2, 64, 2, 20, 70, 8);
        int ramps = 0;
        int flats = 0;
        for (CorridorGeometry.Face face : route.faces()) {
            assertFaceMatches(face);
            if (face.footY() > face.standY()) {
                ramps++;
            } else {
                flats++;
            }
        }
        assertTrue(ramps > 0, "这条路线应该有上台阶面");
        assertTrue(flats > 0, "这条路线应该有平面");
    }

    private void assertFaceMatches(CorridorGeometry.Face face) {
        Set<String> previewCells = new HashSet<>();
        Set<String> previewFloors = new HashSet<>();
        for (VaultPreviewLogic.Box box : VaultPreviewLogic.faceBoxes(face)) {
            for (int x = box.x1(); x < box.x2(); x++) {
                for (int y = box.y1(); y < box.y2(); y++) {
                    for (int z = box.z1(); z < box.z2(); z++) {
                        String key = x + "," + y + "," + z;
                        previewCells.add(key);
                        if (box.floor()) {
                            previewFloors.add(key);
                        }
                    }
                }
            }
        }

        Map<String, Boolean> buildCells = new LinkedHashMap<>();
        for (BaritoneBuildPlan.Cell cell : BaritoneBuildPlan.faceCells(face)) {
            buildCells.put(cell.x() + "," + cell.y() + "," + cell.z(), cell.floor());
        }

        assertEquals(buildCells.keySet(), previewCells, "预演格必须和施工格完全一致（位置）");

        Set<String> buildFloors = new HashSet<>();
        for (Map.Entry<String, Boolean> e : buildCells.entrySet()) {
            if (e.getValue()) {
                buildFloors.add(e.getKey());
            }
        }
        assertEquals(buildFloors, previewFloors, "地板格的颜色也要一致");
    }
}
