package com.fo.addon.vault;

import java.util.ArrayList;
import java.util.List;

/**
 * 宝库连廊的几何规划（纯逻辑，不依赖 Minecraft 运行时，可单测）。
 *
 * <p>v6 规格：通道固定 <b>3 格宽、2 格高</b>，宝库永远落在前进方向的<b>右手列</b>；
 * 挖到宝库那一层不停，宝库格跳过，继续往前。通道按 L 形走：先沿一个轴把横向位置对到
 * 宝库右列，再沿另一个轴一路挖到宝库所在平面。
 *
 * <p>坐标约定：{@link Face#plane()} 是这一面所在方块的坐标；玩家站在 plane - dir 那一格。
 * {@link Face#center()} 是三列里的中间列，三列是 center-1 / center / center+1。
 */
public final class CorridorGeometry {

    /** 通道宽度（格）。 */
    public static final int WIDTH = 3;
    /** 通道净高（格）。 */
    public static final int HEIGHT = 2;
    /** 一级台阶只允许 1 格。 */
    public static final int MAX_STEP_PER_BLOCK = 1;
    /** 高度差上限。 */
    public static final int MAX_LEVEL_DIFF = 16;

    public enum Axis {
        X, Z
    }

    /** 一面墙：垂直于 axis、位于 plane，三列以 center 为中列，脚层 footY。 */
    public record Face(Axis axis, int dir, int plane, int center, int footY, int standY) {

        public int[] columns() {
            return new int[]{center - 1, center, center + 1};
        }

        public int along(int x, int z) {
            return axis == Axis.X ? x : z;
        }

        public int lateral(int x, int z) {
            return axis == Axis.X ? z : x;
        }

        public boolean containsColumn(int lateral) {
            return lateral >= center - 1 && lateral <= center + 1;
        }

        /** 宝库是否正好落在这一面的右列（到站判定的几何部分）。 */
        public boolean hasVaultOnRight(int vaultX, int vaultZ) {
            int vaultLateral = axis == Axis.X ? vaultZ : vaultX;
            int vaultAlong = axis == Axis.X ? vaultX : vaultZ;
            return vaultAlong == plane && vaultLateral == center + 1;
        }
    }

    /** 一段直线通道。fixed 是横向固定坐标（X 轴段是 z，Z 轴段是 x）。 */
    public record Leg(Axis axis, int dir, int fixed, int from, int to, int footY, int endFootY) {

        public int length() {
            return Math.abs(to - from);
        }

        public int steps() {
            return Math.abs(endFootY - footY);
        }
    }

    public record Route(List<Leg> legs, List<Face> faces, int startX, int startZ, int startY,
                        int vaultX, int vaultY, int vaultZ) {

        public int length() {
            return faces.size();
        }

        public Face lastFace() {
            return faces.isEmpty() ? null : faces.get(faces.size() - 1);
        }
    }

    private CorridorGeometry() {
    }

    /**
     * 让宝库落在右列时，三列的中列坐标。
     *
     * <p>面朝 +X 右手是 +Z，所以中列 = 宝库 z - 1；面朝 -X 右手是 -Z，中列 = 宝库 z + 1；
     * Z 轴同理，只是换成 x。
     */
    public static int rightCenter(Axis axis, int dir, int vaultLateral) {
        if (axis == Axis.X) {
            return dir > 0 ? vaultLateral - 1 : vaultLateral + 1;
        }
        return dir > 0 ? vaultLateral + 1 : vaultLateral - 1;
    }

    /**
     * 规划一条 L 形路线。返回 null 表示不支持（高差超过 16，或坡度不够）。
     *
     * <p>两条候选：最后一段沿 X，或最后一段沿 Z。两条都能把宝库放到右列，
     * 取总长度更短的那条；总长一样时优先最后一段更长的那条（对线更稳）。
     */
    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz) {
        int deltaY = vy - sy;
        if (Math.abs(deltaY) > MAX_LEVEL_DIFF) {
            return null;
        }
        if (sx == vx && sz == vz) {
            return deltaY == 0
                ? new Route(List.of(), List.of(), sx, sz, sy, vx, vy, vz)
                : null;
        }

        Option finalX = optionFinalX(sx, sz, vx, vz);
        Option finalZ = optionFinalZ(sx, sz, vx, vz);
        Option chosen = choose(finalX, finalZ);
        if (chosen == null) {
            return null;
        }

        int total = chosen.totalLength();
        if (total == 0) {
            return deltaY == 0
                ? new Route(List.of(), List.of(), sx, sz, sy, vx, vy, vz)
                : null;
        }
        // 45° 台阶的硬约束：水平每走 1 格最多抬 1 格，坡度不够直接判不支持
        if (Math.abs(deltaY) > total) {
            return null;
        }

        List<Leg> legs = withHeights(chosen.legs(), sy, vy, total);
        List<Face> faces = new ArrayList<>();
        for (Leg leg : legs) {
            appendFaces(faces, leg);
        }
        return new Route(List.copyOf(legs), List.copyOf(faces), sx, sz, sy, vx, vy, vz);
    }

    private record Option(List<Leg> legs) {

        int totalLength() {
            int n = 0;
            for (Leg leg : legs) {
                n += leg.length();
            }
            return n;
        }

        int finalLength() {
            return legs.isEmpty() ? 0 : legs.get(legs.size() - 1).length();
        }
    }

    private static Option optionFinalX(int sx, int sz, int vx, int vz) {
        int dirX = Integer.compare(vx, sx);
        if (dirX == 0) {
            return null;
        }
        int centerZ = rightCenter(Axis.X, dirX, vz);
        List<Leg> legs = new ArrayList<>(2);
        if (centerZ != sz) {
            legs.add(new Leg(Axis.Z, Integer.compare(centerZ, sz), sx, sz, centerZ, 0, 0));
        }
        legs.add(new Leg(Axis.X, dirX, centerZ, sx, vx, 0, 0));
        return new Option(legs);
    }

    private static Option optionFinalZ(int sx, int sz, int vx, int vz) {
        int dirZ = Integer.compare(vz, sz);
        if (dirZ == 0) {
            return null;
        }
        int centerX = rightCenter(Axis.Z, dirZ, vx);
        List<Leg> legs = new ArrayList<>(2);
        if (centerX != sx) {
            legs.add(new Leg(Axis.X, Integer.compare(centerX, sx), sz, sx, centerX, 0, 0));
        }
        legs.add(new Leg(Axis.Z, dirZ, centerX, sz, vz, 0, 0));
        return new Option(legs);
    }

    private static Option choose(Option a, Option b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        if (a.finalLength() == 0 && b.finalLength() > 0) {
            return b;
        }
        if (b.finalLength() == 0 && a.finalLength() > 0) {
            return a;
        }
        if (a.totalLength() != b.totalLength()) {
            return a.totalLength() < b.totalLength() ? a : b;
        }
        return a.finalLength() >= b.finalLength() ? a : b;
    }

    /** 把总高差按长度比例摊到各段，段内再按格摊开。 */
    private static List<Leg> withHeights(List<Leg> raw, int startY, int endY, int total) {
        int steps = Math.abs(endY - startY);
        int sign = Integer.signum(endY - startY);
        List<Leg> out = new ArrayList<>(raw.size());
        int foot = startY;
        int consumed = 0;
        for (int i = 0; i < raw.size(); i++) {
            Leg leg = raw.get(i);
            int endFoot;
            if (i == raw.size() - 1) {
                endFoot = endY;
            } else {
                consumed += leg.length();
                int climbed = total == 0 ? 0 : (int) ((long) steps * consumed / total);
                endFoot = startY + sign * climbed;
            }
            out.add(new Leg(leg.axis(), leg.dir(), leg.fixed(), leg.from(), leg.to(), foot, endFoot));
            foot = endFoot;
        }
        return out;
    }

    private static void appendFaces(List<Face> out, Leg leg) {
        int len = leg.length();
        if (len == 0) {
            return;
        }
        int steps = leg.steps();
        int sign = Integer.signum(leg.endFootY() - leg.footY());
        for (int d = 1; d <= len; d++) {
            int plane = leg.from() + leg.dir() * d;
            int foot = leg.footY() + sign * (int) ((long) d * steps / len);
            int stand = leg.footY() + sign * (int) ((long) (d - 1) * steps / len);
            out.add(new Face(leg.axis(), leg.dir(), plane, leg.fixed(), foot, stand));
        }
    }

    /** 面里 6 个待挖方块的坐标（x,y,z 三元组），顺序：上排三块、下排三块。 */
    public static List<int[]> faceBlocks(Face face) {
        List<int[]> out = new ArrayList<>(6);
        for (int dy = HEIGHT - 1; dy >= 0; dy--) {
            for (int col : face.columns()) {
                int x = face.axis() == Axis.X ? face.plane() : col;
                int z = face.axis() == Axis.X ? col : face.plane();
                out.add(new int[]{x, face.footY() + dy, z});
            }
        }
        return out;
    }

    /** 面下方 3 个地板方块。 */
    public static List<int[]> floorBlocks(Face face) {
        List<int[]> out = new ArrayList<>(WIDTH);
        for (int col : face.columns()) {
            int x = face.axis() == Axis.X ? face.plane() : col;
            int z = face.axis() == Axis.X ? col : face.plane();
            out.add(new int[]{x, face.footY() - 1, z});
        }
        return out;
    }

    /**
     * 上台阶要多挖的头顶方块：台阶前后各把中间那层再抬高一格，给跳跃留 3 格净空。
     * 下台阶不需要（人往下掉）。
     */
    public static List<int[]> stepHeadroomBlocks(Face face) {
        List<int[]> out = new ArrayList<>();
        if (face.footY() <= face.standY()) {
            return out;
        }
        for (int col : face.columns()) {
            int x = face.axis() == Axis.X ? face.plane() : col;
            int z = face.axis() == Axis.X ? col : face.plane();
            out.add(new int[]{x, face.footY() + 2, z});
        }
        int standPlane = face.plane() - face.dir();
        for (int col : face.columns()) {
            int x = face.axis() == Axis.X ? standPlane : col;
            int z = face.axis() == Axis.X ? col : standPlane;
            out.add(new int[]{x, face.standY() + 2, z});
        }
        return out;
    }

    /** 上一面完成后的落脚点（用于走位和校验）。 */
    public static int[] standPos(Face face) {
        int along = face.plane() - face.dir();
        int x = face.axis() == Axis.X ? along : face.center();
        int z = face.axis() == Axis.X ? face.center() : along;
        return new int[]{x, face.standY(), z};
    }

    /** 上一面的中列坐标（玩家应站的那一列）。 */
    public static int standLateral(Face face) {
        return face.center();
    }
}
