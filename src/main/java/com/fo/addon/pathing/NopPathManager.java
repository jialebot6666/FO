package com.fo.addon.pathing;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;

import java.util.function.Predicate;

public class NopPathManager implements IPathManager {
    @Override
    public boolean isAvailable() {
        return false;
    }

    @Override
    public boolean isPathing() {
        return false;
    }

    @Override
    public void stop() {
    }

    @Override
    public void moveTo(BlockPos pos, boolean ignoreY) {
    }

    @Override
    public void mine(Block... blocks) {
    }

    @Override
    public void pickupItems(Predicate<ItemStack> filter) {
    }

    @Override
    public void protectShulkerBoxes(boolean protect) {
    }

    @Override
    public boolean isMining() {
        return false;
    }

    @Override
    public void applyMiningAvoidance(boolean avoidMobs, boolean avoidBlocks) {
    }

    @Override
    public void resetMiningAvoidance() {
    }

    @Override
    public void setAutoTool(boolean enabled) {
    }

    @Override
    public void setAssumeExternalAutoTool(boolean enabled) {
    }

    @Override
    public void setMineScanDroppedItems(boolean enabled) {
    }

    @Override
    public void setMiningYRange(int minY, int maxY) {
    }
}