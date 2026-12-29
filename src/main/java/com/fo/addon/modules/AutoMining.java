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
import meteordevelopment.meteorclient.events.render.Render2DEvent;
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


/**
 * AutoMining — FO 自动挖矿（V4.30）。
 *
 * <p>移植自 misaka AutoMiningModule 自动挖矿状态机（23 态），适配 Meteor Client 1.21.11：
 * 钻石模式（主世界挖钻石矿，背包满后安全位置放工作台合成钻石块存入潜影盒）与
 * 残骸模式（下界挖远古残骸直接存潜影盒，镐耐久低时挖石英合成石英块修镐）。
 * Baritone 全部走 FO pathing 纯反射桥接；自动扔垃圾联动开启（白名单模式 + 确保含石英）。
 *
 * <p>模块名带 "FO " 前缀防重名冲突，前端全中文。
 */
public class AutoMining extends AutoMiningStateB {

public AutoMining() {
    super(AddonTemplate.CATEGORY, "FO 自动挖矿", "自动挖矿：钻石/残骸模式全自动挖掘、合成、存储、精准回收末影箱、深暗之域逃离。");

    FoStopKey.install(this);
}

// ================= 生命周期 =================

@Override
public void onActivate() {
    if (mc.player == null || mc.world == null) {
        toggle();
        return;
    }

    // 世界维度检查
    boolean isNether = mc.world.getRegistryKey() == World.NETHER;
    if (miningMode.get() == MiningMode.DIAMOND && isNether) {
        error("钻石模式仅限主世界使用！");
        toggle();
        return;
    }
    if (miningMode.get() == MiningMode.ANCIENT_DEBRIS && !isNether) {
        error("残骸模式仅限下界使用！");
        toggle();
        return;
    }

    // V4.59 启动检查强制：时运镐 + 末影箱 + 工作台 + 精准采集镐（顺序判定，缺一不开）
    String missing = firstMissingStartupItem(
        findFortunePickaxeSlot() != -1,
        findSlot(Items.ENDER_CHEST) != -1,
        findSlot(Items.CRAFTING_TABLE) != -1,
        findSilkTouchPickaxeSlot() != -1);
    if (missing != null) {
        error("背包缺少必要物品！需要：" + missing);
        toggle();
        return;
    }

    // V4.59：提醒打开 FO Log增强版（自动下线保护，只提醒不强制）
    AutoLog logPlus = Modules.get().get(AutoLog.class);
    if (logPlus != null && !logPlus.isActive()) {
        info("建议打开 FO Log增强版 模块（血量/图腾过低自动下线保护）");
    }

    // Baritone 避让设置；工具交给彗星 AutoTool：
    // assumeExternalAutoTool=true 让 Baritone 不碰热键栏，mineScanDroppedItems=true 让它把地上的钻石当目标捡
    PathManagers.get().applyMiningAvoidance(avoidMobs.get(), avoidBlocks.get());
    PathManagers.get().setAssumeExternalAutoTool(true);
    PathManagers.get().setMineScanDroppedItems(true);
    AutoMiningCrafting.invalidateCache();

    // V4.55 方案C：单向联动确保 Meteor 原版 AutoTool 激活（时运优先挖矿 / 精准采集末影箱 / 铲斧自动切换），
    // 替代 FO 自锁时运镐；关 FO 时不动 AutoTool（系统级常驻模块，挖沙/种树同样受益）
    AutoTool autoTool = Modules.get().get(AutoTool.class);
    if (autoTool != null && !autoTool.isActive()) autoTool.toggle();

    // 自动扔垃圾联动
    if (autoTrash.get()) {
        AutoTrash trash = Modules.get().get(AutoTrash.class);
        if (trash != null) trash.enableForMineLink();
    }

    // FO 杀戮光环联动（成对：开→开）
    if (autoKillAura.get()) {
        FOKillAura ka = Modules.get().get(FOKillAura.class);
        if (ka != null && !ka.isActive()) ka.toggle();
    }

    // 初始化状态
    state = MiningState.MINING;
    tickCount = 0;
    miningStartedTick = 0;
    lastPickaxeCheck = 0;
    craftActionTicks = 0;
    craftAttempts = 0;
    escapeTarget = null;
    escapeStartTick = 0;
    escapeRetryCount = 0;
    repairStartTick = 0;
    placeVerifyTicks = 0;
    placeFailCount = 0;
    placeExpected = null;
    lastPlaceFailPos = null;
    lastOpenTick = -100;
    disconnectFlag = false;
    miningStatsData.reset(miningMode.get() == MiningMode.ANCIENT_DEBRIS, 0, currentMiningValue());
    lastStatsSampleTick = 0;
    lastStatsReportTick = 0;
    startMining();
    info("已启动（" + miningMode.get() + "）");
}

@Override
public void onDeactivate() {
    // 关闭前最后汇报一次本局统计
    reportStats();
    miningStatsData.stop();
    // 恢复 Baritone 设置 + 关闭联动 + 停止寻路/挖掘
    PathManagers.get().resetMiningAvoidance();
    if (autoTrash.get()) {
        AutoTrash trash = Modules.get().get(AutoTrash.class);
        if (trash != null) trash.disableForMineLink();
    }
    // FO 杀戮光环联动（成对：关→关）
    if (autoKillAura.get()) {
        FOKillAura ka = Modules.get().get(FOKillAura.class);
        if (ka != null && ka.isActive()) ka.toggle();
    }
    PathManagers.get().stop();
    state = MiningState.IDLE;
    previousState = MiningState.IDLE;
    safeSpot = null;
    placeTarget = null;
    placedPos = null;
    escapeTarget = null;
    standingTarget = null;
    openContainerTicks = 0;
    openTarget = null;
    lastOpenTick = -100;
    placeVerifyTicks = 0;
    placeFailCount = 0;
    placeExpected = null;
    lastPlaceFailPos = null;
    storedInCurrentBox = false;
    repairStartTick = 0;
    escapeStartTick = 0;
    escapeRetryCount = 0;
    appliedYRange = null;
    clearBlocks.clear();
    clearIndex = 0;
    repairPickaxeSlot = -1;
    pickupTargetType = null;
    storingToEnder = false;
    pendingMiningTable = false;
    pendingTablePos = null;
    pickupPathTicks = 0;
    pickupBaseCount = 0;
}

@EventHandler
void onTick(TickEvent.Post event) {
    if (mc.player == null || mc.world == null) return;
    tickCount++;

    // 统计采样（每 20 tick 一次）+ 定时聊天汇报
    if (miningStats.get() && miningStatsData.isRunning()) {
        if (tickCount - lastStatsSampleTick >= 20) {
            miningStatsData.sample(currentMiningValue());
            lastStatsSampleTick = tickCount;
        }
        int reportTicks = statsReportMinutes.get() * 1200;
        if (reportTicks > 0 && tickCount - lastStatsReportTick >= reportTicks) {
            reportStats();
            lastStatsReportTick = tickCount;
        }
    }

    // 深暗之域检测（V4.54 对齐 misaka 主 tick：每 tick 检测，仅钻石模式 + 避让开启 + 非逃离状态）
    if (miningMode.get() == MiningMode.DIAMOND && avoidDeepDark.get()
        && state != MiningState.ESCAPING_DEEP_DARK
        && isDeepDark(mc.player.getBlockPos())) {
        PathManagers.get().stop();
        info("检测到深暗之域，开始逃离");
        escapeTarget = null;
        escapeStartTick = tickCount;
        escapeRetryCount = 0;
        state = MiningState.ESCAPING_DEEP_DARK;
        return;
    }

    // 断开连接兜底
    if (disconnectFlag) {
        disconnect(disconnectMsg != null ? disconnectMsg : "自动挖矿异常，自动断开连接");
        disconnectFlag = false;
    }

    // 状态机分发
    switch (state) {
        case IDLE -> idle();
        case MINING -> mining();
        case REPAIRING_PICKAXE -> repairingPickaxe();
        case INVENTORY_FULL -> inventoryFull();
        case FINDING_SAFE_SPOT -> findingSafeSpot();
        case PATHING_TO_SAFE_SPOT -> pathingToSafeSpot();
        case CLEARING_AREA -> clearingArea();
        case PLACING_CRAFTING_TABLE -> placingCraftingTable();
        case CRAFTING -> crafting();
        case PLACING_SHULKER -> placingShulker();
        case STORING_ITEMS -> storingItems();
        case STORING_IN_ENDER_CHEST -> storingInEnderChest();
        case MINING_SHULKER -> miningShulker();
        case MINING_CRAFTING_TABLE -> miningCraftingTable();
        case MINING_ENDER_CHEST -> miningEnderChest();
        case PLACING_ENDER_CHEST -> placingEnderChest();
        case PICKING_UP_ITEM -> pickingUpItem();
        case WAITING -> waiting();
        case PLACE_ROTATE_WAIT, PLACE_SNAPBACK_WAIT, OPEN_ROTATE_WAIT, OPEN_SNAPBACK_WAIT -> rotateWaitFallthrough();
        case ESCAPING_DEEP_DARK -> escapingDeepDark();
    }
}

// ================= 统计 / HUD =================

/** 时运镐耐久文字；没有时运镐时显示 -- */
private String currentPickaxeText() {
    if (mc.player == null) return "时运镐 --";
    int slot = findFortunePickaxeSlot();
    if (slot == -1) return "时运镐 --";
    ItemStack s = mc.player.getInventory().getStack(slot);
    int remain = Math.max(0, s.getMaxDamage() - s.getDamage());
    return "时运镐 " + remain + "/" + s.getMaxDamage();
}

/** 聊天汇报本局统计 */
private void reportStats() {
    if (!miningStats.get() || !miningStatsData.isRunning() || mc.player == null) return;
    info(miningStatsData.chatLine(tickCount, currentPickaxeText()));
}

@EventHandler
private void onRender2D(Render2DEvent event) {
    if (!statsHud.get() || !miningStatsData.isRunning()) return;
    List<String> lines = miningStatsData.hudLines(tickCount, currentPickaxeText());
    int lineHeight = mc.textRenderer.fontHeight + 2;
    int width = 0;
    for (String line : lines) width = Math.max(width, mc.textRenderer.getWidth(line));
    int height = lines.size() * lineHeight;

    int x;
    int y;
    switch (statsHudPosition.get()) {
        case TOP_LEFT -> { x = 6; y = 6; }
        case TOP_RIGHT -> { x = event.screenWidth - width - 6; y = 6; }
        case BOTTOM_LEFT -> { x = 6; y = event.screenHeight - height - 6; }
        default -> { x = event.screenWidth - width - 6; y = event.screenHeight - height - 6; }
    }

    event.drawContext.fill(x - 3, y - 3, x + width + 3, y + height + 3, 0x80000000);
    for (int i = 0; i < lines.size(); i++) {
        event.drawContext.drawText(mc.textRenderer, lines.get(i), x, y + i * lineHeight, 0xFFFFFFFF, true);
    }
}
}
