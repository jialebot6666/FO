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

public abstract class AutoMiningStateA extends AutoMiningPickup {
    protected AutoMiningStateA(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ================= 状态处理 =================

/** IDLE：短暂等待后回到挖掘 */
void idle() {
    if (tickCount % 2 == 0) {
        state = MiningState.MINING;
        startMining();
    }
}

/** MINING：挖掘循环（每 100 tick 重启挖掘；背包满/镐耐久低时切换） */
void mining() {
    // 背包满 → 停挖 → 找安全位置
    if (isInventoryFull()) {
        PathManagers.get().stop();
        info("背包已满，寻找安全位置存储");
        state = MiningState.INVENTORY_FULL;
        return;
    }

    // V4.54 对齐 misaka x0230：残骸模式每 tick 静默合成石英块并丢弃（防石英占满背包）
    if (miningMode.get() == MiningMode.ANCIENT_DEBRIS) {
        craftQuartzBlock();
    }

    // 残骸模式：每 20 tick 检查镐耐久
    if (miningMode.get() == MiningMode.ANCIENT_DEBRIS && tickCount - lastPickaxeCheck >= 20) {
        lastPickaxeCheck = tickCount;
        int slot = findLowDurabilityPickaxe();
        if (slot != -1) {
            repairPickaxeSlot = slot;
            PathManagers.get().stop();
            info("镐子耐久不足，开始挖掘石英修复");
            state = MiningState.REPAIRING_PICKAXE;
            return;
        }
    }

    // V4.62 对齐 misaka x0230：mine 进程 idle（周围找不到矿、进程结束）才重启全图扫描，
    // 且距上次重启 ≥100 tick——防止无条件每 5 秒重发 mine 打断正在进行的挖掘
    if (shouldRestartMining(PathManagers.get().isMining(), tickCount - miningStartedTick)) {
        miningStartedTick = tickCount;
        startMining();
    }
}

/** V4.62 对齐 misaka：mine 进程不激活（idle）且距上次重启 ≥100 tick 才重启挖掘（纯逻辑可测） */
public static boolean shouldRestartMining(boolean miningActive, int elapsedTicks) {
    return !miningActive && elapsedTicks >= 100;
}

/** REPAIRING_PICKAXE：挖石英 + 随身 2x2 合成石英块丢弃 + 修复判定 */
void repairingPickaxe() {
    if (repairPickaxeSlot == -1 || mc.player.getInventory().getStack(repairPickaxeSlot).isEmpty()) {
        repairPickaxeSlot = -1;
        repairStartTick = 0;
        state = MiningState.MINING;
        return;
    }

    // 7.4p1：修镐只修时运镐；进状态时把它切到手上，保证经验修补落在它身上
    if (repairStartTick == 0) {
        repairStartTick = tickCount;
        ensureFortuneInHand();
    }
    // 60 秒还修不好就放弃，回挖矿，不无限挖石英
    if (tickCount - repairStartTick > 1200) {
        info("时运镐60秒未修复，继续挖矿");
        finishRepair();
        return;
    }

    // V4.55 方案C：不再 FO 自锁时运镐（AutoTool 时运优先挖矿/精准采集末影箱/铲斧自动切换）
    // 没在挖石英 → 启动挖掘（V4.61：放开到石英生成区间 10~117，不受残骸 8~22 限制，防石英少卡修镐/挖到基岩层）
    if (!PathManagers.get().isMining()) {
        info("开始挖掘石英矿修复镐子");
        applyYRange(10, 117, "修镐石英");
        PathManagers.get().mine(Blocks.NETHER_QUARTZ_ORE);
    }

    // 石英合成（静默 2x2，不需要打开界面）
    craftQuartzBlock();

    // 镐子已修复 → 立即恢复残骸 Y 范围并继续挖掘
    if (isPickaxeRepaired()) {
        info("镐子已完全修复，继续挖掘残骸");
        finishRepair();
    }
}

/** 结束修镐：停挖掘、清状态、恢复残骸 Y 范围回挖矿 */
void finishRepair() {
    PathManagers.get().stop();
    repairPickaxeSlot = -1;
    repairStartTick = 0;
    startMining();
    state = MiningState.MINING;
}

/** 修镐前把时运镐切到当前热键槽（在背包里就挪到手上） */
void ensureFortuneInHand() {
    int fortune = findFortunePickaxeSlot();
    if (fortune == -1) return;
    int selected = mc.player.getInventory().getSelectedSlot();
    if (fortune == selected) return;
    if (fortune > 8) {
        InvUtils.move().from(fortune).toHotbar(selected);
        repairPickaxeSlot = selected;
    } else {
        InvUtils.swap(fortune, false);
        mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket(fortune));
        repairPickaxeSlot = fortune;
    }
}

/** INVENTORY_FULL：找安全放置位置（玩家周围 5x5x5 全实体 → 就地 3x3x3；否则 32 格范围） */
void inventoryFull() {
    BlockPos playerPos = mc.player.getBlockPos();

    // misaka x0027：背包满 → 找安全位置；找到后 2 格内就地清理 3x3x3，否则寻路过去
    BlockPos spot = findSafeSpot();
    if (spot == null) {
        error("找不到安全的位置放置方块");
        toggle();
        return;
    }
    safeSpot = spot;
    debug("找到安全位置: " + spot.toShortString());
    double dist = playerPos.getSquaredDistance(spot);
    state = dist < 4 ? MiningState.CLEARING_AREA : MiningState.PATHING_TO_SAFE_SPOT;
}

/** FINDING_SAFE_SPOT：重新找安全位置（misaka x0027 同款：找到后按距离分流） */
void findingSafeSpot() {
    if (safeSpot == null) {
        BlockPos spot = findSafeSpot();
        if (spot != null) {
            safeSpot = spot;
            info("找到安全位置: " + spot.toShortString());
        } else {
            info("找不到安全的位置放置方块，等待后重试");
            waitTicks(MiningState.FINDING_SAFE_SPOT, 40);
            return;
        }
    }
    double dist = mc.player.getBlockPos().getSquaredDistance(safeSpot);
    if (dist < 4) {
        state = MiningState.CLEARING_AREA;
    } else {
        state = MiningState.PATHING_TO_SAFE_SPOT;
    }
}

/** PATHING_TO_SAFE_SPOT：寻路前往安全位置（600 tick 超时重新找） */
void pathingToSafeSpot() {
    if (safeSpot == null) {
        state = MiningState.FINDING_SAFE_SPOT;
        return;
    }

    if (!PathManagers.get().isPathing()) {
        PathManagers.get().moveTo(safeSpot, false);
        debug("正在前往安全位置: " + safeSpot.toShortString());
        pathTimeoutTicks = 0;
    } else {
        pathTimeoutTicks++;
        if (pathTimeoutTicks > 600) {
            PathManagers.get().stop();
            info("寻路超时，重新寻找安全位置");
            safeSpot = null;
            state = MiningState.FINDING_SAFE_SPOT;
            return;
        }
    }

    if (mc.player.getBlockPos().getSquaredDistance(safeSpot) < 4) {
        PathManagers.get().stop();
        state = MiningState.CLEARING_AREA;
    }
}

/** CLEARING_AREA：挖出 3x3x3 空间（safeSpot 为中心） */
void clearingArea() {
    if (safeSpot == null) {
        state = MiningState.FINDING_SAFE_SPOT;
        return;
    }

    // 扫描 3x3x3 非空气方块
    if (clearBlocks.isEmpty()) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = safeSpot.add(dx, dy, dz);
                    if (!mc.world.getBlockState(p).isAir()) {
                        clearBlocks.add(p);
                    }
                }
            }
        }
        clearIndex = 0;
        debug("需要清理 " + clearBlocks.size() + " 个方块（3x3x3空间）");
    }

    if (clearIndex < clearBlocks.size()) {
        BlockPos target = clearBlocks.get(clearIndex);
        debug("正在挖掘: " + target.toShortString() + " (" + (clearIndex + 1) + "/" + clearBlocks.size() + ")");
        if (mineBlock(target)) {
            clearIndex++;
            debug("挖掘完成，进度: " + clearIndex + "/" + clearBlocks.size());
        }
        return;
    }

    // 清理完成 → 钻石模式放工作台，残骸模式直接放潜影盒
    clearBlocks.clear();
    clearIndex = 0;
    info("3x3x3空间清理完成，准备放置方块");
    if (miningMode.get() == MiningMode.DIAMOND) {
        if (findSlot(Items.CRAFTING_TABLE) != -1) {
            info("进入放置工作台状态");
            state = MiningState.PLACING_CRAFTING_TABLE;
        } else {
            error("背包中没有工作台！");
            toggle();
        }
    } else {
        info("进入放置潜影盒状态");
        state = MiningState.PLACING_SHULKER;
    }
}

/** PLACING_CRAFTING_TABLE：找位置放工作台 → CRAFTING */
void placingCraftingTable() {
    // 7.4p1：先处理上一 tick 的放置校验
    if (handlePlacement()) return;

    if (safeSpot == null) {
        state = MiningState.FINDING_SAFE_SPOT;
        return;
    }
    // V4.57：放置前强制回洞里固定站位，到位才放（防洞沿/乱位放工作台撞头）
    if (!ensureStandingInHole()) return;
    int slot = findSlot(Items.CRAFTING_TABLE);
    if (slot == -1) {
        error("背包中没有工作台！");
        toggle();
        return;
    }
    BlockPos target = findPlacePosition(safeSpot);
    if (target == null) {
        // V4.56：放置格被占用 → 挪开一格重试；窗口耗尽才报错关闭
        if (!retryPlaceMove()) return;
        error("找不到合适的放置位置！");
        toggle();
        return;
    }
    placeRetryTicks = 0;
    placeTarget = target;
    placeBlockAt(target, slot);
    craftAttempts = 0;
    craftActionTicks = 0;
    beginPlacement(target, st -> st.isOf(Blocks.CRAFTING_TABLE), MiningState.CRAFTING);
    debug("已到位，放置工作台到: " + target.toShortString());
}

/** CRAFTING：打开工作台 → 钻石合成 → 放潜影盒存钻石块（对齐 misaka：CRAFTING→PLACING_SHULKER） */
void crafting() {
    // 打开工作台（未打开时交互；V4.58：先关残留界面 + 20 秒超时报错断开）
    if (!(mc.currentScreen instanceof CraftingScreen)) {
        closeScreenIfOpen(CraftingScreen.class);
        openContainer(placedPos);
        if (++openContainerTicks >= OPEN_CONTAINER_TIMEOUT_TICKS) {
            info("打开工作台超时，自动断开连接");
            disconnect("§c打开工作台超时，自动断开连接");
            toggle();
            return;
        }
        return;
    }
    openContainerTicks = 0;

    if (craftDiamondBlock()) {
        mc.player.closeHandledScreen();
        // 记录工作台位置（后续存盒链会覆盖 placedPos），存完盒后回来挖掉
        pendingTablePos = placedPos;
        info("合成阶段结束，先放潜影盒存储");
        state = MiningState.PLACING_SHULKER;
    }
}

/** PLACING_SHULKER：找存储目标盒放盒 → STORING_ITEMS；无盒 → 末影箱流程 */
void placingShulker() {
    // 7.4p1：先处理上一 tick 的放置校验
    if (handlePlacement()) return;

    if (safeSpot == null) {
        state = MiningState.FINDING_SAFE_SPOT;
        return;
    }
    // V4.57：放置前强制回洞里固定站位，到位才放（防洞沿/乱位放盒撞头）
    if (!ensureStandingInHole()) return;
    Item targetItem = miningMode.get() == MiningMode.DIAMOND ? Items.DIAMOND_BLOCK : Items.ANCIENT_DEBRIS;

    // V4.53 对齐 misaka x0235：放盒前先查背包满盒 → 有满盒直接去末影箱换盒（不把满盒放地上再挖）
    if (hasFullShulkerInInventory()) {
        if (!storingToEnder) {
            storingToEnder = true;
            info("背包有已装满的潜影盒，先放入末影箱换空盒");
            state = MiningState.PLACING_ENDER_CHEST;
            return;
        }
    }

    int slot = findStorageBoxSlot(targetItem);
    if (slot == -1) {
        // 背包无空潜影盒 → 末影箱取盒流程
        if (!storingToEnder) {
            storingToEnder = true;
            info("背包没有空潜影盒，从末影箱获取");
            state = MiningState.PLACING_ENDER_CHEST;
            return;
        }
        // 末影箱流程已走完仍无盒 → 断开
        disconnectFlag = true;
        disconnectMsg = "§c没有可用的空潜影盒，自动断开连接";
        toggle();
        return;
    }
    BlockPos target = findPlacePosition(safeSpot);
    if (target == null) {
        // V4.56：放置格被占用 → 挪开一格重试；窗口耗尽才报错关闭
        if (!retryPlaceMove()) return;
        error("找不到合适的放置位置！");
        toggle();
        return;
    }
    placeRetryTicks = 0;
    placeTarget = target;
    placeBlockAt(target, slot);
    storedInCurrentBox = false;
    beginPlacement(target, st -> st.getBlock() instanceof ShulkerBoxBlock, MiningState.STORING_ITEMS);
    debug("已到位，放置潜影盒到: " + target.toShortString());
    storingToEnder = false;
}

/** STORING_ITEMS：打开潜影盒，把背包目标物品 QUICK_MOVE 进盒；盒满 → 挖盒 */
void storingItems() {
    if (placedPos == null) {
        state = MiningState.MINING;
        return;
    }

    // 打开潜影盒（V4.58：先关残留界面 + 20 秒超时报错断开）
    if (!(mc.currentScreen instanceof ShulkerBoxScreen)) {
        closeScreenIfOpen(ShulkerBoxScreen.class);
        openContainer(placedPos);
        if (++openContainerTicks >= OPEN_CONTAINER_TIMEOUT_TICKS) {
            info("打开潜影盒超时，自动断开连接");
            disconnect("§c打开潜影盒超时，自动断开连接");
            toggle();
            return;
        }
        return;
    }
    openContainerTicks = 0;

    ShulkerBoxScreenHandler h = (ShulkerBoxScreenHandler) mc.player.currentScreenHandler;
    Item target = miningMode.get() == MiningMode.DIAMOND ? Items.DIAMOND_BLOCK : Items.ANCIENT_DEBRIS;

    // 盒已满 → 关界面 → 挖盒
    if (isShulkerFull(h)) {
        mc.player.closeHandledScreen();
        info("潜影盒已满，挖掉潜影盒");
        if (storedInCurrentBox) {
            miningStatsData.addBox();
            miningStatsData.noteStorage(currentMiningValue());
        }
        storedInCurrentBox = false;
        minePos = placedPos;
        placedPos = null;
        state = MiningState.MINING_SHULKER;
        return;
    }

    // 找背包目标物品并移入盒内（一次一组）
    int invSlot = findInvSlot(target);
    if (invSlot == -1) {
        // 背包没有可存储的目标物品 → 存完，挖盒
        mc.player.closeHandledScreen();
        info("背包中没有可存储的" + target.getName().getString() + "，挖掉潜影盒");
        if (storedInCurrentBox) {
            miningStatsData.addBox();
            miningStatsData.noteStorage(currentMiningValue());
        }
        storedInCurrentBox = false;
        minePos = placedPos;
        placedPos = null;
        state = MiningState.MINING_SHULKER;
        return;
    }

    // 背包槽 → 潜影盒界面屏幕槽（ShulkerBox: 主背包 27-53，热键 54-62）
    int screenSlot = invSlot < 9 ? invSlot + 54 : invSlot + 18;
    mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
    storedInCurrentBox = true;
    waitTicks(MiningState.STORING_ITEMS, 5);
}
}
