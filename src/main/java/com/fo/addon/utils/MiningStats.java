package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 自动挖矿统计（纯逻辑，可单测）。
 *
 * <p>按背包「钻石价值」采样：钻石 1 颗 = 1，钻石块 1 块 = 9。
 * 存盒/主动丢钻造成的下降不记为负数；丢钻记入待回收额度，捡回来不重复计数。
 */
public final class MiningStats {
    private boolean debrisMode;
    private boolean running;
    private long startTick;
    private int mined;
    private int blocks;
    private int boxes;
    private int lastValue;
    private int pendingRecovery;

    public void reset(boolean debrisMode, long startTick, int initialValue) {
        this.debrisMode = debrisMode;
        this.running = true;
        this.startTick = startTick;
        this.mined = 0;
        this.blocks = 0;
        this.boxes = 0;
        this.lastValue = initialValue;
        this.pendingRecovery = 0;
    }

    public void stop() {
        running = false;
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isDebrisMode() {
        return debrisMode;
    }

    public int mined() {
        return mined;
    }

    public int blocks() {
        return blocks;
    }

    public int boxes() {
        return boxes;
    }

    /** 背包价值变化采样：正增长累加；负增长只重置基准（存盒/丢钻不算倒退） */
    public void sample(int value) {
        if (!running) return;
        int delta = value - lastValue;
        if (delta > 0) {
            int recover = Math.min(delta, pendingRecovery);
            pendingRecovery -= recover;
            mined += delta - recover;
        }
        lastValue = value;
    }

    /** 存盒完成：基准直接落到存完后的背包价值，避免把「存进去」算成负增长 */
    public void noteStorage(int value) {
        lastValue = value;
    }

    /** 主动丢钻腾位：记入待回收额度，捡回来不重复计数；一直没捡回则这部分少算，不会多算 */
    public void noteDrop(int amount) {
        if (amount <= 0) return;
        pendingRecovery += amount;
        lastValue = Math.max(0, lastValue - amount);
    }

    public void addBlock() {
        blocks++;
    }

    public void addBox() {
        boxes++;
    }

    /** 钻石价值折算：钻石 + 钻石块 ×9 */
    public static int diamondValue(int diamonds, int diamondBlocks) {
        return diamonds + diamondBlocks * 9;
    }

    /** 效率（颗/小时），按游戏刻折算：72000 刻 = 1 小时 */
    public double efficiency(int elapsedTicks) {
        if (elapsedTicks <= 0) return 0;
        double hours = elapsedTicks / 72000.0;
        return mined / hours;
    }

    /** 游戏刻 → 中文时长 */
    public static String formatDuration(int ticks) {
        int totalSeconds = Math.max(0, ticks) / 20;
        int hours = totalSeconds / 3600;
        int minutes = (totalSeconds % 3600) / 60;
        int seconds = totalSeconds % 60;
        if (hours > 0) return hours + "小时" + minutes + "分";
        if (minutes > 0) return minutes + "分" + seconds + "秒";
        return seconds + "秒";
    }

    /** HUD 四行；pickaxeText 由模块传入（如「时运镐 1203/1561」） */
    public List<String> hudLines(int elapsedTicks, String pickaxeText) {
        List<String> lines = new ArrayList<>(4);
        lines.add("FO 自动挖矿");
        lines.add(countText());
        lines.add(String.format(Locale.ROOT, "%.1f %s/小时 · %s",
            efficiency(elapsedTicks), debrisMode ? "个" : "颗", formatDuration(elapsedTicks)));
        lines.add(pickaxeText + " · 存盒 " + boxes + " 次");
        return lines;
    }

    /** 聊天汇报一行 */
    public String chatLine(int elapsedTicks, String pickaxeText) {
        return "本局 " + formatDuration(elapsedTicks)
            + "｜" + countText()
            + String.format(Locale.ROOT, "｜效率 %.1f %s/小时", efficiency(elapsedTicks), debrisMode ? "个" : "颗")
            + "｜存盒 " + boxes + " 次"
            + "｜" + pickaxeText;
    }

    private String countText() {
        if (debrisMode) return "远古残骸 " + mined + " 个";
        return "钻石 " + mined + " 颗（合成 " + blocks + " 块）";
    }
}
