package com.fo.addon.utils;

/**
 * 航点跟随（纯逻辑，可单测）：到点判定、转向限速、卡住判定。
 *
 * <p>三条都按「松手即停」的控制模型写：
 * <ul>
 *   <li>到点判定只看 3D 距离，到了就松手，不需要刹车距离；</li>
 *   <li>转向限速把每刻的角度变化夹住，避免 1 刻之内硬掰 90 度；</li>
 *   <li>卡住判定只看位移，不看速度——被墙顶住时速度可能还有读数，但位置不动。</li>
 * </ul>
 */
public final class WaypointFollowLogic {

    /** 玩家看向目标点时的偏航角（度）。Minecraft 约定：0 = 正南(+Z)，90 = 正西(-X)。 */
    public static float yawTo(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** 把角度归一化到 [-180, 180)。 */
    public static float wrapDegrees(float degrees) {
        float d = degrees % 360.0f;
        if (d >= 180.0f) d -= 360.0f;
        if (d < -180.0f) d += 360.0f;
        return d;
    }

    /** 两个角度之间的最短差值（b - a），范围 [-180, 180)。 */
    public static float angleDiff(float a, float b) {
        return wrapDegrees(b - a);
    }

    /** 从当前角向目标角走一步，单步不超过 maxStep 度。 */
    public static float stepYaw(float current, float target, float maxStep) {
        float diff = angleDiff(current, target);
        float step = Math.max(0.0f, maxStep);
        if (diff > step) diff = step;
        if (diff < -step) diff = -step;
        return wrapDegrees(current + diff);
    }

    /** 3D 距离是否已经进入容差。 */
    public static boolean reached(double dx, double dy, double dz, double tolerance) {
        double t = Math.max(0.0, tolerance);
        return dx * dx + dy * dy + dz * dz <= t * t;
    }

    /** 这一小步几乎没动？ */
    public static boolean barelyMoved(double movedDistance, double epsilon) {
        return movedDistance < Math.max(0.0, epsilon);
    }

    /** 连续没动的刻数超过上限就判卡住。 */
    public static boolean stuck(int stillTicks, int limit) {
        return limit > 0 && stillTicks >= limit;
    }
}
