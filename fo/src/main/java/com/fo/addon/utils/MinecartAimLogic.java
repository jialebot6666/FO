package com.fo.addon.utils;

/**
 * 自动上矿车的瞄准与距离计算，纯逻辑，方便单测。
 *
 * <p>MC 的坐标约定：yaw 0 朝 +Z（南），90 朝 -X（西）；pitch -90 抬头看天，90 低头看地。
 */
public final class MinecartAimLogic {

    private MinecartAimLogic() {
    }

    /** 从眼睛看目标点的 yaw（-180~180）。 */
    public static float yawTo(double eyeX, double eyeZ, double targetX, double targetZ) {
        double dx = targetX - eyeX;
        double dz = targetZ - eyeZ;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** 从眼睛看目标点的 pitch（-90~90，负=抬头）。 */
    public static float pitchTo(double eyeX, double eyeY, double eyeZ,
                                double targetX, double targetY, double targetZ) {
        double dx = targetX - eyeX;
        double dy = targetY - eyeY;
        double dz = targetZ - eyeZ;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        return (float) Math.toDegrees(Math.atan2(-dy, horizontal));
    }

    /** yaw/pitch 对应的单位方向向量 {x, y, z}。 */
    public static double[] direction(float yaw, float pitch) {
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double cosPitch = Math.cos(pitchRad);
        return new double[]{
            -Math.sin(yawRad) * cosPitch,
            -Math.sin(pitchRad),
            Math.cos(yawRad) * cosPitch
        };
    }

    /** 点到轴对齐碰撞箱最近点的距离（眼睛到矿车碰撞箱，反作弊就是按这个算的）。 */
    public static double distanceToBox(double px, double py, double pz,
                                       double minX, double minY, double minZ,
                                       double maxX, double maxY, double maxZ) {
        double cx = clamp(px, minX, maxX);
        double cy = clamp(py, minY, maxY);
        double cz = clamp(pz, minZ, maxZ);
        double dx = px - cx;
        double dy = py - cy;
        double dz = pz - cz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * 这一 tick 该不该尝试上车。
     *
     * @param inCart       已经在矿车上
     * @param hasTarget    范围里找到了空矿车
     * @param inRange      距离在检测范围内
     * @param standingOk   站定且在地面
     * @param requireStand 设置项「要求站定」
     * @param cooldownOver 尝试冷却已过
     */
    public static boolean canAttempt(boolean inCart,
                                     boolean hasTarget,
                                     boolean inRange,
                                     boolean standingOk,
                                     boolean requireStand,
                                     boolean cooldownOver) {
        if (inCart || !hasTarget || !inRange || !cooldownOver) return false;
        return !requireStand || standingOk;
    }

    private static double clamp(double v, double min, double max) {
        return v < min ? min : Math.min(v, max);
    }
}
