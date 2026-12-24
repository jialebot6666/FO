package com.fo.addon.vault;

import java.util.List;

/**
 * 玩家手动记录的一座试炼之地（纯数据，可单测）。
 *
 * <p>8.2p10 起：{@code vaults} 只保存现场区块里真实扫描到的 {@code minecraft:vault[ominous=true]}，
 * 不再保存未命中的种子推演点；{@code verifiedCount} 与 {@code loadedCount} 均为实扫数量。
 * 旧格式记录可能出现 {@code verifiedCount < vaultCount}（只命中部分推演却存了整表），
 * 加载对应区域后由现场扫描替换成真实坐标。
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

    /** 整座记录的坐标都已现场验证（不是只命中一部分推演的旧格式）。 */
    public boolean fullyFieldVerified() {
        return vaultCount() > 0 && verifiedCount >= vaultCount();
    }

    /** 用现场真实扫描结果替换宝库表，保留结构身份、确认位置、原入口与锚点。 */
    public TrialChamberRecord withActualVaults(List<Vault> actual) {
        List<Vault> copy = List.copyOf(actual);
        return new TrialChamberRecord(startChunkX, startChunkZ,
            minX, minY, minZ, maxX, maxY, maxZ,
            confirmX, confirmY, confirmZ,
            entryX, entryY, entryZ,
            anchorX, anchorY, anchorZ,
            copy.size(), copy.size(), copy);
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
