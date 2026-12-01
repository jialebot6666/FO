package com.door.hunt.utils;

/** 全局 tick 计数 (从 SlimefunHelper Tasks.getTick 简化)：由 PositionPredict 的 TickEvent.Post 每 tick 自增。 */
public class TickCounter {
    public static int tick = 0;
}
