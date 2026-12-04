package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.List;

/**
 * 航线录制压缩（纯逻辑，可单测）：逐刻采样 → 航点表。
 *
 * <p>为什么压缩：手动飞一城大约 1200~1500 刻，逐刻存下来又大又脆（卡一帧就全乱）。
 * 因为 SLM 的简单鞘翅控制是「松手即停」，过程其实只是一串「直线段 + 停顿点」，
 * 所以按「位移够远 / 转向够大 / 按键状态变了」切航点，几十个点就能复刻整条航线。
 *
 * <p>停顿刻数在这里算：某个航点之后连续多少刻位置几乎不动，就是该点的停留时长。
 * 上下限夹住，避免抖动被当成长时间停顿。
 */
public final class RouteRecordLogic {

    /** 位置变化小于这个值算「没动」。 */
    public static final double MOVE_EPS = 0.05;

    /** 离上一个航点超过这么多格就切新航点。 */
    public static final double POINT_DISTANCE = 4.0;

    /** 偏航变化超过这么多度就切新航点。 */
    public static final float POINT_YAW = 20.0f;

    /** 俯仰变化超过这么多度就切新航点。 */
    public static final float POINT_PITCH = 15.0f;

    /** 两个航点之间至少隔这么多刻，防抖。 */
    public static final int MIN_TICK_GAP = 2;

    /** 单条航线的航点上限，超了直接停（避免文件爆炸）。 */
    public static final int MAX_POINTS = 600;

    /** 停留刻数下限。 */
    public static final int MIN_HOLD = 3;

    /** 停留刻数上限。 */
    public static final int MAX_HOLD = 20;

    /** 一刻的采样。 */
    public static final class Tick {
        public final double x;
        public final double y;
        public final double z;
        public final float yaw;
        public final float pitch;
        public final boolean forward;
        public final boolean jump;
        public final boolean sneak;
        public final boolean firework;

        public Tick(double x, double y, double z, float yaw, float pitch,
                    boolean forward, boolean jump, boolean sneak, boolean firework) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.forward = forward;
            this.jump = jump;
            this.sneak = sneak;
            this.firework = firework;
        }
    }

    private final List<Tick> ticks = new ArrayList<>();
    private final List<Integer> emitted = new ArrayList<>();

    /** 自动分段：关掉后只按「位移够远」切点，不再看转向和按键。 */
    private boolean autoSegment = true;

    public void setAutoSegment(boolean autoSegment) {
        this.autoSegment = autoSegment;
    }

    public void accept(Tick tick) {
        if (tick == null) return;
        ticks.add(tick);
        if (ticks.size() == 1) {
            emitted.add(0);
            return;
        }
        int lastIndex = emitted.get(emitted.size() - 1);
        if (ticks.size() - 1 - lastIndex < MIN_TICK_GAP) return;

        Tick last = ticks.get(lastIndex);
        boolean keyChanged = tick.forward != last.forward
            || tick.jump != last.jump
            || tick.sneak != last.sneak
            || tick.firework != last.firework;

        double moved = distance(tick, last);
        float turned = Math.abs(WaypointFollowLogic.angleDiff(tick.yaw, last.yaw));
        float tilted = Math.abs(tick.pitch - last.pitch);

        boolean shouldSplit = moved >= POINT_DISTANCE;
        if (autoSegment) {
            shouldSplit = shouldSplit || turned >= POINT_YAW || tilted >= POINT_PITCH || keyChanged;
        }

        if (shouldSplit) {
            if (emitted.size() >= MAX_POINTS) return;
            emitted.add(ticks.size() - 1);
        }
    }

    public int acceptCount() {
        return ticks.size();
    }

    public int pointCount() {
        return emitted.size();
    }

    /** 收尾：把采样压缩成航点表。可以重复调用，结果一致。 */
    public List<FlightRoutePoint> finish() {
        List<FlightRoutePoint> result = new ArrayList<>(emitted.size());
        for (int k = 0; k < emitted.size(); k++) {
            int index = emitted.get(k);
            Tick tick = ticks.get(index);
            int nextEmitted = (k + 1 < emitted.size()) ? emitted.get(k + 1) : ticks.size();
            int hold = countHold(index, nextEmitted);
            result.add(new FlightRoutePoint(tick.x, tick.y, tick.z, tick.yaw, tick.pitch, hold, tick.firework));
        }
        return result;
    }

    public void clear() {
        ticks.clear();
        emitted.clear();
    }

    private int countHold(int index, int limit) {
        Tick origin = ticks.get(index);
        int count = 0;
        for (int i = index + 1; i < limit; i++) {
            if (distance(ticks.get(i), origin) >= MOVE_EPS) break;
            count++;
        }
        if (count < MIN_HOLD) return MIN_HOLD;
        return Math.min(count, MAX_HOLD);
    }

    private static double distance(Tick a, Tick b) {
        double dx = a.x - b.x;
        double dy = a.y - b.y;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
