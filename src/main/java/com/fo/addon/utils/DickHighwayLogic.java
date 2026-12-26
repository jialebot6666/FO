package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 「FO 迪克堵高速」的纯几何/选点逻辑（不依赖 Minecraft 运行时，可单测）。
 *
 * <p>图案（跟玩家给的截图一致）：顶部是一根竖直柱子（从最上面那一格开始往下 {@code shaftHeight} 格）；
 * 柱子最底下一格的下方一层，左右各放一个「蛋」（中间空 1 格）：
 * <pre>
 *   ■   ← 最顶上那块挂在基岩/上方方块的底面（从上方辅助放置）
 *   ■
 *   ■
 *   ■   ← 柱子最底下一格
 *  ■ ■  ← 球（蛋）层：中间空 1 格
 * </pre>
 */
public final class DickHighwayLogic {
    /** 默认搜索半径（格）。 */
    public static final int DEFAULT_SEARCH_RANGE = 10;

    /** 默认放置距离（方块面中心到眼睛，格）。 */
    public static final double DEFAULT_PLACE_REACH = 4.5;

    /** 背包索引 → 玩家背包菜单槽 id：快捷栏 0..8 映射成 36..44，其余（主背包 9..35 等）原样。miku 同款。 */
    public static int menuSlotForInventoryIndex(int index) {
        return index < 9 ? index + 36 : index;
    }

    /** 默认柱高（含最上面挂在基岩上的那块）。 */
    public static final int DEFAULT_SHAFT_HEIGHT = 2;

    /**
     * 行进方向（与 miku「高速堵路者」同款）：看玩家坐标 |x| 与 |z| 哪个大——大的那条轴就是高速路轴；
     * 坐标符号决定是往正方向还是负方向跑。0=X+、1=Z+、2=X-、3=Z-。
     */
    public static int directionFor(double playerX, double playerZ) {
        double x = Math.abs(playerX), z = Math.abs(playerZ);
        if (x > z) return playerX > 0 ? 0 : 2;
        return playerZ > 0 ? 1 : 3;
    }

    /**
     * 按这一 tick 的**实际位移**判断行进方向（编号同 {@link #directionFor}）。
     *
     * <p>站立时的 {@code directionFor} 是用「玩家在哪一侧」猜行进方向（miku 高速堵路者的做法），
     * 只适合一直往远离原点的方向跑。移动中如果往回跑、斜着跑，坐标符号猜出来的「身后」其实是脚前，
     * 方块会放到玩家行进路线上（卡脚）。所以移动中改用实际位移：
     * 位移大的那条轴定轴，位移符号定正负。
     *
     * @return 0=X+ / 1=Z+ / 2=X- / 3=Z-；水平位移为 0 时返回 -1（调用方回退到 directionFor）
     */
    public static int directionForMovement(double dx, double dz) {
        if (Math.abs(dx) < 1e-9 && Math.abs(dz) < 1e-9) return -1;
        if (Math.abs(dx) > Math.abs(dz)) return dx > 0 ? 0 : 2;
        return dz > 0 ? 1 : 3;
    }

    /** 候选格（x,z）是否在玩家「身后」（miku isInCorrectDirection 同款；不会放到自己前面）。 */
    public static boolean isBehind(int direction, int posX, int posZ, int playerX, int playerZ) {
        return switch (direction) {
            case 0 -> posX < playerX;
            case 1 -> posZ < playerZ;
            case 2 -> posX > playerX;
            default -> posZ > playerZ;
        };
    }

    /** 路宽轴：沿 X 轴跑 → 宽度沿 Z（蛋在南北两侧）；沿 Z 轴跑 → 宽度沿 X（蛋在东西两侧）。 */
    public static boolean widthAlongX(int direction) {
        return direction == 1 || direction == 3;
    }

    private DickHighwayLogic() {
    }

    /** 一个方块坐标（纯 int 三元组，便于单测）。 */
    public record Cell(int x, int y, int z) {
    }

    /**
     * 完整图案的建造顺序：先从最顶上那块开始往下垒柱子，再放两颗蛋（左、右）。
     *
     * @param widthAlongX true = 两颗蛋在东西两侧（X 轴宽）；false = 南北两侧（Z 轴宽）
     * @param shaftHeight 柱子格数（含最顶上那块）；&lt;1 按 1 处理
     */
    public static List<Cell> buildOrder(int topX, int topY, int topZ, boolean widthAlongX, int shaftHeight) {
        int h = Math.max(1, shaftHeight);
        List<Cell> out = new ArrayList<>(h + 2);
        for (int i = 0; i < h; i++) {
            out.add(new Cell(topX, topY - i, topZ));
        }
        int ballY = topY - h;
        if (widthAlongX) {
            out.add(new Cell(topX - 1, ballY, topZ));
            out.add(new Cell(topX + 1, ballY, topZ));
        } else {
            out.add(new Cell(topX, ballY, topZ - 1));
            out.add(new Cell(topX, ballY, topZ + 1));
        }
        return out;
    }

    /** 两颗蛋所在层（= 柱子最底下一格的下一层）。 */
    public static int ballRow(int topY, int shaftHeight) {
        return topY - Math.max(1, shaftHeight);
    }

    /**
     * 两颗蛋中间的那个空档格（蛋层中心）。新图案的方块不能占这个格，
     * 否则会把已经搭好的迪克的「中间空 1 格」填掉。
     */
    public static Cell gapCell(int topX, int topY, int topZ, int shaftHeight) {
        return new Cell(topX, ballRow(topY, shaftHeight), topZ);
    }

    /** 图案总格数 = 柱高 + 2 颗蛋。 */
    public static int patternSize(int shaftHeight) {
        return Math.max(1, shaftHeight) + 2;
    }

    /** 本 tick 可放数量上限：站立按「每tick最大放置」；移动时一口气把当前图案放完（不然跑动超出放置距离）。 */
    public static int permitPerTick(int maxPlaceCount, int planSize, boolean moving) {
        int limit = Math.max(1, maxPlaceCount);
        return moving ? Math.max(limit, Math.max(0, planSize)) : limit;
    }

    /** 选候选下标：移动中总选最近的（0，候选已按距离升序）；站立时按阈值随机 / 就近。 */
    public static int pickIndex(int candidateCount, int threshold, Random random, boolean moving) {
        if (candidateCount <= 0) return -1;
        if (moving) return 0;
        return chooseIndex(candidateCount, threshold, random);
    }

    /**
     * 从候选里选一个：候选数量达到阈值时随机挑一个（0..count-1）；
     * 候选少（&lt; 阈值）时就近，即「哪里可以放就放哪里」（候选需已按距离升序）。
     *
     * @return 候选下标；没有候选返回 -1
     */
    public static int chooseIndex(int candidateCount, int threshold, Random random) {
        if (candidateCount <= 0) return -1;
        if (candidateCount >= Math.max(1, threshold) && random != null) {
            return random.nextInt(candidateCount);
        }
        return 0;
    }
}
