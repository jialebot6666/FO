package com.fo.addon.ancient.core;

/**
 * 单箱作业时长预算（纯逻辑，可单测）。
 *
 * <p>从盘旋开始计时，覆盖降落、挖井、开箱、升井整段；超过「单箱最长作业」就把当前箱拉黑
 * 换下一个，不整任务暂停。0 表示关闭。
 */
public final class ChestTimeBudgetLogic {

    private ChestTimeBudgetLogic() {
    }

    /** 是否已超时。minutes ≤0 视为不检测。 */
    public static boolean expired(int ticks, int minutes) {
        if (minutes <= 0) return false;
        return ticks > minutes * 20 * 60;
    }
}
