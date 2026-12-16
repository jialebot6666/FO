package com.fo.addon.vault;

import java.util.List;

/**
 * 玩家手动记录的一座试炼之地（纯数据，可单测）。
 *
 * <p>确认时保存：起点区块、结构包围盒、整座结构的全部不祥宝库、玩家确认位置、
 * 确认时的候选入口宝库、起点安全站位（本号成为 1 号时用）、现场验证数。
 * 之后即使区块卸载，也能靠这份记录继续预演/规划。
 */
public record TrialChamberRecord(
        int startChunkX, int startChunkZ,
        int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
        int confirmX, int confirmY, int confirmZ,
        int entryX, int entryY, int entryZ,
        int anchorX, int anchorY, int anchorZ,
        int verifiedCount, int loadedCount,
        List<Vault> vaults) {

    public record Vault(int x, int y, int z) {
        public CorridorNetwork.Node node() {
            return new CorridorNetwork.Node(x, y, z);
        }
    }

    public TrialChamberRecord {
        vaults = List.copyOf(vaults);
    }

    public int vaultCount() {
        return vaults.size();
    }

    public boolean isSameStructure(int chunkX, int chunkZ) {
        return startChunkX == chunkX && startChunkZ == chunkZ;
    }

    public boolean containsVault(int x, int y, int z) {
        for (Vault v : vaults) {
            if (v.x() == x && v.y() == y && v.z() == z) return true;
        }
        return false;
    }
}
