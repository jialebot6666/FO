package com.fo.addon.utils;

/**
 * FO 搜索高亮的渐显/渐隐动画逻辑（纯逻辑，可单测）。
 */
public final class HighlightFadeLogic {

    /** 默认渐变时长（秒）。 */
    public static final double DEFAULT_FADE_SECONDS = 0.4;

    private HighlightFadeLogic() {}

    /**
     * 推进一步渐变进度。
     *
     * @param progress 当前进度 0~1
     * @param active 目标是否仍匹配
     * @param deltaSeconds 距上一帧经过的秒数（负数按 0 处理）
     * @param durationSeconds 从 0 到 1 所需秒数；小于等于 0 表示立即完成
     * @return 新的进度 0~1
     */
    public static float step(float progress, boolean active, double deltaSeconds, double durationSeconds) {
        float current = Math.max(0f, Math.min(1f, progress));
        if (durationSeconds <= 0.0) return active ? 1f : 0f;

        double delta = Math.max(0.0, deltaSeconds) / durationSeconds;
        double next = active ? current + delta : current - delta;
        return (float) Math.max(0.0, Math.min(1.0, next));
    }

    /** 平滑曲线（smoothstep），让渐显渐隐两头慢、中间快。 */
    public static float smoothstep(float progress) {
        float t = Math.max(0f, Math.min(1f, progress));
        return t * t * (3f - 2f * t);
    }

    /** 按渐变进度算最终颜色透明度（0~255）。 */
    public static int alpha(int baseAlpha, float progress) {
        double clamped = Math.max(0, Math.min(255, baseAlpha));
        return (int) Math.round(clamped * smoothstep(progress));
    }

    /** 已淡出完毕、可以从记录表里移除。 */
    public static boolean shouldRemove(float progress, boolean active) {
        return !active && progress <= 0f;
    }
}