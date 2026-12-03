package com.fo.addon.vault;

import java.util.ArrayList;
import java.util.List;

/**
 * 把一面拆成男中音 Builder 要的格：3×2 通道、脚底地板、脚底后方那一排支撑。
 *
 * <p>只做坐标计算，不碰世界；BaritonePathManager 再按当前方块过滤。
 */
public final class BaritoneBuildPlan {
    private BaritoneBuildPlan() {
    }

    public record Cell(int x, int y, int z, boolean floor) {
    }

    public static List<Cell> faceCells(CorridorGeometry.Face face) {
        List<Cell> out = new ArrayList<>();
        for (int[] b : CorridorGeometry.faceBlocks(face)) {
            out.add(new Cell(b[0], b[1], b[2], false));
        }
        for (int[] b : CorridorGeometry.stepHeadroomBlocks(face)) {
            out.add(new Cell(b[0], b[1], b[2], false));
        }
        for (int[] b : CorridorGeometry.floorBlocks(face)) {
            out.add(new Cell(b[0], b[1], b[2], true));
        }
        int back = face.plane() - face.dir();
        for (int column : face.columns()) {
            if (face.axis() == CorridorGeometry.Axis.X) {
                out.add(new Cell(back, face.footY() - 1, column, true));
            } else {
                out.add(new Cell(column, face.footY() - 1, back, true));
            }
        }
        return out;
    }
}
