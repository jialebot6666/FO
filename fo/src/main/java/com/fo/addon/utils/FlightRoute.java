package com.fo.addon.utils;

import com.fo.addon.ancient.core.AncientJson;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 一条古城航线（纯逻辑，可单测）：入城点锚点 + 航点表 + 开箱样本表。
 *
 * <p>「入城点锚点」是这套东西能在别的城复用的关键：航线按**相对入城点的偏移**存，
 * 换一座城时只做平移，不需要重新算坐标。
 *
 * <p>JSON 解析复用 {@code AncientJson}（零依赖、已有单测），序列化手写（字段少、格式可控）。
 * 文件坏掉一律由调用方按「没有航线」处理，不让 IO 问题把模块带崩。
 */
public final class FlightRoute {

    public static final int VERSION = 1;

    /** 入城点（竖井底/降落点），航线坐标的相对原点。 */
    public double anchorX;
    public double anchorY;
    public double anchorZ;

    public final List<FlightRoutePoint> points = new ArrayList<>();
    public final List<FlightLootSample> samples = new ArrayList<>();

    public boolean isEmpty() {
        return points.isEmpty();
    }

    public String toJson() {
        StringBuilder sb = new StringBuilder(256 + points.size() * 96 + samples.size() * 128);
        sb.append(String.format(Locale.ROOT, "{\"version\":%d,", VERSION));
        sb.append(String.format(Locale.ROOT, "\"anchor\":[%.3f,%.3f,%.3f],", anchorX, anchorY, anchorZ));

        sb.append("\"points\":[");
        for (int i = 0; i < points.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(points.get(i).toJson());
        }
        sb.append("],");

        sb.append("\"samples\":[");
        for (int i = 0; i < samples.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(samples.get(i).toJson());
        }
        sb.append("]}");
        return sb.toString();
    }

    /** 解析航线；格式不对抛 {@link IllegalArgumentException}，由调用方兜底成「没有航线」。 */
    public static FlightRoute fromJson(String text) {
        Object root;
        try {
            root = AncientJson.parse(text);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("航线文件格式错误：" + e.getMessage(), e);
        }
        if (!(root instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("航线文件不是 JSON 对象");
        }
        FlightRoute route = new FlightRoute();

        Object anchor = map.get("anchor");
        if (anchor instanceof List<?> list && list.size() >= 3) {
            route.anchorX = asDouble(list.get(0));
            route.anchorY = asDouble(list.get(1));
            route.anchorZ = asDouble(list.get(2));
        }

        Object points = map.get("points");
        if (points instanceof List<?> list) {
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> p)) continue;
                route.points.add(new FlightRoutePoint(
                    asDouble(p.get("x")), asDouble(p.get("y")), asDouble(p.get("z")),
                    (float) asDouble(p.get("yaw")), (float) asDouble(p.get("pitch")),
                    (int) asDouble(p.get("hold")), asBool(p.get("fw"))));
            }
        }

        Object samples = map.get("samples");
        if (samples instanceof List<?> list) {
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> s)) continue;
                route.samples.add(new FlightLootSample(
                    (int) asDouble(s.get("cx")), (int) asDouble(s.get("cy")), (int) asDouble(s.get("cz")),
                    asDouble(s.get("sx")), asDouble(s.get("sy")), asDouble(s.get("sz")),
                    (float) asDouble(s.get("yaw")), (int) asDouble(s.get("dig"))));
            }
        }
        return route;
    }

    private static double asDouble(Object value) {
        if (value instanceof Number n) return n.doubleValue();
        if (value == null) return 0.0;
        throw new IllegalArgumentException("航线文件字段不是数字：" + value);
    }

    private static boolean asBool(Object value) {
        if (value instanceof Boolean b) return b;
        return false;
    }

    /** 交点能否与某个样本配对（水平 3 格内算同一箱，双箱两半可能只记了一半）。 */
    public FlightLootSample nearestSample(double px, double py, double pz, double maxRange) {
        FlightLootSample best = null;
        double bestDistance = maxRange;
        for (FlightLootSample sample : samples) {
            double d = sample.distanceToChest(px, py, pz);
            if (d <= bestDistance) {
                bestDistance = d;
                best = sample;
            }
        }
        return best;
    }
}
