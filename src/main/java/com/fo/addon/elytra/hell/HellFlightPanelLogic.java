package com.fo.addon.elytra.hell;

import java.util.Locale;

/** 地狱飞行控制面板的纯计算与格式化工具（不依赖 Minecraft 运行时，便于单测）。 */
public final class HellFlightPanelLogic {
    private HellFlightPanelLogic() {}

    /** 两列步进按钮单次增减后的数值（限制在设置允许范围内）。 */
    public static int step(int current, int delta, int min, int max) {
        long next = (long) current + delta;
        if (next < min) next = min;
        if (next > max) next = max;
        return (int) next;
    }

    /** 已飞 / (已飞 + 剩余)，异常与空数据统一当作 0。 */
    public static double progress(double traveled, double remaining) {
        if (!Double.isFinite(traveled) || !Double.isFinite(remaining)) return 0;
        double t = Math.max(0, traveled);
        double r = Math.max(0, remaining);
        double total = t + r;
        if (total <= 0) return 0;
        return Math.max(0, Math.min(1, t / total));
    }

    public static int progressPercent(double traveled, double remaining) {
        return (int) Math.round(progress(traveled, remaining) * 100);
    }

    /** 面板里的距离统一用完整整数和千位逗号显示，避免大数字难读。 */
    public static String formatDistance(double distance) {
        if (!Double.isFinite(distance) || distance <= 0) return "0 格";
        return String.format(Locale.CHINA, "%,d 格", Math.round(distance));
    }

    public static String formatSpeed(double averageSpeed) {
        if (!Double.isFinite(averageSpeed) || averageSpeed < 0) averageSpeed = 0;
        return String.format(Locale.CHINA, "%.1f 格/秒", averageSpeed);
    }

    public static String formatEta(double remaining, double averageSpeed) {
        if (!Double.isFinite(remaining) || remaining < 0) return "未知";
        if (!Double.isFinite(averageSpeed) || averageSpeed < 0.1) return "未知";
        return HellFlightLogic.formatDuration((int) (remaining / averageSpeed * 20));
    }
}
