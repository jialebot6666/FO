package com.door.hunt.utils.entity;

import net.minecraft.util.math.Vec3d;

/** 实体位置预测器接口 (从 SlimefunHelper-1.21.1 移植)。 */
public interface Predictor {
    Vec3d getKnownDeltaMovement();

    Vec3d predict(int ticksLater, int method, int useTickBefore);
}
