package com.fo.addon;

import com.fo.addon.printer.PrinterLogic;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * FO 投影打印机纯逻辑测试：照 GGBOY 公式移植的可见面、角度、最近点、槽位换算、每 tick 数量。
 */
public class PrinterLogicTest {

    // ====== visibleSides：照 GGBOY PlacementUtils.getVisibleSidesFromCoords ======

    @Test
    void visibleSidesEyeAboveOnlyUp() {
        Set<Direction> sides = PrinterLogic.visibleSides(0, 2, 0, 0, 0, 0);
        assertTrue(sides.contains(Direction.UP));
        assertFalse(sides.contains(Direction.DOWN));
        // dx/dz 都在 ±0.5 内 → 水平四面全开
        assertTrue(sides.containsAll(Set.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)));
    }

    @Test
    void visibleSidesEyeBelowOnlyDown() {
        Set<Direction> sides = PrinterLogic.visibleSides(0, -2, 0, 0, 0, 0);
        assertTrue(sides.contains(Direction.DOWN));
        assertFalse(sides.contains(Direction.UP));
    }

    @Test
    void visibleSidesLevelBothUpDown() {
        Set<Direction> sides = PrinterLogic.visibleSides(0.2, 0.2, 0.2, 0, 0, 0);
        assertTrue(sides.contains(Direction.UP));
        assertTrue(sides.contains(Direction.DOWN));
        assertTrue(sides.contains(Direction.EAST));
        assertTrue(sides.contains(Direction.WEST));
        assertTrue(sides.contains(Direction.SOUTH));
        assertTrue(sides.contains(Direction.NORTH));
    }

    @Test
    void visibleSidesEastOnly() {
        // 眼睛在目标正东 +x：dx>0.5 → EAST；dx 不影响 z 轴（dz=0 → NORTH+SOUTH 两面都算可见）
        Set<Direction> sides = PrinterLogic.visibleSides(3, 0.5, 0, 0, 0, 0);
        assertTrue(sides.contains(Direction.EAST));
        assertFalse(sides.contains(Direction.WEST));
        assertTrue(sides.contains(Direction.UP)); // dy=0.5 不大于 0.5 → 上下都算
        assertTrue(sides.contains(Direction.DOWN));
    }

    // ====== 朝向角度 ======

    @Test
    void yawForDirectionMatchesGGBOY() {
        assertEquals(180.0F, PrinterLogic.yawForDirection(Direction.NORTH));
        assertEquals(0.0F, PrinterLogic.yawForDirection(Direction.SOUTH));
        assertEquals(90.0F, PrinterLogic.yawForDirection(Direction.WEST));
        assertEquals(-90.0F, PrinterLogic.yawForDirection(Direction.EAST));
        assertEquals(0.0F, PrinterLogic.yawForDirection(Direction.UP));
    }

    @Test
    void pitchForDirectionMatchesGGBOY() {
        assertEquals(-90.0F, PrinterLogic.pitchForDirection(Direction.UP));
        assertEquals(90.0F, PrinterLogic.pitchForDirection(Direction.DOWN));
        assertEquals(5.0F, PrinterLogic.pitchForDirection(Direction.NORTH));
    }

    @Test
    void yawPitchToTargets() {
        Vec3d eye = new Vec3d(0, 0, 0);
        float[] east = PrinterLogic.yawPitch(eye, new Vec3d(1, 0, 0));
        assertEquals(-90.0F, east[0], 0.001F);
        assertEquals(0.0F, east[1], 0.001F);

        float[] south = PrinterLogic.yawPitch(eye, new Vec3d(0, 0, 1));
        assertEquals(0.0F, south[0], 0.001F);
        assertEquals(0.0F, south[1], 0.001F);

        float[] up = PrinterLogic.yawPitch(eye, new Vec3d(0, 1, 0));
        assertEquals(-90.0F, up[1], 0.001F);
    }

    // ====== 箱子左右旋转 ======

    @Test
    void rotateClockwiseAndCounterClockwise() {
        assertEquals(Direction.EAST, PrinterLogic.rotateClockwise(Direction.NORTH));
        assertEquals(Direction.SOUTH, PrinterLogic.rotateClockwise(Direction.EAST));
        assertEquals(Direction.WEST, PrinterLogic.rotateClockwise(Direction.SOUTH));
        assertEquals(Direction.NORTH, PrinterLogic.rotateClockwise(Direction.WEST));

        assertEquals(Direction.WEST, PrinterLogic.rotateCounterClockwise(Direction.NORTH));
        assertEquals(Direction.NORTH, PrinterLogic.rotateCounterClockwise(Direction.EAST));
        assertEquals(Direction.EAST, PrinterLogic.rotateCounterClockwise(Direction.SOUTH));
        assertEquals(Direction.SOUTH, PrinterLogic.rotateCounterClockwise(Direction.WEST));

        assertEquals(Direction.UP, PrinterLogic.rotateClockwise(Direction.UP));
    }

    // ====== 最近点击点 ======

    @Test
    void nearestPointOnEastFace() {
        BlockPos pos = new BlockPos(0, 0, 0);
        Vec3d eye = new Vec3d(-2.0, 0.25, 0.75);
        Vec3d point = PrinterLogic.nearestPointOnFace(pos, Direction.EAST, eye);
        assertEquals(1.0, point.x, 1e-6);
        assertEquals(0.25, point.y, 1e-6);
        assertEquals(0.75, point.z, 1e-6);
    }

    @Test
    void nearestPointClampsOutsideEye() {
        BlockPos pos = new BlockPos(10, 20, 30);
        // 眼睛在方块下方很远：UP 面的点被夹到方块边界内
        Vec3d eye = new Vec3d(12.0, 0.0, 25.0);
        Vec3d point = PrinterLogic.nearestPointOnFace(pos, Direction.UP, eye);
        assertEquals(11.0, point.x, 1e-6); // 夹到 maxX=11
        assertEquals(21.0, point.y, 1e-6); // UP 面 y=maxY
        assertEquals(30.0, point.z, 1e-6); // 夹到 minZ=30
    }

    // ====== GGBOY 每 tick 数量原行为（故意保留，防被顺手改掉） ======

    @Test
    void ggboyPerTickLoopAllowsOneExtraSuccess() {
        // 设 1：placed <= 1 时继续 → 最多可成功 2 次（GGBOY 原行为，疑似作者有意加速）
        assertTrue(PrinterLogic.canPlaceMore(0, 1));
        assertTrue(PrinterLogic.canPlaceMore(1, 1));
        assertFalse(PrinterLogic.canPlaceMore(2, 1));
        // 设 6：最多可成功 7 次
        for (int placed = 0; placed <= 6; placed++) {
            assertTrue(PrinterLogic.canPlaceMore(placed, 6), "placed=" + placed);
        }
        assertFalse(PrinterLogic.canPlaceMore(7, 6));
    }

    // ====== 槽位换算（照 GGBOY indexOfItem / swapSlotWithHotbar） ======

    @Test
    void containerSlotMapping() {
        assertEquals(36, PrinterLogic.containerSlot(0));
        assertEquals(44, PrinterLogic.containerSlot(8));
        assertEquals(9, PrinterLogic.containerSlot(9));
        assertEquals(35, PrinterLogic.containerSlot(35));
    }

    @Test
    void needsHotbarSwapMatchesGGBOY() {
        // 物品就在当前选中的快捷栏槽 → 不用换
        assertFalse(PrinterLogic.needsHotbarSwap(2, 2));
        // 物品在别的快捷栏槽 → 要换
        assertTrue(PrinterLogic.needsHotbarSwap(2, 1));
        // 主背包里的物品一律要换
        assertTrue(PrinterLogic.needsHotbarSwap(9, 0));
        assertTrue(PrinterLogic.needsHotbarSwap(35, 8));
    }
}
