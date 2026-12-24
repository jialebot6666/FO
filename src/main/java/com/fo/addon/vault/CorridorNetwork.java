package com.fo.addon.vault;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 宝库组网（纯逻辑，可单测）：一条链串完所有宝库。
 *
 * <p>一条链串完所有宝库，全程不回头。为了少修大斜坡，串联顺序改成「同层/小高差优先」：
 * 先按高度分层（层内高差 ≤ {@link #SAME_LAYER_GAP}），从起点层开始把这一层的宝库全部连完，
 * 再换到下一层；只有换层时才走一次长坡，避免刚爬上去又横穿整个试炼之地降回来。
 */
public final class CorridorNetwork {

    /** 同一层允许的最大高度差（格）；超过就分到不同层。 */
    public static final int SAME_LAYER_GAP = 4;

    /** 路线节点类型：普通宝库目标，或 8.2p13 手动接驳的出发点/接入点。 */
    public enum NodeKind {
        VAULT, MANUAL_START, MANUAL_END
    }

    /**
     * 路线访问节点。VAULT 的 (x,y,z) 是宝库方块坐标；
     * MANUAL_START / MANUAL_END 的 (x,y,z) 是玩家脚下那格地板方块坐标（脚高 = y+1）。
     * 保留 3 参构造器，旧调用与旧存档默认都是 VAULT。
     */
    public record Node(int x, int y, int z, NodeKind kind) {

        public Node {
            kind = kind == null ? NodeKind.VAULT : kind;
        }

        public Node(int x, int y, int z) {
            this(x, y, z, NodeKind.VAULT);
        }

        public boolean isVault() {
            return kind == NodeKind.VAULT;
        }

        public boolean isManualStart() {
            return kind == NodeKind.MANUAL_START;
        }

        public boolean isManualEnd() {
            return kind == NodeKind.MANUAL_END;
        }
    }

    /** 施工顺序里的一步：从 from 沿新挖通道走到 to。链式没有树的边，edgeIndex 恒为 -1。 */
    public record Step(int from, int to, int edgeIndex) {
    }

    public interface Weigher {
        double weight(Node a, Node b);
    }

    private CorridorNetwork() {
    }

    /**
     * 起点：三维距离离玩家最近的那座宝库。
     * 以前只看水平距离，正上方/正下方几十格的宝库会把起点抢走，玩家根本走不到那个站位；
     * 现在把高度也算进距离，起点尽量选玩家这层附近、走得到的宝库。
     */
    public static int chooseChainRoot(List<Node> nodes, int playerX, int playerY, int playerZ) {
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            double dx = n.x() - playerX;
            double dy = n.y() - playerY;
            double dz = n.z() - playerZ;
            double d = dx * dx + dy * dy + dz * dz;
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * 串成一条链：按高度分层，从 root 所在层开始逐层串；层内用 weigher 从当前链尾挑最近的。
     * 每个宝库最多一个前驱、一个后继，步数恒为 {@code nodes.size() - 1}，
     * 后续步骤的 from 永远等于前一步的 to —— 施工不回头，也不会出现 Y 字分叉。
     *
     * <p>层序：起点层在端点时单方向逐层扫过去；起点层在中间时先走离它较近的一端，
     * 再一次长坡跨到另一端，保证每层只访问一次。
     */
    public static List<Step> chainOrder(List<Node> nodes, Weigher weigher, int root) {
        int n = nodes.size();
        List<Step> out = new ArrayList<>();
        if (n < 2 || root < 0 || root >= n) {
            return out;
        }

        // 按高度分层：同一层从最低的那个宝库算起，层内高差不超过 SAME_LAYER_GAP。
        List<Integer> byHeight = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            byHeight.add(i);
        }
        byHeight.sort(Comparator.comparingInt(i -> nodes.get(i).y()));
        List<List<Integer>> layers = new ArrayList<>();
        for (int idx : byHeight) {
            int y = nodes.get(idx).y();
            List<Integer> layer = layers.isEmpty() ? null : layers.get(layers.size() - 1);
            if (layer == null || y - nodes.get(layer.get(0)).y() > SAME_LAYER_GAP) {
                layer = new ArrayList<>();
                layers.add(layer);
            }
            layer.add(idx);
        }
        int rootLayer = -1;
        for (int l = 0; l < layers.size(); l++) {
            if (layers.get(l).contains(root)) {
                rootLayer = l;
                break;
            }
        }
        if (rootLayer < 0) {
            return out;
        }

        int lastLayer = layers.size() - 1;
        List<Integer> layerOrder = new ArrayList<>(layers.size());
        if (rootLayer == 0) {
            for (int l = 0; l <= lastLayer; l++) {
                layerOrder.add(l);
            }
        } else if (rootLayer == lastLayer) {
            for (int l = lastLayer; l >= 0; l--) {
                layerOrder.add(l);
            }
        } else {
            int baseY = nodes.get(layers.get(0).get(0)).y();
            int rootY = nodes.get(layers.get(rootLayer).get(0)).y();
            int topY = nodes.get(layers.get(lastLayer).get(0)).y();
            double upFirst = (topY - rootY) + (topY - baseY);
            double downFirst = (rootY - baseY) + (topY - baseY);
            if (upFirst <= downFirst) {
                for (int l = rootLayer; l <= lastLayer; l++) {
                    layerOrder.add(l);
                }
                for (int l = rootLayer - 1; l >= 0; l--) {
                    layerOrder.add(l);
                }
            } else {
                for (int l = rootLayer; l >= 0; l--) {
                    layerOrder.add(l);
                }
                for (int l = rootLayer + 1; l <= lastLayer; l++) {
                    layerOrder.add(l);
                }
            }
        }

        boolean[] used = new boolean[n];
        used[root] = true;
        int current = root;
        for (int layerIndex : layerOrder) {
            List<Integer> layer = layers.get(layerIndex);
            while (true) {
                int pick = -1;
                double best = Double.MAX_VALUE;
                for (int i : layer) {
                    if (used[i]) {
                        continue;
                    }
                    double w = weigher.weight(nodes.get(current), nodes.get(i));
                    if (w < best) {
                        best = w;
                        pick = i;
                    }
                }
                if (pick < 0) {
                    break;
                }
                used[pick] = true;
                out.add(new Step(current, pick, -1));
                current = pick;
            }
        }
        return out;
    }
}
