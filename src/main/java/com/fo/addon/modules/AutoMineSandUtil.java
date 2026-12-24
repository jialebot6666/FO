package com.fo.addon.modules;

import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.Debug;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoodType;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.NearestBoxLogic;
import com.fo.addon.utils.NukerMoveLogic;
import com.fo.addon.utils.NukerSphericalLogic;
import com.fo.addon.utils.OpenBoxRetryLogic;
import com.fo.addon.utils.StandSpotLogic;
import com.fo.addon.utils.StoreOpenLogic;
import com.fo.addon.utils.StoreSlotLogic;
import com.fo.addon.utils.SupplyFingerprintLogic;
import meteordevelopment.meteorclient.events.entity.player.BlockBreakingCooldownEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.pathing.BaritoneUtils;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.*;

public abstract class AutoMineSandUtil extends AutoMineSandConfig {
    protected AutoMineSandUtil(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** 懒生成球型范围偏移表（按距离升序，SlimefunHelper getBlocksAround 同款） */
void ensureNukerOffsets(int range) {
    if (nukerOffsets != null && nukerOffsetsRange == range) return;
    nukerOffsets = NukerSphericalLogic.offsets(range);
    nukerOffsetsRange = range;
}

/** 是否一 tick 内能挖完（瞬时破坏，SlimefunHelper shouldTreatAsInstantBreak: delta >= 1.0） */
boolean isInstantBreak(BlockPos pos) {
    return mc.world.getBlockState(pos).calcBlockBreakingDelta(mc.player, mc.world, pos) >= 1.0F;
}

/** 检查方块是否在原版 reach 范围内（从眼睛算） */
boolean isWithinReach(BlockPos pos) {
    Vec3d eye = mc.player.getEyePos();
    double reach = mc.player.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.BLOCK_INTERACTION_RANGE);
    return eye.squaredDistanceTo(Vec3d.ofCenter(pos)) <= reach * reach;
}

boolean isSand(Block b) {
    return b == Blocks.SAND || b == Blocks.RED_SAND;
}

/** 掉落物是否沙子物品 */
static boolean isSandItem(ItemStack stack) {
    Item i = stack.getItem();
    return i == Items.SAND || i == Items.RED_SAND;
}

/** 搜索半径内是否有沙子掉落物 */
boolean hasSandDropsInRadius() {
    int r = searchRadius.get();
    Box box = mc.player.getBoundingBox().expand(r);
    return !mc.world.getEntitiesByClass(ItemEntity.class, box, e -> isSandItem(e.getStack())).isEmpty();
}

/** 在原版 reach(4.5格) 内找沙块 */
BlockPos findReachableSand() {
    Vec3d eye = mc.player.getEyePos();
    double reach = mc.player.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.BLOCK_INTERACTION_RANGE);
    BlockPos c = mc.player.getBlockPos();
    BlockPos best = null;
    double bestDist = Double.MAX_VALUE;
    for (int x = -4; x <= 4; x++)
        for (int y = -4; y <= 4; y++)
            for (int z = -4; z <= 4; z++) {
                BlockPos p = c.add(x, y, z);
                BlockState s = mc.world.getBlockState(p);
                if (!isSand(s.getBlock())) continue;
                double dist = eye.squaredDistanceTo(Vec3d.ofCenter(p));
                if (dist <= reach * reach && dist < bestDist) {
                    bestDist = dist;
                    best = p;
                }
            }
    return best;
}

/** 在大范围内找最近沙块（用于 Baritone 走过去） */
BlockPos findNearestSand(int radius) {
    BlockPos c = mc.player.getBlockPos();
    BlockPos best = null;
    double bestDist = Double.MAX_VALUE;
    for (int x = -radius; x <= radius; x++)
        for (int y = -radius; y <= radius; y++)
            for (int z = -radius; z <= radius; z++) {
                BlockPos p = c.add(x, y, z);
                if (isSand(mc.world.getBlockState(p).getBlock())) {
                    double d = c.getSquaredDistance(p);
                    if (d < bestDist) { bestDist = d; best = p; }
                }
            }
    return best;
}

/** 盒槽快照：前 27 槽的数量 */
int[] boxCounts(ScreenHandler sh) {
    int[] c = new int[27];
    for (int i = 0; i < 27 && i < sh.slots.size(); i++) c[i] = sh.getSlot(i).getStack().getCount();
    return c;
}

/** 盒槽快照：前 27 槽是否沙 */
boolean[] boxIsSand(ScreenHandler sh) {
    boolean[] b = new boolean[27];
    for (int i = 0; i < 27 && i < sh.slots.size(); i++) b[i] = isSandItem(sh.getSlot(i).getStack());
    return b;
}

boolean needNewShovel() {
    FindItemResult r = InvUtils.find(itemStack -> SHOVELS.contains(itemStack.getItem()));
    if (!r.found()) return true;
    ItemStack s = mc.player.getInventory().getStack(r.slot());
    if (!s.isDamageable()) return false;
    return (s.getMaxDamage() - s.getDamage()) <= shovelMinDurability.get();
}

/** V4.23: 所选补给食物种类对应的 Item（FoodType.itemId → 注册表） */
Item foodItem() {
    return Registries.ITEM.get(Identifier.tryParse(foodType.get().itemId));
}

/** V4.23: 背包所选食物的总量 */
int foodCount(Item item) {
    int c = 0;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (s.getItem() == item) c += s.getCount();
    }
    return c;
}

/** V4.23: 盒内是否含钻石/合金铲（补给盒内容指纹，SupplyFingerprintLogic 定义硬性标准） */
boolean containsFingerprintShovel(ScreenHandler sh) {
    for (int i = 0; i < 27 && i < sh.slots.size(); i++) {
        ItemStack s = sh.getSlot(i).getStack();
        if (s.isEmpty()) continue;
        String id = Registries.ITEM.getId(s.getItem()).toString();
        if (SupplyFingerprintLogic.FINGERPRINT_SHOVEL_IDS.contains(id)) return true;
    }
    return false;
}

/** V4.23: 内容指纹候选里选三维最近者（名字丢失时兜底识别补给盒） */
BlockPos findNearestSupplyLikeBox() {
    BlockPos c = mc.player.getBlockPos();
    BlockPos best = null;
    double bestD = Double.MAX_VALUE;
    for (BlockPos p : supplyLikeBoxes) {
        if (unopenableBoxes.contains(p)) continue;
        if (!(mc.world.getBlockState(p).getBlock() instanceof ShulkerBoxBlock)) continue;
        double d = c.getSquaredDistance(p);
        if (d < bestD) { bestD = d; best = p; }
    }
    return best;
}

int totemCount() {
    int c = 0;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (s.getItem() == Items.TOTEM_OF_UNDYING) c += s.getCount();
    }
    return c;
}

int emptySlots() {
    int c = 0;
    for (int i = 9; i < 36; i++) {
        if (mc.player.getInventory().getStack(i).isEmpty()) c++;
    }
    return c;
}

/** V4.23: 背包是否存在整组沙（count ≥ 64）。存沙触发条件之一——只有零头沙不开盒（防死循环） */
boolean hasFullSandStack() {
    for (int i = 9; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (!s.isEmpty() && isSandItem(s) && s.getCount() >= 64) return true;
    }
    return false;
}

BlockPos findNamedShulker(String nameContains) {
    BlockPos c = mc.player.getBlockPos();
    int r = searchRadius.get();
    for (int x = -r; x <= r; x++)
        for (int y = -r; y <= r; y++)
            for (int z = -r; z <= r; z++) {
                BlockPos p = c.add(x, y, z);
                BlockState s = mc.world.getBlockState(p);
                if (s.getBlock() instanceof ShulkerBoxBlock &&
                    mc.world.getBlockEntity(p) instanceof ShulkerBoxBlockEntity be) {
                    var n = be.getCustomName();
                    if (n != null && n.getString().contains(nameContains)) return p;
                }
            }
    return null;
}

/**
 * 从"名字已同步且非补给、未满、可打开"的候选中选三维最近的存沙盒（V4.15 接线）。
 * 候选只取 nameSyncedBoxes（INIT_SCAN 成功打开过 = 名字已同步），
 * 排除满盒(fullStoreBoxes)、打不开的盒(unopenableBoxes)、补给盒(名字含补给关键词)。
 * 最近选择委托 NearestBoxLogic.select（纯逻辑，已有单测）。
 */
BlockPos findNearestStoreBox() {
    BlockPos c = mc.player.getBlockPos();
    java.util.List<int[]> candidates = new java.util.ArrayList<>();
    java.util.List<BlockPos> boxes = new java.util.ArrayList<>();
    for (BlockPos p : nameSyncedBoxes) {
        if (fullStoreBoxes.contains(p) || unopenableBoxes.contains(p)) continue;
        // V4.23: 内容指纹识别的补给盒（名字被服务器清掉）也要排除——否则沙会存进补给盒
        if (supplyBoxPos != null && p.equals(supplyBoxPos)) continue;
        BlockState s = mc.world.getBlockState(p);
        if (!(s.getBlock() instanceof ShulkerBoxBlock)) continue;
        boolean supply = false;
        if (mc.world.getBlockEntity(p) instanceof ShulkerBoxBlockEntity be) {
            var n = be.getCustomName();
            if (n != null && n.getString().contains(supplyBoxName.get())) supply = true;
        }
        if (supply) continue;
        candidates.add(new int[]{p.getX(), p.getY(), p.getZ()});
        boxes.add(p);
    }
    int idx = NearestBoxLogic.select(c.getX(), c.getY(), c.getZ(), candidates, Set.of());
    return idx == -1 ? null : boxes.get(idx);
}

int findShulkerItem(ScreenHandler handler, List<Item> items, int minDurability) {
    for (int i = 0; i < 27; i++) {
        if (i >= handler.slots.size()) break;
        ItemStack s = handler.getSlot(i).getStack();
        if (s.isEmpty()) continue;
        if (items.contains(s.getItem())) {
            if (!s.isDamageable() || (s.getMaxDamage() - s.getDamage()) > minDurability) return i;
        }
    }
    return -1;
}

int findShulkerItemExact(ScreenHandler handler, Item item) {
    for (int i = 0; i < 27; i++) {
        if (i >= handler.slots.size()) break;
        ItemStack s = handler.getSlot(i).getStack();
        if (!s.isEmpty() && s.getItem() == item) return i;
    }
    return -1;
}

void quickMove(int slot) {
    mc.interactionManager.clickSlot(
        mc.player.currentScreenHandler.syncId, slot, 0,
        SlotActionType.QUICK_MOVE, mc.player);
}

void openShulker(BlockPos pos) {
    if (!mc.player.getBlockPos().isWithinDistance(pos, 5)) return;
    // V4.16: 六面检测——按玩家眼睛相对盒子的位置选玩家正对的那个面交互
    // （不再固定 UP：盒子顶面被其他方块盖住、或玩家站在盒子侧面/下方时，
    // 固定 UP 的交互会被服务器按视线回溯拒绝，盒子永远打不开）。
    Vec3d eye = mc.player.getEyePos();
    Direction face = faceById(FacingLogic.bestFaceIndex(
        eye.x, eye.y, eye.z, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
    // 统一转头模式（Ying/SlimefunHelper）：存视角→转头+发包→交互→恢复视角
    InteractionUtils.interactBlockSafely(pos, face);
}

void closeScreen() {
    if (mc.currentScreen instanceof HandledScreen) mc.player.closeHandledScreen();
}

/** 面 ID（FacingLogic.bestFaceIndex 返回值，与 Direction.ID 顺序一致）→ Direction */
static Direction faceById(int id) {
    return switch (id) {
        case 0 -> Direction.DOWN;
        case 1 -> Direction.UP;
        case 2 -> Direction.NORTH;
        case 3 -> Direction.SOUTH;
        case 4 -> Direction.WEST;
        default -> Direction.EAST;
    };
}

/**
 * 计算潜影盒旁的交互站立点（V4.19）：优先盒子紧邻格（水平 ±1，同层/上一层）——
 * 玩家与盒子之间一格空隙都不留，站到盒子旁边同一层，六面检测自然选玩家正对的
 * 侧面开盒；紧邻格全被占/悬空才放宽到水平 ±2（仍排除盒子正下方）。
 * 过滤"空气格 + 下方实心"（脚能站住），选三维距离玩家最近的格作为寻路目标。
 * 找不到（如盒子浮空、四周无可站立格）返回 null，调用方退化为 GoalXZ。
 */
BlockPos findStandSpot(BlockPos box) {
    BlockPos best = pickStandSpot(box, StandSpotLogic.adjacentCandidates(box.getX(), box.getY(), box.getZ()));
    if (best != null) return best;
    return pickStandSpot(box, StandSpotLogic.withoutBelow(
        box.getY(),
        StandSpotLogic.candidates(box.getX(), box.getY(), box.getZ(), 2)));
}

/** 从候选里选"空气格 + 下方实心 + 距玩家最近"的站立点（世界条件过滤） */
BlockPos pickStandSpot(BlockPos box, java.util.List<int[]> cands) {
    BlockPos.Mutable m = new BlockPos.Mutable();
    BlockPos best = null;
    double bestD = Double.MAX_VALUE;
    for (int[] c : cands) {
        m.set(c[0], c[1], c[2]);
        if (!mc.world.getBlockState(m).isReplaceable()) continue;
        if (!mc.world.getBlockState(m.down()).isSolidBlock(mc.world, m.down())) continue;
        double d = mc.player.squaredDistanceTo(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
        if (d < bestD) {
            bestD = d;
            best = m.toImmutable();
        }
    }
    return best;
}
}
