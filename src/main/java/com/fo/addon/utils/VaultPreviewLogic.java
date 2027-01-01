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
     * 宽×高通道、脚底一排地板、脚底后方支撑背排，台阶再加头顶净空。
     */
    public static List<Box> faceBoxes(CorridorGeometry.Face face) {
        List<Box> out = new ArrayList<>(4);
        int[] cols = face.columns();
        int lo = cols[0];
        int hi = cols[cols.length - 1];
        int x1;
        int x2;
        int z1;
        int z2;
        if (face.axis() == CorridorGeometry.Axis.X) {
            x1 = face.plane();
            x2 = face.plane() + 1;
            z1 = lo;
            z2 = hi + 1;
        } else {
            z1 = face.plane();
            z2 = face.plane() + 1;
            x1 = lo;
            x2 = hi + 1;
        }
        out.add(new Box(x1, face.footY() - 1, z1, x2, face.footY(), z2, true));
        out.add(new Box(x1, face.footY(), z1, x2, face.footY() + face.height(), z2, false));
        // 脚底后方这一排也画出来：下台阶/开放空间靠它给新地板当侧向支撑；
        // 8.2p12 起上台阶不再生成旧站位左右两格凸起，背排为空（与 backRowBlocks 一致）。
        for (int[] b : CorridorGeometry.backRowBlocks(face)) {
            out.add(new Box(b[0], b[1], b[2], b[0] + 1, b[1] + 1, b[2] + 1, true));
        }
        // 上台阶时 Builder 会多挖头顶一格，预演必须一起画，否则蓝框比实挖少。
        for (int[] b : CorridorGeometry.stepHeadroomBlocks(face)) {
            out.add(new Box(b[0], b[1], b[2], b[0] + 1, b[1] + 1, b[2] + 1, false));
        }
        // 8.2p12 直角转弯：外侧两列拐角补格不在主断面大框内，逐格画出空气/地板。
        for (CorridorGeometry.CornerCell c : face.corner().air()) {
            out.add(new Box(c.x(), c.y(), c.z(), c.x() + 1, c.y() + 1, c.z() + 1, false));
        }
        for (CorridorGeometry.CornerCell c : face.corner().floor()) {
            out.add(new Box(c.x(), c.y(), c.z(), c.x() + 1, c.y() + 1, c.z() + 1, true));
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
