package com.door.hunt.utils;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * 移动引擎精简版 (从 SlimefunHelper-1.21.1 MovTasks.ENGIN 移植核心两个方法)：
 * simulateMovement 模拟碰撞后实际可达位移；checkEnvironmentCollision 判定位置是否可站立。
 */
public class MovEngine {
    private static final MinecraftClient mc = MinecraftClient.getInstance();

    /** 模拟实体从 from 出发沿 delta 移动，返回碰撞调整后的实际位移 (不改变实体真实位置) */
    public static Vec3d simulateMovement(Entity entity, Vec3d from, Vec3d delta) {
        Vec3d original = entity.getPos();
        boolean hc = entity.horizontalCollision;
        boolean vc = entity.verticalCollision;
        boolean gc = entity.groundCollision;
        entity.setPosition(from);
        Vec3d actual;
        try {
            entity.move(net.minecraft.entity.MovementType.SELF, delta);
            actual = entity.getPos().subtract(from);
        } finally {
            entity.setPosition(original);
            entity.horizontalCollision = hc;
            entity.verticalCollision = vc;
            entity.groundCollision = gc;
        }
        return actual;
    }

    /** 判定实体放在 pos 处是否与环境/实体碰撞 (true = 有碰撞) */
    public static boolean checkEnvironmentCollision(Entity entity, Vec3d pos, boolean useBoundingBox) {
        Box box = entity.getBoundingBox().offset(pos.subtract(entity.getPos()));
        return !mc.world.isSpaceEmpty(entity, box);
    }
}
