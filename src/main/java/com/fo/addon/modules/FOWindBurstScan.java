package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.WindBurstMergeLogic;
import com.fo.addon.utils.WindBurstMergeLogic.Pull;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.AnvilScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

public abstract class FOWindBurstScan extends FOWindBurstUtil {
    protected FOWindBurstScan(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

int watchdogLimit() {
    return state == State.XP_KILL ? 20 * 120 : STATE_TIMEOUT;
}

// ==================== 扫描（平台识别） ====================

void tickScan() {
    BlockPos playerPos = mc.player.getBlockPos();
    BlockPos in = null;
    BlockPos out = null;
    double inDist = Double.MAX_VALUE;
    double outDist = Double.MAX_VALUE;

    for (ItemFrameEntity frame : mc.world.getEntitiesByClass(ItemFrameEntity.class,
        mc.player.getBoundingBox().expand(FRAME_SCAN), e -> true)) {
        ItemStack held = frame.getHeldItemStack();
        if (held.isEmpty()) continue;
        boolean isInput = held.isOf(Items.REDSTONE);
        boolean isOutput = held.isOf(Items.REDSTONE_BLOCK);
        if (!isInput && !isOutput) continue;

        BlockPos pos = resolveContainer(frame);
        if (pos == null) continue;
        double d = pos.getSquaredDistance(playerPos);
        if (isInput && d < inDist) {
            inDist = d;
            in = pos;
        } else if (isOutput && d < outDist) {
            outDist = d;
            out = pos;
        }
    }

    BlockPos anvil = findAnvil(playerPos);
    List<String> missing = new ArrayList<>();
    if (in == null) missing.add("输入箱（红石展示框）");
    if (out == null) missing.add("输出箱（红石块展示框）");
    if (anvil == null) missing.add("铁砧（周围 5 格内）");

    if (!missing.isEmpty()) {
        announced = false;
        String text = String.join("、", missing);
        if (!text.equals(lastMissing)) {
            lastMissing = text;
            warning("缺少：%s（补好后会自动开始）", text);
        }
        return;
    }

    inputPos = in;
    outputPos = out;
    anvilPos = anvil;
    if (!announced) {
        announced = true;
        lastMissing = "";
        info("已识别附魔平台，开始合成风爆 III 附魔书");
    }
    state = State.PLAN;
}

/** 展示框标记 → 对应容器：① 框贴着的方块是箱子（双箱取另一半）；② 框下 2 格的潜影盒。 */
BlockPos resolveContainer(ItemFrameEntity frame) {
    Direction facing = frame.getHorizontalFacing();
    BlockPos attached = frame.getAttachedBlockPos();
    if (attached != null) {
        BlockPos supportPos = attached.offset(facing.getOpposite());
        BlockState support = mc.world.getBlockState(supportPos);
        if (isChest(support)) {
            BlockPos other = otherChestHalf(support, supportPos);
            return other != null ? other : supportPos;
        }
    }
    BlockPos below2 = frame.getBlockPos().down(2);
    if (mc.world.getBlockState(below2).getBlock() instanceof ShulkerBoxBlock) return below2;
    return null;
}

static boolean isChest(BlockState st) {
    return st.isOf(Blocks.CHEST) || st.isOf(Blocks.TRAPPED_CHEST);
}

/** 双箱的另一半（同 Lotus：按朝向 + 左/右半判断），不是双箱返回 null。 */
BlockPos otherChestHalf(BlockState state, BlockPos pos) {
    if (!state.contains(ChestBlock.CHEST_TYPE) || !state.contains(ChestBlock.FACING)) return null;
    ChestType type = state.get(ChestBlock.CHEST_TYPE);
    if (type == ChestType.SINGLE) return null;
    Direction dir = state.get(ChestBlock.FACING);
    Direction neighborDir = switch (dir) {
        case NORTH -> type == ChestType.LEFT ? Direction.EAST : Direction.WEST;
        case SOUTH -> type == ChestType.LEFT ? Direction.WEST : Direction.EAST;
        case WEST -> type == ChestType.LEFT ? Direction.NORTH : Direction.SOUTH;
        case EAST -> type == ChestType.LEFT ? Direction.SOUTH : Direction.NORTH;
        default -> null;
    };
    if (neighborDir == null) return null;
    BlockPos neighbor = pos.offset(neighborDir);
    BlockState other = mc.world.getBlockState(neighbor);
    if (!isChest(other)) return null;
    if (other.get(ChestBlock.CHEST_TYPE) == type) return null;
    if (other.get(ChestBlock.FACING) != dir) return null;
    return neighbor;
}

/** 玩家周围（x/z ±5、y ±3，同 Lotus 的循环上界）最近的一台铁砧。 */
BlockPos findAnvil(BlockPos center) {
    BlockPos best = null;
    double bestDist = Double.MAX_VALUE;
    BlockPos min = center.add(-ANVIL_RANGE_H, -ANVIL_RANGE_V, -ANVIL_RANGE_H);
    BlockPos max = center.add(ANVIL_RANGE_H - 1, ANVIL_RANGE_V - 1, ANVIL_RANGE_H - 1);
    for (BlockPos pos : BlockPos.iterate(min, max)) {
        if (!isAnvil(mc.world.getBlockState(pos))) continue;
        double d = pos.getSquaredDistance(center);
        if (d < bestDist) {
            bestDist = d;
            best = pos.toImmutable();
        }
    }
    return best;
}

static boolean isAnvil(BlockState st) {
    return st.isOf(Blocks.ANVIL) || st.isOf(Blocks.CHIPPED_ANVIL) || st.isOf(Blocks.DAMAGED_ANVIL);
}

boolean isContainerBlock(BlockPos pos) {
    if (pos == null || mc.world == null) return false;
    BlockState st = mc.world.getBlockState(pos);
    return isChest(st) || st.getBlock() instanceof ShulkerBoxBlock;
}

// ==================== 计划 ====================

void tickPlan() {
    int[] inv = countInventoryBooks();
    if (inv[3] > 0) {
        state = State.OUTPUT_GO;
        return;
    }
    int level = WindBurstMergeLogic.pairToMerge(inv);
    if (level > 0) {
        mergeLevel = level;
        state = State.ANVIL_GO;
        return;
    }
    if (!inputCheckedEmpty) {
        state = State.INPUT_GO;
        return;
    }
    if (inv[1] + inv[2] > 0) {
        state = State.RETURN_GO;
        return;
    }
    handleNoWork();
}

void handleNoWork() {
    if (stopWhenEmpty.get()) {
        info("没有能合成的风爆书了，已自动关闭");
        state = State.DONE;
        toggle();
        return;
    }
    waitTicks = WAIT_TICKS;
    state = State.WAIT;
}

void tickWait() {
    if (--waitTicks <= 0) {
        inputCheckedEmpty = false;
        state = State.SCAN;
    }
}
}
