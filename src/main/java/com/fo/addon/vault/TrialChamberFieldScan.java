package com.fo.addon.vault;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 试炼之地现场实扫的纯逻辑（8.2p10）。
 *
 * <p>种子推演只用来认出“这是哪座结构”；规划节点必须来自世界里真实的
 * {@code minecraft:vault[ominous=true]}。本类不访问 Minecraft，只负责：
 * 计算现场扫描范围、整理去重真实宝库、计算推演命中数，以及判断一条旧记录该怎么纠正。
 */
public final class TrialChamberFieldScan {

    /** 在预测包围盒水平四周多扫这么多格，吸收结构版本不同造成的边界误差。 */
    public static final int HORIZONTAL_MARGIN = 16;

    /** 水平扫描范围（区块按 16 对齐后再取整），Y 方向扫描完整区块列。 */
    public record Box(int minX, int minZ, int maxX, int maxZ) {
        public Box {
            if (minX > maxX || minZ > maxZ) {
                throw new IllegalArgumentException("invalid scan box");
            }
        }

        public int minChunkX() {
            return minX >> 4;
        }

        public int maxChunkX() {
            return maxX >> 4;
        }

        public int minChunkZ() {
            return minZ >> 4;
        }

        public int maxChunkZ() {
            return maxZ >> 4;
        }

        public boolean contains(int x, int z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }
    }

    /** 一条已存记录下一步该怎么处理。 */
    public enum Action {
        /** 旧格式已全部现场验证：区块未加载也可信记录坐标。 */
        TRUST_STORED,
        /** 旧记录含未核实推演点，且扫描范围没有全部加载：先不参与规划，保留待核对。 */
        WAIT_FOR_CHUNKS,
        /** 范围全部加载并实扫到了真实宝库：用真实坐标替换旧记录。 */
        REPLACE_WITH_ACTUAL,
        /** 范围全部加载但一个真实不祥宝库也没有：移除失效记录，绝不出假图纸。 */
        REMOVE_INVALID
    }

    private TrialChamberFieldScan() {
    }

    public static Box box(int minX, int minZ, int maxX, int maxZ) {
        return new Box(Math.min(minX, maxX) - HORIZONTAL_MARGIN,
            Math.min(minZ, maxZ) - HORIZONTAL_MARGIN,
            Math.max(minX, maxX) + HORIZONTAL_MARGIN,
            Math.max(minZ, maxZ) + HORIZONTAL_MARGIN);
    }

    /** 真实扫描结果排成确定顺序并去重（x,y,z）。 */
    public static List<TrialChamberRecord.Vault> sortedDistinct(Collection<TrialChamberRecord.Vault> found) {
        Set<TrialChamberRecord.Vault> unique = new LinkedHashSet<>(found);
        List<TrialChamberRecord.Vault> out = new ArrayList<>(unique);
        out.sort(Comparator.comparingInt(TrialChamberRecord.Vault::x)
            .thenComparingInt(TrialChamberRecord.Vault::y)
            .thenComparingInt(TrialChamberRecord.Vault::z));
        return List.copyOf(out);
    }

    /** 推演坐标里真正命中了多少个现场实扫坐标（按坐标集合计）。 */
    public static int countPredictedMatches(Collection<TrialChamberVaultPredictor.PredictedVault> predicted,
                                            Collection<TrialChamberRecord.Vault> actual) {
        Set<TrialChamberRecord.Vault> trueSet = new LinkedHashSet<>(actual);
        int hits = 0;
        for (TrialChamberVaultPredictor.PredictedVault p : predicted) {
            if (trueSet.contains(new TrialChamberRecord.Vault(p.x(), p.y(), p.z()))) {
                hits++;
            }
        }
        return hits;
    }

    /**
     * 旧记录修复决策：
     * <ul>
     *   <li>verifiedCount &gt;= vaultCount 的记录全部坐标都在现场核过，直接可信（新区块未加载也行）；</li>
     *   <li>verifiedCount &lt; vaultCount 说明当时只命中了部分推演点却存了整份推演表；
     *       必须等整个扫描范围加载后实扫，才能替换成真实坐标；没加载完就不参与规划。</li>
     * </ul>
     */
    public static Action decide(TrialChamberRecord record, boolean fullyLoaded, int actualCount) {
        if (record == null || record.vaultCount() == 0) {
            return Action.REMOVE_INVALID;
        }
        if (record.verifiedCount() >= record.vaultCount()) {
            return Action.TRUST_STORED;
        }
        if (!fullyLoaded) {
            return Action.WAIT_FOR_CHUNKS;
        }
        return actualCount > 0 ? Action.REPLACE_WITH_ACTUAL : Action.REMOVE_INVALID;
    }
}
