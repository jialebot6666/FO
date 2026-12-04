package com.fo.addon.utils;

import java.util.Locale;

/**
 * 航线航点（纯数据，可单测）。
 *
 * <p>一个航点 = 「飞到这个坐标，然后松手停顿 holdTicks 刻，再按这个朝向飞下一段」。
 * 因为 SLM 的简单鞘翅控制是「松手即停」，回放不需要刹车距离，所以航点可以直接用折线串起来。
 *
 * <p>字段全 public：这是数据载体，不是业务对象，越简单越好序列化。
 */
public final class FlightRoutePoint {

    /** 坐标（脚底位置）。 */
    public double x;
    public double y;
    public double z;

    /** 朝向（度）。 */
    public float yaw;
    public float pitch;

    /** 到点后停几刻。 */
    public int holdTicks;

    /** 这一段是否要放烟花。 */
    public boolean firework;

    public FlightRoutePoint() {
    }

    public FlightRoutePoint(double x, double y, double z, float yaw, float pitch, int holdTicks, boolean firework) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.holdTicks = holdTicks;
        this.firework = firework;
    }

    public FlightRoutePoint copy() {
        return new FlightRoutePoint(x, y, z, yaw, pitch, holdTicks, firework);
    }

    /** 到指定坐标的直线距离。 */
    public double distanceTo(double px, double py, double pz) {
        double dx = px - x;
        double dy = py - y;
        double dz = pz - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public String toJson() {
        return String.format(Locale.ROOT,
            "{\"x\":%.3f,\"y\":%.3f,\"z\":%.3f,\"yaw\":%.2f,\"pitch\":%.2f,\"hold\":%d,\"fw\":%b}",
            x, y, z, yaw, pitch, holdTicks, firework);
    }
}
