package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * FO 自动贴画 —— 纯逻辑（不依赖 MC 运行时，可单测）。
 *
 * <p>负责两件事：
 * <ol>
 *   <li>两角坐标 + 展示框朝向 → 整个矩形按放置顺序排好的坐标表（墙上四面 + 地面 + 天花板）；</li>
 *   <li>地图画名字排序（移植自 Lotus 的 NumberNameComparator，名字形如「前缀_列_行」按数字比较）。</li>
 * </ol>
 *
 * <p>朝向与矩形走向（与 Lotus 的墙上逻辑一致，并按同一规则扩展到地面/天花板）：
 * <ul>
 *   <li>墙上（NORTH/SOUTH/EAST/WEST）：列 = 面对展示框时从左到右，行 = 从上到下（Y 从大到小）；</li>
 *   <li>地面（UP）：地图上北下南——行 = 北→南（Z 升序），列 = 西→东（X 升序）；</li>
 *   <li>天花板（DOWN）：行 = 南→北（Z 降序），列 = 西→东（X 升序）。</li>
 * </ul>
 * 两个角谁先点都行：内部会按坐标归一化成「左上/右上」再铺。
 */
public final class AutoPaintLayout {

    private AutoPaintLayout() {
    }

    /** 展示框朝向（和 MC 的 Direction 一一对应）。 */
    public enum Facing {
        NORTH, SOUTH, EAST, WEST, UP, DOWN
    }

    /** 放置顺序（枚举常量带中文 label，设置页直接显示中文）。 */
    public enum Order {
        VERTICAL_FIRST("先竖后横"),
        HORIZONTAL_FIRST("先横后竖");

        private final String cn;

        Order(String cn) {
            this.cn = cn;
        }

        @Override
        public String toString() {
            return cn;
        }
    }

    /** 一个方块坐标。 */
    public record Pos(int x, int y, int z) {
    }

    /**
     * 两角 → 按放置顺序铺满矩形的坐标表（含两个角）。
     *
     * @return 不在同一平面（或两角重合）时返回 null
     */
    public static List<Pos> build(Facing facing, Order order, Pos a, Pos b) {
        if (facing == null || order == null || a == null || b == null) return null;

        int minX = Math.min(a.x(), b.x()), maxX = Math.max(a.x(), b.x());
        int minY = Math.min(a.y(), b.y()), maxY = Math.max(a.y(), b.y());
        int minZ = Math.min(a.z(), b.z()), maxZ = Math.max(a.z(), b.z());

        List<Pos> out = new ArrayList<>();
        switch (facing) {
            case NORTH, SOUTH -> {
                if (a.z() != b.z()) return null;
                List<Integer> cols = facing == Facing.NORTH ? desc(maxX, minX) : asc(minX, maxX);
                List<Integer> rows = desc(maxY, minY);
                fill(out, cols, rows, order, (col, row) -> new Pos(col, row, a.z()));
            }
            case EAST, WEST -> {
                if (a.x() != b.x()) return null;
                List<Integer> cols = facing == Facing.EAST ? desc(maxZ, minZ) : asc(minZ, maxZ);
                List<Integer> rows = desc(maxY, minY);
                fill(out, cols, rows, order, (col, row) -> new Pos(a.x(), row, col));
            }
            case UP, DOWN -> {
                if (a.y() != b.y()) return null;
                List<Integer> cols = asc(minX, maxX);
                List<Integer> rows = facing == Facing.UP ? asc(minZ, maxZ) : desc(maxZ, minZ);
                fill(out, cols, rows, order, (col, row) -> new Pos(col, a.y(), row));
            }
        }
        return out;
    }

    @FunctionalInterface
    private interface PosFactory {
        Pos make(int col, int row);
    }

    /** 先竖后横 = 外层遍历列、内层遍历行；先横后竖反过来。 */
    private static void fill(List<Pos> out, List<Integer> cols, List<Integer> rows, Order order, PosFactory f) {
        if (order == Order.VERTICAL_FIRST) {
            for (int col : cols) {
                for (int row : rows) out.add(f.make(col, row));
            }
        } else {
            for (int row : rows) {
                for (int col : cols) out.add(f.make(col, row));
            }
        }
    }

    private static List<Integer> asc(int from, int to) {
        List<Integer> list = new ArrayList<>(Math.max(0, to - from + 1));
        for (int v = from; v <= to; v++) list.add(v);
        return list;
    }

    private static List<Integer> desc(int from, int to) {
        List<Integer> list = new ArrayList<>(Math.max(0, from - to + 1));
        for (int v = from; v >= to; v--) list.add(v);
        return list;
    }

    // ==================== 地图画名字排序（移植自 Lotus NumberNameComparator） ====================

    private static final Pattern NUMBER_PATTERN = Pattern.compile("_(\\d+)_(\\d+)");

    /** 名字形如「前缀_列_行」按前缀、列、行（数字）比较；没有该后缀的按字符串比较。 */
    public static final Comparator<String> NAME_ORDER = (name1, name2) -> {
        String prefix1 = name1;
        int a1 = 0, b1 = 0;
        Matcher m1 = NUMBER_PATTERN.matcher(name1);
        if (m1.find()) {
            prefix1 = name1.substring(0, m1.start());
            a1 = Integer.parseInt(m1.group(1));
            b1 = Integer.parseInt(m1.group(2));
        }
        String prefix2 = name2;
        int a2 = 0, b2 = 0;
        Matcher m2 = NUMBER_PATTERN.matcher(name2);
        if (m2.find()) {
            prefix2 = name2.substring(0, m2.start());
            a2 = Integer.parseInt(m2.group(1));
            b2 = Integer.parseInt(m2.group(2));
        }
        int result = prefix1.compareTo(prefix2);
        if (result == 0) result = Integer.compare(a1, a2);
        if (result == 0) result = Integer.compare(b1, b2);
        return result;
    };
}
