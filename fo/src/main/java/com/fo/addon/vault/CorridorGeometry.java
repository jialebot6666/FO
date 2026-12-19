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
     * 一面墙：垂直于 axis、位于 plane，三列以 center 为中列，脚层 footY。
     * corner 只在直角转弯后的第一个面上非空，携带外侧缺失的两列空气/地板补格。
     */
    public record Face(Axis axis, int dir, int plane, int center, int footY, int standY, CornerFill corner) {

        public Face {
            corner = corner == null ? CornerFill.NONE : corner;
        }

        /** 普通单面（无拐角补格）；测试、现场证据和旧调用继续用这个构造器。 */
        public Face(Axis axis, int dir, int plane, int center, int footY, int standY) {
            this(axis, dir, plane, center, footY, standY, CornerFill.NONE);
        }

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

    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz,
                                  List<Footprint> previous) {
        return planRoute(sx, sy, sz, vx, vy, vz, previous, Set.of());
    }

    /** 与 {@link #pack(int, int, int)} 同款坐标键，供调用方收集要避让的宝库坐标。 */
    public static long vaultKey(int x, int y, int z) {
        return pack(x, y, z);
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
            : exitStand(oldRoute.faces().get(cut - 1));
        int[] suffixStart = standPos(newSuffix.faces().get(0));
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
        return planRoute(sx, sy, sz, vx, vy, vz, previous, protectedVaults, null);
    }

    /**
     * 带“上一面”上下文的规划：新路线第一面如果和上一面垂直（跨段/跨路线/断点续修的交界），
     * 先补上拐角两列再参与宝库避让与占用冲突检查；否则拼接后重新算出的补格可能压到受保护宝库。
     */
    public static Route planRoute(int sx, int sy, int sz, int vx, int vy, int vz,
                                  List<Footprint> previous, Set<Long> protectedVaults, Face previousFace) {
        return planRouteMode(sx, sy, sz, vx, vy, vz, previous, protectedVaults, previousFace, TargetMode.VAULT);
    }

    /**
     * 8.2p13 手动接入点规划：目标 P=(px,py,pz) 是脚下的地板方块。
     * 最后一面在 P 的这一层，中心柱正对 P，脚高 py+1；P 本身留在中心地板格原地不动。
     */
    public static Route planRouteToLantern(int sx, int sy, int sz, int px, int py, int pz,
                                           List<Footprint> previous, Set<Long> protectedVaults, Face previousFace) {
        return planRouteMode(sx, sy, sz, px, py + 1, pz, previous, protectedVaults, previousFace,
            TargetMode.MANUAL_LANTERN);
    }

    public static Route planRouteToLantern(int sx, int sy, int sz, int px, int py, int pz) {
        return planRouteToLantern(sx, sy, sz, px, py, pz, List.of(), Set.of(), null);
    }

    public static Route planRouteToLantern(int sx, int sy, int sz, int px, int py, int pz,
                                           List<Footprint> previous, Set<Long> protectedVaults) {
        return planRouteToLantern(sx, sy, sz, px, py, pz, previous, protectedVaults, null);
    }

    private static Route planRouteMode(int sx, int sy, int sz, int vx, int vy, int vz,
                                       List<Footprint> previous, Set<Long> protectedVaults, Face previousFace,
                                       TargetMode mode) {
        List<Footprint> blocked = previous == null ? List.of() : previous;
        Set<Long> vaults = protectedVaults == null ? Set.of() : protectedVaults;
        int need = Math.abs(vy - sy);
        if (sx == vx && sz == vz && need == 0) {
            return new Route(List.of(), List.of(), sx, sz, sy, vx, vy, vz, mode);
        }

        List<Option> direct = new ArrayList<>(2);
        Option fx = optionFinalX(sx, sz, vx, vz, mode);
        Option fz = optionFinalZ(sx, sz, vx, vz, mode);
        if (fx != null) direct.add(fx);
        if (fz != null) direct.add(fz);
        direct.sort((a, b) -> Integer.compare(a.totalLength(), b.totalLength()));

        Route best = null;
        for (Option option : direct) {
            List<Leg> raw = option.legs();
            int horizontal = totalLength(raw);
            if (horizontal < need) {
                continue;
            }
            // 离开上一段/根锚点先平走至多 2 格，避免第一级台阶的背排/地板压在上一段通道上；
            // 高差仍全部集中在靠起点一侧。
            int lead = Math.min(2, horizontal - need);
            Route candidate = attachLeadingCorner(buildDirect(raw, sx, sy, sz, vx, vy, vz, lead, mode), previousFace);
            if (!validRoute(candidate, sx, sy, sz, vx, vy, vz)
                || !avoidsVaults(candidate, vaults) || collides(candidate, blocked)) {
                continue;
            }
            if (best == null || candidate.faces().size() < best.faces().size()) {
                best = candidate;
            }
        }
        if (best == null && need > 0) {
            for (Route rawCandidate : towerCandidates(sx, sy, sz, vx, vy, vz, mode)) {
                Route candidate = attachLeadingCorner(rawCandidate, previousFace);
                if (!validRoute(candidate, sx, sy, sz, vx, vy, vz)
                    || !avoidsVaults(candidate, vaults) || collides(candidate, blocked)) {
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
            for (Route rawCandidate : flatDetourCandidates(sx, sy, sz, vx, vy, vz, mode)) {
                Route candidate = attachLeadingCorner(rawCandidate, previousFace);
                if (!validRoute(candidate, sx, sy, sz, vx, vy, vz)
                    || !avoidsVaults(candidate, vaults) || collides(candidate, blocked)) {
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
    private static List<Route> flatDetourCandidates(int sx, int sy, int sz, int vx, int vy, int vz, TargetMode mode) {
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
                out.add(routeFromLegs(legs, sx, sy, sz, vx, vy, vz, mode));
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
                out.add(routeFromLegs(legs, sx, sy, sz, vx, vy, vz, mode));
            }
        }
        return out;
    }

    private static int finalCenter(Axis axis, int dir, int targetLateral, TargetMode mode) {
        return mode == TargetMode.MANUAL_LANTERN ? targetLateral : rightCenter(axis, dir, targetLateral);
    }

    private static void addLeg(List<Leg> legs, Axis axis, int from, int to, int fixed, int y) {
        if (from == to) return;
        legs.add(new Leg(axis, Integer.compare(to, from), fixed, from, to, y, y));
    }

    /** 目标宝库只豁免最后一面右列的脚格；其他宝库占任何施工格都说明会挖到/堵住宝库。 */
    private static boolean avoidsVaults(Route route, Set<Long> vaults) {
        if (vaults.isEmpty()) {
            return true;
        }
        List<Face> faces = route.faces();
        int lastIndex = faces.size() - 1;
        for (int i = 0; i < faces.size(); i++) {
            Face face = faces.get(i);
            for (int[] b : faceBlocks(face)) {
                if (!vaults.contains(pack(b[0], b[1], b[2]))) continue;
                boolean targetFoot = route.targetMode() == TargetMode.VAULT && i == lastIndex
                    && b[1] == route.vaultY() && face.hasVaultOnRight(route.vaultX(), route.vaultZ());
                if (!targetFoot) return false;
            }
            for (int[] b : stepHeadroomBlocks(face)) {
                if (vaults.contains(pack(b[0], b[1], b[2]))) return false;
            }
            for (int[] b : floorBlocks(face)) {
                // 拐角外侧地板位若正好是受保护宝库本体，可把它原样当作地板支撑（不挖、不换）。
                if (vaults.contains(pack(b[0], b[1], b[2])) && !isCornerFloorCell(face, b[0], b[1], b[2])) {
                    return false;
                }
            }
            for (int[] b : backRowBlocks(face)) {
                if (vaults.contains(pack(b[0], b[1], b[2]))) return false;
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
    private static Route buildDirect(List<Leg> raw, int sx, int sy, int sz,
                                     int vx, int vy, int vz, int lead, TargetMode mode) {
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
                faces.add(new Face(leg.axis(), leg.dir(), plane, leg.fixed(), foot, stand));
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
    private static List<Leg> withStairsFirst(List<Leg> raw, int startY, int endY) {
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
    private static Route build(List<Leg> raw, int sx, int sy, int sz, int vx, int vy, int vz) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        List<Leg> legs = withStairsFirst(raw, sy, vy);
        return routeFromLegs(legs, sx, sy, sz, vx, vy, vz, TargetMode.VAULT);
    }

    private static Route routeFromLegs(List<Leg> legs, int sx, int sy, int sz,
                                       int vx, int vy, int vz) {
        return routeFromLegs(legs, sx, sy, sz, vx, vy, vz, TargetMode.VAULT);
    }

    private static Route routeFromLegs(List<Leg> legs, int sx, int sy, int sz,
                                       int vx, int vy, int vz, TargetMode mode) {
        List<Face> faces = new ArrayList<>();
        for (Leg leg : legs) {
            appendFaces(faces, leg);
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
            Face base = new Face(raw.axis(), raw.dir(), raw.plane(), raw.center(), raw.footY(), raw.standY());
            CornerFill fill = previous == null ? CornerFill.NONE : cornerFillBetween(previous, base);
            Face face = fill.isEmpty() ? base : new Face(base.axis(), base.dir(), base.plane(), base.center(),
                base.footY(), base.standY(), fill);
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
            previousFace.center(), previousFace.footY(), previousFace.standY()));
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

    private static CornerFill cornerFillBetween(Face previous, Face next) {
        if (previous.axis() == next.axis()) {
            return CornerFill.NONE;
        }
        // 旧路最后一面沿旧方向多延续一层，得到理论上的外侧拐角完整剖面。
        Face extended = new Face(previous.axis(), previous.dir(), previous.plane() + previous.dir(),
            previous.center(), previous.footY(), previous.standY());

        Set<Long> nextWork = new HashSet<>();
        Set<String> nextMainColumns = new HashSet<>();
        for (int[] b : baseFaceBlocks(next)) {
            nextWork.add(pack(b[0], b[1], b[2]));
            nextMainColumns.add(b[0] + "," + b[2]);
        }
        for (int[] b : stepHeadroomBlocks(next)) {
            nextWork.add(pack(b[0], b[1], b[2]));
        }
        for (int[] b : baseFloorBlocks(next)) {
            nextWork.add(pack(b[0], b[1], b[2]));
            nextMainColumns.add(b[0] + "," + b[2]);
        }
        for (int[] b : backRowBlocks(next)) {
            nextWork.add(pack(b[0], b[1], b[2]));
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
        for (int[] b : baseFaceBlocks(extended)) {
            addCornerIfMissing(air, cornerColumns, nextWork, b);
        }
        // 延续层的头顶净空只取新面那一层（旧站位那层已由原末面自己生成）。
        int nextPlane = extended.plane();
        for (int[] b : stepHeadroomBlocks(extended)) {
            int along = extended.axis() == Axis.X ? b[0] : b[2];
            if (along == nextPlane) {
                addCornerIfMissing(air, cornerColumns, nextWork, b);
            }
        }
        for (int[] b : baseFloorBlocks(extended)) {
            addCornerIfMissing(floor, cornerColumns, nextWork, b);
        }
        if (air.isEmpty() && floor.isEmpty()) {
            return CornerFill.NONE;
        }
        return new CornerFill(new ArrayList<>(air), new ArrayList<>(floor));
    }

    private static void addCornerIfMissing(LinkedHashSet<CornerCell> out, List<int[]> cornerColumns,
                                           Set<Long> nextWork, int[] b) {
        boolean inCornerColumn = false;
        for (int[] col : cornerColumns) {
            if (col[0] == b[0] && col[1] == b[2]) {
                inCornerColumn = true;
                break;
            }
        }
        if (!inCornerColumn || nextWork.contains(pack(b[0], b[1], b[2]))) {
            return;
        }
        out.add(new CornerCell(b[0], b[1], b[2]));
    }

    /** 检查路线高差连续（每面最多 1 格、前后站/脚衔接）且终点宝库在右列。 */
    private static boolean validRoute(Route route, int sx, int sy, int sz,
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

    /**
     * 起点/终点高差大、水平不够摊时的 3 宽折返楼梯塔：
     * 从起点沿某轴直上/直下 L 级 → 3 格平台 180° 折返 → 沿平行 3 宽梯段再上下 → 塔顶出。
     */
    private static List<Route> towerCandidates(int sx, int sy, int sz, int vx, int vy, int vz, TargetMode mode) {
        int need = Math.abs(vy - sy);
        if (need == 0) {
            return List.of();
        }
        List<Route> out = new ArrayList<>();
        for (Axis axis : Axis.values()) {
            for (int dir = -1; dir <= 1; dir += 2) {
                for (int side = -1; side <= 1; side += 2) {
                    // 塔前先平走 2 格，离开上一段通道/宝库，再从起点一侧开始上下楼梯。
                    int lead = 2;
                    int ax = sx + (axis == Axis.X ? dir * lead : 0);
                    int az = sz + (axis == Axis.Z ? dir * lead : 0);
                    List<Leg> tower = towerLegs(ax, sy, az, vy, axis, dir, side);
                    int qx = axis == Axis.X ? ax : ax + side * RAMP_SIDE;
                    int qz = axis == Axis.X ? az + side * RAMP_SIDE : az;
                    Leg leadLeg = axis == Axis.X
                        ? new Leg(Axis.X, dir, sz, sx, ax, sy, sy)
                        : new Leg(Axis.Z, dir, sx, sz, az, sy, sy);
                    List<Option> tails = new ArrayList<>(2);
                    Option tx = optionFinalX(qx, qz, vx, vz, mode);
                    Option tz = optionFinalZ(qx, qz, vx, vz, mode);
                    if (tx != null) tails.add(tx);
                    if (tz != null) tails.add(tz);
                    for (Option tail : tails) {
                        List<Leg> all = new ArrayList<>(1 + tower.size() + tail.legs().size());
                        all.add(leadLeg);
                        all.addAll(tower);
                        for (Leg leg : tail.legs()) {
                            all.add(new Leg(leg.axis(), leg.dir(), leg.fixed(), leg.from(), leg.to(), vy, vy));
                        }
                        Route candidate = routeFromLegs(all, sx, sy, sz, vx, vy, vz, mode);
                        if (validRoute(candidate, sx, sy, sz, vx, vy, vz)) {
                            out.add(candidate);
                        }
                    }
                }
            }
        }
        return out;
    }

    private static List<Leg> towerLegs(int sx, int sy, int sz, int vy, Axis axis, int dir, int side) {
        int need = Math.abs(vy - sy);
        int sign = Integer.signum(vy - sy);
        int length = (need + 1) / 2;
        int firstSteps = length;
        int secondSteps = need - firstSteps;
        int middleY = sy + sign * firstSteps;
        List<Leg> legs = new ArrayList<>(3);
        if (axis == Axis.X) {
            int xEnd = sx + dir * length;
            legs.add(new Leg(Axis.X, dir, sz, sx, xEnd, sy, middleY));
            legs.add(new Leg(Axis.Z, side, xEnd, sz, sz + side * RAMP_SIDE, middleY, middleY));
            legs.add(new Leg(Axis.X, -dir, sz + side * RAMP_SIDE, xEnd, sx, middleY, vy));
            if (secondSteps < 0) {
                return List.of();
            }
        } else {
            int zEnd = sz + dir * length;
            legs.add(new Leg(Axis.Z, dir, sx, sz, zEnd, sy, middleY));
            legs.add(new Leg(Axis.X, side, zEnd, sx, sx + side * RAMP_SIDE, middleY, middleY));
            legs.add(new Leg(Axis.Z, -dir, sx + side * RAMP_SIDE, zEnd, sz, middleY, vy));
        }
        // 第二段爬 secondSteps 级（偶数时与第一段相同；奇数时少 1 级），第一段已用完 firstSteps 级。
        // withStairsFirst 会按段内 step 数在段首做台阶，所以这里直接返回带高差的 legs。
        Leg last = legs.get(2);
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
        return optionFinalX(sx, sz, vx, vz, TargetMode.VAULT);
    }

    private static Option optionFinalX(int sx, int sz, int vx, int vz, TargetMode mode) {
        int dirX = Integer.compare(vx, sx);
        if (dirX == 0) {
            return null;
        }
        int centerZ = finalCenter(Axis.X, dirX, vz, mode);
        List<Leg> legs = new ArrayList<>(2);
        if (centerZ != sz) {
            legs.add(new Leg(Axis.Z, Integer.compare(centerZ, sz), sx, sz, centerZ, 0, 0));
        }
        legs.add(new Leg(Axis.X, dirX, centerZ, sx, vx, 0, 0));
        return new Option(legs);
    }

    private static Option optionFinalZ(int sx, int sz, int vx, int vz) {
        return optionFinalZ(sx, sz, vx, vz, TargetMode.VAULT);
    }

    private static Option optionFinalZ(int sx, int sz, int vx, int vz, TargetMode mode) {
        int dirZ = Integer.compare(vz, sz);
        if (dirZ == 0) {
            return null;
        }
        int centerX = finalCenter(Axis.Z, dirZ, vx, mode);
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
            // 台阶集中在段首：前 steps 面逐级上下，后面的面平直。
            int foot = leg.footY() + sign * Math.min(steps, d);
            int stand = leg.footY() + sign * Math.min(steps, d - 1);
            out.add(new Face(leg.axis(), leg.dir(), plane, leg.fixed(), foot, stand));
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
    public static final class Footprint {
        private final Set<Long> air = new HashSet<>();
        private final Set<Long> solid = new HashSet<>();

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

    public static Footprint footprint(Route route) {
        Footprint footprint = new Footprint();
        if (route == null) {
            return footprint;
        }
        for (Face face : route.faces()) {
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

    private static boolean collides(Route candidate, List<Footprint> previous) {
        if (previous == null || previous.isEmpty()) {
            return false;
        }
        Footprint footprint = footprint(candidate);
        for (Footprint other : previous) {
            if (footprint.conflicts(other)) {
                return true;
            }
        }
        return false;
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x1FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (z & 0x1FFFFF);
    }

    /** 本面基础 3×2 待挖方块（不含拐角补格）；供 cornerFillBetween 计算补格时避免递归。 */
    private static List<int[]> baseFaceBlocks(Face face) {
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

    /**
     * 面里待挖成空气的方块坐标（x,y,z 三元组）：基础 3×2（顺序上排三块、下排三块），
     * 转弯面再追加 {@link Face#corner()} 里外侧两列的拐角空气（含台阶净空）。
     */
    public static List<int[]> faceBlocks(Face face) {
        List<int[]> out = baseFaceBlocks(face);
        for (CornerCell cell : face.corner().air()) {
            out.add(cell.array());
        }
        return out;
    }

    /** 本面基础 3 格主地板（不含拐角补格）。 */
    private static List<int[]> baseFloorBlocks(Face face) {
        List<int[]> out = new ArrayList<>(WIDTH);
        for (int col : face.columns()) {
            int x = face.axis() == Axis.X ? face.plane() : col;
            int z = face.axis() == Axis.X ? col : face.plane();
            out.add(new int[]{x, face.footY() - 1, z});
        }
        return out;
    }

    /** 面下方主地板 3 格；转弯面再追加 {@link Face#corner()} 里缺失的外侧地板块。 */
    public static List<int[]> floorBlocks(Face face) {
        List<int[]> out = baseFloorBlocks(face);
        for (CornerCell cell : face.corner().floor()) {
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
    public static List<int[]> stepHeadroomBlocks(Face face) {
        List<int[]> out = new ArrayList<>();
        if (face.footY() == face.standY()) {
            return out;
        }
        // 新面：原净空层 + 再高一层，三列都加高。
        for (int lift = 2; lift <= 3; lift++) {
            for (int col : face.columns()) {
                int x = face.axis() == Axis.X ? face.plane() : col;
                int z = face.axis() == Axis.X ? col : face.plane();
                out.add(new int[]{x, face.footY() + lift, z});
            }
        }
        // 上台阶的旧站位同样再抬一层（原 standY+2，再加 standY+3）。
        if (face.footY() > face.standY()) {
            int standPlane = face.plane() - face.dir();
            for (int lift = 2; lift <= 3; lift++) {
                for (int col : face.columns()) {
                    int x = face.axis() == Axis.X ? standPlane : col;
                    int z = face.axis() == Axis.X ? col : standPlane;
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
    public static List<int[]> backRowBlocks(Face face) {
        if (face.footY() > face.standY()) {
            return List.of();
        }
        List<int[]> out = new ArrayList<>(3);
        int back = face.plane() - face.dir();
        for (int column : face.columns()) {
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
