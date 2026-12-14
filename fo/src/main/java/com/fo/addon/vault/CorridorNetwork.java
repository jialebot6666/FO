package com.fo.addon.vault;

import java.util.ArrayList;
import java.util.List;

/**
 * 宝库组网（纯逻辑，可单测）：一条链串完所有宝库。
 *
 * <p>以前是最小生成树 + 深度优先，路口天生会分出两条支路，施工变成 Y 字，还得回走到分支点。
 * 现在改成「从头到尾一条路」：从离玩家最近的那座宝库起步，每一步挑边权最小的未连宝库接在链尾，
 * 串成一条链，全程不回头。通道本身就是 3 宽 2 高、台阶最多 1 格，所以挖完还能原路走回来。
 */
public final class CorridorNetwork {

    public record Node(int x, int y, int z) {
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
     * 起点：水平方向离玩家最近的那座宝库。
     * 链是从起点一路挖出去的，起点选最近，玩家少走路。
     */
    public static int chooseChainRoot(List<Node> nodes, int playerX, int playerZ) {
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            double d = Math.hypot(n.x() - playerX, n.z() - playerZ);
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * 串成一条链：从 root 开始，每一步在当前链尾的未连宝库里挑边权最小的，接上去。
     *
     * <p>每个宝库最多一个前驱、一个后继，步数恒为 {@code nodes.size() - 1}，
     * 后续步骤的 from 永远等于前一步的 to —— 施工不回头，也不会出现 Y 字分叉。
     */
    public static List<Step> chainOrder(List<Node> nodes, Weigher weigher, int root) {
        int n = nodes.size();
        List<Step> out = new ArrayList<>();
        if (n < 2 || root < 0 || root >= n) {
            return out;
        }

        boolean[] used = new boolean[n];
        used[root] = true;
        int current = root;
        for (int k = 1; k < n; k++) {
            int pick = -1;
            double best = Double.MAX_VALUE;
            for (int i = 0; i < n; i++) {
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
        return out;
    }
}