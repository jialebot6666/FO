package com.fo.addon;

import com.fo.addon.utils.DickHighwayLogic;
import com.fo.addon.utils.DickHighwayLogic.Cell;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 8.9p1：FO 迪克堵高速 图案几何 & 选点规则单测。 */
class DickHighwayLogicTest {

    @Test
    void 图案_柱高4_X轴宽_顺序为从上往下垒柱子再放两颗蛋() {
        List<Cell> order = DickHighwayLogic.buildOrder(0, 10, 0, true, 4);
        assertEquals(List.of(
            new Cell(0, 10, 0), new Cell(0, 9, 0), new Cell(0, 8, 0), new Cell(0, 7, 0),
            new Cell(-1, 6, 0), new Cell(1, 6, 0)
        ), order);
        assertEquals(6, order.size());
        assertEquals(6, DickHighwayLogic.patternSize(4));
        assertEquals(6, DickHighwayLogic.ballRow(10, 4));
    }

    @Test
    void 图案_Z轴宽_两颗蛋在南北两侧() {
        List<Cell> order = DickHighwayLogic.buildOrder(3, 20, -5, false, 4);
        assertEquals(new Cell(3, 20, -5), order.get(0));
        assertEquals(new Cell(3, 17, -5), order.get(3));
        assertEquals(new Cell(3, 16, -6), order.get(4));
        assertEquals(new Cell(3, 16, -4), order.get(5));
    }

    @Test
    void 柱高1时蛋在柱子正下方一层() {
        List<Cell> order = DickHighwayLogic.buildOrder(100, 50, 100, true, 1);
        assertEquals(List.of(new Cell(100, 50, 100), new Cell(99, 49, 100), new Cell(101, 49, 100)), order);
    }

    @Test
    void 相同柱高下所有格都不重复且柱子在中心轴() {
        for (int h = 1; h <= 10; h++) {
            for (boolean widthX : new boolean[]{true, false}) {
                List<Cell> order = DickHighwayLogic.buildOrder(7, 80, -9, widthX, h);
                Set<Cell> unique = new HashSet<>(order);
                assertEquals(DickHighwayLogic.patternSize(h), order.size());
                assertEquals(order.size(), unique.size());
                for (int i = 0; i < h; i++) {
                    Cell c = order.get(i);
                    assertEquals(7, c.x());
                    assertEquals(80 - i, c.y());
                    assertEquals(-9, c.z());
                }
                int ballY = DickHighwayLogic.ballRow(80, h);
                assertEquals(ballY, order.get(h).y());
                assertEquals(ballY, order.get(h + 1).y());
                if (widthX) {
                    assertEquals(6, order.get(h).x());
                    assertEquals(8, order.get(h + 1).x());
                } else {
                    assertEquals(-10, order.get(h).z());
                    assertEquals(-8, order.get(h + 1).z());
                }
            }
        }
    }

    @Test
    void 候选为0返回负一() {
        assertEquals(-1, DickHighwayLogic.chooseIndex(0, 5, new Random(1)));
    }

    @Test
    void 候选少于阈值时就近取第一个() {
        for (int n = 1; n < 5; n++) {
            assertEquals(0, DickHighwayLogic.chooseIndex(n, 5, new Random(7)));
        }
    }

    @Test
    void 候选达到阈值时随机挑一个且不越界() {
        Random r = new Random(42);
        boolean sawNonZero = false;
        for (int i = 0; i < 300; i++) {
            int idx = DickHighwayLogic.chooseIndex(5, 5, r);
            assertTrue(idx >= 0 && idx < 5);
            if (idx != 0) sawNonZero = true;
        }
        assertTrue(sawNonZero, "达到阈值应随机分布而不是永远取第 0 个");
        assertEquals(0, DickHighwayLogic.chooseIndex(1, 1, new Random(1)));
        assertFalse(DickHighwayLogic.chooseIndex(5, 5, new Random(1)) < 0);
    }

    @Test
    void 蛋中间空档是蛋层中心且不在要放的格子里() {
        Cell gap = DickHighwayLogic.gapCell(4, 30, -2, 4);
        assertEquals(new Cell(4, 26, -2), gap);
        // 空档不属于图案格（自己搭的时候不会把它填掉）
        assertFalse(DickHighwayLogic.buildOrder(4, 30, -2, true, 4).contains(gap));
        assertFalse(DickHighwayLogic.buildOrder(4, 30, -2, false, 4).contains(gap));
        // 蛋层（y=26）只有左右两颗，中间空 1 格
        for (boolean widthX : new boolean[]{true, false}) {
            assertEquals(2L, DickHighwayLogic.buildOrder(4, 30, -2, widthX, 4).stream()
                .filter(c -> c.y() == gap.y()).count());
        }
    }

    @Test
    void 默认参数_柱高2_搜索半径10_放置距离4点5() {
        assertEquals(2, DickHighwayLogic.DEFAULT_SHAFT_HEIGHT);
        assertEquals(10, DickHighwayLogic.DEFAULT_SEARCH_RANGE);
        assertEquals(4.5, DickHighwayLogic.DEFAULT_PLACE_REACH, 1e-9);
    }

    @Test
    void 方向判定与miku高速堵路者一致_只放身后() {
        // |x| > |z| → X 轴；符号决定正负
        assertEquals(0, DickHighwayLogic.directionFor(100, 10));
        assertEquals(2, DickHighwayLogic.directionFor(-100, 10));
        assertEquals(1, DickHighwayLogic.directionFor(10, 100));
        assertEquals(3, DickHighwayLogic.directionFor(10, -100));
        // 平局（|x| == |z|）按 miku 走 Z 轴
        assertEquals(1, DickHighwayLogic.directionFor(100, 100));
        assertEquals(3, DickHighwayLogic.directionFor(100, -100));
        // 身后判定（miku isInCorrectDirection 同款）
        assertTrue(DickHighwayLogic.isBehind(0, 99, 0, 100, 0));
        assertFalse(DickHighwayLogic.isBehind(0, 100, 0, 100, 0));
        assertFalse(DickHighwayLogic.isBehind(0, 101, 0, 100, 0));
        assertTrue(DickHighwayLogic.isBehind(2, 101, 0, 100, 0));
        assertFalse(DickHighwayLogic.isBehind(2, 99, 0, 100, 0));
        assertTrue(DickHighwayLogic.isBehind(1, 0, 99, 0, 100));
        assertFalse(DickHighwayLogic.isBehind(1, 0, 101, 0, 100));
        assertTrue(DickHighwayLogic.isBehind(3, 0, 101, 0, 100));
        assertFalse(DickHighwayLogic.isBehind(3, 0, 99, 0, 100));
        // 路宽轴：沿 X 跑 → 宽度沿 Z（蛋在南北两侧）；沿 Z 跑 → 宽度沿 X
        assertFalse(DickHighwayLogic.widthAlongX(0));
        assertFalse(DickHighwayLogic.widthAlongX(2));
        assertTrue(DickHighwayLogic.widthAlongX(1));
        assertTrue(DickHighwayLogic.widthAlongX(3));
    }

    @Test
    void 鬼手Swap的菜单槽映射_快捷栏0到8映射36到44其余原样() {
        assertEquals(36, DickHighwayLogic.menuSlotForInventoryIndex(0));
        assertEquals(44, DickHighwayLogic.menuSlotForInventoryIndex(8));
        assertEquals(9, DickHighwayLogic.menuSlotForInventoryIndex(9));
        assertEquals(35, DickHighwayLogic.menuSlotForInventoryIndex(35));
        assertEquals(40, DickHighwayLogic.menuSlotForInventoryIndex(40));
    }

    @Test
    void 移动中_一口气放完整图案且选最近候选() {
        // 站立：按每tick最大放置
        assertEquals(2, DickHighwayLogic.permitPerTick(2, 6, false));
        // 移动：至少能把这个图案剩下的全部放完
        assertEquals(6, DickHighwayLogic.permitPerTick(2, 6, true));
        assertEquals(6, DickHighwayLogic.permitPerTick(5, 6, true));
        // 移动：候选再多/过阈值也选最近的（下标 0）；没候选 -1
        assertEquals(0, DickHighwayLogic.pickIndex(50, 5, new Random(1), true));
        assertEquals(-1, DickHighwayLogic.pickIndex(0, 5, new Random(1), true));
        // 站立：保持阈值规则
        assertEquals(0, DickHighwayLogic.pickIndex(3, 5, new Random(1), false));
        int idx = DickHighwayLogic.pickIndex(5, 5, new Random(1), false);
        assertTrue(idx >= 0 && idx < 5);
    }

    @Test
    void 移动方向_按实际位移判断身后免得往回跑把方块放到脚前() {
        assertEquals(0, DickHighwayLogic.directionForMovement(0.28, 0.01));
        assertEquals(2, DickHighwayLogic.directionForMovement(-0.28, 0.01));
        assertEquals(1, DickHighwayLogic.directionForMovement(0.01, 0.28));
        assertEquals(3, DickHighwayLogic.directionForMovement(0.01, -0.28));
        // 主位移轴：x 大走 X 轴，z 大走 Z 轴；平局按 Z（同 directionFor）
        assertEquals(0, DickHighwayLogic.directionForMovement(0.10, -0.05));
        assertEquals(1, DickHighwayLogic.directionForMovement(0.05, 0.20));
        assertEquals(3, DickHighwayLogic.directionForMovement(0.20, -0.20));
        // 水平没动（原地跳）→ -1，调用方回退到站立用的 directionFor
        assertEquals(-1, DickHighwayLogic.directionForMovement(0, 0));
        // 往回跑（x 减小）时「身后」是 x 更大的格：与 directionFor 的旧判定相反
        int dir = DickHighwayLogic.directionForMovement(-0.28, 0);
        assertTrue(DickHighwayLogic.isBehind(dir, 101, 0, 100, 0));
        assertFalse(DickHighwayLogic.isBehind(dir, 99, 0, 100, 0));
    }
}
