package com.fo.addon.utils;

import java.util.Locale;

/**
 * 开箱样本（纯数据，可单测）：录制时站在哪儿、箱子在哪儿、挖几格。
 *
 * <p>航点表只解决「怎么飞」，这张表解决「到了之后从哪儿进去」。
 * 采集模块二期会用它在别的城里做最近匹配（同朝向的城直接平移套用）。
 */
public final class FlightLootSample {

    /** 箱子方块坐标。 */
    public int chestX;
    public int chestY;
    public int chestZ;

    /** 录制时玩家站的位置（悬停点）。 */
    public double standX;
    public double standY;
    public double standZ;

    /** 录制时看向箱子的偏航角。 */
    public float yaw;

    /** 从悬停点到箱子需要挖几格（录制时按经验记 2，玩家可查文件手改）。 */
    public int dig;

    public FlightLootSample() {
    }

    public FlightLootSample(int chestX, int chestY, int chestZ,
                            double standX, double standY, double standZ, float yaw, int dig) {
        this.chestX = chestX;
        this.chestY = chestY;
        this.chestZ = chestZ;
        this.standX = standX;
        this.standY = standY;
        this.standZ = standZ;
        this.yaw = yaw;
        this.dig = dig;
    }

    public double distanceToChest(double px, double py, double pz) {
        double dx = px - (chestX + 0.5);
        double dy = py - (chestY + 0.5);
        double dz = pz - (chestZ + 0.5);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public String toJson() {
        return String.format(Locale.ROOT,
            "{\"cx\":%d,\"cy\":%d,\"cz\":%d,\"sx\":%.3f,\"sy\":%.3f,\"sz\":%.3f,\"yaw\":%.2f,\"dig\":%d}",
            chestX, chestY, chestZ, standX, standY, standZ, yaw, dig);
    }
}
