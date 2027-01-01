package com.fo.addon.vault;

import com.fo.addon.ancient.core.AncientJson;
import com.fo.addon.vault.CorridorGeometry.Axis;
import com.fo.addon.vault.CorridorGeometry.Face;
import com.fo.addon.vault.CorridorGeometry.Route;
import com.fo.addon.vault.CorridorGeometry.TargetMode;
import com.fo.addon.vault.CorridorNetwork.Node;
import com.fo.addon.vault.CorridorNetwork.NodeKind;
import com.fo.addon.vault.CorridorNetwork.Step;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 盾构机冻结图纸 + 当前施工面的断点快照（8.2p7）。
 *
 * <p>关模块/退游戏后重开时，只要作用域、种子、已记录试炼之地列表没变，就恢复上次的：
 * 节点顺序、每一步路线（含全部面）、起点锚点、接驳站标记、是否已出发、根是否记账、
 * 当前第几段/第几面、是否正在清边。路线不再按剩余宝库重新计算，半途施工可以原路续挖。
 */
public final class VaultCorridorCheckpointStore {

    private static final String RELATIVE_PATH = "fo/vault-corridor-checkpoint.json";
    private static final int FORMAT_VERSION = 1;

    public record Data(String scope, long seed, String signature,
                       int anchorX, int anchorY, int anchorZ,
                       int rootIndex, int planChambers,
                       List<Node> nodes, List<Step> steps, List<Route> routes,
                       List<Long> dockingKeys,
                       boolean startedOnce, boolean rootMarked,
                       int stepIndex, int faceIndex, boolean cleanedEdge, boolean routeActive,
                       boolean midStartActive, int midStartStep, int midStartFace) {

        public Data {
            nodes = List.copyOf(nodes);
            steps = List.copyOf(steps);
            routes = List.copyOf(routes);
            dockingKeys = List.copyOf(dockingKeys);
        }

        /** 旧 18 参构造器（无中途启动点）；既有测试与旧调用保持兼容。 */
        public Data(String scope, long seed, String signature,
                    int anchorX, int anchorY, int anchorZ,
                    int rootIndex, int planChambers,
                    List<Node> nodes, List<Step> steps, List<Route> routes,
                    List<Long> dockingKeys,
                    boolean startedOnce, boolean rootMarked,
                    int stepIndex, int faceIndex, boolean cleanedEdge, boolean routeActive) {
            this(scope, seed, signature, anchorX, anchorY, anchorZ, rootIndex, planChambers,
                nodes, steps, routes, dockingKeys, startedOnce, rootMarked,
                stepIndex, faceIndex, cleanedEdge, routeActive, false, -1, -1);
        }
    }

    private VaultCorridorCheckpointStore() {
    }

    public static Path path() {
        return FabricLoader.getInstance().getGameDir().resolve(RELATIVE_PATH);
    }

    public static Data load() {
        try {
            Path p = path();
            if (!Files.exists(p)) return null;
            return fromJson(Files.readString(p, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public static boolean save(Data data) {
        if (data == null) return false;
        try {
            Files.createDirectories(path().getParent());
            Path tmp = path().resolveSibling(path().getFileName() + ".tmp");
            Files.writeString(tmp, toJson(data), StandardCharsets.UTF_8);
            Files.move(tmp, path(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    public static void delete() {
        try {
            Files.deleteIfExists(path());
            Files.deleteIfExists(path().resolveSibling(path().getFileName() + ".tmp"));
        } catch (IOException | RuntimeException ignored) {
        }
    }

    // ==================== JSON（纯逻辑可单测） ====================

    public static String toJson(Data d) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"version\":").append(FORMAT_VERSION)
            .append(",\"scope\":").append(quote(d.scope()))
            .append(",\"seed\":").append(d.seed())
            .append(",\"signature\":").append(quote(d.signature()))
            .append(",\"anchor\":[").append(d.anchorX()).append(',').append(d.anchorY()).append(',').append(d.anchorZ()).append(']')
            .append(",\"rootIndex\":").append(d.rootIndex())
            .append(",\"planChambers\":").append(d.planChambers())
            .append(",\"dockingKeys\":[");
        for (int i = 0; i < d.dockingKeys().size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(d.dockingKeys().get(i));
        }
        sb.append("],\"progress\":{\"startedOnce\":").append(d.startedOnce())
            .append(",\"rootMarked\":").append(d.rootMarked())
            .append(",\"stepIndex\":").append(d.stepIndex())
            .append(",\"faceIndex\":").append(d.faceIndex())
            .append(",\"cleanedEdge\":").append(d.cleanedEdge())
            .append(",\"routeActive\":").append(d.routeActive())
            .append("},\"nodes\":[");
        for (int i = 0; i < d.nodes().size(); i++) {
            Node n = d.nodes().get(i);
            if (i > 0) sb.append(',');
            sb.append('[').append(n.x()).append(',').append(n.y()).append(',').append(n.z());
            if (!n.isVault()) {
                sb.append(",\"").append(n.kind().name()).append('"');
            }
            sb.append(']');
        }
        sb.append("],\"steps\":[");
        for (int i = 0; i < d.steps().size(); i++) {
            Step s = d.steps().get(i);
            if (i > 0) sb.append(',');
            sb.append('[').append(s.from()).append(',').append(s.to()).append(',').append(s.edgeIndex()).append(']');
        }
        sb.append("],\"routes\":[");
        for (int i = 0; i < d.routes().size(); i++) {
            if (i > 0) sb.append(',');
            Route r = d.routes().get(i);
            sb.append("{\"start\":[").append(r.startX()).append(',').append(r.startY()).append(',').append(r.startZ())
                .append("],\"vault\":[").append(r.vaultX()).append(',').append(r.vaultY()).append(',').append(r.vaultZ())
                .append("]");
            if (r.targetMode() != TargetMode.VAULT) {
                sb.append(",\"target\":\"").append(r.targetMode().name()).append('"');
            }
            sb.append(",\"faces\":[");
            for (int j = 0; j < r.faces().size(); j++) {
                Face f = r.faces().get(j);
                if (j > 0) sb.append(',');
                sb.append("[\"").append(f.axis().name()).append("\",").append(f.dir()).append(',')
                    .append(f.plane()).append(',').append(f.center()).append(',')
                    .append(f.footY()).append(',').append(f.standY()).append(',')
                    .append(f.width()).append(',').append(f.height()).append(']');
            }
            sb.append("]}");
        }
        if (d.midStartActive()) {
            sb.append("],\"midStart\":[").append(d.midStartStep()).append(',')
                .append(d.midStartFace()).append(']');
        } else {
            sb.append("]");
        }
        sb.append("}");
        return sb.toString();
    }

    public static Data fromJson(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            Object parsed = AncientJson.parse(text);
            if (!(parsed instanceof Map<?, ?> root)) return null;
            if (num(root.get("version")) != FORMAT_VERSION) return null;
            if (!(root.get("scope") instanceof String scope)) return null;
            if (!(root.get("signature") instanceof String signature)) return null;
            long seed = num(root.get("seed"));
            int[] anchor = ints(root.get("anchor"), 3);
            if (anchor == null) return null;
            int rootIndex = (int) num(root.get("rootIndex"));
            int planChambers = (int) num(root.get("planChambers"));
            List<Long> dockingKeys = new ArrayList<>();
            if (root.get("dockingKeys") instanceof List<?> keys) {
                for (Object key : keys) dockingKeys.add(num(key));
            }
            if (!(root.get("progress") instanceof Map<?, ?> progress)) return null;
            boolean startedOnce = bool(progress.get("startedOnce"));
            boolean rootMarked = bool(progress.get("rootMarked"));
            int stepIndex = (int) num(progress.get("stepIndex"));
            int faceIndex = (int) num(progress.get("faceIndex"));
            boolean cleanedEdge = bool(progress.get("cleanedEdge"));
            boolean routeActive = bool(progress.get("routeActive"));
            List<Node> nodes = new ArrayList<>();
            if (root.get("nodes") instanceof List<?> rawNodes) {
                for (Object raw : rawNodes) {
                    Node node = node(raw);
                    if (node == null) return null;
                    nodes.add(node);
                }
            }
            List<Step> steps = new ArrayList<>();
            if (root.get("steps") instanceof List<?> rawSteps) {
                for (Object raw : rawSteps) {
                    int[] a = ints(raw, 3);
                    if (a == null) return null;
                    steps.add(new Step(a[0], a[1], a[2]));
                }
            }
            List<Route> routes = new ArrayList<>();
            if (root.get("routes") instanceof List<?> rawRoutes) {
                for (Object raw : rawRoutes) {
                    if (!(raw instanceof Map<?, ?> rm)) return null;
                    int[] start = ints(rm.get("start"), 3);
                    int[] vault = ints(rm.get("vault"), 3);
                    if (start == null || vault == null || !(rm.get("faces") instanceof List<?> rawFaces)) return null;
                    TargetMode targetMode = TargetMode.VAULT;
                    if (rm.containsKey("target")) {
                        if (!(rm.get("target") instanceof String targetName)) return null;
                        targetMode = TargetMode.valueOf(targetName);
                    }
                    List<Face> faces = new ArrayList<>();
                    for (Object rawFace : rawFaces) {
                        if (!(rawFace instanceof List<?> lf) || (lf.size() != 6 && lf.size() != 8)
                            || !(lf.get(0) instanceof String axisName)) {
                            return null;
                        }
                        Axis axis = Axis.valueOf(axisName);
                        int w = lf.size() == 8 ? (int) num(lf.get(6)) : CorridorGeometry.WIDTH;
                        int h = lf.size() == 8 ? (int) num(lf.get(7)) : CorridorGeometry.HEIGHT;
                        faces.add(new Face(axis, (int) num(lf.get(1)), (int) num(lf.get(2)),
                            (int) num(lf.get(3)), (int) num(lf.get(4)), (int) num(lf.get(5)), w, h));
                    }
                    routes.add(new Route(List.of(), List.copyOf(faces), start[0], start[2], start[1],
                        vault[0], vault[1], vault[2], targetMode));
                }
            }
            if (nodes.isEmpty() || routes.size() != steps.size()) return null;
            // 8.2p12：拐角补格由面序列确定性重算；跨段边界也要把上一段末面当上一面，补格不能丢。
            routes = new ArrayList<>(CorridorGeometry.attachCornersAcrossRoutes(routes));
            if (rootIndex < 0 || rootIndex >= nodes.size()) return null;
            if (stepIndex < 0 || stepIndex > steps.size()) return null;
            if (faceIndex < 0) return null;
            boolean midStartActive = false;
            int midStartStep = -1;
            int midStartFace = -1;
            if (root.get("midStart") instanceof List<?> rawMid) {
                if (rawMid.size() != 2) return null;
                midStartStep = (int) num(rawMid.get(0));
                midStartFace = (int) num(rawMid.get(1));
                if (!VaultCorridorMidStartLogic.validFace(routes, midStartStep, midStartFace)) return null;
                midStartActive = true;
            }
            return new Data(scope, seed, signature, anchor[0], anchor[1], anchor[2],
                rootIndex, planChambers, nodes, steps, routes, dockingKeys,
                startedOnce, rootMarked, stepIndex, faceIndex, cleanedEdge, routeActive,
                midStartActive, midStartStep, midStartFace);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static long num(Object value) {
        if (value instanceof Number n) return n.longValue();
        throw new IllegalArgumentException("not a number");
    }

    /** 旧存档节点只有 [x,y,z]（默认宝库）；新存档手动锚点多一个类型字符串。 */
    private static Node node(Object raw) {
        if (!(raw instanceof List<?> list) || list.size() < 3 || list.size() > 4) {
            return null;
        }
        NodeKind kind = NodeKind.VAULT;
        if (list.size() == 4) {
            if (!(list.get(3) instanceof String kindName)) {
                return null;
            }
            kind = NodeKind.valueOf(kindName);
        }
        return new Node((int) num(list.get(0)), (int) num(list.get(1)), (int) num(list.get(2)), kind);
    }

    private static boolean bool(Object value) {
        if (value instanceof Boolean b) return b;
        throw new IllegalArgumentException("not a boolean");
    }

    private static int[] ints(Object value, int expected) {
        if (!(value instanceof List<?> list) || list.size() != expected) return null;
        int[] out = new int[expected];
        for (int i = 0; i < expected; i++) out[i] = (int) num(list.get(i));
        return out;
    }

    private static String quote(String value) {
        String s = value == null ? "" : value;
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
}
