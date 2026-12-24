package com.fo.addon.vault;

import com.fo.addon.vault.CorridorGeometry.Axis;
import com.fo.addon.vault.CorridorGeometry.Face;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 8.2p14 海晶灯外壳规划（纯逻辑，不依赖客户端世界）。
 *
 * <p>平地：每面 11 格（左右墙含底沿 6 + 顶盖 5），不含原地板 3 格。
 * 上下阶梯：按每面真实净空做环；高净空面 15 格，落差面另补 3 格灯檐/竖挡（共 14）。
 * 直角转弯：两段直环按面去重；p12 转角外侧补空气区对应的专属灯统一归到转弯后的第一面。
 */
public final class CorridorShellPlanner {

    public enum Kind { NORMAL, TALL, COLLAR, ELBOW }

    public record Target(int x, int y, int z, Kind kind) {
        public long key() {
            return ((long) x & 0x3ffffffL) << 38 | ((long) z & 0x3ffffffL) << 12 | ((long) y & 0xfffL);
        }
    }

    public record FaceTargets(int faceIndex, List<Target> targets) {
    }

    private CorridorShellPlanner() {
    }

    public static List<FaceTargets> plan(List<Face> faces) {
        if (faces == null || faces.isEmpty()) {
            return List.of();
        }
        boolean straight = true;
        Face first = faces.get(0);
        for (Face f : faces) {
            if (f == null || f.axis() != first.axis() || f.dir() != first.dir()) {
                straight = false;
                break;
            }
        }
        return straight ? planStraight(faces) : planWithTurns(faces);
    }

    // ==================== 直线（含上下阶梯） ====================

    private static List<FaceTargets> planStraight(List<Face> faces) {
        Set<String> air = new HashSet<>();
        Set<String> floor = new HashSet<>();
        Set<String> g = new HashSet<>();
        for (Face f : faces) {
            for (int[] b : CorridorGeometry.faceBlocks(f)) {
                air.add(key(b[0], b[1], b[2]));
                g.add(key(b[0], b[1], b[2]));
            }
            for (int[] b : CorridorGeometry.stepHeadroomBlocks(f)) {
                air.add(key(b[0], b[1], b[2]));
                g.add(key(b[0], b[1], b[2]));
            }
            for (int[] b : CorridorGeometry.floorBlocks(f)) {
                floor.add(key(b[0], b[1], b[2]));
                g.add(key(b[0], b[1], b[2]));
            }
        }
        Axis axis = first(faces).axis();
        Map<Integer, Integer> faceAt = new LinkedHashMap<>();
        for (int i = 0; i < faces.size(); i++) {
            Face f = faces.get(i);
            faceAt.put(f.plane(), i);
        }

        // 每个面所在平面的一圈：横向（垂直于行进轴）扩 1 列，向上扩 1 层。
        Map<Integer, Set<String>> ringByPlane = new LinkedHashMap<>();
        for (Map.Entry<Integer, Integer> e : faceAt.entrySet()) {
            int plane = e.getKey();
            Face f = faces.get(e.getValue());
            Set<String> slice = new LinkedHashSet<>();
            for (String k : g) {
                int[] c = parse(k);
                int ac = axis == Axis.X ? c[0] : c[2];
                if (ac == plane) slice.add(k);
            }
            Set<String> ring = new LinkedHashSet<>();
            for (String k : slice) {
                int[] c = parse(k);
                int lateral = axis == Axis.X ? c[2] : c[0];
                for (int dl = -1; dl <= 1; dl++) {
                    for (int yy = c[1]; yy <= c[1] + 1; yy++) {
                        int nx = axis == Axis.X ? c[0] : lateral + dl;
                        int nz = axis == Axis.X ? lateral + dl : c[2];
                        String nk = key(nx, yy, nz);
                        if (!slice.contains(nk)) {
                            ring.add(nk);
                        }
                    }
                }
            }
            ringByPlane.put(plane, ring);
        }

        // 阶梯落差灯檐：相邻面中较高一面的空气/净空若贴着较低一面外侧空格，在低面同高度补灯。
        Set<String> risers = new HashSet<>();
        for (String ak : air) {
            int[] a = parse(ak);
            int plane = axis == Axis.X ? a[0] : a[2];
            if (!faceAt.containsKey(plane)) continue;
            for (int d : new int[]{-1, 1}) {
                int np = plane + d;
                if (!faceAt.containsKey(np)) continue;
                int nx = axis == Axis.X ? np : a[0];
                int nz = axis == Axis.X ? a[2] : np;
                String nk = key(nx, a[1], nz);
                if (g.contains(nk)) continue;
                Set<String> ring = ringByPlane.get(np);
                if (ring != null && !ring.contains(nk)) {
                    risers.add(nk);
                }
            }
        }

        // 转成目标并标记类型。
        Map<Integer, List<Target>> targetsByFace = new LinkedHashMap<>();
        for (Map.Entry<Integer, Integer> e : faceAt.entrySet()) {
            int plane = e.getKey();
            Set<String> cells = new LinkedHashSet<>();
            Set<String> ring = ringByPlane.get(plane);
            if (ring != null) cells.addAll(ring);
            for (String rk : risers) {
                int[] r = parse(rk);
                if ((axis == Axis.X ? r[0] : r[2]) == plane) cells.add(rk);
            }
            List<Target> out = new ArrayList<>();
            int collarCount = 0;
            for (String ck : risers) {
                int[] r = parse(ck);
                if ((axis == Axis.X ? r[0] : r[2]) == plane) collarCount++;
            }
            for (String ck : cells) {
                int[] c = parse(ck);
                Kind kind;
                if (risers.contains(ck)) kind = Kind.COLLAR;
                else if (cells.size() - collarCount > 11) kind = Kind.TALL;
                else kind = Kind.NORMAL;
                out.add(new Target(c[0], c[1], c[2], kind));
            }
            sortTargets(out);
            targetsByFace.put(e.getValue(), out);
        }
        List<FaceTargets> result = new ArrayList<>();
        for (int i = 0; i < faces.size(); i++) {
            result.add(new FaceTargets(i, targetsByFace.getOrDefault(i, List.of())));
        }
        return result;
    }

    // ==================== 带转弯的路线 ====================

    private static List<FaceTargets> planWithTurns(List<Face> faces) {
        Set<String> air = new HashSet<>();
        Set<String> floor = new HashSet<>();
        Set<String> g = new HashSet<>();
        for (Face f : faces) {
            for (int[] b : CorridorGeometry.faceBlocks(f)) {
                air.add(key(b[0], b[1], b[2]));
                g.add(key(b[0], b[1], b[2]));
            }
            for (int[] b : CorridorGeometry.stepHeadroomBlocks(f)) {
                air.add(key(b[0], b[1], b[2]));
                g.add(key(b[0], b[1], b[2]));
            }
            for (int[] b : CorridorGeometry.floorBlocks(f)) {
                floor.add(key(b[0], b[1], b[2]));
                g.add(key(b[0], b[1], b[2]));
            }
        }
        // 整条路内部体积的闭合 1 格外包层：横向一圈 + 向上盖一层。
        Set<String> boundary = new LinkedHashSet<>();
        for (String gk : g) {
            int[] c = parse(gk);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = 0; dy <= 1; dy++) {
                        String nk = key(c[0] + dx, c[1] + dy, c[2] + dz);
                        if (!g.contains(nk)) boundary.add(nk);
                    }
                }
            }
        }
        // 去掉起点后方与终点前方的端盖，保持进出开口。
        Face f0 = faces.get(0);
        Face fl = faces.get(faces.size() - 1);
        boundary.removeIf(k -> {
            int[] c = parse(k);
            int a0 = f0.axis() == Axis.X ? c[0] : c[2];
            int al = fl.axis() == Axis.X ? c[0] : c[2];
            boolean behindStart = (a0 - f0.plane()) * f0.dir() < 0;
            boolean beyondEnd = (al - fl.plane()) * fl.dir() > 0;
            return behindStart || beyondEnd;
        });

        // 每个面自己的标准前向环（只看该面基础3×3断面，不看转角补空气；缺的由专属补灯负责）。
        Map<Integer, Set<String>> ringByFace = new LinkedHashMap<>();
        Set<String> allRings = new LinkedHashSet<>();
        for (int i = 0; i < faces.size(); i++) {
            Face f = faces.get(i);
            Set<String> nominal = new LinkedHashSet<>();
            for (int col : f.columns()) {
                int x = f.axis() == Axis.X ? f.plane() : col;
                int z = f.axis() == Axis.X ? col : f.plane();
                nominal.add(key(x, f.footY() - 1, z));
                nominal.add(key(x, f.footY(), z));
                nominal.add(key(x, f.footY() + 1, z));
            }
            Set<String> ring = new LinkedHashSet<>();
            for (String nk : nominal) {
                int[] c = parse(nk);
                for (int dl = -1; dl <= 1; dl++) {
                    for (int yy = c[1]; yy <= c[1] + 1; yy++) {
                        int nx = f.axis() == Axis.X ? c[0] : c[0] + dl;
                        int nz = f.axis() == Axis.X ? c[2] + dl : c[2];
                        String cand = key(nx, yy, nz);
                        if (!g.contains(cand)) ring.add(cand);
                    }
                }
            }
            ringByFace.put(i, ring);
            allRings.addAll(ring);
        }

        // 专属补灯：整圈外包里直环漏掉的部分（转角外侧底沿/侧墙/顶盖等）。
        Set<String> extras = new LinkedHashSet<>(boundary);
        extras.removeAll(allRings);
        List<Integer> transitions = new ArrayList<>();
        for (int i = 0; i < faces.size(); i++) {
            if (i == 0 || faces.get(i).axis() != faces.get(i - 1).axis() || faces.get(i).dir() != faces.get(i - 1).dir()) {
                transitions.add(i);
            }
        }

        Map<Integer, Set<String>> finalCells = new LinkedHashMap<>();
        Set<String> assigned = new HashSet<>();
        for (int i = 0; i < faces.size(); i++) {
            Set<String> out = new LinkedHashSet<>();
            for (String rk : ringByFace.get(i)) {
                if (boundary.contains(rk) && assigned.add(rk)) out.add(rk);
            }
            finalCells.put(i, out);
        }
        for (String ek : extras) {
            if (!assigned.add(ek)) continue;
            // 转角专属灯统一在“转过去后的第一面”施工：此时人物正站在拐角站位，
            // 底沿/侧墙/顶盖都在同一片外侧区域，便于按底沿→侧墙→顶盖顺序放。
            int turnIndex = transitions.size() > 1 ? transitions.get(1) : transitions.get(0);
            finalCells.get(turnIndex).add(ek);
        }

        List<FaceTargets> result = new ArrayList<>();
        for (int i = 0; i < faces.size(); i++) {
            List<Target> out = new ArrayList<>();
            for (String ck : finalCells.get(i)) {
                int[] c = parse(ck);
                Kind kind = extras.contains(ck) ? Kind.ELBOW : Kind.NORMAL;
                out.add(new Target(c[0], c[1], c[2], kind));
            }
            sortTargets(out);
            result.add(new FaceTargets(i, out));
        }
        return result;
    }

    private static Face first(List<Face> faces) {
        return faces.get(0);
    }

    private static void sortTargets(List<Target> out) {
        // 同一面内：底沿 → 侧墙（下到上）→ 顶盖；稳定、可读、方便施工定位。
        out.sort(Comparator.comparingInt(Target::y).thenComparingInt(t -> Math.abs(t.x()) + Math.abs(t.z()))
            .thenComparingInt(Target::x).thenComparingInt(Target::z));
    }

    private static String key(int x, int y, int z) {
        return x + "," + y + "," + z;
    }

    private static int[] parse(String key) {
        String[] p = key.split(",");
        return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])};
    }
}
