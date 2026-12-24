package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.BrewPotionChain;
import com.fo.addon.utils.BrewPotionChain.Batch;
import com.fo.addon.utils.BrewPotionChain.Family;
import com.fo.addon.utils.BrewPotionChain.Variant;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.KeybindSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.BrewingStandScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public abstract class FOAutoBrewerScan extends FOAutoBrewerUtil {
    protected FOAutoBrewerScan(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ---------- 扫描 ----------

void scan() {
    if (mc.player == null || mc.world == null) return;

    BlockPos playerPos = mc.player.getBlockPos();
    double radius = REACH;
    // 展示框/容器只是「标记」：允许比手长稍微远一点也能被识别到；
    // 真正取料/开界面时再按手长判定（够不着会提示站近点，而不是直接说"找不到"）。
    double markerRange = radius + 4.0;
    List<BlockPos> stands = new ArrayList<>();
    Map<Item, BlockPos> materials = new HashMap<>();
    BlockPos waterBarrel = null;
    BlockPos junkChestFound = null;
    int frames = 0;

    scanCount++;
    exhaustedItems.clear();
    exhaustedWater = false;

    for (Entity entity : mc.world.getEntities()) {
        if (!(entity instanceof ItemFrameEntity frame)) continue;
        double frameDist = Math.sqrt(frame.squaredDistanceTo(mc.player));
        if (frameDist > markerRange) continue;

        ItemStack marker = frame.getHeldItemStack();
        if (marker.isEmpty()) continue;
        frames++;

        BlockPos anchor = frame.getBlockPos();

        // 腐肉标记 = 废品箱（清空模式把垃圾丢进离它最近的箱子）
        if (marker.isOf(Items.ROTTEN_FLESH)) {
            BlockPos found = nearestBlock(anchor, markerRange,
                state -> state.getBlock() == Blocks.CHEST || state.getBlock() == Blocks.TRAPPED_CHEST);
            if (found != null) {
                junkChestFound = closer(junkChestFound, found, anchor);
            }
            continue;
        }

        if (BrewPotionChain.isWaterBottle(marker)) {
            BlockPos found = nearestBlock(anchor, markerRange, state -> state.getBlock() == Blocks.BARREL);
            if (found != null) {
                waterBarrel = closer(waterBarrel, found, anchor);
            }
            continue;
        }
        boolean handled = false;
        for (Item material : BrewPotionChain.MATERIAL_MARKERS) {
            if (!marker.isOf(material)) continue;
            handled = true;
            BlockPos found = nearestBlock(anchor, markerRange,
                state -> state.getBlock() == Blocks.BARREL || state.getBlock() instanceof ShulkerBoxBlock);
            if (found == null) continue;
            BlockPos best = closer(materials.get(material), found, anchor);
            if (best != null) materials.put(material, best);
        }
        // 常见误放：海龟鳞甲（scute）不是炼药材料，炼药要海龟壳（头盔）；仍按海龟壳的来源兜底
        if (!handled && marker.isOf(Items.TURTLE_SCUTE) && !materials.containsKey(Items.TURTLE_HELMET)) {
            BlockPos found = nearestBlock(anchor, markerRange,
                state -> state.getBlock() == Blocks.BARREL || state.getBlock() instanceof ShulkerBoxBlock);
            if (found != null) {
                materials.put(Items.TURTLE_HELMET, found);
            }
        }
    }

    for (BlockPos pos : nearestBlocks(playerPos, radius, state -> state.getBlock() == Blocks.BREWING_STAND)) {
        stands.add(pos);
    }

    List<BlockPos> outputs = nearestBlocks(playerPos, radius,
        state -> state.getBlock() == Blocks.CHEST
            || state.getBlock() == Blocks.TRAPPED_CHEST
            || state.getBlock() instanceof ShulkerBoxBlock);
    BlockPos output = outputs.isEmpty() ? null : outputs.get(0);

    site = new Site(stands, waterBarrel, materials, output, frames);
    junkChest = junkChestFound;

    // 第一次扫描时建立任务列表；后续重扫只更新容器位置、不重复建台子
    if (jobs.isEmpty()) {
        for (BlockPos pos : stands) jobs.add(new StandJob(pos));
    }

    // 一直模式：被跳过的台每 10 秒重试一次（用户清理掉别的药水后能自动接上）
    if (runMode.get() == RunMode.FOREVER) {
        for (StandJob job : jobs) {
            if (job.skipped && !job.brewing) {
                job.skipped = false;
                job.done = false;
            }
        }
    }

}

List<BlockPos> nearestBlocks(BlockPos center, double radius, Predicate<BlockState> filter) {
    List<BlockPos> result = new ArrayList<>();
    if (mc.world == null) return result;
    int r = (int) Math.ceil(radius);
    BlockPos min = center.add(-r, -r, -r);
    BlockPos max = center.add(r, r, r);
    for (BlockPos pos : BlockPos.iterate(min, max)) {
        double dist = center.getSquaredDistance(pos);
        if (dist > radius * radius) continue;
        if (!filter.test(mc.world.getBlockState(pos))) continue;
        result.add(pos.toImmutable());
    }
    result.sort((a, b) -> Double.compare(center.getSquaredDistance(a), center.getSquaredDistance(b)));
    return result;
}

BlockPos nearestBlock(BlockPos center, double radius, Predicate<BlockState> filter) {
    List<BlockPos> found = nearestBlocks(center, radius, filter);
    return found.isEmpty() ? null : found.get(0);
}

BlockPos closer(BlockPos a, BlockPos b, BlockPos anchor) {
    if (a == null) return b;
    if (b == null) return a;
    return anchor.getSquaredDistance(a) <= anchor.getSquaredDistance(b) ? a : b;
}
}
