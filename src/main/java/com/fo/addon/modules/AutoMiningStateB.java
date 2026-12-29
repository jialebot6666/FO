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

public abstract class AutoMiningStateB extends AutoMiningStateA {
    protected AutoMiningStateB(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** STORING_IN_ENDER_CHEST：末影箱界面——存满盒入箱 / 取空盒 / 无可换则断开 */
void storingInEnderChest() {
    if (placedPos == null) {
        storingToEnder = false;
        state = MiningState.MINING;
        return;
    }

    // 打开末影箱（V4.58：先关残留界面 + 20 秒超时报错断开）
    if (!(mc.currentScreen instanceof net.minecraft.client.gui.screen.ingame.GenericContainerScreen)) {
        closeScreenIfOpen(net.minecraft.client.gui.screen.ingame.GenericContainerScreen.class);
        openContainer(placedPos);
        if (++openContainerTicks >= OPEN_CONTAINER_TIMEOUT_TICKS) {
            info("打开末影箱超时，自动断开连接");
            disconnect("§c打开末影箱超时，自动断开连接");
            toggle();
            return;
        }
        return;
    }
    openContainerTicks = 0;

    GenericContainerScreenHandler h = (GenericContainerScreenHandler) mc.player.currentScreenHandler;
    Item target = miningMode.get() == MiningMode.DIAMOND ? Items.DIAMOND_BLOCK : Items.ANCIENT_DEBRIS;

    // A. 背包有"装满目标物品的潜影盒" → 放入末影箱空槽
    int fullBoxSlot = findFullTargetBoxSlot(target);
    if (fullBoxSlot != -1) {
        int emptyEcSlot = findEmptyContainerSlot(h, 0, 26);
        if (emptyEcSlot != -1) {
            // 背包槽 → 末影箱界面屏幕槽（主背包 27-53，热键 54-62）
            int screenSlot = fullBoxSlot < 9 ? fullBoxSlot + 54 : fullBoxSlot + 18;
            mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
            mc.interactionManager.clickSlot(h.syncId, emptyEcSlot, 0, SlotActionType.PICKUP, mc.player);
            debug("已将装满" + target.getName().getString() + "的潜影盒放入末影箱槽位 " + emptyEcSlot);
            waitTicks(MiningState.STORING_IN_ENDER_CHEST, 4);
            return;
        }
        // 末影箱满：找末影箱中的空潜影盒交换
        int emptyBoxInEc = findEmptyShulkerInContainer(h);
        if (emptyBoxInEc != -1) {
            int screenSlot = fullBoxSlot < 9 ? fullBoxSlot + 54 : fullBoxSlot + 18;
            mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
            mc.interactionManager.clickSlot(h.syncId, emptyBoxInEc, 0, SlotActionType.PICKUP, mc.player);
            debug("末影箱已满，与槽位 " + emptyBoxInEc + " 的空潜影盒交换");
            waitTicks(MiningState.STORING_IN_ENDER_CHEST, 4);
            return;
        }
        // 末影箱满且无可交换 → 断开
        disconnectFlag = true;
        disconnectMsg = "§c末影箱已满且没有可交换的潜影盒，自动断开连接";
        toggle();
        return;
    }

    // B. 取出末影箱中"可继续使用"的潜影盒（空盒 / 含目标物的未满盒）
    //    V4.53 对齐 misaka x0230：背包有空槽 → QUICK_MOVE；背包满 → 用背包目标物交换（x0005 语义）
    int boxSlot = findTakableShulkerInContainer(h, target);
    if (boxSlot != -1) {
        if (hasEmptyInventorySlot()) {
            mc.interactionManager.clickSlot(h.syncId, boxSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
            debug("已从末影箱取出潜影盒，继续放置");
        } else if (!takeShulkerWithTrade(h, boxSlot, target)) {
            disconnectFlag = true;
            disconnectMsg = "§c背包已满且没有可交换的" + target.getName().getString() + "，自动断开连接";
            toggle();
            return;
        }
        // V4.40：取盒完成 → 关界面 → 挖掉末影箱回收（对齐 misaka 顺序：取盒后接 MINING_ENDER_CHEST）。
        // 下一轮 PLACING_SHULKER 放盒时用刚取到的盒（中间隔了挖/拾取末影箱，服务端回包已同步）。
        mc.player.closeHandledScreen();
        storingToEnder = false;
        state = MiningState.MINING_ENDER_CHEST;
        return;
    }

    // C. 末影箱里也没有可用的潜影盒 → 断开
    disconnectFlag = true;
    disconnectMsg = "§c末影箱中没有可用的潜影盒，自动断开连接";
    toggle();
}

/** MINING_SHULKER：挖掉放置的潜影盒 → 拾取 */
void miningShulker() {
    if (minePos == null) {
        state = MiningState.MINING;
        return;
    }
    if (mineBlock(minePos)) {
        info("潜影盒已挖掉，准备拾取");
        minePos = null;
        // 钻石模式：存完盒后还需挖掉工作台（对齐 misaka：MINING_SHULKER→MINING_CRAFTING_TABLE）
        if (miningMode.get() == MiningMode.DIAMOND && pendingTablePos != null) {
            pendingMiningTable = true;
        }
        startPickup(PickupTarget.SHULKER_BOX);
        state = MiningState.PICKING_UP_ITEM;
    }
}

/** MINING_CRAFTING_TABLE：挖掉工作台 → 拾取 */
void miningCraftingTable() {
    if (placedPos == null) {
        state = MiningState.MINING;
        return;
    }
    if (mineBlock(placedPos)) {
        info("工作台已挖掉，准备拾取");
        placedPos = null;
        startPickup(PickupTarget.CRAFTING_TABLE);
        state = MiningState.PICKING_UP_ITEM;
    }
}

/** MINING_ENDER_CHEST：挖掉末影箱 → 拾取 */
void miningEnderChest() {
    if (placedPos == null) {
        storingToEnder = false;
        state = MiningState.MINING;
        return;
    }
    if (mineBlockWithSilkTouch(placedPos)) {
        info("末影箱已挖掉，准备拾取");
        placedPos = null;
        // V4.47 bug1：对齐 misaka x0180 语义——末影箱链挖完同样挂"待挖工作台"标志，
        // 拾取完成/超时后都先挖工作台，不再遗忘（原逻辑只有挖潜影盒时挂标志）
        if (miningMode.get() == MiningMode.DIAMOND && pendingTablePos != null) {
            pendingMiningTable = true;
        }
        startPickup(PickupTarget.ENDER_CHEST);
        state = MiningState.PICKING_UP_ITEM;
    }
}

/** PLACING_ENDER_CHEST：找位置放末影箱 → STORING_IN_ENDER_CHEST */
void placingEnderChest() {
    // 7.4p1：先处理上一 tick 的放置校验
    if (handlePlacement()) return;

    if (safeSpot == null) {
        storingToEnder = false;
        state = MiningState.FINDING_SAFE_SPOT;
        return;
    }
    // V4.57：放置前强制回洞里固定站位，到位才放（防"拾取后原地放末影箱撞头回弹"）
    if (!ensureStandingInHole()) return;
    int slot = findSlot(Items.ENDER_CHEST);
    if (slot == -1) {
        error("背包中没有末影箱！");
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
    beginPlacement(target, st -> st.isOf(Blocks.ENDER_CHEST), MiningState.STORING_IN_ENDER_CHEST);
    debug("已到位，放置末影箱到: " + target.toShortString());
}

/** 进入拾取：记录目标类型、设 200 tick 超时倒计时、记录背包目标物品基数（计数+1即拾取完成，对齐 misaka x0016） */
void startPickup(PickupTarget target) {
    pickupTargetType = target;
    pickupTimeoutTicks = PickupTimeoutLogic.MAX_TIMEOUT_TICKS;
    pickupPathTicks = 0;
    pickupBaseCount = countTargetInInventory(target);
}
}
