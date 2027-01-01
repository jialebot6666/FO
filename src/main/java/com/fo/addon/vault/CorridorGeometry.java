package com.fo.addon.vault;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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

    /** 默认通道宽度（格）。 */
    public static final int WIDTH = 3;
    /** 默认通道净高（格）。 */
    public static final int HEIGHT = 2;
    /** 可调通道宽高范围（格）：宽度 2~3，高度 2~3。 */
    public static final int MIN_WIDTH = 2;
    public static final int MAX_WIDTH = 3;
    public static final int MIN_HEIGHT = 2;
    public static final int MAX_HEIGHT = 3;
    /** 一级台阶只允许 1 格。 */
    public static final int MAX_STEP_PER_BLOCK = 1;
    /** U 形绕行的侧移宽度：两条平行通道之间留 1 格墙（宽度 2~3 都适用）。 */
    static final int RAMP_SIDE = 4;

    /**
     * 通道尺寸：宽（横向格数）+ 净高（脚层起算格数）。
     * 默认 3×2，可调成 2×3；规划出的每个 {@link Face} 都带上自己的宽高，断点/预演/施工共用。
     */
    public record Spec(int width, int height) {
        public static final Spec DEFAULT = new Spec(WIDTH, HEIGHT);

        public Spec {
            width = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, width));
            height = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, height));
        }

        public static Spec of(int width, int height) {
            return new Spec(width, height);
        }
    }

    public enum Axis {
        X, Z
    }

    /**
     * 路线终点类型：
     * VAULT = 宝库落在最后一面右列脚格（历史规则）；
     * MANUAL_LANTERN = 8.2p13 手动接入点，最后一面以目标地板方块 P1 为中心、脚高为 P1.y+1。
     */
    public enum TargetMode {
        VAULT, MANUAL_LANTERN
    }

    /** 拐角过渡格（坐标按方块层）。 */
    public record CornerCell(int x, int y, int z) {
        int[] array() {
            return new int[]{x, y, z};
        }
    }

    /**
     * 8.2p12 直角转弯外侧补格：挂在转弯后的第一个面上，随该面一起挖/铺/预演/验收。
     * air 是外侧两列缺失的通道空气（含台阶净空）；floor 是缺失的地板块。
     * 坐标按方块层；NONE 表示不是转弯面或无需补格。
     */
    public record CornerFill(List<CornerCell> air, List<CornerCell> floor) {
        public static final CornerFill NONE = new CornerFill(List.of(), List.of());

        public CornerFill {
            air = air == null ? List.of() : List.copyOf(air);
            floor = floor == null ? List.of() : List.copyOf(floor);
        }

        public boolean isEmpty() {
            return air.isEmpty() && floor.isEmpty();
        }
    }

    /**
     * 一面墙：垂直于 axis、位于 plane，横向以 center 为锚点列（玩家走的那一列），脚层 footY。
     * width=3 时三列是 center-1/center/center+1；width=2 时是 center 与朝右一列（center 是靠左的玩家列）。
     * height 是净高（脚层起算格数）。corner 只在直角转弯后的第一个面上非空，携带外侧缺失的空气/地板补格。
     */
    public record Face(Axis axis, int dir, int plane, int center, int footY, int standY,
                       int width, int height, CornerFill corner) {

        public Face {
            width = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, width));
            height = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, height));
            corner = corner == null ? CornerFill.NONE : corner;
        }

        /** 旧尺寸（3 宽 2 高）+ 拐角补格；旧调用/测试/断点兼容。 */
        public Face(Axis axis, int dir, int plane, int center, int footY, int standY, CornerFill corner) {
            this(axis, dir, plane, center, footY, standY, WIDTH, HEIGHT, corner);
        }

        /** 普通单面（默认 3 宽 2 高、无拐角补格）；测试、现场证据和旧调用继续用这个构造器。 */
        public Face(Axis axis, int dir, int plane, int center, int footY, int standY) {
            this(axis, dir, plane, center, footY, standY, WIDTH, HEIGHT, CornerFill.NONE);
        }

        public Face(Axis axis, int dir, int plane, int center, int footY, int standY, int width, int height) {
            this(axis, dir, plane, center, footY, standY, width, height, CornerFill.NONE);
        }

        public Spec spec() {
            return new Spec(width, height);
        }

        public int[] columns() {
            int rightDir = axis == Axis.X ? dir : -dir;
            int right = center + rightDir;
            int left = right - rightDir * (width - 1);
            int lo = Math.min(left, right);
            int hi = Math.max(left, right);
            int[] out = new int[hi - lo + 1];
            for (int i = 0; i < out.length; i++) out[i] = lo + i;
            return out;
        }

        public int along(int x, int z) {
            return axis == Axis.X ? x : z;
        }

        public int lateral(int x, int z) {
            return axis == Axis.X ? z : x;
        }

        public boolean containsColumn(int lateral) {
            int[] cols = columns();
            return lateral >= cols[0] && lateral <= cols[cols.length - 1];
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

    /**
     * 一段路线。历史字段 vaultX/Y/Z 表示终点参考坐标：对宝库是宝库方块坐标，
     * 对手动接入点是 P1 上方落脚点坐标（vaultY = 目标脚高 = P1.y + 1）。
     */
    public record Route(List<Leg> legs, List<Face> faces, int startX, int startZ, int startY,
                        int vaultX, int vaultY, int vaultZ, TargetMode targetMode) {

        public Route {
            targetMode = targetMode == null ? TargetMode.VAULT : targetMode;
        }

        /** 普通宝库路线（旧 8 参构造器；旧测试/断点默认都是宝库目标）。 */
        public Route(List<Leg> legs, List<Face> faces, int startX, int startZ, int startY,
                     int vaultX, int vaultY, int vaultZ) {
            this(legs, faces, startX, startZ, startY, vaultX, vaultY, vaultZ, TargetMode.VAULT);
        }

        public boolean targetsManualLantern() {
            return targetMode == TargetMode.MANUAL_LANTERN;
        }

        /** 最后一面平着到达的目标脚高（宝库为宝库 Y；手动点为灯方块上方一格）。 */
        public int targetFootY() {
            return vaultY;
        }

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

    CorridorGeometry() {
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
     * 规划一条从起点到宝库的路线（8.2p2 新规则，纯逻辑可单测）：
     *
     * <ul>
     *   <li>每段只走最短的直达 L 形（最多一个 90° 弯），不再为了摊高差向远处绕行；</li>
     *   <li>水平长度够摊高差（H ≥ |ΔY|）：所有台阶集中成<b>靠起点一侧</b>的一段连续楼梯，
     *       其余部分平直；不再把高差平均撒到每个面；</li>
     *   <li>水平长度不够（H &lt; |ΔY|）：在起点附近建一个<b>3 宽折返楼梯塔</b>
     *       （两条平行 3 宽梯段 + 3 格平台 180° 折返），把全部高差在起点解决；
     *       出塔后走平直的 L 形尾巴到宝库。不再用长距离 U 形绕行凑长度。</li>
     * </ul>
     *
     * <p>给出已有路线 footprint 时，会尽量避开与既有通道冲突的候选；全冲突返回 null。
     */
    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz) {
        return planRoute(sx, sy, sz, vx, vy, vz, List.of());
    }

    /** 按指定通道尺寸规划（默认 3×2）。 */
    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz, Spec spec) {
        return planRoute(sx, sy, sz, vx, vy, vz, List.of(), Set.of(), null, spec);
    }

    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz,
                                  List<Footprint> previous) {
        return planRoute(sx, sy, sz, vx, vy, vz, previous, Set.of());
    }

    /** 与 {@link #CorridorGeometryPlan.pack(int, int, int)} 同款坐标键，供调用方收集要避让的宝库坐标。 */
    public static long vaultKey(int x, int y, int z) {
        return CorridorGeometryPlan.pack(x, y, z);
    }

    /**
     * 保留旧路已施工的前 {@code nextFaceIndex} 面，把从该工作面重新规划出的尾段拼回同一条 Route。
     *
     * <p>用于“旧路不能拆、只重算未完成尾部”：要求旧前缀最后落脚点 = 新尾段起点，
     * 且新尾段最后落脚点 = 旧路线原出口（保证后续段的锚点不变）。不满足或前缀/尾段为空时返回 null。
     */
    public static Route spliceSuffix(Route oldRoute, int nextFaceIndex, Route newSuffix) {
        if (oldRoute == null || newSuffix == null || oldRoute.faces().isEmpty() || newSuffix.faces().isEmpty()) {
            return null;
        }
        int cut = nextFaceIndex;
        if (cut < 0 || cut > oldRoute.faces().size()) {
            return null;
        }
        int[] frontier = cut == 0
            ? new int[]{oldRoute.startX(), oldRoute.startY(), oldRoute.startZ()}
            : CorridorGeometryPlan.exitStand(oldRoute.faces().get(cut - 1));
        int[] suffixStart = CorridorGeometryPlan.standPos(newSuffix.faces().get(0));
        if (frontier[0] != suffixStart[0] || frontier[1] != suffixStart[1] || frontier[2] != suffixStart[2]) {
            return null;
        }
        int[] oldExit = oldRoute.exitStand();
        int[] newExit = newSuffix.exitStand();
        if (oldExit[0] != newExit[0] || oldExit[1] != newExit[1] || oldExit[2] != newExit[2]) {
            return null;
        }
        // 新尾段必须以旧目标为终点，不能半路改去别的宝库。
        if (newSuffix.vaultX() != oldRoute.vaultX() || newSuffix.vaultY() != oldRoute.vaultY()
            || newSuffix.vaultZ() != oldRoute.vaultZ()) {
            return null;
        }
        if (newSuffix.targetMode() != oldRoute.targetMode()) {
            return null;
        }
        Face oldLast = oldRoute.lastFace();
        Face newLast = newSuffix.lastFace();
        if (oldLast.width() != newLast.width() || oldLast.height() != newLast.height()) {
            return null;
        }
        List<Face> combined = new ArrayList<>(cut + newSuffix.faces().size());
        combined.addAll(oldRoute.faces().subList(0, cut));
        combined.addAll(newSuffix.faces());
        List<Leg> legs = new ArrayList<>(newSuffix.legs());
        return new Route(List.copyOf(legs), attachCorners(combined),
            oldRoute.startX(), oldRoute.startZ(), oldRoute.startY(),
            oldRoute.vaultX(), oldRoute.vaultY(), oldRoute.vaultZ(), oldRoute.targetMode());
    }

    /**
     * 带宝库实体避让的规划：{@code protectedVaults} 是全部不祥宝库的坐标键。
     * 目标宝库只允许出现在最后一面的右列脚格（到站交互位），其余任何宝库方块
     * 都不得落在通道空气、台阶净空或地板/背排里；候选一旦碰到就淘汰。
     */
    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz,
                                  List<Footprint> previous, Set<Long> protectedVaults) {
        return planRoute(sx, sy, sz, vx, vy, vz, previous, protectedVaults, null, Spec.DEFAULT);
    }

    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz,
                                  List<Footprint> previous, Set<Long> protectedVaults, Spec spec) {
        return planRoute(sx, sy, sz, vx, vy, vz, previous, protectedVaults, null, spec);
    }

    /**
     * 带“上一面”上下文的规划：新路线第一面如果和上一面垂直（跨段/跨路线/断点续修的交界），
     * 先补上拐角两列再参与宝库避让与占用冲突检查；否则拼接后重新算出的补格可能压到受保护宝库。
     */
    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz,
                                  List<Footprint> previous, Set<Long> protectedVaults, Face previousFace) {
        return planRoute(sx, sy, sz, vx, vy, vz, previous, protectedVaults, previousFace, Spec.DEFAULT);
    }

    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz,
                                  List<Footprint> previous, Set<Long> protectedVaults,
                                  Face previousFace, Spec spec) {
        return planRouteMode(sx, sy, sz, vx, vy, vz, previous, protectedVaults, previousFace,
            TargetMode.VAULT, spec);
    }

    /**
     * 8.2p13 手动接入点规划：目标 P=(px,py,pz) 是脚下的地板方块。
     * 最后一面在 P 的这一层，中心柱正对 P，脚高 py+1；P 本身留在中心地板格原地不动。
     */
    public static Route planRouteToLantern(int sx, int sy, int sz, int px, int py, int pz,
                                           List<Footprint> previous, Set<Long> protectedVaults, Face previousFace) {
        return planRouteToLantern(sx, sy, sz, px, py, pz, previous, protectedVaults, previousFace, Spec.DEFAULT);
    }

    public static Route planRouteToLantern(int sx, int sy, int sz, int px, int py, int pz,
                                           List<Footprint> previous, Set<Long> protectedVaults, Face previousFace,
                                           Spec spec) {
        return planRouteMode(sx, sy, sz, px, py + 1, pz, previous, protectedVaults, previousFace,
            TargetMode.MANUAL_LANTERN, spec);
    }

    public static Route planRouteToLantern(int sx, int sy, int sz, int px, int py, int pz) {
        return planRouteToLantern(sx, sy, sz, px, py, pz, List.of(), Set.of(), null, Spec.DEFAULT);
    }

    public static Route planRouteToLantern(int sx, int sy, int sz, int px, int py, int pz, Spec spec) {
        return planRouteToLantern(sx, sy, sz, px, py, pz, List.of(), Set.of(), null, spec);
    }

    public static Route planRouteToLantern(int sx, int sy, int sz, int px, int py, int pz,
                                           List<Footprint> previous, Set<Long> protectedVaults) {
        return planRouteToLantern(sx, sy, sz, px, py, pz, previous, protectedVaults, null, Spec.DEFAULT);
    }

    static Route planRouteMode(int sx, int sy, int sz, int vx, int vy, int vz,
                                       List<Footprint> previous, Set<Long> protectedVaults, Face previousFace,
                                       TargetMode mode, Spec spec) {
        Spec shape = spec == null ? Spec.DEFAULT : spec;
        List<Footprint> blocked = previous == null ? List.of() : previous;
        Set<Long> vaults = protectedVaults == null ? Set.of() : protectedVaults;
        int need = Math.abs(vy - sy);
        if (sx == vx && sz == vz && need == 0) {
            return new Route(List.of(), List.of(), sx, sz, sy, vx, vy, vz, mode);
        }

        List<Option> direct = new ArrayList<>(2);
        Option fx = CorridorGeometryPlan.optionFinalX(sx, sz, vx, vz, mode);
        Option fz = CorridorGeometryPlan.optionFinalZ(sx, sz, vx, vz, mode);
        if (fx != null) direct.add(fx);
        if (fz != null) direct.add(fz);
        direct.sort((a, b) -> Integer.compare(a.totalLength(), b.totalLength()));

        Route best = null;
        for (Option option : direct) {
            List<Leg> raw = option.legs();
            int horizontal = CorridorGeometryPlan.totalLength(raw);
            if (horizontal < need) {
                continue;
            }
            // 离开上一段/根锚点先平走至多 2 格，避免第一级台阶的背排/地板压在上一段通道上；
            // 高差仍全部集中在靠起点一侧。
            int lead = Math.min(2, horizontal - need);
            Route candidate = attachLeadingCorner(buildDirect(raw, sx, sy, sz, vx, vy, vz, lead, mode, shape), previousFace);
            if (!validRoute(candidate, sx, sy, sz, vx, vy, vz)
                || !avoidsVaults(candidate, vaults) || CorridorGeometryPlan.collides(candidate, blocked)) {
                continue;
            }
            if (best == null || candidate.faces().size() < best.faces().size()) {
                best = candidate;
            }
        }
        if (best == null && need > 0) {
            for (Route rawCandidate : CorridorGeometryPlan.towerCandidates(sx, sy, sz, vx, vy, vz, mode, shape)) {
                Route candidate = attachLeadingCorner(rawCandidate, previousFace);
                if (!validRoute(candidate, sx, sy, sz, vx, vy, vz)
                    || !avoidsVaults(candidate, vaults) || CorridorGeometryPlan.collides(candidate, blocked)) {
                    continue;
                }
                if (best == null || candidate.faces().size() < best.faces().size()) {
                    best = candidate;
                }
            }
        }
        if (best == null && need == 0) {
            // 平层直达 L 形被宝库实体挡住时的让行方案：先换到旁边的平行通道，
            // 绕过障碍后再回到目标右列对应的中列，最后一面照旧从右列开到宝库。
            for (Route rawCandidate : flatDetourCandidates(sx, sy, sz, vx, vy, vz, mode, shape)) {
                Route candidate = attachLeadingCorner(rawCandidate, previousFace);
                if (!validRoute(candidate, sx, sy, sz, vx, vy, vz)
                    || !avoidsVaults(candidate, vaults) || CorridorGeometryPlan.collides(candidate, blocked)) {
                    continue;
                }
                if (best == null || candidate.faces().size() < best.faces().size()) {
                    best = candidate;
                }
            }
        }
        return best;
    }

    /** 平层绕障候选：终点规则不变（宝库右列 / 手动点居中），只在前面多走一条平行“让行车道”。 */
    static List<Route> flatDetourCandidates(int sx, int sy, int sz, int vx, int vy, int vz, TargetMode mode, Spec spec) {
        List<Route> out = new ArrayList<>();
        int[] offsets = {4, -4, 6, -6, 8, -8};
        for (int f = -1; f <= 1; f += 2) {
            // 最后一面朝 X：宝库让出右列；手动点直接用 P 的 z 作为中列。
            int centerZ = finalCenter(Axis.X, f, vz, mode);
            int nearX = vx - f;
            for (int offset : offsets) {
                int laneZ = centerZ + offset;
                List<Leg> legs = new ArrayList<>(4);
                addLeg(legs, Axis.Z, sz, laneZ, sx, sy);
                addLeg(legs, Axis.X, sx, nearX, laneZ, sy);
                addLeg(legs, Axis.Z, laneZ, centerZ, nearX, sy);
                legs.add(new Leg(Axis.X, f, centerZ, nearX, vx, sy, sy));
                out.add(routeFromLegs(legs, sx, sy, sz, vx, vy, vz, mode, spec));
            }
            // 最后一面朝 Z：宝库让出右列；手动点直接用 P 的 x 作为中列。
            int centerX = finalCenter(Axis.Z, f, vx, mode);
            int nearZ = vz - f;
            for (int offset : offsets) {
                int laneX = centerX + offset;
                List<Leg> legs = new ArrayList<>(4);
                addLeg(legs, Axis.X, sx, laneX, sz, sy);
                addLeg(legs, Axis.Z, sz, nearZ, laneX, sy);
                addLeg(legs, Axis.X, laneX, centerX, nearZ, sy);
                legs.add(new Leg(Axis.Z, f, centerX, nearZ, vz, sy, sy));
                out.add(routeFromLegs(legs, sx, sy, sz, vx, vy, vz, mode, spec));
            }
        }
        return out;
    }

    static int finalCenter(Axis axis, int dir, int targetLateral, TargetMode mode) {
        return mode == TargetMode.MANUAL_LANTERN ? targetLateral : rightCenter(axis, dir, targetLateral);
    }

    static void addLeg(List<Leg> legs, Axis axis, int from, int to, int fixed, int y) {
        if (from == to) return;
        legs.add(new Leg(axis, Integer.compare(to, from), fixed, from, to, y, y));
    }

    /** 目标宝库只豁免最后一面右列的脚格；其他宝库占任何施工格都说明会挖到/堵住宝库。 */
    static boolean avoidsVaults(Route route, Set<Long> vaults) {
        if (vaults.isEmpty()) {
            return true;
        }
        List<Face> faces = route.faces();
        int lastIndex = faces.size() - 1;
        for (int i = 0; i < faces.size(); i++) {
            Face face = faces.get(i);
            for (int[] b : CorridorGeometryPlan.faceBlocks(face)) {
                if (!vaults.contains(CorridorGeometryPlan.pack(b[0], b[1], b[2]))) continue;
                boolean targetFoot = route.targetMode() == TargetMode.VAULT && i == lastIndex
                    && b[1] == route.vaultY() && face.hasVaultOnRight(route.vaultX(), route.vaultZ());
                if (!targetFoot) return false;
            }
            for (int[] b : CorridorGeometryPlan.stepHeadroomBlocks(face)) {
                if (vaults.contains(CorridorGeometryPlan.pack(b[0], b[1], b[2]))) return false;
            }
            for (int[] b : CorridorGeometryPlan.floorBlocks(face)) {
                // 拐角外侧地板位若正好是受保护宝库本体，可把它原样当作地板支撑（不挖、不换）。
                if (vaults.contains(CorridorGeometryPlan.pack(b[0], b[1], b[2])) && !isCornerFloorCell(face, b[0], b[1], b[2])) {
                    return false;
                }
            }
            for (int[] b : CorridorGeometryPlan.backRowBlocks(face)) {
                if (vaults.contains(CorridorGeometryPlan.pack(b[0], b[1], b[2]))) return false;
            }
        }
        return true;
    }

    /** 该格是否只是 8.2p12 转弯面的外侧拐角补地板（不是基础主地板/背排）。 */
    public static boolean isCornerFloorCell(Face face, int x, int y, int z) {
        if (face == null) {
            return false;
        }
        for (CornerCell cell : face.corner().floor()) {
            if (cell.x() == x && cell.y() == y && cell.z() == z) {
                return true;
            }
        }
        return false;
    }

    /**
     * 直达路线：前 lead 面平直（离开上一段用），接着 D 面连续台阶（靠起点一侧），其余平直。
     * 不再把高差按比例摊到整段；Leg 列表仅用于调试/测试参考，实际以 faces 为准。
     */
    static Route buildDirect(List<Leg> raw, int sx, int sy, int sz,
                                     int vx, int vy, int vz, int lead, TargetMode mode, Spec spec) {
        int need = Math.abs(vy - sy);
        int sign = Integer.signum(vy - sy);
        List<Face> faces = new ArrayList<>();
        int index = 0;
        for (Leg leg : raw) {
            for (int d = 1; d <= leg.length(); d++) {
                int plane = leg.from() + leg.dir() * d;
                int foot;
                int stand;
                if (index < lead) {
                    foot = sy;
                    stand = sy;
                } else if (index < lead + need) {
                    int climbed = index - lead;
                    foot = sy + sign * (climbed + 1);
                    stand = sy + sign * climbed;
                } else {
                    foot = vy;
                    stand = vy;
                }
                faces.add(new Face(leg.axis(), leg.dir(), plane, leg.fixed(), foot, stand,
                    spec.width(), spec.height()));
                index++;
            }
        }
        List<Leg> legs = new ArrayList<>(raw.size());
        for (Leg leg : raw) {
            legs.add(new Leg(leg.axis(), leg.dir(), leg.fixed(), leg.from(), leg.to(), sy, vy));
        }
        return new Route(List.copyOf(legs), attachCorners(faces), sx, sz, sy, vx, vy, vz, mode);
    }

    /**
     * 把高差按「靠起点一侧连续台阶」分配：优先把第一段路的前面全部做成台阶，
     * 用完高差后其余段平直。水平长度不足时调用方不会用这个入口（会走楼梯塔）。
     */
    static List<Leg> withStairsFirst(List<Leg> raw, int startY, int endY) {
        int steps = Math.abs(endY - startY);
        int sign = Integer.signum(endY - startY);
        List<Leg> out = new ArrayList<>(raw.size());
        int foot = startY;
        for (Leg leg : raw) {
            int take = Math.min(steps, leg.length());
            int endFoot = foot + sign * take;
            out.add(new Leg(leg.axis(), leg.dir(), leg.fixed(), leg.from(), leg.to(), foot, endFoot));
            foot = endFoot;
            steps -= take;
        }
        return out;
    }

    /** 用给定高差的段生成路线（段内台阶集中在段首，见 appendFaces）。 */
    static Route build(List<Leg> raw, int sx, int sy, int sz, int vx, int vy, int vz) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        List<Leg> legs = withStairsFirst(raw, sy, vy);
        return routeFromLegs(legs, sx, sy, sz, vx, vy, vz, TargetMode.VAULT);
    }

    static Route routeFromLegs(List<Leg> legs, int sx, int sy, int sz,
                                       int vx, int vy, int vz) {
        return routeFromLegs(legs, sx, sy, sz, vx, vy, vz, TargetMode.VAULT);
    }

    static Route routeFromLegs(List<Leg> legs, int sx, int sy, int sz,
                                       int vx, int vy, int vz, TargetMode mode) {
        return routeFromLegs(legs, sx, sy, sz, vx, vy, vz, mode, Spec.DEFAULT);
    }

    static Route routeFromLegs(List<Leg> legs, int sx, int sy, int sz,
                                       int vx, int vy, int vz, TargetMode mode, Spec spec) {
        List<Face> faces = new ArrayList<>();
        for (Leg leg : legs) {
            CorridorGeometryPlan.appendFaces(faces, leg, spec);
        }
        return new Route(List.copyOf(legs), attachCorners(faces), sx, sz, sy, vx, vy, vz, mode);
    }

    // ==================== 直角转弯补格（8.2p12） ====================

    /**
     * 按相邻两面的轴变化，给每个转弯后的第一个面挂上外侧拐角补格。
     *
     * <p>路线生成、断点读回、拼接尾段统一调用这一处，保证同一串面算出的补格一致；
     * 输入面上已有的 corner 会被忽略并重新计算，因此可重复调用。
     *
     * <p>补格规则：把旧路最后一面沿旧方向再延续一层，取旧宽度中未被新方向第一面
     * 覆盖的外侧两列，延续这一层的主空气/台阶净空/地板；再扣掉新面本身已经生成的格。
     * 平层时正好是外侧两列空气（每列两层）+ 缺失地板；上下楼拐弯沿用旧路末面的高度剖面。
     */
    public static List<Face> attachCorners(List<Face> faces) {
        if (faces == null || faces.isEmpty()) {
            return List.of();
        }
        List<Face> out = new ArrayList<>(faces.size());
        Face previous = null;
        for (Face raw : faces) {
            Face base = new Face(raw.axis(), raw.dir(), raw.plane(), raw.center(), raw.footY(), raw.standY(),
                raw.width(), raw.height());
            CornerFill fill = previous == null ? CornerFill.NONE : cornerFillBetween(previous, base);
            Face face = fill.isEmpty() ? base : new Face(base.axis(), base.dir(), base.plane(), base.center(),
                base.footY(), base.standY(), base.width(), base.height(), fill);
            out.add(face);
            previous = base;
        }
        return List.copyOf(out);
    }

    /**
     * 把一条路线放在上一面之后重新计算拐角：第一面若与上一面垂直，就获得跨段/跨路线边界的拐角补格。
     * previousFace 为 null 或路线为空时原样返回。
     */
    public static Route attachLeadingCorner(Route route, Face previousFace) {
        if (route == null || route.faces().isEmpty()) {
            return route;
        }
        if (previousFace == null) {
            // 没有上一面时也要把本段内部的拐角重算出来（断点读回的面只有六个基础字段）。
            return new Route(route.legs(), attachCorners(route.faces()),
                route.startX(), route.startZ(), route.startY(),
                route.vaultX(), route.vaultY(), route.vaultZ(), route.targetMode());
        }
        List<Face> combined = new ArrayList<>(route.faces().size() + 1);
        combined.add(new Face(previousFace.axis(), previousFace.dir(), previousFace.plane(),
            previousFace.center(), previousFace.footY(), previousFace.standY(),
            previousFace.width(), previousFace.height()));
        combined.addAll(route.faces());
        List<Face> cornered = attachCorners(combined);
        List<Face> adjusted = new ArrayList<>(cornered.subList(1, cornered.size()));
        return new Route(route.legs(), List.copyOf(adjusted),
            route.startX(), route.startZ(), route.startY(),
            route.vaultX(), route.vaultY(), route.vaultZ(), route.targetMode());
    }

    /**
     * 把一串分段路线按施工顺序串起来重算拐角：上一段的最后一面会作为下一段第一面的前驱，
     * 这样跨段边界是直角转弯时也能补齐外侧两列。null 路线原样保留。
     */
    public static List<Route> attachCornersAcrossRoutes(List<Route> routes) {
        if (routes == null || routes.isEmpty()) {
            return routes == null ? List.of() : List.copyOf(routes);
        }
        List<Route> out = new ArrayList<>(routes.size());
        Face previousFace = null;
        for (Route route : routes) {
            if (route == null) {
                out.add(null);
                previousFace = null;
                continue;
            }
            Route adjusted = attachLeadingCorner(route, previousFace);
            out.add(adjusted);
            previousFace = adjusted.faces().isEmpty() ? null : adjusted.lastFace();
        }
        return List.copyOf(out);
    }

    static CornerFill cornerFillBetween(Face previous, Face next) {
        if (previous.axis() == next.axis()) {
            return CornerFill.NONE;
        }
        // 旧路最后一面沿旧方向多延续一层，得到理论上的外侧拐角完整剖面。
        Face extended = new Face(previous.axis(), previous.dir(), previous.plane() + previous.dir(),
            previous.center(), previous.footY(), previous.standY(), previous.width(), previous.height());

        Set<Long> nextWork = new HashSet<>();
        Set<String> nextMainColumns = new HashSet<>();
        for (int[] b : CorridorGeometryPlan.baseFaceBlocks(next)) {
            nextWork.add(CorridorGeometryPlan.pack(b[0], b[1], b[2]));
            nextMainColumns.add(b[0] + "," + b[2]);
        }
        for (int[] b : CorridorGeometryPlan.stepHeadroomBlocks(next)) {
            nextWork.add(CorridorGeometryPlan.pack(b[0], b[1], b[2]));
        }
        for (int[] b : CorridorGeometryPlan.baseFloorBlocks(next)) {
            nextWork.add(CorridorGeometryPlan.pack(b[0], b[1], b[2]));
            nextMainColumns.add(b[0] + "," + b[2]);
        }
        for (int[] b : CorridorGeometryPlan.backRowBlocks(next)) {
            nextWork.add(CorridorGeometryPlan.pack(b[0], b[1], b[2]));
        }

        // 旧宽度三列里，新方向第一面主断面没覆盖到的那两列才是外侧拐角。
        List<int[]> cornerColumns = new ArrayList<>(2);
        for (int col : previous.columns()) {
            int x = extended.axis() == Axis.X ? extended.plane() : col;
            int z = extended.axis() == Axis.X ? col : extended.plane();
            if (!nextMainColumns.contains(x + "," + z)) {
                cornerColumns.add(new int[]{x, z});
            }
        }
        if (cornerColumns.isEmpty()) {
            return CornerFill.NONE;
        }

        LinkedHashSet<CornerCell> air = new LinkedHashSet<>();
        LinkedHashSet<CornerCell> floor = new LinkedHashSet<>();
        // 延续层的主空气（3 宽 × 2 高）。
        for (int[] b : CorridorGeometryPlan.baseFaceBlocks(extended)) {
            addCornerIfMissing(air, cornerColumns, nextWork, b);
        }
        // 延续层的头顶净空只取新面那一层（旧站位那层已由原末面自己生成）。
        int nextPlane = extended.plane();
        for (int[] b : CorridorGeometryPlan.stepHeadroomBlocks(extended)) {
            int along = extended.axis() == Axis.X ? b[0] : b[2];
            if (along == nextPlane) {
                addCornerIfMissing(air, cornerColumns, nextWork, b);
            }
        }
        for (int[] b : CorridorGeometryPlan.baseFloorBlocks(extended)) {
            addCornerIfMissing(floor, cornerColumns, nextWork, b);
        }
        if (air.isEmpty() && floor.isEmpty()) {
            return CornerFill.NONE;
        }
        return new CornerFill(new ArrayList<>(air), new ArrayList<>(floor));
    }

    static void addCornerIfMissing(LinkedHashSet<CornerCell> out, List<int[]> cornerColumns,
                                           Set<Long> nextWork, int[] b) {
        boolean inCornerColumn = false;
        for (int[] col : cornerColumns) {
            if (col[0] == b[0] && col[1] == b[2]) {
                inCornerColumn = true;
                break;
            }
        }
        if (!inCornerColumn || nextWork.contains(CorridorGeometryPlan.pack(b[0], b[1], b[2]))) {
            return;
        }
        out.add(new CornerCell(b[0], b[1], b[2]));
    }

    /** 检查路线高差连续（每面最多 1 格、前后站/脚衔接）且终点宝库在右列。 */
    static boolean validRoute(Route route, int sx, int sy, int sz,
                                      int vx, int vy, int vz) {
        if (route == null) {
            return false;
        }
        if (route.faces().isEmpty()) {
            return sx == vx && sy == vy && sz == vz;
        }
        int previousFoot = sy;
        for (Face face : route.faces()) {
            if (face.standY() != previousFoot) {
                return false;
            }
            int delta = face.footY() - face.standY();
            if (delta < -1 || delta > 1) {
                return false;
            }
            previousFoot = face.footY();
        }
        Face last = route.lastFace();
        if (previousFoot != vy || last.footY() != vy) {
            return false;
        }
        if (route.targetMode() == TargetMode.MANUAL_LANTERN) {
            int targetCenter = last.axis() == Axis.X ? vz : vx;
            return last.center() == targetCenter;
        }
        return last.hasVaultOnRight(vx, vz);
    }


    // ==== 委托给 CorridorGeometryPlan 的公开 API（保持原调用方不变） ====
    public static Footprint footprint(Route route) {
        return CorridorGeometryPlan.footprint(route);
    }

    public static List<int[]> faceBlocks(Face face) {
        return CorridorGeometryPlan.faceBlocks(face);
    }

    public static List<int[]> floorBlocks(Face face) {
        return CorridorGeometryPlan.floorBlocks(face);
    }

    public static List<int[]> stepHeadroomBlocks(Face face) {
        return CorridorGeometryPlan.stepHeadroomBlocks(face);
    }

    public static List<int[]> backRowBlocks(Face face) {
        return CorridorGeometryPlan.backRowBlocks(face);
    }

    public static int[] standPos(Face face) {
        return CorridorGeometryPlan.standPos(face);
    }

    public static int[] exitStand(Face face) {
        return CorridorGeometryPlan.exitStand(face);
    }

    public static int standLateral(Face face) {
        return CorridorGeometryPlan.standLateral(face);
    }

    record Option(List<Leg> legs) {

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

    public static final class Footprint {
        final Set<Long> air = new HashSet<>();
        final Set<Long> solid = new HashSet<>();

        public boolean conflicts(Footprint other) {
            if (other == null) {
                return false;
            }
            for (long key : air) {
                if (other.solid.contains(key)) {
                    return true;
                }
            }
            for (long key : solid) {
                if (other.air.contains(key)) {
                    return true;
                }
            }
            return false;
        }

        public int airCount() {
            return air.size();
        }

        public int solidCount() {
            return solid.size();
        }
    }
}
