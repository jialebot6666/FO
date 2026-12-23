package com.fo.addon.vault;

/**
 * 盾构机「一面施工结束后自动重试」的纯判定。
 *
 * <p>男中音 Builder 报 Done 时，最后几块方块（尤其是刚放下的海晶灯地板）不一定已经同步到客户端；
 * 旧实现当场回读校验失败就暂停等人，日志里大量「施工结束但第 X/Y 面没完成」都是这样来的。
 * 这里改成：先等 {@link #SETTLE_TICKS} 刻再判，仍未完成就自动重试，达到上限才暂停。
 */
public final class FaceRetryLogic {

    /** Builder 结束后先等多少刻，让方块数据同步。 */
    public static final int SETTLE_TICKS = 10;

    /** 默认自动重试次数。 */
    public static final int DEFAULT_RETRIES = 3;

    public enum Decision {
        /** 这一面已经完成，推进到下一面。 */
        COMPLETE,
        /** 还在等待方块同步。 */
        WAIT,
        /** 宽限期过了仍没完成，自动重试。 */
        RETRY,
        /** 自动重试次数用完，暂停等人。 */
        PAUSE
    }

    private FaceRetryLogic() {
    }

    /**
     * @param complete     回读校验是否已经通过
     * @param waitedTicks  Builder 结束后已经等了多少刻
     * @param retries      这一面已经自动重试了几次
     * @param maxRetries   最多自动重试几次（0 = 不重试，直接暂停）
     */
    public static Decision decide(boolean complete, int waitedTicks, int retries, int maxRetries) {
        if (complete) {
            return Decision.COMPLETE;
        }
        if (waitedTicks < SETTLE_TICKS) {
            return Decision.WAIT;
        }
        return shouldRetry(retries, maxRetries) ? Decision.RETRY : Decision.PAUSE;
    }

    /** Builder 自己暂停/超时这类明确失败是否还值得自动重试。 */
    public static boolean shouldRetry(int retries, int maxRetries) {
        return retries < Math.max(0, maxRetries);
    }
}
