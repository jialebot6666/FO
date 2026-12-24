package com.fo.addon.utils;

/**
 * FO Pitch40 修复版 · 纯逻辑（不碰 Minecraft，可单测）。
 *
 * <p>背景（2026-12 按 1.21.11 实际 Meteor 源码重写）：
 * jefff 的 {@code Pitch40Util} 用 {@code getPitch() == -40} 判断“正在抬头”、用 {@code y >= upper} 结束爬升——
 * 那依赖 1.21.1 及更早的 Meteor Pitch40（抬头时俯仰角钉死在 -40°、到上界才低头）。
 * 1.21.11 的 Meteor Pitch40 改成了锯齿循环：跌到下界后以 5.45°/刻 抬头，到 -54.77° 立刻翻回
 * 0.90°/刻 慢扫回 +37.72°，之后不再抬头，直到再跌回下界；上界只在刚抬头那十几刻的窗口内才生效。
 * 新版上这两条旧判据都不成立，所以这里改成：
 *
 * <ul>
 *   <li><b>爬升阶段</b>：高度跌到下界（Meteor 开始抬头）就算进入爬升；开头俯仰角过渡期会惯性再往下掉一段，
 *       先记阶段最低点，从低点回升 {@link #ARM_RISE} 格才“武装”到顶计时；之后连续
 *       {@link #APEX_SETTLE_TICKS} 刻没创出新高（容差 {@link #NEW_HIGH_EPS}）才判到顶。</li>
 *   <li><b>到顶</b>：上界 = 当前高度 - 5，下界 = 上界 - 间距（间距钳在 [{@link #MIN_GAP}, {@link #MAX_GAP}]）。</li>
 *   <li><b>补烟花</b>：爬升阶段 + 正在滑翔 + 实际俯仰角已经大幅抬头（&le; {@link #BOOST_MAX_PITCH}，
 *       否则烟花沿视线会把人往下推）+ 未到上界 + 竖直速度低于阈值 + 冷却到点 + 本轮没补满（默认每轮 1 发）。</li>
 *   <li><b>兜底</b>：爬升阶段跌破下界 {@link #FALLBACK_DROP} 格（没烟花/被卡住）就地重设一轮。</li>
 * </ul>
 */
public final class Pitch40FlightLogic {

    /** 上界放在当前高度下方多少格（jefff 的 Y-5，保证“高于上界”的启动校验能过）。 */
    public static final double UPPER_OFFSET = 5.0;

    /** 边界间距下限：Meteor 要求“离下界至少 40 格”，40 正好卡边界，41 才稳。 */
    public static final double MIN_GAP = 41.0;

    /** 边界间距上限，只防手滑填个天文数字。 */
    public static final double MAX_GAP = 1000.0;

    /** 到顶判定：连续多少刻没创出新高。 */
    public static final int APEX_SETTLE_TICKS = 3;

    /** 新高容差：不到 1cm 的抖动不算新高。 */
    public static final double NEW_HIGH_EPS = 0.01;

    /** 从阶段低点回升这么多格才武装到顶计时，躲开抬头转换期的惯性下坠。 */
    public static final double ARM_RISE = 0.5;

    /** 爬升阶段跌破下界这么多格就兜底重设（新 Meteor 抬头过渡期本来就会往下掉十来格，别设小了）。 */
    public static final double FALLBACK_DROP = 30.0;

    /**
     * 补烟花要求实际俯仰角不高于这个值（至少抬头 35°）。
     *
     * <p>新版锯齿的仰角从 -54.77° 以 0.90°/刻 慢慢扫回 +37.72°，全程约 100 刻；
     * 若门槛放到 -10°，「虽然仰着但已经接近平飞」的几十刻也会补，火箭推力大半变水平、一轮连补好几发。
     * 收到 -35° 后只在刚抬头、最陡的那 ~22 刻（真正把推力换成高度）里补。
     */
    public static final float BOOST_MAX_PITCH = -35.0f;

    private Pitch40FlightLogic() {
    }

    /** 上界 = 当前高度 - 5（跟 jefff 一样不做世界高度钳制：1000 格高开就是 995，要能飞到哪就设到哪）。 */
    public static double upperFor(double y) {
        return y - UPPER_OFFSET;
    }

    /** 间距钳位：不到 41 一律按 41（Meteor 的启动校验），上限只防手滑。 */
    public static double gapOf(double requested) {
        return clamp(requested, MIN_GAP, MAX_GAP);
    }

    /** 下界 = 上界 - 间距。 */
    public static double lowerFor(double upper, double requestedGap) {
        return upper - gapOf(requestedGap);
    }

    /**
     * 补烟花判据：爬升阶段 + 正在滑翔 + 冷却好了 + 本轮还没补满 + 还没到上界 + 玩家真的在大幅抬头
     * （pitch &le; -35°）+ 掉速。
     *
     * <p>抬头门槛是这次重写的关键：新 Meteor 跌到下界后要十几刻才能把头从 +37.72° 转到 -54.77°，
     * 这期间 vy 还是负的，若照 jefff 老规则立刻放烟花，玩家脸朝下，火箭沿视线把人越推越低；
     * 而扫回了一半（低头到 -10° 以上）再补，推力方向已经不够陡，纯浪费。
     * 配合每轮上限（默认 1 发）把次数压回 jefff 那种「偶尔补一发」。
     */
    public static boolean shouldBoost(boolean climbing, boolean gliding, double y, double upper,
                                      double vy, float pitch, double threshold, int cooldownTicks,
                                      int shotsThisClimb, int maxShotsPerClimb) {
        if (!climbing || !gliding) return false;
        if (cooldownTicks > 0) return false;
        if (shotsThisClimb >= maxShotsPerClimb) return false;
        if (y >= upper) return false;
        if (pitch > BOOST_MAX_PITCH) return false;
        return vy < threshold;
    }

    /** 掉得太狠：低于下界 {@link #FALLBACK_DROP} 格，直接重设，别让它继续往下带高度带。 */
    public static boolean shouldResetFallback(double y, double lower) {
        return y <= lower - FALLBACK_DROP;
    }

    /** 重连续飞闸门：活着、非创造/旁观、不在排队（allowFlying=false）。 */
    public static boolean resumeGate(boolean alive, boolean creative, boolean spectator, boolean allowFlying) {
        return alive && !creative && !spectator && !allowFlying;
    }

    private static double clamp(double v, double min, double max) {
        return v < min ? min : Math.min(v, max);
    }

    /**
     * 爬升阶段跟踪器。状态机：
     *
     * <pre>
     *   俯冲/等待  --(y <= 下界)-->  爬升·找低点  --(从低点回升 ARM_RISE)-->  爬升·数新高
     *        ^                                                                   |
     *        +---------------------- 到顶（连续 3 刻没新高）-----------------------+
     * </pre>
     */
    public static final class ClimbTracker {
        private boolean climbing;
        private boolean armed;
        private double lowY;
        private double maxY;
        private int staleTicks;

        /**
         * 每刻喂当前高度。
         *
         * @return true 表示这一刻判定到顶（调用方重设边界后要调用 {@link #finishClimb()}）
         */
        public boolean tick(double y, double lower) {
            if (!climbing) {
                if (y <= lower) beginClimb(y);
                return false;
            }
            if (!armed) {
                if (y < lowY) {
                    lowY = y;
                } else if (y >= lowY + ARM_RISE) {
                    armed = true;
                    maxY = y;
                    staleTicks = 0;
                }
                return false;
            }
            if (y > maxY + NEW_HIGH_EPS) {
                maxY = y;
                staleTicks = 0;
                return false;
            }
            staleTicks++;
            return staleTicks >= APEX_SETTLE_TICKS;
        }

        /** 进入 / 重开一轮爬升（从当前高度重新找阶段低点）。 */
        public void beginClimb(double y) {
            climbing = true;
            armed = false;
            lowY = y;
            maxY = y;
            staleTicks = 0;
        }

        /** 到顶重设边界后：退出爬升阶段，等下一次跌回下界。 */
        public void finishClimb() {
            climbing = false;
            armed = false;
            staleTicks = 0;
        }

        public void reset() {
            climbing = false;
            armed = false;
            lowY = 0;
            maxY = 0;
            staleTicks = 0;
        }

        public boolean isClimbing() {
            return climbing;
        }

        public boolean isArmed() {
            return armed;
        }

        public double lowY() {
            return lowY;
        }

        public double maxY() {
            return maxY;
        }
    }
}