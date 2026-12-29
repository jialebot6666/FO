package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.CraftingSlotMath;
import com.fo.addon.utils.AutoMiningCrafting;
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
import net.minecraft.recipe.RecipeDisplayEntry;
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

public abstract class AutoMiningCraft extends AutoMiningPlace {
    protected AutoMiningCraft(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/**
 * 手动挖一个方块（移植 misaka x0044）：距离 > 5 格先寻路；
 * 在范围内自动换最佳工具并发包挖掘，方块变空气即完成。
 */
boolean mineBlock(BlockPos pos) {
    return mineBlockWithTool(pos, findBestToolSlot(pos));
}

/** 挖末影箱专用：优先精准采集镐（回收末影箱本体），没有则回退普通挖（消耗式） */
boolean mineBlockWithSilkTouch(BlockPos pos) {
    boolean hasSilk = findSilkTouchPickaxeSlot() != -1;
    ToolStrategy s = pickaxeStrategy(false, true, hasSilk);
    int toolSlot = (s == ToolStrategy.SILK_TOUCH) ? findSilkTouchPickaxeSlot() : findBestToolSlot(pos);
    return mineBlockWithTool(pos, toolSlot);
}

/** 挖掘共用流程：工具切换（-1 表示保持当前槽）→ 朝向 → 发包挖掘 */
boolean mineBlockWithTool(BlockPos pos, int toolSlot) {
    if (mc.world.getBlockState(pos).isAir()) return true;
    if (mc.world.getBlockState(pos).getHardness(mc.world, pos) < 0) {
        debug("方块不可挖掘: " + pos.toShortString());
        return true;
    }

    // 距离 > 5 格 → 寻路（每 tick 只发起一次）
    if (mc.player.getBlockPos().getSquaredDistance(pos) > 25.0) {
        if (minePos == null || !minePos.equals(pos)) {
            minePos = pos;
            PathManagers.get().moveTo(pos, false);
            debug("距离方块太远，开始寻路: " + pos.toShortString());
        }
        return false;
    }

    // 切换工具
    if (toolSlot != -1 && toolSlot != mc.player.getInventory().getSelectedSlot()) {
        if (toolSlot > 8) {
            InvUtils.move().from(toolSlot).toHotbar(mc.player.getInventory().getSelectedSlot());
        } else {
            InvUtils.swap(toolSlot, false);
            mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket(toolSlot));
        }
    }

    // 朝向 + 发包挖掘
    int faceIdx = FacingLogic.bestFaceIndex(
        mc.player.getEyePos().x, mc.player.getEyePos().y, mc.player.getEyePos().z,
        pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    Direction face = Direction.values()[faceIdx];
    mc.player.swingHand(Hand.MAIN_HAND);
    mc.interactionManager.updateBlockBreakingProgress(pos, face);

    return mc.world.getBlockState(pos).isAir();
}

/** 开始一次放置校验：等 10 tick 后确认世界里的方块是不是预期方块 */
void beginPlacement(BlockPos target, java.util.function.Predicate<BlockState> expected, MiningState nextState) {
    placedPos = target;
    placeExpected = expected;
    placeNextState = nextState;
    placeVerifyTicks = 10;
}

/**
 * 放置校验。
 * @return true 表示本 tick 已处理（等待中或已成功/已关闭），调用方直接 return；
 *         false 表示校验失败但还可以换位置重试，调用方继续往下找新位置。
 */
boolean handlePlacement() {
    if (placeVerifyTicks <= 0) return false;
    if (--placeVerifyTicks > 0) return true;

    BlockState actual = placedPos == null ? null : mc.world.getBlockState(placedPos);
    if (actual != null && placeExpected != null && placeExpected.test(actual)) {
        placeVerifyTicks = 0;
        placeFailCount = 0;
        lastPlaceFailPos = null;
        MiningState next = placeNextState;
        placeExpected = null;
        placeNextState = null;
        waitTicks(next, 10);
        return true;
    }

    // 没放上：记下这个格，换位置重试；连续 3 次失败直接关模块
    BlockPos failed = placedPos;
    placeVerifyTicks = 0;
    placeExpected = null;
    placeNextState = null;
    placedPos = null;
    lastPlaceFailPos = failed;
    placeFailCount++;
    if (placeFailCount >= 3) {
        error("放置方块连续失败3次，关闭模块");
        toggle();
        return true;
    }
    info("方块没有放下，换位置重试");
    return false;
}

/** 放置方块到 target（地面放置：点下方方块 UP 面）；放置旋转开关控制是否转头 */
void placeBlockAt(BlockPos target, int invSlot) {
    // 交换到快捷栏
    if (invSlot > 8) {
        InvUtils.move().from(invSlot).toHotbar(mc.player.getInventory().getSelectedSlot());
    } else {
        InvUtils.swap(invSlot, false);
        mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket(invSlot));
    }

    BlockPos below = target.down();
    if (placeRotate.get()) {
        InteractionUtils.interactBlockSafely(below, Direction.UP);
    } else {
        if (mc.player == null || mc.world == null) return;
        net.minecraft.util.hit.BlockHitResult hit = new net.minecraft.util.hit.BlockHitResult(
            new net.minecraft.util.math.Vec3d(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5),
            Direction.UP, below, false);
        mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hit);
    }
}

/** 打开容器（潜影盒/工作台/末影箱）：六面检测选面，转头交互 */
/** V4.58：界面守卫——当前界面非目标容器且非空 → 强制关闭（客户端同步清 currentScreen），
 *  防容器残留导致 openContainer 静默 return 卡死（如工作台界面没关干净就进存储链） */
void closeScreenIfOpen(Class<?> target) {
    if (mc.currentScreen != null && !target.isInstance(mc.currentScreen)) {
        mc.player.closeHandledScreen();
    }
}

/** V4.58：打开容器超时判定（20 秒 = 400 tick），超时报错断开连接，绝不无限卡 */
public static final int OPEN_CONTAINER_TIMEOUT_TICKS = 20 * 20;

public static boolean isOpenContainerTimeout(int waitedTicks) {
    return waitedTicks >= OPEN_CONTAINER_TIMEOUT_TICKS;
}

void openContainer(BlockPos pos) {
    if (pos == null || mc.currentScreen != null) return;
    if (mc.player.getBlockPos().getSquaredDistance(pos) > 9.0) {
        PathManagers.get().moveTo(pos, false);
        return;
    }
    // 7.4p1：两次右键至少隔 4 tick，避免高延迟下每 tick 发包把界面开了又关
    if (tickCount - lastOpenTick < 4) return;
    lastOpenTick = tickCount;
    int faceIdx = FacingLogic.bestFaceIndex(
        mc.player.getEyePos().x, mc.player.getEyePos().y, mc.player.getEyePos().z,
        pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    Direction face = Direction.values()[faceIdx];
    InteractionUtils.interactBlockSafely(pos, face);
}

// ================= 钻石合成（CraftingScreenHandler） =================

/**
 * 钻石合成（7.4p1 走配方书，7.4p2 未解锁提示）：
 * 输出槽有钻石块 → 取出（5 tick 等待）→ 继续下一轮；
 * 钻石 ≥ 9 → 请求服务端按配方书铺料 → 等结果；不到 9 个则结束本轮。
 */
boolean craftDiamondBlock() {
    if (craftActionTicks > 0) {
        craftActionTicks--;
        return false;
    }
    if (!(mc.currentScreen instanceof CraftingScreen)) return false;

    CraftingScreenHandler h = (CraftingScreenHandler) mc.player.currentScreenHandler;
    ItemStack out = h.getSlot(0).getStack();

    // 输出槽有钻石块 → 取出到背包，等 5 tick 后继续下一轮
    if (!out.isEmpty() && out.getItem() == Items.DIAMOND_BLOCK) {
        if (!canAcceptCrafted()) {
            int dropDiamondSlot = findLargestDiamondSlot(h);
            if (dropDiamondSlot != -1) {
                int dropped = h.getSlot(dropDiamondSlot).getStack().getCount();
                mc.interactionManager.clickSlot(h.syncId, dropDiamondSlot, 0, SlotActionType.PICKUP, mc.player);
                mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.PICKUP, mc.player);
                miningStatsData.noteDrop(dropped);
                craftActionTicks = 5;
                info("背包已满，丢弃一组钻石腾出空间");
                return false;
            }
            info("背包已满且没有钻石可丢，先存储现有物品");
            tookOutBlock = false;
            return true;
        }
        mc.interactionManager.clickSlot(h.syncId, 0, 0, SlotActionType.QUICK_MOVE, mc.player);
        tookOutBlock = true;
        craftAttempts = 0;
        craftActionTicks = 5;
        debug("取出钻石块");
        return false;
    }

    // 上一块取出后的等待结束，继续看还能不能合下一块
    if (tookOutBlock && out.isEmpty()) {
        miningStatsData.addBlock();
        tookOutBlock = false;
        return false;
    }

    // 钻石不足 9 个 → 本轮合成结束，关台去存储
    if (diamondCount(h) < 9) {
        debug("钻石不足9个，无法继续合成，先存储现有钻石块");
        tookOutBlock = false;
        return true;
    }

    // 走配方书：服务端按配方把材料铺进合成格
    RecipeDisplayEntry recipe = AutoMiningCrafting.findRecipe(Items.DIAMOND_BLOCK);
    if (recipe == null) {
        // 7.4p2：配方书里没有钻石块 → 提示用户手动合一次解锁，并关闭模块
        tookOutBlock = false;
        toggle();
        info("您当前未解锁钻石块配方书，请手动合成一次钻石块以便解锁配方书才能自动合成。");
        return false;
    }
    if (++craftAttempts > 5) {
        info("合成连续5次没有结果，先存储现有物品");
        craftAttempts = 0;
        tookOutBlock = false;
        return true;
    }
    AutoMiningCrafting.placeRecipe(h, recipe, true);
    craftActionTicks = Math.max(5, craftWaitDelay.get());
    debug("配方书铺料，等待合成结果...");
    return false;
}

/** 背包能否接住一块钻石块：有空位，或已有未满的钻石块堆 */
boolean canAcceptCrafted() {
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (s.isEmpty()) return true;
        if (s.getItem() == Items.DIAMOND_BLOCK && s.getCount() < s.getMaxCount()) return true;
    }
    return false;
}

boolean tookOutBlock = false;

/** 统计钻石数量（背包 + 合成格） */
int diamondCount(CraftingScreenHandler h) {
    int count = 0;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (s.getItem() == Items.DIAMOND) count += s.getCount();
    }
    for (int i = 1; i <= 9; i++) {
        ItemStack s = h.getSlot(i).getStack();
        if (s.getItem() == Items.DIAMOND) count += s.getCount();
    }
    return count;
}

/** 找钻石数量最多的槽位（优先背包，其次合成格 1-9）→ 返回合成台界面屏幕槽 */
int findLargestDiamondSlot(CraftingScreenHandler h) {
    int best = -1;
    int bestCount = 0;
    boolean inGrid = false;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (s.getItem() == Items.DIAMOND && s.getCount() > bestCount) {
            bestCount = s.getCount();
            best = i;
            inGrid = false;
        }
    }
    for (int i = 1; i <= 9; i++) {
        ItemStack s = h.getSlot(i).getStack();
        if (s.getItem() == Items.DIAMOND && s.getCount() > bestCount) {
            bestCount = s.getCount();
            best = i;
            inGrid = true;
        }
    }
    if (best == -1) return -1;
    return inGrid ? best : CraftingSlotMath.inventoryIndexToCraftingScreenSlot(best);
}

/** 清空合成格中的非钻石物品（QUICK_MOVE 移回背包） */
void clearCraftingGrid(CraftingScreenHandler h) {
    for (int i = 1; i <= 9; i++) {
        ItemStack s = h.getSlot(i).getStack();
        if (!s.isEmpty() && s.getItem() != Items.DIAMOND) {
            mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.QUICK_MOVE, mc.player);
        }
    }
}

/** 光标剩余物品放回背包第一个空槽（原槽已空，必能找到） */
void returnCursorStack(ScreenHandler h) {
    if (h.getCursorStack().isEmpty()) return;
    for (int i = 0; i < 36; i++) {
        if (mc.player.getInventory().getStack(i).isEmpty()) {
            int screenSlot = i < 9 ? i + 37 : i + 1; // CraftingScreenHandler 布局
            mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
            return;
        }
    }
    // 无空槽（理论不发生）：丢弃
    mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.PICKUP, mc.player);
}

// ================= 石英合成（PlayerScreenHandler 静默 2x2） =================

/**
 * 石英合成（移植 misaka x0247）：随身 2x2 合成格 4 石英 → 1 石英块；
 * 输出槽的石英块主动丢弃（白名单不含石英块，防占背包）。
 */
void craftQuartzBlock() {
    PlayerScreenHandler h = mc.player.playerScreenHandler;

    // 输出槽有石英块 → 丢弃
    ItemStack out = h.getSlot(0).getStack();
    if (!out.isEmpty() && out.getItem() == Items.QUARTZ_BLOCK) {
        mc.interactionManager.clickSlot(h.syncId, 0, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.PICKUP, mc.player);
        returnCursorStackPlayer(h);
        info("丢弃石英块");
        return;
    }

    // 石英总量 < 4 → 等挖更多
    if (countQuartz(h) < 4) return;

    // 合成格（1-4）石英数 0< n <4 → 清空合成格
    int gridQuartz = 0;
    for (int i = 1; i <= 4; i++) {
        ItemStack s = h.getSlot(i).getStack();
        if (s.getItem() == Items.QUARTZ) gridQuartz += s.getCount();
    }
    if (gridQuartz > 0 && gridQuartz < 4) {
        debug("合成栏石英不足4个，清空合成栏");
        for (int i = 1; i <= 4; i++) {
            if (!h.getSlot(i).getStack().isEmpty()) {
                mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.QUICK_MOVE, mc.player);
                return;
            }
        }
        return;
    }
    if (gridQuartz >= 4) return; // 等合成结果

    // 找背包（主背包 9-35 屏幕槽，热键 36-44 屏幕槽）中的石英
    int quartzSlot = findQuartzScreenSlot(h);
    if (quartzSlot == -1) return;

    // 拖拽 4 石英入合成格 1-4
    mc.interactionManager.clickSlot(h.syncId, quartzSlot, 0, SlotActionType.PICKUP, mc.player);
    mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.QUICK_CRAFT, mc.player);
    for (int i = 1; i <= 4; i++) {
        mc.interactionManager.clickSlot(h.syncId, i, 1, SlotActionType.QUICK_CRAFT, mc.player);
    }
    mc.interactionManager.clickSlot(h.syncId, -999, 2, SlotActionType.QUICK_CRAFT, mc.player);
    if (!h.getCursorStack().isEmpty()) {
        mc.interactionManager.clickSlot(h.syncId, quartzSlot, 0, SlotActionType.PICKUP, mc.player);
    }
    returnCursorStackPlayer(h);
    debug("放入石英到合成栏");
}

/** 统计石英数量（背包 + 合成格） */
int countQuartz(PlayerScreenHandler h) {
    int count = 0;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (s.getItem() == Items.QUARTZ) count += s.getCount();
    }
    for (int i = 1; i <= 4; i++) {
        ItemStack s = h.getSlot(i).getStack();
        if (s.getItem() == Items.QUARTZ) count += s.getCount();
    }
    return count;
}

/** PlayerScreenHandler 布局找石英屏幕槽：主背包 9-35、热键 36-44 */
int findQuartzScreenSlot(PlayerScreenHandler h) {
    for (int i = 9; i <= 35; i++) {
        if (h.getSlot(i).getStack().getItem() == Items.QUARTZ) return i;
    }
    for (int i = 36; i <= 44; i++) {
        if (h.getSlot(i).getStack().getItem() == Items.QUARTZ) return i;
    }
    return -1;
}

/** 光标剩余放回（PlayerScreenHandler 布局：主背包屏幕 9-35，热键 36-44） */
void returnCursorStackPlayer(PlayerScreenHandler h) {
    if (h.getCursorStack().isEmpty()) return;
    for (int i = 9; i <= 35; i++) {
        if (h.getSlot(i).getStack().isEmpty()) {
            mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.PICKUP, mc.player);
            return;
        }
    }
    for (int i = 36; i <= 44; i++) {
        if (h.getSlot(i).getStack().isEmpty()) {
            mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.PICKUP, mc.player);
            return;
        }
    }
    mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.PICKUP, mc.player);
}
}
