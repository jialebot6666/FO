package com.fo.addon.vault;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;


/** 连廊几何：楼梯塔/拐角补格/几何占用（纯逻辑，由 CorridorGeometry 委托）。 */
public final class CorridorGeometryPlan {
    private CorridorGeometryPlan() {}

    static List<CorridorGeometry.Route> towerCandidates(int sx, int sy, int sz, int vx, int vy, int vz,
                                                        CorridorGeometry.TargetMode mode, CorridorGeometry.Spec spec) {
        int need = Math.abs(vy - sy);
        if (need == 0) {
            return List.of();
        }
        List<CorridorGeometry.Route> out = new ArrayList<>();
        for (CorridorGeometry.Axis axis : CorridorGeometry.Axis.values()) {
            for (int dir = -1; dir <= 1; dir += 2) {
                for (int side = -1; side <= 1; side += 2) {
                    // 塔前先平走 2 格，离开上一段通道/宝库，再从起点一侧开始上下楼梯。
                    int lead = 2;
                    int ax = sx + (axis == CorridorGeometry.Axis.X ? dir * lead : 0);
                    int az = sz + (axis == CorridorGeometry.Axis.Z ? dir * lead : 0);
                    List<CorridorGeometry.Leg> tower = towerLegs(ax, sy, az, vy, axis, dir, side);
                    int qx = axis == CorridorGeometry.Axis.X ? ax : ax + side * CorridorGeometry.RAMP_SIDE;
                    int qz = axis == CorridorGeometry.Axis.X ? az + side * CorridorGeometry.RAMP_SIDE : az;
                    CorridorGeometry.Leg leadLeg = axis == CorridorGeometry.Axis.X
                        ? new CorridorGeometry.Leg(CorridorGeometry.Axis.X, dir, sz, sx, ax, sy, sy)
                        : new CorridorGeometry.Leg(CorridorGeometry.Axis.Z, dir, sx, sz, az, sy, sy);
                    List<CorridorGeometry.Option> tails = new ArrayList<>(2);
                    CorridorGeometry.Option tx = optionFinalX(qx, qz, vx, vz, mode);
                    CorridorGeometry.Option tz = optionFinalZ(qx, qz, vx, vz, mode);
                    if (tx != null) tails.add(tx);
                    if (tz != null) tails.add(tz);
                    for (CorridorGeometry.Option tail : tails) {
                        List<CorridorGeometry.Leg> all = new ArrayList<>(1 + tower.size() + tail.legs().size());
                        all.add(leadLeg);
                        all.addAll(tower);
                        for (CorridorGeometry.Leg leg : tail.legs()) {
                            all.add(new CorridorGeometry.Leg(leg.axis(), leg.dir(), leg.fixed(), leg.from(), leg.to(), vy, vy));
                        }
                        CorridorGeometry.Route candidate = CorridorGeometry.routeFromLegs(all, sx, sy, sz, vx, vy, vz, mode, spec);
                        if (CorridorGeometry.validRoute(candidate, sx, sy, sz, vx, vy, vz)) {
                            out.add(candidate);
                        }
                    }
                }
            }
        }
        return out;
    }

    static List<CorridorGeometry.Leg> towerLegs(int sx, int sy, int sz, int vy, CorridorGeometry.Axis axis, int dir, int side) {
        int need = Math.abs(vy - sy);
        int sign = Integer.signum(vy - sy);
        int length = (need + 1) / 2;
        int firstSteps = length;
        int secondSteps = need - firstSteps;
        int middleY = sy + sign * firstSteps;
        List<CorridorGeometry.Leg> legs = new ArrayList<>(3);
        if (axis == CorridorGeometry.Axis.X) {
            int xEnd = sx + dir * length;
            legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.X, dir, sz, sx, xEnd, sy, middleY));
            legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.Z, side, xEnd, sz, sz + side * CorridorGeometry.RAMP_SIDE, middleY, middleY));
            legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.X, -dir, sz + side * CorridorGeometry.RAMP_SIDE, xEnd, sx, middleY, vy));
            if (secondSteps < 0) {
                return List.of();
            }
        } else {
            int zEnd = sz + dir * length;
            legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.Z, dir, sx, sz, zEnd, sy, middleY));
            legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.X, side, zEnd, sx, sx + side * CorridorGeometry.RAMP_SIDE, middleY, middleY));
            legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.Z, -dir, sx + side * CorridorGeometry.RAMP_SIDE, zEnd, sz, middleY, vy));
        }
        // 第二段爬 secondSteps 级（偶数时与第一段相同；奇数时少 1 级），第一段已用完 firstSteps 级。
        // withStairsFirst 会按段内 step 数在段首做台阶，所以这里直接返回带高差的 legs。
        CorridorGeometry.Leg last = legs.get(2);
        if (Math.abs(last.endFootY() - last.footY()) != secondSteps) {
            return List.of();
        }
        return legs;
    }

    /**
     * 起点与宝库水平重合、只有垂差时的扁 U：
     * 沿 +X 出去 a 格 → 90° 向 +Z 侧移 4 格 → 沿 -X 回来并越过 1 格 → 90° 向 -Z 顶进宝库。
     *
     * <p>4 段、3 个 90° 弯，两条长直线分别爬一半高差；最后一段固定列 x = sx-1，
     * 右列正好是 x = sx 的宝库。不是绕圈的螺旋，也不是来回折的蛇形。
     */
    static List<CorridorGeometry.Leg> sideLoop(int sx, int sz, int need) {
        int a = Math.max(1, (need - 2 * CorridorGeometry.RAMP_SIDE + 1) / 2);
        List<CorridorGeometry.Leg> legs = new ArrayList<>(4);
        legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.X, 1, sz, sx, sx + a, 0, 0));
        legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.Z, 1, sx + a, sz, sz + CorridorGeometry.RAMP_SIDE, 0, 0));
        legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.X, -1, sz + CorridorGeometry.RAMP_SIDE, sx + a, sx - 1, 0, 0));
        legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.Z, -1, sx - 1, sz + CorridorGeometry.RAMP_SIDE, sz, 0, 0));
        return legs;
    }

    static int totalLength(List<CorridorGeometry.Leg> legs) {
        int n = 0;
        for (CorridorGeometry.Leg leg : legs) {
            n += leg.length();
        }
        return n;
    }

    /**
     * L 形长度摊不开高差时的绕行：一条长直线沿主轴反方向退出去 → 90° 侧移 {@link #CorridorGeometry.RAMP_SIDE} 格
     * → 再一条长直线往宝库方向走回来，最后接标准 L 形尾巴。
     *
     * <p>整条路线最多 4 段、3 个 90° 弯，全程没有 180° 掉头，也没有一圈圈的螺旋。
     * 往反方向退出去的那段从最短开始试，够摊开高差就停，尽量少挖。
     */
    static List<CorridorGeometry.Leg> uTurn(int sx, int sz, int vx, int vz, int need) {
        CorridorGeometry.Axis main = Math.abs(vx - sx) >= Math.abs(vz - sz) ? CorridorGeometry.Axis.X : CorridorGeometry.Axis.Z;
        int sign = main == CorridorGeometry.Axis.X ? Integer.compare(vx, sx) : Integer.compare(vz, sz);
        if (sign == 0) {
            main = main == CorridorGeometry.Axis.X ? CorridorGeometry.Axis.Z : CorridorGeometry.Axis.X;
            sign = main == CorridorGeometry.Axis.X ? Integer.compare(vx, sx) : Integer.compare(vz, sz);
        }
        if (sign == 0) {
            return null;
        }
        int side = sideSign(sx, sz, vx, vz, main);

        for (int a = 2; a <= need + CorridorGeometry.RAMP_SIDE * 2; a += 2) {
            List<CorridorGeometry.Leg> prefix = new ArrayList<>(2);
            int px;
            int pz;
            if (main == CorridorGeometry.Axis.X) {
                prefix.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.X, -sign, sz, sx, sx - sign * a, 0, 0));
                px = sx - sign * a;
                prefix.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.Z, side, px, sz, sz + side * CorridorGeometry.RAMP_SIDE, 0, 0));
                pz = sz + side * CorridorGeometry.RAMP_SIDE;
            } else {
                prefix.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.Z, -sign, sx, sz, sz - sign * a, 0, 0));
                pz = sz - sign * a;
                prefix.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.X, side, pz, sx, sx + side * CorridorGeometry.RAMP_SIDE, 0, 0));
                px = sx + side * CorridorGeometry.RAMP_SIDE;
            }
            CorridorGeometry.Option tail = chooseTail(px, pz, vx, vz, prefix.get(prefix.size() - 1));
            if (tail == null) {
                continue;
            }
            List<CorridorGeometry.Leg> all = concat(prefix, tail.legs());
            if (totalLength(all) >= need) {
                return all;
            }
        }
        return null;
    }

    /** 侧移方向：优先往宝库侧面反方向挪，避免侧移段直接从宝库那一列穿过去。 */
    static int sideSign(int sx, int sz, int vx, int vz, CorridorGeometry.Axis main) {
        int ball = main == CorridorGeometry.Axis.X ? vz : vx;
        int from = main == CorridorGeometry.Axis.X ? sz : sx;
        boolean plusHits = ball >= Math.min(from, from + CorridorGeometry.RAMP_SIDE)
            && ball <= Math.max(from, from + CorridorGeometry.RAMP_SIDE);
        boolean minusHits = ball >= Math.min(from, from - CorridorGeometry.RAMP_SIDE)
            && ball <= Math.max(from, from - CorridorGeometry.RAMP_SIDE);
        return minusHits && !plusHits ? 1 : -1;
    }

    /**
     * 从折返终点接尾巴时，优先选不会沿上一段中心线原路折返的候选。
     * 两条候选都原路折返时返回 null，让调用方再加一节折返，换一个终点。
     */
    static CorridorGeometry.Option chooseTail(int qx, int qz, int vx, int vz, CorridorGeometry.Leg last) {
        CorridorGeometry.Option x = optionFinalX(qx, qz, vx, vz);
        CorridorGeometry.Option z = optionFinalZ(qx, qz, vx, vz);
        CorridorGeometry.Option safeX = startsReverse(last, x) ? null : x;
        CorridorGeometry.Option safeZ = startsReverse(last, z) ? null : z;
        return choose(safeX, safeZ);
    }

    static boolean startsReverse(CorridorGeometry.Leg last, CorridorGeometry.Option option) {
        if (last == null || option == null || option.legs().isEmpty()) {
            return false;
        }
        CorridorGeometry.Leg first = option.legs().get(0);
        return first.axis() == last.axis()
            && first.fixed() == last.fixed()
            && first.dir() == -last.dir();
    }

    /** 合并首尾同轴、同向、同一条中心线的两段，避免把直路拆成两段。 */
    static List<CorridorGeometry.Leg> concat(List<CorridorGeometry.Leg> first, List<CorridorGeometry.Leg> second) {
        List<CorridorGeometry.Leg> out = new ArrayList<>(first.size() + second.size());
        out.addAll(first);
        for (CorridorGeometry.Leg next : second) {
            if (!out.isEmpty()) {
                CorridorGeometry.Leg prev = out.get(out.size() - 1);
                if (prev.axis() == next.axis() && prev.dir() == next.dir()
                    && prev.fixed() == next.fixed() && prev.to() == next.from()) {
                    out.set(out.size() - 1, new CorridorGeometry.Leg(prev.axis(), prev.dir(), prev.fixed(),
                        prev.from(), next.to(), prev.footY(), next.endFootY()));
                    continue;
                }
            }
            out.add(next);
        }
        return out;
    }


    static CorridorGeometry.Option optionFinalX(int sx, int sz, int vx, int vz) {
        return optionFinalX(sx, sz, vx, vz, CorridorGeometry.TargetMode.VAULT);
    }

    static CorridorGeometry.Option optionFinalX(int sx, int sz, int vx, int vz, CorridorGeometry.TargetMode mode) {
        int dirX = Integer.compare(vx, sx);
        if (dirX == 0) {
            return null;
        }
        int centerZ = CorridorGeometry.finalCenter(CorridorGeometry.Axis.X, dirX, vz, mode);
        List<CorridorGeometry.Leg> legs = new ArrayList<>(2);
        if (centerZ != sz) {
            legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.Z, Integer.compare(centerZ, sz), sx, sz, centerZ, 0, 0));
        }
        legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.X, dirX, centerZ, sx, vx, 0, 0));
        return new CorridorGeometry.Option(legs);
    }

    static CorridorGeometry.Option optionFinalZ(int sx, int sz, int vx, int vz) {
        return optionFinalZ(sx, sz, vx, vz, CorridorGeometry.TargetMode.VAULT);
    }

    static CorridorGeometry.Option optionFinalZ(int sx, int sz, int vx, int vz, CorridorGeometry.TargetMode mode) {
        int dirZ = Integer.compare(vz, sz);
        if (dirZ == 0) {
            return null;
        }
        int centerX = CorridorGeometry.finalCenter(CorridorGeometry.Axis.Z, dirZ, vx, mode);
        List<CorridorGeometry.Leg> legs = new ArrayList<>(2);
        if (centerX != sx) {
            legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.X, Integer.compare(centerX, sx), sz, sx, centerX, 0, 0));
        }
        legs.add(new CorridorGeometry.Leg(CorridorGeometry.Axis.Z, dirZ, centerX, sz, vz, 0, 0));
        return new CorridorGeometry.Option(legs);
    }

    static CorridorGeometry.Option choose(CorridorGeometry.Option a, CorridorGeometry.Option b) {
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
    static List<CorridorGeometry.Leg> withHeights(List<CorridorGeometry.Leg> raw, int startY, int endY, int total) {
        int steps = Math.abs(endY - startY);
        int sign = Integer.signum(endY - startY);
        List<CorridorGeometry.Leg> out = new ArrayList<>(raw.size());
        int foot = startY;
        int consumed = 0;
        for (int i = 0; i < raw.size(); i++) {
            CorridorGeometry.Leg leg = raw.get(i);
            int endFoot;
            if (i == raw.size() - 1) {
                endFoot = endY;
            } else {
                consumed += leg.length();
                int climbed = total == 0 ? 0 : (int) ((long) steps * consumed / total);
                endFoot = startY + sign * climbed;
            }
            out.add(new CorridorGeometry.Leg(leg.axis(), leg.dir(), leg.fixed(), leg.from(), leg.to(), foot, endFoot));
            foot = endFoot;
        }
        return out;
    }

    static void appendFaces(List<CorridorGeometry.Face> out, CorridorGeometry.Leg leg, CorridorGeometry.Spec spec) {
        int len = leg.length();
        if (len == 0) {
            return;
        }
        int steps = leg.steps();
        int sign = Integer.signum(leg.endFootY() - leg.footY());
        for (int d = 1; d <= len; d++) {
            int plane = leg.from() + leg.dir() * d;
            // 台阶集中在段首：前 steps 面逐级上下，后面的面平直。
            int foot = leg.footY() + sign * Math.min(steps, d);
            int stand = leg.footY() + sign * Math.min(steps, d - 1);
            out.add(new CorridorGeometry.Face(leg.axis(), leg.dir(), plane, leg.fixed(), foot, stand,
                spec.width(), spec.height()));
        }
    }

    // ==================== 路线占用（防两段通道叠层冲突） ====================

    /**
     * 一条路线会改动哪些格子：
     * air = 要挖空的通道/台阶头顶净空；solid = 要铺的地板/背排支撑。
     *
     * <p>两段路线冲突的判定：新路线要挖空的格子压在旧路线的实心格（地板）上，
     * 或新路线要铺的实心格压在旧路线的空气格上。空气压空气=共用/拐角，实心压实心=同一地板，均允许。
     */

    public static CorridorGeometry.Footprint footprint(CorridorGeometry.Route route) {
        CorridorGeometry.Footprint footprint = new CorridorGeometry.Footprint();
        if (route == null) {
            return footprint;
        }
        for (CorridorGeometry.Face face : route.faces()) {
            for (int[] b : faceBlocks(face)) {
                footprint.air.add(pack(b[0], b[1], b[2]));
            }
            for (int[] b : stepHeadroomBlocks(face)) {
                footprint.air.add(pack(b[0], b[1], b[2]));
            }
            for (int[] b : floorBlocks(face)) {
                footprint.solid.add(pack(b[0], b[1], b[2]));
            }
            for (int[] b : backRowBlocks(face)) {
                footprint.solid.add(pack(b[0], b[1], b[2]));
            }
        }
        return footprint;
    }

    static boolean collides(CorridorGeometry.Route candidate, List<CorridorGeometry.Footprint> previous) {
        if (previous == null || previous.isEmpty()) {
            return false;
        }
        CorridorGeometry.Footprint footprint = footprint(candidate);
        for (CorridorGeometry.Footprint other : previous) {
            if (footprint.conflicts(other)) {
                return true;
            }
        }
        return false;
    }

    static long pack(int x, int y, int z) {
        return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
    }

    /** 本面基础 宽×高 待挖方块（不含拐角补格）；供 cornerFillBetween 计算补格时避免递归。 */
    static List<int[]> baseFaceBlocks(CorridorGeometry.Face face) {
        List<int[]> out = new ArrayList<>(face.width() * face.height());
        for (int dy = face.height() - 1; dy >= 0; dy--) {
            for (int col : face.columns()) {
                int x = face.axis() == CorridorGeometry.Axis.X ? face.plane() : col;
                int z = face.axis() == CorridorGeometry.Axis.X ? col : face.plane();
                out.add(new int[]{x, face.footY() + dy, z});
            }
        }
        return out;
    }

    /**
     * 面里待挖成空气的方块坐标（x,y,z 三元组）：基础 3×2（顺序上排三块、下排三块），
     * 转弯面再追加 {@link CorridorGeometry.Face#corner()} 里外侧两列的拐角空气（含台阶净空）。
     */
    public static List<int[]> faceBlocks(CorridorGeometry.Face face) {
        List<int[]> out = baseFaceBlocks(face);
        for (CorridorGeometry.CornerCell cell : face.corner().air()) {
            out.add(cell.array());
        }
        return out;
    }

    /** 本面基础 宽 格主地板（不含拐角补格）。 */
    static List<int[]> baseFloorBlocks(CorridorGeometry.Face face) {
        List<int[]> out = new ArrayList<>(face.width());
        for (int col : face.columns()) {
            int x = face.axis() == CorridorGeometry.Axis.X ? face.plane() : col;
            int z = face.axis() == CorridorGeometry.Axis.X ? col : face.plane();
            out.add(new int[]{x, face.footY() - 1, z});
        }
        return out;
    }

    /** 面下方主地板 3 格；转弯面再追加 {@link CorridorGeometry.Face#corner()} 里缺失的外侧地板块。 */
    public static List<int[]> floorBlocks(CorridorGeometry.Face face) {
        List<int[]> out = baseFloorBlocks(face);
        for (CorridorGeometry.CornerCell cell : face.corner().floor()) {
            out.add(cell.array());
        }
        return out;
    }

    /**
     * 台阶过渡要多挖的头顶方块。
     *
     * <p>8.2p5 起阶梯净空整体加高一层，给跳跃/迈步留 4 格净空，不再顶头：
     * 原来的 3 宽净空层保留，再向上一层同样补 3 宽空气。
     *
     * <p>上台阶：新面处补 {@code footY+2、footY+3}，旧站位处补 {@code standY+2、standY+3}，
     * 台阶前后都是 4 格高；下台阶：新面处补 {@code footY+2、footY+3}，
     * 人从旧高度迈入再下落时，新面上方有足够的 4 格净空。
     * 预演、男中音施工、自写回退和完成校验都只读这一份定义，保证四处一致。
     */
    public static List<int[]> stepHeadroomBlocks(CorridorGeometry.Face face) {
        List<int[]> out = new ArrayList<>();
        if (face.footY() == face.standY()) {
            return out;
        }
        // 台阶头顶净空 = 净高 H 之上再补 2 层：H=2 时总高 4 格，H=3 时总高 5 格。
        int base = face.height();
        int top = base + 1;
        for (int lift = base; lift <= top; lift++) {
            for (int col : face.columns()) {
                int x = face.axis() == CorridorGeometry.Axis.X ? face.plane() : col;
                int z = face.axis() == CorridorGeometry.Axis.X ? col : face.plane();
                out.add(new int[]{x, face.footY() + lift, z});
            }
        }
        // 上台阶的旧站位同样再抬 2 层（相对 standY）。
        if (face.footY() > face.standY()) {
            int standPlane = face.plane() - face.dir();
            for (int lift = base; lift <= top; lift++) {
                for (int col : face.columns()) {
                    int x = face.axis() == CorridorGeometry.Axis.X ? standPlane : col;
                    int z = face.axis() == CorridorGeometry.Axis.X ? col : standPlane;
                    out.add(new int[]{x, face.standY() + lift, z});
                }
            }
        }
        return out;
    }

    /**
     * 本面脚底后方那一排地板（给新地板当侧向支撑）。
     *
     * <p>8.2p12：上台阶时旧站位左右两格（footY-1 == standY）会在地面上各凸起一块，
     * 让预演/成品看起来高-低-高。现在上台阶完全不再生成/铺设背排，只保留新面三列齐平的主地板；
     * 空腔里新地板需要支撑时由施工侧按需临时搭支撑，不再作为永久目标。
     * 平地和下台阶的背排都在玩家脚底以下，三格仍全部保留。
     */
    public static List<int[]> backRowBlocks(CorridorGeometry.Face face) {
        if (face.footY() > face.standY()) {
            return List.of();
        }
        List<int[]> out = new ArrayList<>(face.width());
        int back = face.plane() - face.dir();
        for (int column : face.columns()) {
            int x = face.axis() == CorridorGeometry.Axis.X ? back : column;
            int z = face.axis() == CorridorGeometry.Axis.X ? column : back;
            out.add(new int[]{x, face.footY() - 1, z});
        }
        return out;
    }

    /** 上一面完成后的落脚点（用于走位和校验）。 */
    public static int[] standPos(CorridorGeometry.Face face) {
        int along = face.plane() - face.dir();
        int x = face.axis() == CorridorGeometry.Axis.X ? along : face.center();
        int z = face.axis() == CorridorGeometry.Axis.X ? face.center() : along;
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
    public static int[] exitStand(CorridorGeometry.Face face) {
        int x = face.axis() == CorridorGeometry.Axis.X ? face.plane() : face.center();
        int z = face.axis() == CorridorGeometry.Axis.X ? face.center() : face.plane();
        return new int[]{x, face.footY(), z};
    }

    /** 上一面的中列坐标（玩家应站的那一列）。 */
    public static int standLateral(CorridorGeometry.Face face) {
        return face.center();
    }
}
