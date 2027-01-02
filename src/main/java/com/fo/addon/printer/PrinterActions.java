package com.fo.addon.printer;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ButtonBlock;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.CrafterBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.LeverBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.WallBannerBlock;
import net.minecraft.block.WallRedstoneTorchBlock;
import net.minecraft.block.WallSignBlock;
import net.minecraft.block.WallTorchBlock;
import net.minecraft.block.enums.BlockFace;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.block.enums.ChestType;
import net.minecraft.block.enums.Orientation;
import net.minecraft.block.enums.SlabType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * 方块放置分支 + 背包切槽（照 GGBOY Printer.onClientTick 的分支表和 InventoryUtils 换槽方式移植）。
 */
public final class PrinterActions {
    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final PrinterPlacement placement;

    public PrinterActions(PrinterPlacement placement) {
        this.placement = placement;
    }

    /** 在玩家背包 0~35 里找物品；顺序先快捷栏后主背包（同 GGBOY indexOfItem 的查找顺序）。 */
    public int findItemSlot(Item item) {
        if (mc.player == null || item == null || item == Items.AIR) return -1;
        var inv = mc.player.getInventory();
        for (int i = 0; i < 36; i++) {
            if (inv.getStack(i).isOf(item)) return i;
        }
        return -1;
    }

    /**
     * 切到该物品 → 按目标方块状态放置 → 切回 → 关界面。
     * 切槽方式照 GGBOY：SWAP 点击把物品换到当前选中的快捷栏槽，放完再换一次换回来。
     */
    public boolean place(BlockPos pos, BlockState state, int inventoryIndex) {
        if (mc.player == null || mc.interactionManager == null || mc.player.networkHandler == null) return false;
        int selected = mc.player.getInventory().getSelectedSlot();
        int containerSlot = PrinterLogic.containerSlot(inventoryIndex);
        boolean swapped = false;
        if (PrinterLogic.needsHotbarSwap(inventoryIndex, selected)) {
            mc.interactionManager.clickSlot(
                mc.player.currentScreenHandler.syncId, containerSlot, selected, SlotActionType.SWAP, mc.player);
            swapped = true;
        }
        boolean ok;
        try {
            ok = placeByState(pos, state);
        } finally {
            if (swapped) {
                mc.interactionManager.clickSlot(
                    mc.player.currentScreenHandler.syncId, containerSlot, selected, SlotActionType.SWAP, mc.player);
            }
            mc.player.networkHandler.sendPacket(
                new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
        }
        return ok;
    }

    private boolean placeByState(BlockPos pos, BlockState state) {
        Block block = state.getBlock();

        if (block instanceof ChestBlock) {
            ChestType chestType = state.get(ChestBlock.CHEST_TYPE);
            Direction direction = state.get(Properties.HORIZONTAL_FACING);
            if (chestType == ChestType.SINGLE) {
                return placement.placeWithFacing(pos, true, true,
                    isSpecialPlacementBlock(block) ? direction : direction.getOpposite());
            }
            Direction side = chestType == ChestType.LEFT
                ? PrinterLogic.rotateClockwise(direction) : PrinterLogic.rotateCounterClockwise(direction);
            if (mc.world.getBlockState(pos.offset(side)).getBlock() instanceof ChestBlock) {
                return placement.canPlaceFacing(pos, true, true, side);
            }
            return placement.placeWithFacing(pos, true, true,
                isSpecialPlacementBlock(block) ? direction : direction.getOpposite());
        }

        if (block instanceof ButtonBlock || block instanceof LeverBlock) {
            BlockFace blockFace = state.get(Properties.BLOCK_FACE);
            Direction horizontal = state.get(Properties.HORIZONTAL_FACING);
            if (blockFace == BlockFace.CEILING) {
                return placement.placeAvoidingSideWithFacing(pos, true, true, Direction.UP, horizontal);
            }
            if (blockFace == BlockFace.FLOOR) {
                return placement.placeAvoidingSideWithFacing(pos, true, true, Direction.DOWN, horizontal);
            }
            if (blockFace == BlockFace.WALL) {
                return placement.canPlaceFacing(pos, true, true, horizontal.getOpposite());
            }
            return false;
        }

        if (block instanceof WallSignBlock || block instanceof WallTorchBlock
            || block instanceof WallRedstoneTorchBlock || block instanceof WallBannerBlock) {
            Direction direction = state.get(Properties.HORIZONTAL_FACING);
            return placement.canPlaceFacing(pos, true, true, direction.getOpposite());
        }

        if (block instanceof TrapdoorBlock) {
            Direction direction = state.get(Properties.HORIZONTAL_FACING);
            BlockHalf half = state.get(Properties.BLOCK_HALF);
            boolean open = state.get(Properties.OPEN);
            boolean ok = placement.placeDirectionalHalf(pos, true, true, direction.getOpposite(), half);
            if (ok && open) {
                placement.interactBlock(pos, Direction.UP, true, Hand.MAIN_HAND);
            }
            return ok;
        }

        if (block == Blocks.HOPPER) {
            Direction direction = state.get(Properties.HOPPER_FACING);
            return placement.canPlaceFacing(pos, true, true, direction);
        }

        if (block instanceof SlabBlock) {
            SlabType slabType = state.get(Properties.SLAB_TYPE);
            if (slabType == SlabType.TOP) {
                return placement.placeExcludingUp(pos, true, true);
            }
            if (slabType == SlabType.BOTTOM) {
                return placement.placeExcludingDown(pos, true, true);
            }
        }

        if (block instanceof StairsBlock) {
            Direction direction = state.get(Properties.HORIZONTAL_FACING);
            BlockHalf half = state.get(Properties.BLOCK_HALF);
            return placement.placeDirectionalHalf(pos, true, true, direction, half);
        }

        if (block instanceof CrafterBlock) {
            Orientation orientation = state.get(Properties.ORIENTATION);
            Direction facing = orientation.getFacing();
            Direction rotation = orientation.getRotation();
            return placement.placeWithDualFacing(pos, true, true, facing.getOpposite(),
                facing == Direction.DOWN ? rotation.getOpposite() : rotation);
        }

        if (state.contains(Properties.FACING)) {
            Direction direction = state.get(Properties.FACING);
            return placement.placeWithFacing(pos, true, true,
                isSpecialPlacementBlock(block) ? direction : direction.getOpposite());
        }

        if (state.contains(Properties.HOPPER_FACING)) {
            Direction direction = state.get(Properties.HOPPER_FACING);
            return placement.placeWithFacing(pos, true, true, direction.getOpposite());
        }

        if (state.contains(Properties.HORIZONTAL_FACING)) {
            Direction direction = state.get(Properties.HORIZONTAL_FACING);
            if (direction == Direction.UP || direction == Direction.DOWN) return false;
            boolean ok = placement.placeWithFacing(pos, true, true,
                isSpecialPlacementBlock(block) ? direction : direction.getOpposite());
            if (ok && state.contains(Properties.OPEN) && state.get(Properties.OPEN)) {
                placement.interactBlock(pos, Direction.UP, true, Hand.MAIN_HAND);
            }
            return ok;
        }

        if (state.contains(Properties.AXIS)) {
            Direction.Axis axis = state.get(Properties.AXIS);
            return placement.canPlaceFacing(pos, true, true, axis.getPositiveDirection())
                || placement.canPlaceFacing(pos, true, true, axis.getNegativeDirection());
        }

        return placement.canPlaceAt(pos, true, true);
    }

    private boolean isSpecialPlacementBlock(Block block) {
        return block == Blocks.OBSERVER || block instanceof StairsBlock || block instanceof FenceGateBlock;
    }
}
