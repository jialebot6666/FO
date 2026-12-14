package com.fo.addon.utils;

/**
 * FO Pitch40 修复版 · 纯逻辑（不碰 Minecraft，可单测）。
 *
 * <p>背景：jefff 的 {@code Pitch40Util} 用 {@code getPitch() == -40} 判断"正在抬头"，
 * 那是 2021 年老版 Meteor 的写法（当时俯仰角是 int，抬头直接钉死在 -40）。
 * 2025-04 起 Meteor 改成浮点步进（现在抬头是 -54.77、低头 +37.72，每刻 5.45°/0.90° 还带随机），
 * 这个等值判断永远不成立，自动烟花与顶点抬边界一起失效。
 *
 * <p>这里换成两套不依赖俯仰角的判据：
 * <ul>
 *   <li>抬头/低头：沿用 Meteor 自己的高度滞回（低于下界抬头、高于上界低头、中间保持）；</li>
 *   <li>到顶：靠近上界之后，连续若干刻没有创出新高。</li>
 * </ul>
 */
public final class Pitch40FlightLogic {

    /** 上界放在当前高度下方多少格（jefff 的 Y-5，保证"高于上界"的启动校验能过）。 */
    public static final double UPPER_OFFSET = 5.0;

    /** 边界间距下限：Meteor 要求"离下界至少 40 格"，40 正好卡边界，41 才稳。 */
    public static final double MIN_GAP = 41.0;

    /** 边界间距上限，防手滑填个几千把区块拉爆。 */
    public static final double MAX_GAP = 200.0;

    /** 上界允许范围（世界高度 -64 ~ 320）。 */
    public static final double MIN_UPPER = -64.0;
    public static final double MAX_UPPER = 320.0;

    /** 判定"到顶"需要连续多少刻没创新高。 */
    public static final int APEX_SETTLE_TICKS = 3;

    /** 只有在上界下方这么多格以内才认"到顶"，防止爬到一半失速把高度带往下带。 */
    public static final double APEX_WINDOW = 5.0;

    /** 掉到下界以下这么多格就无条件重设（jefff 的兜底分支）。 */
    public static final double FALLBACK_DROP = 10.0;

    private Pitch40FlightLogic() {
    }

    /** 和 Meteor 的 Pitch40 同一套滞回：到顶低头、到底抬头、中间保持。 */
    public static boolean nextClimbing(double y, double lower, double upper, boolean prev) {
        if (y >= upper) return false;
        if (y <= lower) return true;
        return prev;
    }

    /** 上界 = 当前高度 - 5，钳在世界高度内。 */
    public static double upperFor(double y) {
        return clamp(y - UPPER_OFFSET, MIN_UPPER, MAX_UPPER);
    }

    /** 间距钳位：不到 41 一律按 41，超 200 按 200。 */
    public static double gapOf(double requested) {
        return clamp(requested, MIN_GAP, MAX_GAP);
    }

    /** 下界 = 上界 - 间距。 */
    public static double lowerFor(double upper, double requestedGap) {
        return upper - gapOf(requestedGap);
    }

    /** 是否已经贴到上界附近（到顶判定的前置条件）。 */
    public static boolean nearUpper(double y, double upper) {
        return y >= upper - APEX_WINDOW;
    }

    /** 补烟花：抬头阶段 + 没到上界 + 竖直速度低于阈值 + 冷却好了。 */
    public static boolean shouldBoost(boolean climbing, double y, double upper, double vy,
                                      double threshold, int cooldownTicks) {
        if (!climbing) return false;
        if (cooldownTicks > 0) return false;
        if (y >= upper) return false;
        return vy < threshold;
    }

    /** 掉得太狠：低于下界 10 格，直接重设，别等它自己爬回来。 */
    public static boolean shouldResetFallback(double y, double lower) {
        return y <= lower - FALLBACK_DROP;
    }

    /** 重连续飞闸门：在世界里、活着、非创造/旁观、没有飞行权限（=不在排队）、带鞘翅、上一刻在飞。 */
    public static boolean mayResume(boolean inWorld, boolean alive, boolean creative, boolean spectator,
                                    boolean allowFlying, boolean hasElytra, boolean wasFlying) {
        return inWorld && alive && !creative && !spectator && !allowFlying && hasElytra && wasFlying;
    }

    private static double clamp(double v, double min, double max) {
        return v < min ? min : Math.min(v, max);
    }

    /**
     * 到顶跟踪器：只在"抬头 + 贴近上界"时工作，记录本轮爬升的最高点，
     * 连续 {@code settleTicks} 刻没超过它就判到顶。
     */
    public static final class ApexTracker {
        private boolean tracking;
        private double maxY;
        private int staleTicks;

        /**
         * @return true 表示这一刻判定到顶，调用方应该重设边界
         */
        public boolean tick(boolean climbing, double y, double upper, int settleTicks) {
            if (!climbing || !nearUpper(y, upper)) {
                reset();
                return false;
            }
            if (!tracking) {
                tracking = true;
                maxY = y;
                staleTicks = 0;
                return false;
            }
            if (y > maxY + 1e-6) {
                maxY = y;
                staleTicks = 0;
                return false;
            }
            staleTicks++;
            if (staleTicks >= Math.max(1, settleTicks)) {
                reset();
                return true;
            }
            return false;
        }

        public void reset() {
            tracking = false;
            maxY = 0;
            staleTicks = 0;
        }

        public boolean tracking() {
            return tracking;
        }

        public double maxY() {
            return maxY;
        }
    }
}