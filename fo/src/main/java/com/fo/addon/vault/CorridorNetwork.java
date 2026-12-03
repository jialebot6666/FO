package com.fo.addon.vault;

import java.util.ArrayList;
import java.util.List;

/**
 * 宝库组网（纯逻辑，可单测）：最小生成树 + 起点评分 + 施工顺序。
 *
 * <p>节点是宝库；边权由调用方给（一般是曼哈顿距离 + 穿液体/穿别的宝库的惩罚）。
 * 用 Prim 生成最小生成树，再从「离玩家近、在树里居中」的根做深度优先，
 * 得到一条不重复挖的施工顺序。
 */
public final class CorridorNetwork {

    public record Node(int x, int y, int z) {
    }

    public record Edge(int a, int b, double weight) {
    }

    /** 施工顺序里的一步：从 from 节点沿树走到 to 节点，对应第 edgeIndex 条边。 */
    public record Step(int from, int to, int edgeIndex) {
    }

    public interface Weigher {
        double weight(Node a, Node b);
    }

    private CorridorNetwork() {
    }

    /** Prim 最小生成树；节点少于 2 个返回空表。 */
    public static List<Edge> mst(List<Node> nodes, Weigher weigher) {
        int n = nodes.size();
        List<Edge> out = new ArrayList<>();
        if (n < 2) {
            return out;
        }

        boolean[] used = new boolean[n];
        double[] best = new double[n];
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) {
            best[i] = Double.MAX_VALUE;
            parent[i] = -1;
        }
        best[0] = 0;

        for (int iter = 0; iter < n; iter++) {
            int pick = -1;
            for (int i = 0; i < n; i++) {
                if (!used[i] && (pick < 0 || best[i] < best[pick])) {
                    pick = i;
                }
            }
            if (pick < 0) {
                break;
            }
            used[pick] = true;
            if (parent[pick] >= 0) {
                out.add(new Edge(parent[pick], pick, best[pick]));
            }
            for (int i = 0; i < n; i++) {
                if (used[i]) {
                    continue;
                }
                double w = weigher.weight(nodes.get(pick), nodes.get(i));
                if (w < best[i]) {
                    best[i] = w;
                    parent[i] = pick;
                }
            }
        }
        return out;
    }

    /**
     * 选起点：0.5 × 离玩家的水平距离 + 0.3 × 在树里的偏心率。
     * 距离越近、越居中，分数越低。
     */
    public static int chooseRoot(List<Node> nodes, List<Edge> edges, int playerX, int playerZ) {
        int n = nodes.size();
        if (n == 0) {
            return -1;
        }
        List<List<Link>> adj = adjacency(n, edges);
        int bestIndex = 0;
        double bestScore = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            Node node = nodes.get(i);
            double dist = Math.hypot(node.x() - playerX, node.z() - playerZ);
            double ecc = eccentricity(i, adj);
            double score = 0.5 * dist + 0.3 * ecc;
            if (score < bestScore) {
                bestScore = score;
                bestIndex = i;
            }
        }
        return bestIndex;
    }

    /** 从根做深度优先，得到每条边只走一次的施工顺序。 */
    public static List<Step> dfsOrder(List<Node> nodes, List<Edge> edges, int root) {
        int n = nodes.size();
        List<Step> out = new ArrayList<>();
        if (n == 0 || root < 0) {
            return out;
        }
        List<List<Link>> adj = adjacency(n, edges);
        boolean[] visited = new boolean[n];
        dfs(root, adj, visited, out);
        return out;
    }

    private static void dfs(int node, List<List<Link>> adj, boolean[] visited, List<Step> out) {
        visited[node] = true;
        for (Link link : adj.get(node)) {
            if (visited[link.to()]) {
                continue;
            }
            out.add(new Step(node, link.to(), link.edgeIndex()));
            dfs(link.to(), adj, visited, out);
        }
    }

    private record Link(int to, int edgeIndex, double weight) {
    }

    private static List<List<Link>> adjacency(int n, List<Edge> edges) {
        List<List<Link>> adj = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            adj.add(new ArrayList<>());
        }
        for (int i = 0; i < edges.size(); i++) {
            Edge e = edges.get(i);
            adj.get(e.a()).add(new Link(e.b(), i, e.weight()));
            adj.get(e.b()).add(new Link(e.a(), i, e.weight()));
        }
        return adj;
    }

    /** 树里从 node 出发到最远节点的边权距离。 */
    private static double eccentricity(int node, List<List<Link>> adj) {
        return farthest(node, -1, 0, adj);
    }

    private static double farthest(int node, int parent, double dist, List<List<Link>> adj) {
        double max = dist;
        for (Link link : adj.get(node)) {
            if (link.to() == parent) {
                continue;
            }
            max = Math.max(max, farthest(link.to(), node, dist + link.weight(), adj));
        }
        return max;
    }
}
