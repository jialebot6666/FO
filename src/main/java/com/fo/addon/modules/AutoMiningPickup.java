package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.CraftingSlotMath;
import com.fo.addon.utils.PickupNextLogic;
import com.fo.addon.utils.PickupTimeoutLogic;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.AutoTool;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.FlowerBlock;
import net.minecraft.block.GrassBlock;
import net.minecraft.block.ShortPlantBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;

import java.util.ArrayList;
import java.util.List;

public abstract class AutoMiningPickup extends AutoMiningCraft {
    protected AutoMiningPickup(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** 背包中目标物品总数量（含堆栈合并后的数量） */
int countTargetInInventory(PickupTarget target) {
    int count = 0;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (pickupItemMatches(s.getItem(), target)) count += s.getCount();
    }
    return count;
}

/** 物品是否匹配拾取目标 */
boolean pickupItemMatches(Item item, PickupTarget target) {
    return switch (target) {
        case SHULKER_BOX -> isShulkerBoxItem(item);
        case CRAFTING_TABLE -> item == Items.CRAFTING_TABLE;
        case ENDER_CHEST -> item == Items.ENDER_CHEST;
    };
}

/** PICKING_UP_ITEM：寻路拾取目标掉落物（200 tick 固定倒计时超时，对齐 misaka x0016；潜影盒超时断开，其余回挖矿重试） */
void pickingUpItem() {
    if (pickupTargetType == null) {
        state = MiningState.MINING;
        return;
    }

    // ① 完成判定：背包目标物品计数 > 进入拾取时基数（misaka 语义，不受掉落物实体干扰）
    if (countTargetInInventory(pickupTargetType) > pickupBaseCount) {
        PickupTarget done = pickupTargetType; // 记录刚拾取的类型（completePickup 内会清空）
        completePickup(done);
        return;
    }

    // ② V4.50 bug修复：改用 Baritone pickup 持续拾取（对齐挖沙 AutoMineSand 成功经验）。
    //    原 moveTo(GoalGetToBlock) 只走到目标相邻格就停 → 玩家踩不到掉落物 → 拾取卡死"只发一次寻路"。
    //    pickup 无距离限制（不受 findPickupDrop 10 格限制），捡完自动结束；重复调用 Baritone 内部复用不刷网络。
    PathManagers.get().pickupItems(stack -> pickupItemMatches(stack.getItem(), pickupTargetType));

    // ③ V4.54 对齐 misaka x0016：进入拾取即 200 tick 固定倒计时，每 tick 递减（不看掉落物是否可见）
    pickupTimeoutTicks--;
    boolean wasShulker = pickupTargetType == PickupTarget.SHULKER_BOX;
    switch (PickupTimeoutLogic.decide(wasShulker, pickupTimeoutTicks)) {
        case WAIT -> {
            return;
        }
        case RETRY -> {
            // V4.47 bug2a：对齐 misaka——拾取超时后，钻石模式还有待挖工作台 → 先挖工作台再回挖矿；
            // 原逻辑直接清空 pendingTablePos 导致工作台被永久遗忘
            info("拾取超时，重新开始挖掘");
            PathManagers.get().stop();
            pickupTargetType = null;
            if (miningMode.get() == MiningMode.DIAMOND && pendingTablePos != null) {
                placedPos = pendingTablePos;
                pendingTablePos = null;
                pendingMiningTable = false;
                info("拾取超时，先挖掉工作台");
                state = MiningState.MINING_CRAFTING_TABLE;
            } else {
                pendingMiningTable = false;
                pendingTablePos = null;
                state = MiningState.MINING;
            }
            return;
        }
        case DISCONNECT -> {
            // ④ 潜影盒是核心资产：超时直接断开连接防丢（misaka 语义）
            info("拾取潜影盒超时，自动断开连接");
            PathManagers.get().stop();
            pickupTargetType = null;
            pendingMiningTable = false;
            pendingTablePos = null;
            disconnect("§c拾取潜影盒超时，自动断开连接");
            return;
        }
    }
}

/** 拾取完成公共收尾：V4.49 对齐 misaka case 0/1/2——满盒先换空盒（工作台延后），末影箱换完再挖工作台 */
void completePickup(PickupTarget done) {
    PathManagers.get().stop();
    info("拾取完成");
    pickupTargetType = null;
    pickupPathTicks = 0;
    pickupBaseCount = 0;

    // 决策表（对齐 misaka x0275）：拾取类型 → 满盒/待挖工作台 → 下一步
    switch (PickupNextLogic.decide(PickupNextLogic.PickupKind.valueOf(done.name()),
        hasFullShulkerInInventory(), pendingMiningTable)) {
        case PLACE_ENDER_CHEST -> {
            // 拾取完潜影盒、背包仍有满盒 → 立即放末影箱换空盒（工作台留到换盒链完成后）
            // 注意：不清 pendingTablePos/pendingMiningTable，换完盒后继续挖工作台
            info("背包有满盒，先放置末影箱换空盒");
            state = MiningState.PLACING_ENDER_CHEST;
        }
        case MINE_CRAFTING_TABLE -> {
            // 末影箱换盒链完成 / 无满盒 → 接着挖工作台（对齐 misaka x0180 语义）
            pendingMiningTable = false;
            placedPos = pendingTablePos;
            pendingTablePos = null;
            info("拾取完成，挖掉工作台");
            state = MiningState.MINING_CRAFTING_TABLE;
        }
        case MINING -> {
            pendingMiningTable = false;
            pendingTablePos = null;
            state = MiningState.MINING;
        }
    }
}

/** WAITING：倒计时后回上一状态 */
void waiting() {
    if (stateWaitTicks > 0) {
        stateWaitTicks--;
        return;
    }
    state = previousState;
}

/** rotate 等待状态：FO 用 InteractionUtils 同步旋转+交互，直接转上一状态（保持枚举对齐 misaka） */
void rotateWaitFallthrough() {
    state = previousState != MiningState.IDLE ? previousState : MiningState.MINING;
}

/** ESCAPING_DEEP_DARK：深暗质心反向 128 格逃离（V4.54 对齐 misaka x0005/x0076/x0273） */
void escapingDeepDark() {
    // 7.4p1：30 秒未逃出去 → 重算方向；连续 3 次失败 → 报错关模块，不永远卡在逃离态
    if (escapeStartTick == 0) escapeStartTick = tickCount;
    if (tickCount - escapeStartTick > 600) {
        escapeRetryCount++;
        if (escapeRetryCount >= 3) {
            error("逃离深暗之域失败3次，请手动离开深暗之域");
            toggle();
            return;
        }
        info("逃离超时，重新计算逃离方向");
        escapeTarget = null;
        escapeStartTick = tickCount;
    }

    if (escapeTarget == null) {
        escapeTarget = computeEscapeTargetPos();
        if (escapeTarget == null) {
            error("无法计算逃离方向，请手动离开深暗之域");
            state = MiningState.MINING;
            return;
        }
        PathManagers.get().moveTo(escapeTarget, false);
        info("正在逃离深暗之域: " + escapeTarget.toShortString());
        return;
    }

    // 已到达安全点（非深暗 biome 且距离 < 100 格，对齐 misaka x0273）→ 继续挖掘
    if (!isDeepDark(mc.player.getBlockPos()) && mc.player.getBlockPos().getSquaredDistance(escapeTarget) < 100) {
        PathManagers.get().stop();
        info("已逃离深暗之域，继续挖掘");
        escapeTarget = null;
        escapeStartTick = 0;
        escapeRetryCount = 0;
        state = MiningState.MINING;
    }
}

/** 逃离目标计算（V4.54 对齐 misaka x0005()）：周围 ±64 格、步长 16 采样深暗点质心，方向 = 玩家 − 质心，归一化 ×128 */
BlockPos computeEscapeTargetPos() {
    BlockPos p = mc.player.getBlockPos();
    int[] deepX = new int[81];
    int[] deepZ = new int[81];
    int count = 0;
    for (int ox = -64; ox <= 64; ox += 16) {
        for (int oz = -64; oz <= 64; oz += 16) {
            if (isDeepDark(p.add(ox, 0, oz))) {
                deepX[count] = p.getX() + ox;
                deepZ[count] = p.getZ() + oz;
                count++;
            }
        }
    }
    int[] target = computeEscapeTarget(p.getX(), p.getY(), p.getZ(), deepX, deepZ, count);
    if (target == null) return null;
    return new BlockPos(target[0], target[1], target[2]);
}

/** 深暗逃离目标计算（纯逻辑，可单测；V4.54 对齐 misaka x0005()）：
 *  深暗采样点质心 → 反向方向（玩家−质心）归一化 ×128，Y = max(玩家Y, 0)；
 *  无深暗点 → null；方向长度 < 1 → 兜底 (1, 0)。返回 {x, y, z}。 */
public static int[] computeEscapeTarget(int playerX, int playerY, int playerZ, int[] deepX, int[] deepZ, int count) {
    if (count <= 0) return null;
    long sumX = 0, sumZ = 0;
    for (int i = 0; i < count; i++) {
        sumX += deepX[i];
        sumZ += deepZ[i];
    }
    int avgX = (int) (sumX / count);
    int avgZ = (int) (sumZ / count);
    int dx = playerX - avgX;
    int dz = playerZ - avgZ;
    double dist = Math.sqrt((double) dx * dx + (double) dz * dz);
    if (dist < 1.0) {
        dx = 1;
        dz = 0;
        dist = 1.0;
    }
    int tx = playerX + (int) ((double) dx / dist * 128.0);
    int tz = playerZ + (int) ((double) dz / dist * 128.0);
    int ty = Math.max(playerY, 0);
    return new int[]{tx, ty, tz};
}

// ================= 挖掘 / 放置 / 打开 =================

/** 启动 Baritone 挖掘（按模式；V4.60 残骸模式接入 Y 范围限制，V4.61 切钻石恢复不限制） */
void startMining() {
    switch (miningMode.get()) {
        case DIAMOND -> {
            applyYRange(6, 256, "钻石挖掘"); // 消除 maxY 残留，钻石不限制（minY=6 防挖穿基岩，与 misaka 一致）
            PathManagers.get().mine(Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE);
        }
        case ANCIENT_DEBRIS -> {
            int[] range = debrisYRange(debrisYRange.get());
            applyYRange(range[0], range[1], "残骸挖掘");
            PathManagers.get().mine(Blocks.ANCIENT_DEBRIS);
        }
    }
}

/** V4.61：应用 Baritone Y 范围，范围变化才弹中文通知（修镐石英 10~117 / 残骸 8~22 / 钻石 6~256） */
void applyYRange(int minY, int maxY, String label) {
    PathManagers.get().setMiningYRange(minY, maxY);
    if (isYRangeChanged(appliedYRange, minY, maxY)) {
        appliedYRange = minY + "~" + maxY;
        info("Y范围已切换：" + label + "（" + minY + "~" + maxY + "）");
    }
}

/** V4.61 范围变化判定（纯逻辑可测）：appliedKey 与目标范围不同 → 需要弹通知 */
public static boolean isYRangeChanged(String appliedKey, int minY, int maxY) {
    return !(minY + "~" + maxY).equals(appliedKey);
}

/** V4.60 残骸 Y 范围（纯逻辑可测）：限制开 → [8,22]（残骸生成区间）；关 → [6,256]（仅防挖穿基岩） */
public static int[] debrisYRange(boolean limited) {
    return limited ? new int[]{8, 22} : new int[]{6, 256};
}
}
