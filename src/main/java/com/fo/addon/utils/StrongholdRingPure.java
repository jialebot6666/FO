package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 26.1 要塞同心环的纯 Java 实现。
 *
 * <p>算法来源：Mojang 1.21.11/26.1 反编译源码
 * {@code ConcentricRingsStructurePlacement#generatePositions}，已逐行对拍。
 * 这里只负责“名义位置 + 每座要塞的群系搜索随机数种子”，
 * {@code locateBiome} 的群系修正交给 {@link StructureBiomeSampler}。
 */
public final class StrongholdRingPure {

    /**
     * @param index    第几座（0 起）
     * @param chunkX   名义区块 X（未经 locateBiome 修正）
     * @param chunkZ   名义区块 Z
     * @param biomeSeed locateBiome 用的子随机数种子（官方 {@code random.split()}）
     */
    public record Ring(int index, int chunkX, int chunkZ, long biomeSeed) {
    }

    private StrongholdRingPure() {
    }

    public static List<Ring> rings(long worldSeed, int count, int distance, int spread) {
        List<Ring> rings = new ArrayList<>(count);
        Random random = new Random(worldSeed);
        double angle = random.nextDouble() * Math.PI * 2.0;
        int ringId = 0;
        int placedInRing = 0;
        int perRing = spread;

        for (int index = 0; index < count; index++) {
            double ringDistance = 4.0 * distance
                + (double) (distance * ringId) * 6.0
                + (random.nextDouble() - 0.5) * (double) distance * 2.5;
            int chunkX = (int) Math.round(Math.cos(angle) * ringDistance);
            int chunkZ = (int) Math.round(Math.sin(angle) * ringDistance);
            rings.add(new Ring(index, chunkX, chunkZ, random.nextLong()));

            angle += (Math.PI * 2.0) / (double) perRing;
            if (++placedInRing == perRing) {
                ringId++;
                placedInRing = 0;
                perRing += 2 * perRing / (ringId + 1);
                perRing = Math.min(perRing, count - index);
                angle += random.nextDouble() * Math.PI * 2.0;
            }
        }
        return rings;
    }
}
