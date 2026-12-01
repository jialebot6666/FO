package com.door.hunt.utils.entity;

import com.door.hunt.utils.MathUtils;
import com.door.hunt.utils.TickCounter;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/**
 * 实体位置历史 + 预测实现 (从 SlimefunHelper-1.21.1 移植，Tasks.getTick → TickCounter.tick)。
 * 本地玩家每 tick 记录；其它玩家在收到位置包后由 PositionPredict 驱动记录。
 */
public class PredictorImpl implements Predictor {
    private static final MinecraftClient mc = MinecraftClient.getInstance();
    private final Entity owner;
    private final Deque<KnownPosition> positions = new ArrayDeque<>();
    private static final int MAX_HISTORY = 30;

    public PredictorImpl(Entity owner) {
        this.owner = owner;
    }

    public void tick() {
        while (positions.size() > MAX_HISTORY) {
            positions.removeFirst();
        }
        if (mc.player == this.owner) {
            addRecord(new KnownPosition(owner.getPos(), TickCounter.tick));
        }
    }

    /** 收到位置包后记录 (位置包已应用后调用) */
    public void onEntityPositionUpdate(Entity entity) {
        if (entity == owner) {
            addRecord(new KnownPosition(owner.getPos(), TickCounter.tick));
        }
    }

    /** 基于最近两个已知位置计算每 tick 位移向量 */
    public Vec3d getKnownDeltaMovement() {
        if (positions.size() < 2) return Vec3d.ZERO;
        Iterator<KnownPosition> it = positions.descendingIterator();
        KnownPosition newest = it.next();
        KnownPosition second = it.next();
        int dt = newest.tick() - second.tick();
        if (dt == 0) {
            return newest.vec3d().subtract(second.vec3d());
        }
        Vec3d displacement = newest.vec3d().subtract(second.vec3d());
        return displacement.multiply(1.0 / dt);
    }

    /** 预测未来位置：method 1=线性回归 2=二次回归 3=NVPredictor 其它=零速外推 */
    public Vec3d predict(int ticksLater, int method, int useTicksBefore) {
        if (ticksLater == 0) return owner.getPos();
        int currentTick = TickCounter.tick;
        Vec3d currentPos = owner.getPos();

        List<KnownPosition> histRecords = new ArrayList<>();
        KnownPosition lastKnown = null;
        boolean add = false;
        for (KnownPosition pos : positions) {
            if (pos.tick() >= currentTick - useTicksBefore) {
                add = true;
                if (lastKnown != null) {
                    histRecords.add(lastKnown);
                }
            }
            lastKnown = pos;
        }
        if (lastKnown != null && add) {
            histRecords.add(lastKnown);
        }
        if (histRecords.isEmpty()) {
            return currentPos;
        }
        int lastTick0 = histRecords.get(histRecords.size() - 1).tick();
        int firstTick0 = histRecords.get(0).tick();
        int startTick0 = currentTick - useTicksBefore;
        if (currentTick + ticksLater < firstTick0) {
            return histRecords.get(0).vec3d();
        }
        if (startTick0 >= lastTick0) {
            return currentPos;
        }
        if (firstTick0 > startTick0) {
            KnownPosition firstPosition = histRecords.get(0);
            histRecords.add(0, new KnownPosition(firstPosition.vec3d(), startTick0));
            firstTick0 = startTick0;
        }
        int usableTicks = lastTick0 - startTick0 + 1;
        int blankTicks = currentTick - lastTick0;
        if (usableTicks < 2) {
            return currentPos;
        }

        Vec3d[] history = new Vec3d[usableTicks];
        int currentIndex = 0;
        KnownPosition pos = histRecords.get(currentIndex);
        KnownPosition lastPos = null;
        for (int i = 0; i < history.length; ++i) {
            int realTick = startTick0 + i;
            while (true) {
                if (pos.tick() == realTick) {
                    history[i] = pos.vec3d();
                    break;
                }
                if (lastPos != null && lastPos.tick() < realTick && pos.tick() > realTick) {
                    history[i] = pos.vec3d()
                            .multiply(pos.tick() - realTick)
                            .add(lastPos.vec3d().multiply(realTick - lastPos.tick()))
                            .multiply(1.0D / (pos.tick() - lastPos.tick()));
                    break;
                }
                lastPos = pos;
                currentIndex += 1;
                if (currentIndex >= histRecords.size()) {
                    throw new RuntimeException("PredictorImpl: history index out of range");
                }
                pos = histRecords.get(currentIndex);
            }
        }
        int futureSteps = blankTicks + ticksLater;
        if (futureSteps <= 0) {
            return history[history.length - 1 + futureSteps];
        }
        switch (method) {
            case 1:
                return MathUtils.linearPrediction(history, futureSteps);
            case 2:
                return MathUtils.quadraticPrediction(history, futureSteps);
            case 3: {
                Vec3d[] ring = Arrays.copyOf(history, history.length);
                int currentIdx = history.length - 1;
                return new MathUtils.NVPredictor(ring, () -> currentIdx).compute(futureSteps);
            }
            default:
                return currentPos;
        }
    }

    public List<KnownPosition> getLastKnownPositions(int lastNumber) {
        if (lastNumber <= 0) return Collections.emptyList();
        List<KnownPosition> result = new ArrayList<>(positions);
        if (result.size() > lastNumber) {
            result = result.subList(result.size() - lastNumber, result.size());
        }
        int missing = lastNumber - result.size();
        if (missing > 0) {
            Vec3d currentPos = owner.getPos();
            int currentTick = TickCounter.tick;
            for (int i = 0; i < missing; i++) {
                result.add(new KnownPosition(currentPos, currentTick));
            }
        }
        return result;
    }

    private void addRecord(KnownPosition record) {
        var pos = positions.peekLast();
        if (!Objects.equals(pos, record)) {
            positions.add(record);
        }
    }

    public static record KnownPosition(Vec3d vec3d, int tick) {}
}
