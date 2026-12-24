package com.fo.addon.ancient.core;

/**
 * 落点偏移计数（纯逻辑，可单测）。
 *
 * <p>同一个箱子连续 3 次落地都偏出井口 0.8 格以上，就判定这个箱子落不上去，
 * 拉黑换下一个，不在原地无限重试。中间有一次落正就清零。
 */
public final class LandingAttemptLogic {

    /** 允许的落点误差（格）。 */
    public static final double TOLERANCE = 0.8;
    /** 连续偏几次拉黑。 */
    public static final int MAX_FAILURES = 3;

    private LandingAttemptLogic() {
    }

    /** 落地后更新计数：偏了 +1，落正清零。 */
    public static int onTouchdown(int failures, double offset) {
        if (offset <= TOLERANCE) return 0;
        return Math.max(0, failures) + 1;
    }

    /** 是否该拉黑当前箱。 */
    public static boolean shouldBlacklist(int failures) {
        return failures >= MAX_FAILURES;
    }
}
