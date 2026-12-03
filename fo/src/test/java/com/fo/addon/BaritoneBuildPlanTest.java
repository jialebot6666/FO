package com.fo.addon;

import com.fo.addon.vault.BaritoneBuildPlan;
import com.fo.addon.vault.CorridorGeometry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BaritoneBuildPlanTest {

    @Test
    void xFaceIncludesFloorAndBackSupportRow() {
        CorridorGeometry.Face face = new CorridorGeometry.Face(
            CorridorGeometry.Axis.X, 1, 10, 5, 64, 64);
        List<BaritoneBuildPlan.Cell> cells = BaritoneBuildPlan.faceCells(face);

        assertEquals(12, cells.size());
        assertHas(cells, 10, 64, 5, false);
        assertHas(cells, 10, 65, 5, false);
        assertHas(cells, 10, 63, 4, true);
        assertHas(cells, 9, 63, 4, true);
    }

    @Test
    void zFaceIncludesFloorAndBackSupportRow() {
        CorridorGeometry.Face face = new CorridorGeometry.Face(
            CorridorGeometry.Axis.Z, -1, 30, -2, 70, 70);
        List<BaritoneBuildPlan.Cell> cells = BaritoneBuildPlan.faceCells(face);

        assertEquals(12, cells.size());
        assertHas(cells, -2, 70, 30, false);
        assertHas(cells, -1, 70, 30, false);
        assertHas(cells, -2, 69, 30, true);
        assertHas(cells, -2, 69, 31, true);
    }

    private void assertHas(List<BaritoneBuildPlan.Cell> cells, int x, int y, int z, boolean floor) {
        assertTrue(cells.stream().anyMatch(c -> c.x() == x && c.y() == y && c.z() == z
            && c.floor() == floor), "缺少格 " + x + "," + y + "," + z);
    }
}
