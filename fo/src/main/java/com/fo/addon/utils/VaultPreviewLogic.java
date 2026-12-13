package com.fo.addon.utils;

import com.fo.addon.vault.CorridorGeometry;

import java.util.ArrayList;
import java.util.List;

/** 盾构机预先渲染的纯判定：已完成的格子不再画。 */
public final class VaultPreviewLogic {

    private VaultPreviewLogic() {
    }

    /** 一个预览方框；floor=true 用海晶灯颜色画，false 用待挖蓝框颜色画。 */
    public record Box(int x1, int y1, int z1, int x2, int y2, int z2, boolean floor) {
    }

    /**
     * 一面要画的所有方框，和 {@code BaritoneBuildPlan.faceCells} 是同一套格子：
     * 3×2 通道、脚底 3 格、脚底后方支撑 3 格，上台阶再加 6 格天花板。
     */
    public static List<Box> faceBoxes(CorridorGeometry.Face face) {
        List<Box> out = new ArrayList<>(4);
        int x1;
        int x2;
        int z1;
        int z2;
        if (face.axis() == CorridorGeometry.Axis.X) {
            x1 = face.plane();
            x2 = face.plane() + 1;
            z1 = face.center() - 1;
            z2 = face.center() + 2;
        } else {
            z1 = face.plane();
            z2 = face.plane() + 1;
            x1 = face.center() - 1;
            x2 = face.center() + 2;
        }
        out.add(new Box(x1, face.footY() - 1, z1, x2, face.footY(), z2, true));
        out.add(new Box(x1, face.footY(), z1, x2, face.footY() + 2, z2, false));
        // 脚底这一排也画出来：下台阶/开放空间靠它给新地板当侧向支撑。
        int back = face.plane() - face.dir();
        if (face.axis() == CorridorGeometry.Axis.X) {
            out.add(new Box(back, face.footY() - 1, z1, back + 1, face.footY(), z2, true));
        } else {
            out.add(new Box(x1, face.footY() - 1, back, x2, face.footY(), back + 1, true));
        }
        // 上台阶时 Builder 会多挖头顶一格，预演必须一起画，否则蓝框比实挖少。
        for (int[] b : CorridorGeometry.stepHeadroomBlocks(face)) {
            out.add(new Box(b[0], b[1], b[2], b[0] + 1, b[1] + 1, b[2] + 1, false));
        }
        return out;
    }

    /** 目标地板格已经是配置的地板方块时，隐藏该格预览。 */
    public static boolean hidePlacedFloor(String expectedBlockId, String actualBlockId) {
        return expectedBlockId != null && expectedBlockId.equals(actualBlockId);
    }

    /** 脚位和头位都已经是空气，说明这一柱 2 格高通道已经挖通。 */
    public static boolean hideFinishedColumn(boolean feetAir, boolean headAir) {
        return feetAir && headAir;
    }
}
