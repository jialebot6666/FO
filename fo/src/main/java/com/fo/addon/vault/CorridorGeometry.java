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
    /** 折返坡的横向振幅：3 宽通道之间留 1 格墙。 */
    private static final int RAMP_SIDE = 4;
    /** 折返坡每一段前进的长度。 */
    private static final int RAMP_FORWARD = 4;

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
            int right = axis == Axis.X ? center + dir : center - dir;
            return vaultAlong == plane && vaultLateral == right;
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

        /**
         * 这一段挖完、玩家实际落脚的那一格：下一段必须从这格continue，预演和施工共用，
         * 避免各自拿不同锚点把通道算歪。没有面时原地不动。
         */
        public int[] exitStand() {
            Face last = lastFace();
            if (last == null) {
                return new int[]{startX(), startY(), startZ()};
            }
            return CorridorGeometry.exitStand(last);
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
     * 规划一条从起点到宝库的路线。高度差不再有上限，也不再因为水平长度不够而拒绝：
     * 基础 L 形长度不够时，在前面接 90° 方波折返段，直到每一面最多升降 1 格。
     *
     * <p>两条候选：最后一段沿 X，或最后一段沿 Z。两条都能把宝库放到右列，
     * 取总长度更短的那条；总长一样时优先最后一段更长的那条（对线更稳）。
     */
    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz) {
        int deltaY = vy - sy;
        if (sx == vx && sz == vz) {
            if (deltaY == 0) {
                return new Route(List.of(), List.of(), sx, sz, sy, vx, vy, vz);
            }
            // 同一 XZ、不同 Y：用一条 3 段矩形回环把高差摊开，最后一面正好从西侧
            // 顶到宝库所在 X，宝库落在 +X 方向的右列（z=sz）。这样不再有垂直死路。
            List<Leg> loop = verticalLoop(sx, sz, deltaY);
            if (loop == null) return null;
            List<Leg> legs = withHeights(loop, sy, vy, totalLength(loop));
            List<Face> faces = new ArrayList<>();
            for (Leg leg : legs) appendFaces(faces, leg);
            return new Route(List.copyOf(legs), List.copyOf(faces), sx, sz, sy, vx, vy, vz);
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

        int need = Math.abs(deltaY);
        List<Leg> raw = chosen.legs();
        if (total < need) {
            raw = addRamp(sx, sz, vx, vz, need);
            if (raw == null) {
                return null;
            }
            total = totalLength(raw);
        }
        if (total < need) {
            return null;
        }

        List<Leg> legs = withHeights(raw, sy, vy, total);
        List<Face> faces = new ArrayList<>();
        for (Leg leg : legs) {
            appendFaces(faces, leg);
        }
        return new Route(List.copyOf(legs), List.copyOf(faces), sx, sz, sy, vx, vy, vz);
    }

    /**
     * 同 XZ 垂差的回环：向西 L 格 → 向北/南 1 格 → 向东 L 格回宝库 X。
     * 最后一段是 +X，固定 z = sz-1，右列正好是 z=sz 的宝库。
     */
    private static List<Leg> verticalLoop(int sx, int sz, int deltaY) {
        int need = Math.abs(deltaY);
        int l = Math.max(1, (need + 1) / 2);
        List<Leg> legs = new ArrayList<>(3);
        legs.add(new Leg(Axis.X, -1, sz, sx, sx - l, 0, 0));
        legs.add(new Leg(Axis.Z, -1, sx - l, sz, sz - 1, 0, 0));
        legs.add(new Leg(Axis.X, 1, sz - 1, sx - l, sx, 0, 0));
        return legs;
    }

    private static int totalLength(List<Leg> legs) {
        int n = 0;
        for (Leg leg : legs) {
            n += leg.length();
        }
        return n;
    }

    /**
     * 基础 L 形长度不够时，生成 90° 方波折返段，再从折返终点接一条到宝库的尾巴。
     *
     * <p>每一节是「侧移 +A → 前进 +B → 侧移 -A → 前进 +B」，三个 90° 弯，没有 180° 掉头；
     * 两条平行通道中心距 4 格，中间留 1 格墙，不会串道。高差越大就接越多节，
     * 直到「折返总长 + 尾巴长度」不小于高差；高度最后统一按面摊开。
     */
    private static List<Leg> addRamp(int sx, int sz, int vx, int vz, int need) {
        Axis forwardAxis = Math.abs(vx - sx) >= Math.abs(vz - sz) ? Axis.X : Axis.Z;
        int sign = forwardAxis == Axis.X ? Integer.compare(vx, sx) : Integer.compare(vz, sz);
        if (sign == 0) {
            forwardAxis = forwardAxis == Axis.X ? Axis.Z : Axis.X;
            sign = forwardAxis == Axis.X ? Integer.compare(vx, sx) : Integer.compare(vz, sz);
        }
        if (sign == 0) {
            return null;
        }

        List<Leg> detour = new ArrayList<>();
        int qx = sx;
        int qz = sz;
        int guard = 0;
        while (guard++ < 4096) {
            Leg last = detour.isEmpty() ? null : detour.get(detour.size() - 1);
            Option tail = chooseTail(qx, qz, vx, vz, last);
            if (tail != null && totalLength(detour) + tail.totalLength() >= need) {
                return concat(detour, tail.legs());
            }
            if (tail == null && detour.size() > 256) {
                return null;
            }
            if (forwardAxis == Axis.X) {
                detour.add(new Leg(Axis.Z, 1, qx, qz, qz + RAMP_SIDE, 0, 0));
                qz += RAMP_SIDE;
                detour.add(new Leg(Axis.X, sign, qz, qx, qx + sign * RAMP_FORWARD, 0, 0));
                qx += sign * RAMP_FORWARD;
                detour.add(new Leg(Axis.Z, -1, qx, qz, qz - RAMP_SIDE, 0, 0));
                qz -= RAMP_SIDE;
                detour.add(new Leg(Axis.X, sign, qz, qx, qx + sign * RAMP_FORWARD, 0, 0));
                qx += sign * RAMP_FORWARD;
            } else {
                detour.add(new Leg(Axis.X, 1, qz, qx, qx + RAMP_SIDE, 0, 0));
                qx += RAMP_SIDE;
                detour.add(new Leg(Axis.Z, sign, qx, qz, qz + sign * RAMP_FORWARD, 0, 0));
                qz += sign * RAMP_FORWARD;
                detour.add(new Leg(Axis.X, -1, qz, qx, qx - RAMP_SIDE, 0, 0));
                qx -= RAMP_SIDE;
                detour.add(new Leg(Axis.Z, sign, qx, qz, qz + sign * RAMP_FORWARD, 0, 0));
                qz += sign * RAMP_FORWARD;
            }
        }
        return null;
    }

    /**
     * 从折返终点接尾巴时，优先选不会沿上一段中心线原路折返的候选。
     * 两条候选都原路折返时返回 null，让调用方再加一节折返，换一个终点。
     */
    private static Option chooseTail(int qx, int qz, int vx, int vz, Leg last) {
        Option x = optionFinalX(qx, qz, vx, vz);
        Option z = optionFinalZ(qx, qz, vx, vz);
        Option safeX = startsReverse(last, x) ? null : x;
        Option safeZ = startsReverse(last, z) ? null : z;
        return choose(safeX, safeZ);
    }

    private static boolean startsReverse(Leg last, Option option) {
        if (last == null || option == null || option.legs().isEmpty()) {
            return false;
        }
        Leg first = option.legs().get(0);
        return first.axis() == last.axis()
            && first.fixed() == last.fixed()
            && first.dir() == -last.dir();
    }

    /** 合并首尾同轴、同向、同一条中心线的两段，避免把直路拆成两段。 */
    private static List<Leg> concat(List<Leg> first, List<Leg> second) {
        List<Leg> out = new ArrayList<>(first.size() + second.size());
        out.addAll(first);
        for (Leg next : second) {
            if (!out.isEmpty()) {
                Leg prev = out.get(out.size() - 1);
                if (prev.axis() == next.axis() && prev.dir() == next.dir()
                    && prev.fixed() == next.fixed() && prev.to() == next.from()) {
                    out.set(out.size() - 1, new Leg(prev.axis(), prev.dir(), prev.fixed(),
                        prev.from(), next.to(), prev.footY(), next.endFootY()));
                    continue;
                }
            }
            out.add(next);
        }
        return out;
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

    /**
     * 一面挖完后的实际落点：沿轴退一格，横向中列，脚在新的地板层。
     *
     * <p>和 {@link #standPos(Face)} 的区别只在 y：上台阶要跳进去、下台阶会掉进去，
     * 玩家最后都站在新地板 {@code footY} 上，不是开挖前的 {@code standY}。
     * 下一段从这里起算，预演和施工才对得上。
     */
    public static int[] exitStand(Face face) {
        int along = face.plane() - face.dir();
        int x = face.axis() == Axis.X ? along : face.center();
        int z = face.axis() == Axis.X ? face.center() : along;
        return new int[]{x, face.footY(), z};
    }

    /** 上一面的中列坐标（玩家应站的那一列）。 */
    public static int standLateral(Face face) {
        return face.center();
    }
}
