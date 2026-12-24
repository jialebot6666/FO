package com.fo.addon.vault;

import com.fo.addon.ancient.core.AncientJson;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 手动接驳锚点（8.2p13）：按「服务器地址 + 维度」保存玩家脚下选中的地板方块。
 *
 * <p>P0 = 手动出发点（新隧道从这盏灯外侧出发）；P1 = 手动接入点（新隧道最后接到这盏灯）。
 * 与宝库「已连」记录完全分开：不会把海晶灯误记成宝库，也不会影响自动接驳。
 * 纯逻辑序列化与文件读写分开，可单测。
 */
public final class ManualDockStore {

    private static final String RELATIVE_PATH = "fo/vault-corridor-manual-docks.json";
    private static final int FORMAT_VERSION = 1;

    public record Point(int x, int y, int z) {
    }

    public record Anchors(Point start, Point end) {
        public static final Anchors NONE = new Anchors(null, null);

        public boolean hasStart() {
            return start != null;
        }

        public boolean hasEnd() {
            return end != null;
        }

        public boolean isEmpty() {
            return start == null && end == null;
        }

        public boolean samePoint() {
            return start != null && end != null
                && start.x() == end.x() && start.y() == end.y() && start.z() == end.z();
        }

        public CorridorNetwork.Node startNode() {
            return start == null ? null : new CorridorNetwork.Node(start.x(), start.y(), start.z(),
                CorridorNetwork.NodeKind.MANUAL_START);
        }

        public CorridorNetwork.Node endNode() {
            return end == null ? null : new CorridorNetwork.Node(end.x(), end.y(), end.z(),
                CorridorNetwork.NodeKind.MANUAL_END);
        }
    }

    private final Map<String, Anchors> scopes = new LinkedHashMap<>();
    private boolean dirty;

    public Anchors anchors(String scope) {
        if (scope == null) {
            return Anchors.NONE;
        }
        return scopes.getOrDefault(scope, Anchors.NONE);
    }

    public boolean hasAny(String scope) {
        return !anchors(scope).isEmpty();
    }

    public boolean setStart(String scope, int x, int y, int z) {
        if (scope == null) {
            return false;
        }
        Anchors old = anchors(scope);
        if (old.start() != null && old.start().x() == x && old.start().y() == y && old.start().z() == z) {
            return false;
        }
        put(scope, new Anchors(new Point(x, y, z), old.end()));
        return true;
    }

    public boolean setEnd(String scope, int x, int y, int z) {
        if (scope == null) {
            return false;
        }
        Anchors old = anchors(scope);
        if (old.end() != null && old.end().x() == x && old.end().y() == y && old.end().z() == z) {
            return false;
        }
        put(scope, new Anchors(old.start(), new Point(x, y, z)));
        return true;
    }

    public boolean clearStart(String scope) {
        if (scope == null) {
            return false;
        }
        Anchors old = anchors(scope);
        if (old.start() == null) {
            return false;
        }
        put(scope, new Anchors(null, old.end()));
        return true;
    }

    public boolean clearEnd(String scope) {
        if (scope == null) {
            return false;
        }
        Anchors old = anchors(scope);
        if (old.end() == null) {
            return false;
        }
        put(scope, new Anchors(old.start(), null));
        return true;
    }

    public void clear(String scope) {
        if (scope != null && scopes.remove(scope) != null) {
            dirty = true;
        }
    }

    private void put(String scope, Anchors anchors) {
        if (anchors == null || anchors.isEmpty()) {
            scopes.remove(scope);
        } else {
            scopes.put(scope, anchors);
        }
        dirty = true;
    }

    public boolean isDirty() {
        return dirty;
    }

    // ==================== JSON ====================

    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"version\":").append(FORMAT_VERSION).append(",\"scopes\":{");
        boolean firstScope = true;
        for (Map.Entry<String, Anchors> entry : scopes.entrySet()) {
            Anchors a = entry.getValue();
            if (a == null || a.isEmpty()) {
                continue;
            }
            if (!firstScope) {
                sb.append(',');
            }
            firstScope = false;
            sb.append(quote(entry.getKey())).append(":{");
            boolean first = true;
            if (a.start() != null) {
                sb.append("\"start\":");
                appendPoint(sb, a.start());
                first = false;
            }
            if (a.end() != null) {
                if (!first) {
                    sb.append(',');
                }
                sb.append("\"end\":");
                appendPoint(sb, a.end());
            }
            sb.append('}');
        }
        sb.append("}}");
        return sb.toString();
    }

    private static void appendPoint(StringBuilder sb, Point p) {
        sb.append('[').append(p.x()).append(',').append(p.y()).append(',').append(p.z()).append(']');
    }

    public static ManualDockStore fromJson(String text) {
        ManualDockStore store = new ManualDockStore();
        if (text == null || text.isBlank()) {
            return store;
        }
        try {
            Object parsed = AncientJson.parse(text);
            if (!(parsed instanceof Map<?, ?> root)) {
                return store;
            }
            if (!(root.get("scopes") instanceof Map<?, ?> scopes)) {
                return store;
            }
            for (Map.Entry<?, ?> entry : scopes.entrySet()) {
                if (!(entry.getKey() instanceof String scope) || !(entry.getValue() instanceof Map<?, ?> body)) {
                    continue;
                }
                Point start = point(body.get("start"));
                Point end = point(body.get("end"));
                if (start != null || end != null) {
                    store.scopes.put(scope, new Anchors(start, end));
                }
            }
        } catch (RuntimeException e) {
            // 文件损坏当空锚点，宁可重新选点，也不能让模块起不来。
            return new ManualDockStore();
        }
        return store;
    }

    private static Point point(Object raw) {
        if (!(raw instanceof List<?> list) || list.size() != 3) {
            return null;
        }
        for (Object v : list) {
            if (!(v instanceof Number)) {
                return null;
            }
        }
        return new Point(((Number) list.get(0)).intValue(), ((Number) list.get(1)).intValue(),
            ((Number) list.get(2)).intValue());
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    // ==================== 文件 ====================

    public static Path path() {
        return FabricLoader.getInstance().getGameDir().resolve(RELATIVE_PATH);
    }

    public static ManualDockStore load() {
        try {
            Path p = path();
            if (!Files.exists(p)) {
                return new ManualDockStore();
            }
            return fromJson(Files.readString(p, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return new ManualDockStore();
        }
    }

    public boolean saveIfDirty() {
        if (!dirty) {
            return true;
        }
        try {
            Path p = path();
            Files.createDirectories(p.getParent());
            Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
            Files.writeString(tmp, toJson(), StandardCharsets.UTF_8);
            Files.move(tmp, p, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            dirty = false;
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
