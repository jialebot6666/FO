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
    /** U 形绕行的侧移宽度：两条平行的 3 宽通道之间留 1 格墙。 */
    private static final int RAMP_SIDE = 4;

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
     * 规划一条从起点到宝库的路线。高度差不再有上限，也不再因为水平长度不够而拒绝。
     *
     * <p>优先用基础 L 形（1 个 90° 弯，最后一段是长直线）。只有 L 形长度不够摊开高差时，
     * 才在前面接一次 U 形绕行：一条长直线往反方向退出去、90° 侧移 4 格、再一条长直线
     * 往宝库方向走回来。整条路线最多 4 段、3 个 90° 弯，没有 180° 掉头，
     * 也不是每 4 格折一次的蛇形或一圈圈的螺旋。
     *
     * <p>两条候选：最后一段沿 X，或最后一段沿 Z。两条都能把宝库放到右列，
     * 取总长度更短的那条；总长一样时优先最后一段更长的那条（长直线更稳）。
     */
    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz) {
        int need = Math.abs(vy - sy);
        if (sx == vx && sz == vz) {
            if (need == 0) {
                return new Route(List.of(), List.of(), sx, sz, sy, vx, vy, vz);
            }
            // 水平重合、只有垂差：没有水平通道可以摊台阶，只能绕一个扁 U 上来。
            return build(sideLoop(sx, sz, need), sx, sy, sz, vx, vy, vz);
        }

        Option finalX = optionFinalX(sx, sz, vx, vz);
        Option finalZ = optionFinalZ(sx, sz, vx, vz);
        Option chosen = choose(finalX, finalZ);
        if (chosen == null) {
            return null;
        }

        List<Leg> raw = chosen.legs();
        if (totalLength(raw) < need) {
            raw = uTurn(sx, sz, vx, vz, need);
            if (raw == null || totalLength(raw) < need) {
                return null;
            }
        }
        return build(raw, sx, sy, sz, vx, vy, vz);
    }

    /** 摊高差 + 生成每一面。段数、拐弯数由 raw 决定，这里只负责按长度比例分配升降。 */
    private static Route build(List<Leg> raw, int sx, int sy, int sz, int vx, int vy, int vz) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        List<Leg> legs = withHeights(raw, sy, vy, totalLength(raw));
        List<Face> faces = new ArrayList<>();
        for (Leg leg : legs) {
            appendFaces(faces, leg);
        }
        return new Route(List.copyOf(legs), List.copyOf(faces), sx, sz, sy, vx, vy, vz);
    }

    /**
     * 起点与宝库水平重合、只有垂差时的扁 U：
     * 沿 +X 出去 a 格 → 90° 向 +Z 侧移 4 格 → 沿 -X 回来并越过 1 格 → 90° 向 -Z 顶进宝库。
     *
     * <p>4 段、3 个 90° 弯，两条长直线分别爬一半高差；最后一段固定列 x = sx-1，
     * 右列正好是 x = sx 的宝库。不是绕圈的螺旋，也不是来回折的蛇形。
     */
    private static List<Leg> sideLoop(int sx, int sz, int need) {
        int a = Math.max(1, (need - 2 * RAMP_SIDE + 1) / 2);
        List<Leg> legs = new ArrayList<>(4);
        legs.add(new Leg(Axis.X, 1, sz, sx, sx + a, 0, 0));
        legs.add(new Leg(Axis.Z, 1, sx + a, sz, sz + RAMP_SIDE, 0, 0));
        legs.add(new Leg(Axis.X, -1, sz + RAMP_SIDE, sx + a, sx - 1, 0, 0));
        legs.add(new Leg(Axis.Z, -1, sx - 1, sz + RAMP_SIDE, sz, 0, 0));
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
     * L 形长度摊不开高差时的绕行：一条长直线沿主轴反方向退出去 → 90° 侧移 {@link #RAMP_SIDE} 格
     * → 再一条长直线往宝库方向走回来，最后接标准 L 形尾巴。
     *
     * <p>整条路线最多 4 段、3 个 90° 弯，全程没有 180° 掉头，也没有一圈圈的螺旋。
     * 往反方向退出去的那段从最短开始试，够摊开高差就停，尽量少挖。
     */
    private static List<Leg> uTurn(int sx, int sz, int vx, int vz, int need) {
        Axis main = Math.abs(vx - sx) >= Math.abs(vz - sz) ? Axis.X : Axis.Z;
        int sign = main == Axis.X ? Integer.compare(vx, sx) : Integer.compare(vz, sz);
        if (sign == 0) {
            main = main == Axis.X ? Axis.Z : Axis.X;
            sign = main == Axis.X ? Integer.compare(vx, sx) : Integer.compare(vz, sz);
        }
        if (sign == 0) {
            return null;
        }
        int side = sideSign(sx, sz, vx, vz, main);

        for (int a = 2; a <= need + RAMP_SIDE * 2; a += 2) {
            List<Leg> prefix = new ArrayList<>(2);
            int px;
            int pz;
            if (main == Axis.X) {
                prefix.add(new Leg(Axis.X, -sign, sz, sx, sx - sign * a, 0, 0));
                px = sx - sign * a;
                prefix.add(new Leg(Axis.Z, side, px, sz, sz + side * RAMP_SIDE, 0, 0));
                pz = sz + side * RAMP_SIDE;
            } else {
                prefix.add(new Leg(Axis.Z, -sign, sx, sz, sz - sign * a, 0, 0));
                pz = sz - sign * a;
                prefix.add(new Leg(Axis.X, side, pz, sx, sx + side * RAMP_SIDE, 0, 0));
                px = sx + side * RAMP_SIDE;
            }
            Option tail = chooseTail(px, pz, vx, vz, prefix.get(prefix.size() - 1));
            if (tail == null) {
                continue;
            }
            List<Leg> all = concat(prefix, tail.legs());
            if (totalLength(all) >= need) {
                return all;
            }
        }
        return null;
    }

    /** 侧移方向：优先往宝库侧面反方向挪，避免侧移段直接从宝库那一列穿过去。 */
    private static int sideSign(int sx, int sz, int vx, int vz, Axis main) {
        int ball = main == Axis.X ? vz : vx;
        int from = main == Axis.X ? sz : sx;
        boolean plusHits = ball >= Math.min(from, from + RAMP_SIDE)
            && ball <= Math.max(from, from + RAMP_SIDE);
        boolean minusHits = ball >= Math.min(from, from - RAMP_SIDE)
            && ball <= Math.max(from, from - RAMP_SIDE);
        return minusHits && !plusHits ? 1 : -1;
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
     * 台阶过渡要多挖的头顶方块。
     *
     * <p>上台阶：跳跃时头会顶到两层高天花板，所以台阶前后各把中间那层再抬高一格
     * （面处 {@code footY+2}、站处 {@code standY+2}），给跳跃留 3 格净空。
     *
     * <p>下台阶：人先保持旧高度横向迈入新面，再往下掉；旧高度那层
     * （{@code footY+2}，也就是新面顶上那一格）必须也是空气，否则头会被挡住。
     * 站处本来就是 2 高通道，不需要额外处理。
     */
    public static List<int[]> stepHeadroomBlocks(Face face) {
        List<int[]> out = new ArrayList<>();
        if (face.footY() == face.standY()) {
            return out;
        }
        for (int col : face.columns()) {
            int x = face.axis() == Axis.X ? face.plane() : col;
            int z = face.axis() == Axis.X ? col : face.plane();
            out.add(new int[]{x, face.footY() + 2, z});
        }
        if (face.footY() > face.standY()) {
            int standPlane = face.plane() - face.dir();
            for (int col : face.columns()) {
                int x = face.axis() == Axis.X ? standPlane : col;
                int z = face.axis() == Axis.X ? col : standPlane;
                out.add(new int[]{x, face.standY() + 2, z});
            }
        }
        return out;
    }

    /**
     * 本面脚底后方那一排 3 格地板（给新地板当侧向支撑）。
     *
     * <p>上台阶时 {@code footY-1 == standY}，中列那格正好是玩家当前站位：
     * 玩家不离开就放不上方块，所以跳过中列，只保留两侧两格。
     * 平地/下台阶的背排都在玩家脚底以下，三格全部保留。
     */
    public static List<int[]> backRowBlocks(Face face) {
        List<int[]> out = new ArrayList<>(3);
        int back = face.plane() - face.dir();
        for (int column : face.columns()) {
            if (face.footY() > face.standY() && column == face.center()) {
                continue;
            }
            int x = face.axis() == Axis.X ? back : column;
            int z = face.axis() == Axis.X ? column : back;
            out.add(new int[]{x, face.footY() - 1, z});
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
     * 一面挖完后的实际落点：站进新面那一格（沿轴 = {@code plane}），横向中列，脚在新地板层
     * {@code footY}。
     *
     * <p>自写回退的 {@code tickAdvance} 会走到 {@code plane}、{@code footY} 才判定这一面完成；
     * 男中音 Builder 模式未必把玩家挪进来，下一段开头会用同一个坐标把玩家带过来。
     * 以前沿轴退一格（{@code plane - dir}）在下降段会指到上一面的地板块里，导致下一段锚点悬空/嵌墙，
     * 所以改用新面这一格。
     */
    public static int[] exitStand(Face face) {
        int x = face.axis() == Axis.X ? face.plane() : face.center();
        int z = face.axis() == Axis.X ? face.center() : face.plane();
        return new int[]{x, face.footY(), z};
    }

    /** 上一面的中列坐标（玩家应站的那一列）。 */
    public static int standLateral(Face face) {
        return face.center();
    }
}
