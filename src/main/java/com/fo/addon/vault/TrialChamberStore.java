package com.fo.addon.vault;

import com.fo.addon.ancient.core.AncientJson;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 手动选择的试炼之地列表存档（8.2p1）：按「服务器地址 + 维度」分作用域，最多 10 座。
 *
 * <p>文件：{@code fo/vault-corridor-chambers.json}。和已连/放弃记录（vault-corridor.json）
 * 分开存放；纯逻辑 {@link #toJson()} / {@link #fromJson(String)} 可单测。
 */
public final class TrialChamberStore {

    public static final int MAX_CHAMBERS = 10;
    private static final String RELATIVE_PATH = "fo/vault-corridor-chambers.json";
    private static final int FORMAT_VERSION = 1;

    public enum AddResult {
        ADDED,
        DUPLICATE,
        FULL,
        SEED_MISMATCH
    }

    private static final class Scope {
        Long seed;
        final List<TrialChamberRecord> chambers = new ArrayList<>();
    }

    private final Map<String, Scope> scopes = new LinkedHashMap<>();
    private boolean dirty;

    public List<TrialChamberRecord> chambers(String scope) {
        Scope s = scope == null ? null : scopes.get(scope);
        return s == null ? List.of() : List.copyOf(s.chambers);
    }

    public int count(String scope) {
        Scope s = scope == null ? null : scopes.get(scope);
        return s == null ? 0 : s.chambers.size();
    }

    public Long seed(String scope) {
        Scope s = scope == null ? null : scopes.get(scope);
        return s == null ? null : s.seed;
    }

    public AddResult add(String scope, long seed, TrialChamberRecord record) {
        if (scope == null || record == null) {
            return AddResult.DUPLICATE;
        }
        Scope s = scopes.get(scope);
        if (s != null && !s.chambers.isEmpty() && (s.seed == null || s.seed != seed)) {
            return AddResult.SEED_MISMATCH;
        }
        if (s == null) {
            s = new Scope();
            scopes.put(scope, s);
        }
        for (TrialChamberRecord existing : s.chambers) {
            if (existing.isSameStructure(record.startChunkX(), record.startChunkZ())) {
                return AddResult.DUPLICATE;
            }
        }
        if (s.chambers.size() >= MAX_CHAMBERS) {
            return AddResult.FULL;
        }
        if (s.seed == null) {
            s.seed = seed;
        }
        s.chambers.add(record);
        dirty = true;
        return AddResult.ADDED;
    }

    /** 删除最后记录的一座；没有返回 null。删空后同步清掉该作用域的种子。 */
    public TrialChamberRecord removeLast(String scope) {
        Scope s = scope == null ? null : scopes.get(scope);
        return s == null || s.chambers.isEmpty() ? null : removeAt(scope, s.chambers.size() - 1);
    }

    /**
     * 删除指定编号（0 基下标）的一座，任意位置都行；返回被删记录，越界返回 null。
     * 列表保持记录顺序，后面的号自然前移一位；删空后同步清掉该作用域的种子。
     */
    public TrialChamberRecord removeAt(String scope, int index) {
        Scope s = scope == null ? null : scopes.get(scope);
        if (s == null || index < 0 || index >= s.chambers.size()) {
            return null;
        }
        TrialChamberRecord removed = s.chambers.remove(index);
        if (s.chambers.isEmpty()) {
            scopes.remove(scope);
        }
        dirty = true;
        return removed;
    }

    /** 清空某个作用域的试炼之地列表；返回清掉的座数。 */
    public int clear(String scope) {
        if (scope == null) {
            return 0;
        }
        Scope removed = scopes.remove(scope);
        if (removed == null || removed.chambers.isEmpty()) {
            return 0;
        }
        dirty = true;
        return removed.chambers.size();
    }

    public boolean isDirty() {
        return dirty;
    }

    /**
     * 用纠正后的记录序列整体替换当前作用域的列表（顺序保持不变）；返回 true 表示确有变化。
     * 用于把旧记录里未核实的推演点替换/剔除为现场实扫结果。替换为空时与删空一致，连种子一并清掉。
     */
    public boolean replaceChambers(String scope, List<TrialChamberRecord> next) {
        if (scope == null) {
            return false;
        }
        List<TrialChamberRecord> wanted = next == null ? List.of() : List.copyOf(next);
        if (wanted.size() > MAX_CHAMBERS) {
            throw new IllegalArgumentException("too many chambers");
        }
        Scope current = scopes.get(scope);
        List<TrialChamberRecord> existing = current == null ? List.of() : List.copyOf(current.chambers);
        if (existing.equals(wanted)) {
            return false;
        }
        if (wanted.isEmpty()) {
            scopes.remove(scope);
            dirty = true;
            return true;
        }
        if (current == null) {
            current = new Scope();
            scopes.put(scope, current);
        }
        current.chambers.clear();
        current.chambers.addAll(wanted);
        dirty = true;
        return true;
    }

    // ==================== 序列化 ====================

    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"version\":").append(FORMAT_VERSION).append(",\"scopes\":{");
        boolean firstScope = true;
        for (Map.Entry<String, Scope> entry : scopes.entrySet()) {
            Scope s = entry.getValue();
            if (s.chambers.isEmpty() && s.seed == null) {
                continue;
            }
            if (!firstScope) sb.append(',');
            firstScope = false;
            sb.append(quote(entry.getKey())).append(":{\"seed\":");
            sb.append(s.seed == null ? "null" : s.seed.toString());
            sb.append(",\"chambers\":[");
            boolean first = true;
            for (TrialChamberRecord record : s.chambers) {
                if (!first) sb.append(',');
                first = false;
                appendRecord(sb, record);
            }
            sb.append("]}");
        }
        sb.append("}}");
        return sb.toString();
    }

    private static void appendRecord(StringBuilder sb, TrialChamberRecord r) {
        sb.append("{\"startChunk\":[");
        sb.append(r.startChunkX()).append(',').append(r.startChunkZ()).append("],\"bounds\":[");
        sb.append(r.minX()).append(',').append(r.minY()).append(',').append(r.minZ()).append(',');
        sb.append(r.maxX()).append(',').append(r.maxY()).append(',').append(r.maxZ()).append("],");
        appendPoint(sb, "confirm", r.confirmX(), r.confirmY(), r.confirmZ());
        sb.append(',');
        appendPoint(sb, "entry", r.entryX(), r.entryY(), r.entryZ());
        sb.append(',');
        appendPoint(sb, "anchor", r.anchorX(), r.anchorY(), r.anchorZ());
        sb.append(",\"verified\":").append(r.verifiedCount());
        sb.append(",\"loaded\":").append(r.loadedCount());
        sb.append(",\"vaults\":[");
        boolean first = true;
        for (TrialChamberRecord.Vault v : r.vaults()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('[').append(v.x()).append(',').append(v.y()).append(',').append(v.z()).append(']');
        }
        sb.append("]}");
    }

    private static void appendPoint(StringBuilder sb, String name, int x, int y, int z) {
        sb.append('"').append(name).append("\":[").append(x).append(',').append(y).append(',').append(z).append(']');
    }

    public static TrialChamberStore fromJson(String text) {
        TrialChamberStore store = new TrialChamberStore();
        if (text == null || text.isBlank()) {
            return store;
        }
        try {
            Object parsed = AncientJson.parse(text);
            if (!(parsed instanceof Map<?, ?> root)) return store;
            if (!(root.get("scopes") instanceof Map<?, ?> scopes)) return store;
            for (Map.Entry<?, ?> entry : scopes.entrySet()) {
                if (!(entry.getKey() instanceof String scope) || !(entry.getValue() instanceof Map<?, ?> body)) {
                    continue;
                }
                Scope s = new Scope();
                Object seedObj = body.get("seed");
                if (seedObj instanceof Number n) {
                    s.seed = n.longValue();
                }
                if (body.get("chambers") instanceof List<?> list) {
                    for (Object item : list) {
                        if (s.chambers.size() >= MAX_CHAMBERS) break;
                        TrialChamberRecord record = readRecord(item);
                        if (record != null) s.chambers.add(record);
                    }
                }
                if (!s.chambers.isEmpty() || s.seed != null) {
                    store.scopes.put(scope, s);
                }
            }
        } catch (RuntimeException e) {
            // 坏文件当空列表：宁可重新记录，也别让模块开不起来
        }
        return store;
    }

    private static TrialChamberRecord readRecord(Object item) {
        if (!(item instanceof Map<?, ?> obj)) return null;
        int[] chunk = readIntArray(obj.get("startChunk"), 2);
        int[] bounds = readIntArray(obj.get("bounds"), 6);
        int[] confirm = readIntArray(obj.get("confirm"), 3);
        int[] entry = readIntArray(obj.get("entry"), 3);
        int[] anchor = readIntArray(obj.get("anchor"), 3);
        if (chunk == null || bounds == null || confirm == null || entry == null || anchor == null) {
            return null;
        }
        List<TrialChamberRecord.Vault> vaults = new ArrayList<>();
        if (obj.get("vaults") instanceof List<?> list) {
            for (Object v : list) {
                int[] p = readIntArray(v, 3);
                if (p != null) vaults.add(new TrialChamberRecord.Vault(p[0], p[1], p[2]));
            }
        }
        if (vaults.isEmpty()) {
            return null;
        }
        return new TrialChamberRecord(
            chunk[0], chunk[1],
            bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5],
            confirm[0], confirm[1], confirm[2],
            entry[0], entry[1], entry[2],
            anchor[0], anchor[1], anchor[2],
            intValue(obj.get("verified")), intValue(obj.get("loaded")),
            vaults);
    }

    private static int[] readIntArray(Object value, int expectedLength) {
        if (!(value instanceof List<?> list) || list.size() < expectedLength) {
            return null;
        }
        int[] out = new int[expectedLength];
        for (int i = 0; i < expectedLength; i++) {
            Object item = list.get(i);
            if (!(item instanceof Number n)) return null;
            out[i] = n.intValue();
        }
        return out;
    }

    private static int intValue(Object value) {
        return value instanceof Number n ? n.intValue() : 0;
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

    public static TrialChamberStore load() {
        try {
            Path p = path();
            if (!Files.exists(p)) return new TrialChamberStore();
            return fromJson(Files.readString(p, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return new TrialChamberStore();
        }
    }

    public boolean saveIfDirty() {
        if (!dirty) return true;
        try {
            Files.createDirectories(path().getParent());
            Files.writeString(path(), toJson(), StandardCharsets.UTF_8);
            dirty = false;
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
