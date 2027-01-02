package com.fo.addon.printer;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;
import java.util.Set;

/**
 * FO 投影打印机纯逻辑：可见面、目标角度、最近点、槽位换算、每 tick 数量判定。
 * 全部照 GGBOY PlacementUtils / Printer 的公式移植，便于单测。
 */
public final class PrinterLogic {
    private PrinterLogic() {
    }

    /**
     * 照 GGBOY PlacementUtils.getVisibleSidesFromCoords：
     * 以眼睛坐标到目标中心坐标的差值，判断几何上能看到哪些面（不发射线）。
     */
    public static Set<Direction> visibleSides(double eyeX, double eyeY, double eyeZ,
                                              double targetX, double targetY, double targetZ) {
        double dx = eyeX - targetX;
        double dy = eyeY - targetY;
        double dz = eyeZ - targetZ;
        Set<Direction> set = EnumSet.noneOf(Direction.class);

        if (dy > 0.5) {
            set.add(Direction.UP);
        } else if (dy < -0.5) {
            set.add(Direction.DOWN);
        } else {
            set.add(Direction.UP);
            set.add(Direction.DOWN);
        }

        if (dx > 0.5) {
            set.add(Direction.EAST);
        } else if (dx < -0.5) {
            set.add(Direction.WEST);
        } else {
            set.add(Direction.EAST);
            set.add(Direction.WEST);
        }

        if (dz > 0.5) {
            set.add(Direction.SOUTH);
        } else if (dz < -0.5) {
            set.add(Direction.NORTH);
        } else {
            set.add(Direction.SOUTH);
            set.add(Direction.NORTH);
        }

        return set;
    }

    public static Set<Direction> visibleSides(Vec3d eye, Vec3d target) {
        return visibleSides(eye.x, eye.y, eye.z, target.x, target.y, target.z);
    }

    /** 照 GGBOY PlacementUtils.getYawForDirection。 */
    public static float yawForDirection(Direction direction) {
        if (direction == null) return 0.0F;
        return switch (direction) {
            case NORTH -> 180.0F;
            case WEST -> 90.0F;
            case EAST -> -90.0F;
            default -> 0.0F;
        };
    }

    /** 照 GGBOY PlacementUtils.getPitchForDirection。 */
    public static float pitchForDirection(Direction direction) {
        if (direction == null) return 0.0F;
        return switch (direction) {
            case UP -> -90.0F;
            case DOWN -> 90.0F;
            default -> 5.0F;
        };
    }

    /** 照 GGBOY Rotation 的 yaw/pitch 算法（从眼睛看目标点）。 */
    public static float[] yawPitch(Vec3d eye, Vec3d target) {
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, horizontal)));
        return new float[]{MathHelper.wrapDegrees(yaw), MathHelper.wrapDegrees(pitch)};
    }

    /** 照 GGBOY Printer.rotateClockwise。 */
    public static Direction rotateClockwise(Direction direction) {
        return switch (direction) {
            case NORTH -> Direction.EAST;
            case SOUTH -> Direction.WEST;
            case EAST -> Direction.SOUTH;
            case WEST -> Direction.NORTH;
            default -> direction;
        };
    }

    /** 照 GGBOY Printer.rotateCounterClockwise。 */
    public static Direction rotateCounterClockwise(Direction direction) {
        return switch (direction) {
            case NORTH -> Direction.WEST;
            case SOUTH -> Direction.EAST;
            case EAST -> Direction.NORTH;
            case WEST -> Direction.SOUTH;
            default -> direction;
        };
    }

    /** 照 GGBOY PlacementUtils.getNearestPointOnFace：眼睛在方块面上投影的最近点。 */
    public static Vec3d nearestPointOnFace(BlockPos pos, Direction direction, Vec3d eyePos) {
        double minX = pos.getX();
        double maxX = pos.getX() + 1.0;
        double minY = pos.getY();
        double maxY = pos.getY() + 1.0;
        double minZ = pos.getZ();
        double maxZ = pos.getZ() + 1.0;
        double x = eyePos.x;
        double y = eyePos.y;
        double z = eyePos.z;

        switch (direction) {
            case NORTH -> {
                z = minZ;
                x = clamp(x, minX, maxX);
                y = clamp(y, minY, maxY);
            }
            case SOUTH -> {
                z = maxZ;
                x = clamp(x, minX, maxX);
                y = clamp(y, minY, maxY);
            }
            case WEST -> {
                x = minX;
                y = clamp(y, minY, maxY);
                z = clamp(z, minZ, maxZ);
            }
            case EAST -> {
                x = maxX;
                y = clamp(y, minY, maxY);
                z = clamp(z, minZ, maxZ);
            }
            case UP -> {
                y = maxY;
                x = clamp(x, minX, maxX);
                z = clamp(z, minZ, maxZ);
            }
            case DOWN -> {
                y = minY;
                x = clamp(x, minX, maxX);
                z = clamp(z, minZ, maxZ);
            }
        }
        return new Vec3d(x, y, z);
    }

    private static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }

    /**
     * 照 GGBOY Printer 的循环条件 i3 <= i（保留原行为）：
     * 已成功 placed 次时，若 placed <= limit 仍继续尝试。
     */
    public static boolean canPlaceMore(int placed, int limit) {
        return placed <= limit;
    }

    /**
     * 玩家背包下标 → 玩家界面容器槽号。
     * 快捷栏 0~8 → 36~44；主背包 9~35 不变（照 GGBOY InventoryUtils.indexOfItem 的换算）。
     */
    public static int containerSlot(int inventoryIndex) {
        return inventoryIndex < 9 ? inventoryIndex + 36 : inventoryIndex;
    }

    /** 照 GGBOY InventoryUtils.swapSlotWithHotbar：i - 36 != selected 才需要换槽。 */
    public static boolean needsHotbarSwap(int inventoryIndex, int selectedHotbar) {
        return containerSlot(inventoryIndex) - 36 != selectedHotbar;
    }
}
