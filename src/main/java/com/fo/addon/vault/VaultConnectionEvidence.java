package com.fo.addon.vault;

import com.fo.addon.vault.CorridorGeometry.Axis;
import com.fo.addon.vault.CorridorGeometry.Face;

import java.util.ArrayList;
import java.util.List;

/**
 * 盾构机“已连”的现场证据识别（纯逻辑，可单测）。
 *
 * <p>不再信任本地坐标白名单，而是直接检查宝库旁有没有盾构机完工后的到达面：
 * 从四个可能方向中任意一个，最后一面 3×2 通道除目标宝库本体外全为空气，
 * 脚底三格地板与背排三格都是盾构机铺的地板方块（默认/配置的海晶灯）。
 * 这正好是 {@link CorridorGeometry} 与施工/回读使用的同一套面几何。
 *
 * <p>链式施工的根宝库只是出发点、没有“到达面”。一座有 N 座宝库的试炼之地全部连完时，
 * 若非根宝库都能找到到达面（N-1 个），剩下一座即可判定为根、整座内部已完工。
 */
public final class VaultConnectionEvidence {

    /** 现场取到的方块类型；UNKNOWN 表示区块未加载或无法读取。 */
    public enum Cell {
        AIR, FLOOR, OTHER, UNKNOWN
    }

    /** 单个宝库的判定。 */
    public enum Evidence {
        PRESENT, ABSENT, UNKNOWN
    }

    @FunctionalInterface
    public interface Probe {
        Cell cell(int x, int y, int z);
    }

    public record ChamberEvidence(List<Evidence> arrivals, List<Boolean> connected,
                                  int inferredRoot, boolean complete) {
        public ChamberEvidence {
            arrivals = List.copyOf(arrivals);
            connected = List.copyOf(connected);
        }
    }

    private VaultConnectionEvidence() {
    }

    /**
     * 判断某座宝库是否留有“盾构机已挖到它”的现场到达面。
     * 任一方向完全匹配立刻返回 PRESENT；否则只要有一个方向因未加载无法判断就返回 UNKNOWN；
     * 四个方向都完整读取且不匹配才是 ABSENT。
     */
    public static Evidence arrival(int vx, int vy, int vz, Probe probe) {
        return arrival(vx, vy, vz, probe, CorridorGeometry.Spec.DEFAULT);
    }

    /**
     * 按指定通道尺寸（或兼容旧 3×2 隧道）判断：新尺寸挖出的到达面按 spec 认，
     * 以前 3 宽 2 高的旧隧道也照样算已连。
     */
    public static Evidence arrival(int vx, int vy, int vz, Probe probe, CorridorGeometry.Spec spec) {
        CorridorGeometry.Spec shape = spec == null ? CorridorGeometry.Spec.DEFAULT : spec;
        Evidence first = arrivalForSpec(vx, vy, vz, probe, shape);
        if (first == Evidence.PRESENT || shape.equals(CorridorGeometry.Spec.DEFAULT)) {
            return first;
        }
        Evidence legacy = arrivalForSpec(vx, vy, vz, probe, CorridorGeometry.Spec.DEFAULT);
        if (legacy == Evidence.PRESENT) {
            return Evidence.PRESENT;
        }
        return first == Evidence.UNKNOWN || legacy == Evidence.UNKNOWN ? Evidence.UNKNOWN : Evidence.ABSENT;
    }

    private static Evidence arrivalForSpec(int vx, int vy, int vz, Probe probe, CorridorGeometry.Spec spec) {
        boolean unknown = false;
        for (Axis axis : Axis.values()) {
            for (int dir = -1; dir <= 1; dir += 2) {
                int plane = axis == Axis.X ? vx : vz;
                int lateral = axis == Axis.X ? vz : vx;
                int center = CorridorGeometry.rightCenter(axis, dir, lateral);
                // 最后一面平着到宝库所在层：脚高=站高=宝库 Y，宝库本体恰好落在右列脚格。
                Face face = new Face(axis, dir, plane, center, vy, vy, spec.width(), spec.height());
                Evidence one = orientation(face, vx, vy, vz, probe);
                if (one == Evidence.PRESENT) {
                    return Evidence.PRESENT;
                }
                if (one == Evidence.UNKNOWN) {
                    unknown = true;
                }
            }
        }
        return unknown ? Evidence.UNKNOWN : Evidence.ABSENT;
    }

    private static Evidence orientation(Face face, int vx, int vy, int vz, Probe probe) {
        boolean unknown = false;
        for (int[] b : CorridorGeometry.faceBlocks(face)) {
            if (b[0] == vx && b[1] == vy && b[2] == vz) {
                continue; // 目标宝库本体允许占着右列脚格，不要求清成空气
            }
            Cell c = safeCell(probe, b);
            if (c == Cell.UNKNOWN) {
                unknown = true;
            } else if (c != Cell.AIR) {
                return Evidence.ABSENT;
            }
        }
        for (int[] b : CorridorGeometry.floorBlocks(face)) {
            Cell c = safeCell(probe, b);
            if (c == Cell.UNKNOWN) {
                unknown = true;
            } else if (c != Cell.FLOOR) {
                return Evidence.ABSENT;
            }
        }
        for (int[] b : CorridorGeometry.backRowBlocks(face)) {
            Cell c = safeCell(probe, b);
            if (c == Cell.UNKNOWN) {
                unknown = true;
            } else if (c != Cell.FLOOR) {
                return Evidence.ABSENT;
            }
        }
        if (unknown) {
            return Evidence.UNKNOWN;
        }
        return Evidence.PRESENT;
    }

    private static Cell safeCell(Probe probe, int[] b) {
        try {
            Cell c = probe.cell(b[0], b[1], b[2]);
            return c == null ? Cell.UNKNOWN : c;
        } catch (RuntimeException e) {
            return Cell.UNKNOWN;
        }
    }

    /**
     * 整座试炼之地的现场判定：
     * <ul>
     *   <li>全部宝库有到达面：整座已完工；</li>
     *   <li>至少两座宝库、恰好 N-1 座有到达面：链式施工的非根目标已全部到达，缺的那座是根宝库，整座内部已完工
     *       （即使根宝库所在区块未加载也不影响这个结论）；</li>
     *   <li>其余情况：只有直接看到到达面的宝库算已连，其余仍未完工；</li>
     *   <li>其余含未加载格的情况只认直接看到到达面的宝库，不用缓存硬凑完工。</li>
     * </ul>
     */
    public static ChamberEvidence inspect(List<int[]> vaults, Probe probe) {
        return inspect(vaults, probe, CorridorGeometry.Spec.DEFAULT);
    }

    public static ChamberEvidence inspect(List<int[]> vaults, Probe probe, CorridorGeometry.Spec spec) {
        int n = vaults.size();
        List<Evidence> arrivals = new ArrayList<>(n);
        boolean[] direct = new boolean[n];
        int present = 0;
        int missingIndex = -1;
        for (int i = 0; i < n; i++) {
            int[] v = vaults.get(i);
            Evidence e = arrival(v[0], v[1], v[2], probe, spec);
            arrivals.add(e);
            if (e == Evidence.PRESENT) {
                direct[i] = true;
                present++;
            } else {
                missingIndex = i;
            }
        }
        List<Boolean> connected = new ArrayList<>(n);
        boolean complete = false;
        int inferredRoot = -1;
        if (present == n) {
            complete = true;
            inferredRoot = -1;
            for (int i = 0; i < n; i++) connected.add(Boolean.TRUE);
        } else if (n >= 2 && present == n - 1) {
            complete = true;
            inferredRoot = missingIndex;
            for (int i = 0; i < n; i++) connected.add(Boolean.TRUE);
        } else {
            for (boolean d : direct) connected.add(d);
        }
        return new ChamberEvidence(arrivals, connected, inferredRoot, complete);
    }
}
