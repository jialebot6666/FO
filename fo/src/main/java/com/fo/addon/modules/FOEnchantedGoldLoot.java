package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.ancient.core.AncientChestStore;
import com.fo.addon.ancient.core.ChestTimeBudgetLogic;
import com.fo.addon.ancient.core.EnchantedGoldCityLogic;
import com.fo.addon.ancient.core.EnchantedGoldStore;
import com.fo.addon.ancient.core.FatFilterLogic;
import com.fo.addon.ancient.core.FireworkPolicyLogic;
import com.fo.addon.ancient.core.FlightHysteresisLogic;
import com.fo.addon.ancient.core.LandingPitchLogic;
import com.fo.addon.ancient.core.LandingAttemptLogic;
import com.fo.addon.ancient.core.LandingSpotLogic;
import com.fo.addon.ancient.core.LootBackpackPolicy;
import com.fo.addon.ancient.core.PackGateLogic;
import com.fo.addon.ancient.core.TakeoffClearanceLogic;
import com.fo.addon.ancient.core.FatChestLogic;
import com.fo.addon.ancient.core.FluidColumnLogic;
import com.fo.addon.ancient.core.GearRepairLogic;
import com.fo.addon.ancient.core.GearSupplyLogic;
import com.fo.addon.ancient.core.RepairSessionLogic;
import com.fo.addon.ancient.core.ResupplyGateLogic;
import com.fo.addon.ancient.core.ShaftColumnLogic;
import com.fo.addon.ancient.core.ShaftFluidLogic;
import com.fo.addon.ancient.core.ShaftPrecheckLogic;
import com.fo.addon.ancient.core.SurfaceStopLogic;
import com.fo.addon.ancient.modules.FOAncientCitySearch;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.StashChestSpotLogic;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.AmethystClusterBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public abstract class FOEnchantedGoldLoot extends FOEnchantedGoldFlight {
    protected FOEnchantedGoldLoot(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** 井道：先一次性 5 列预检，通过后 1×1 一路下挖到箱子正上方一格。 */
void onDig() {
    if (currentChest == null || shaftColumn == null) {
        state = State.NEXT_TARGET;
        stateTicks = 0;
        return;
    }
    if (!isChunkLoaded(shaftColumn.getX(), shaftColumn.getZ())) {
        statusText = "等待区块加载";
        return;
    }
    // 第一步：5 列预检只做一次，见流体/不可破/尖啸体直接拉黑这个箱子
    if (!precheckDone) {
        precheckDone = true;
        precheckVerdict = ShaftPrecheckLogic.evaluate(
            scanColumn(shaftColumn.getX(), shaftColumn.getZ()),
            scanColumn(shaftColumn.getX(), shaftColumn.getZ() - 1),
            scanColumn(shaftColumn.getX(), shaftColumn.getZ() + 1),
            scanColumn(shaftColumn.getX() - 1, shaftColumn.getZ()),
            scanColumn(shaftColumn.getX() + 1, shaftColumn.getZ()));
        if (!precheckVerdict.pass()) {
            warning(precheckVerdict.reason());
            String reason = precheckVerdict.blocker() == ShaftPrecheckLogic.Blocker.FLUID
                ? EnchantedGoldStore.REASON_SHAFT_FLUID
                : EnchantedGoldStore.REASON_NO_SAFE_MOUTH;
            blacklistCurrentChest(reason);
            return;
        }
        statusText = "下挖竖井（箱子正上方）";
    }

    int chestY = currentChest.y();
    if (mc.player.getBlockY() <= chestY + 1 && mc.player.isOnGround()) {
        releaseForward();
        PathManagers.get().stop();
        state = State.LOOT;
        stateTicks = 0;
        lootApplesBefore = -1;
        lootCooldown = 0;
        statusText = "开箱";
        return;
    }
    if (stateTicks % 40 == 0 && isWardenNear()) {
        abortShaft("监守者靠近", false, EnchantedGoldStore.REASON_WARDEN);
        return;
    }
    if (mc.player.isTouchingWater() || mc.player.isInLava()) {
        abortShaft("井内已经进水/岩浆", true, EnchantedGoldStore.REASON_SHAFT_FLUID);
        return;
    }
    // 严格 1×1：偏出箱子 X/Z 就先自己走回井中心，走不回去就用寻路，再不行拉黑
    if (mc.player.getBlockX() != shaftColumn.getX() || mc.player.getBlockZ() != shaftColumn.getZ()) {
        statusText = "回到井中心";
        if (stateTicks < 20 * 8) {
            mc.player.setYaw(yawTo(shaftColumn.getX() + 0.5, shaftColumn.getZ() + 0.5));
            mc.options.forwardKey.setPressed(true);
        } else if (stateTicks == 20 * 8) {
            PathManagers.get().setAllowBreak(false);
            PathManagers.get().moveToPrecise(new BlockPos(
                shaftColumn.getX(), Math.max(mc.player.getBlockY(), shaftTopY - 1), shaftColumn.getZ()));
        } else if (stateTicks > 20 * 20) {
            PathManagers.get().setAllowBreak(true);
            blacklistCurrentChest(EnchantedGoldStore.REASON_UNREACHABLE);
        }
        return;
    }
    releaseForward();

    if (stateTicks % 20 == 1) ensurePickaxeInInventory();
    int pickSlot = findPickaxeSlot();
    if (pickSlot == -1) {
        pause("镐子不见了，停止下挖");
        return;
    }
    ItemStack pick = mc.player.getInventory().getStack(pickSlot);
    if (GearRepairLogic.belowSafety(pick.getMaxDamage(), pick.getDamage(),
        minSafeDurabilitySetting.get() + 24)) {
        needRepairAfterAscent = true;
        abortShaft("镐子耐久不足", false, null);
        return;
    }

    BlockPos digPos = mc.player.getBlockPos().down();
    BlockState st = mc.world.getBlockState(digPos);
    if (st.isAir()) {
        statusText = "下挖竖井 Y=" + digPos.getY();
        return;
    }
    if (st.getBlock() instanceof ChestBlock) {
        releaseForward();
        state = State.LOOT;
        stateTicks = 0;
        lootApplesBefore = -1;
        lootCooldown = 0;
        statusText = "到达箱子层";
        return;
    }
    if (isUnbreakable(digPos, st)) {
        abortShaft("遇到不可破坏方块", false, EnchantedGoldStore.REASON_NO_SAFE_MOUTH);
        return;
    }
    if (st.getBlock() == Blocks.SCULK_SHRIEKER) {
        abortShaft("遇到幽匿尖啸体", false, EnchantedGoldStore.REASON_NO_SAFE_MOUTH);
        return;
    }
    if (st.getBlock() instanceof FallingBlock) {
        abortShaft("遇到沙子/沙砾，可能塌方", false, EnchantedGoldStore.REASON_NO_SAFE_MOUTH);
        return;
    }

    ShaftFluidLogic.Risk risk = assessShaftRisk(digPos);
    if (ShaftFluidLogic.mustStop(risk)) {
        abortShaft(ShaftFluidLogic.reasonText(risk), true, EnchantedGoldStore.REASON_SHAFT_FLUID);
        return;
    }

    if (mineBlock(digPos, pickSlot)) {
        statusText = "下挖竖井 Y=" + digPos.getY();
    }
}

void onLoot() {
    if (stateTicks % 20 == 0 && isWardenNear()) {
        // 全自动：不在这儿等死，直接放弃这个箱子升井换目标
        blacklistCurrentChest(EnchantedGoldStore.REASON_WARDEN);
        return;
    }
    if (currentChest == null) {
        state = State.NEXT_TARGET;
        stateTicks = 0;
        return;
    }
    BlockPos chestPos = resolveChestPos();
    if (chestPos == null) {
        blacklistCurrentChest(EnchantedGoldStore.REASON_TARGET_MISSING);
        return;
    }
    if (!(mc.world.getBlockState(chestPos).getBlock() instanceof ChestBlock)) {
        blacklistCurrentChest(EnchantedGoldStore.REASON_TARGET_MISSING);
        return;
    }

    // 站在箱子正上方开箱（井就开在这里，不用绕到旁边）
    BlockPos stand = chestPos.up();
    if (!mc.player.getBlockPos().equals(stand)) {
        statusText = "站到箱子上方";
        double d2 = mc.player.squaredDistanceTo(
            stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        if (d2 > 1.0) {
            mc.player.setYaw(yawTo(stand.getX() + 0.5, stand.getZ() + 0.5));
            mc.options.forwardKey.setPressed(true);
            return;
        }
    }
    releaseForward();
    mc.player.setPitch(60.0f);

    if (isContainerOpen()) {
        ScreenHandler sh = mc.player.currentScreenHandler;
        int rows = containerRows(sh);
        if (rows <= 0) {
            mc.player.closeHandledScreen();
            return;
        }
        if (lootApplesBefore < 0) lootApplesBefore = countApples();
        if (lootCooldown > 0) {
            lootCooldown--;
            return;
        }
        LootBackpackPolicy.Outcome outcome = lootOneApple(sh, rows);
        if (outcome == LootBackpackPolicy.Outcome.TAKEN) {
            lootCooldown = 2;
            return;
        }
        if (state == State.PAUSE) return;
        if (outcome == LootBackpackPolicy.Outcome.NO_SPACE) {
            if (!LootBackpackPolicy.shouldAscendAndPack(returnWhenFullSetting.get())) {
                pause("背包已满，自动返航已关闭");
                return;
            }
            // 不标已开、不计开箱数：存完盒要飞回来把剩下的取完
            needPackAfterAscent = true;
            commitLootProgress();
            mc.player.closeHandledScreen();
            info("背包满了，先升井存一次盒，回来再取剩下的。");
            afterLoot();
            return;
        }
        int gained = countApples() - lootApplesBefore;
        lootApplesBefore = -1;
        mc.player.closeHandledScreen();
        openedTotal++;
        openedInCity++;
        int realGain = Math.max(0, gained);
        totalCollected += realGain;
        if (realGain == 0) {
            info("这个箱子没有附魔金苹果，标记为已开。");
        } else {
            info("取到 " + realGain + " 个附魔金苹果，累计 " + totalCollected + "。");
        }
        if (searchModule != null) {
            // 预测坐标与实际箱子可能差一格：两处都记入已开，避免下一轮又飞回来
            searchModule.markChestOpenedExternally(currentChest.x(), currentChest.y(), currentChest.z());
            searchModule.markChestOpenedExternally(chestPos.getX(), chestPos.getY(), chestPos.getZ());
        }
        afterLoot();
        return;
    }

    if (stateTicks % 10 == 1) {
        BlockClicker.clickBlockFacingPlayer(chestPos, true, Hand.MAIN_HAND);
    }
    if (stateTicks > 20 * 12) {
        blacklistCurrentChest(EnchantedGoldStore.REASON_TARGET_MISSING);
    }
}

/** 从容器里取一组附魔金；返回这一 tick 的结果。 */
LootBackpackPolicy.Outcome lootOneApple(ScreenHandler sh, int rows) {
    int last = rows * 9;
    for (int i = 0; i < last; i++) {
        ItemStack stack = sh.getSlot(i).getStack();
        if (stack.isEmpty() || stack.getItem() != Items.ENCHANTED_GOLDEN_APPLE) continue;
        LootBackpackPolicy.Outcome outcome = LootBackpackPolicy.decide(true, !isInventoryFull());
        if (outcome == LootBackpackPolicy.Outcome.NO_SPACE) return outcome;
        mc.interactionManager.clickSlot(sh.syncId, i, 0, SlotActionType.QUICK_MOVE, mc.player);
        return outcome;
    }
    return LootBackpackPolicy.Outcome.EMPTY;
}

void afterLoot() {
    // 取完就原地升井：不垫脚、不走横向通道；存盒/修复放到下一个目标落地后
    ascendPhase = AscendPhase.CENTER;
    ascendBurst = 0;
    ascendTicks = 0;
    releaseForward();
    state = State.ASCEND;
    stateTicks = 0;
    statusText = "原地升井";
}

/**
 * 原地升井：抬头 -90°，起跳展开鞘翅，靠烟花垂直冲出井口。
 *
 * <p>不做：垫脚方块、向上挖、走横向通道。竖井是 1×1 笔直的，人没离开过井中心，
 * 所以设计上不会失败；万一滑翔中断就重展开 + 补 2 发。
 */
void onAscend() {
    ascendTicks++;
    if (ascendTicks > 20 * 180) {
        pause("升井超时，已暂停");
        return;
    }
    if (shaftColumn == null) {
        state = State.NEXT_TARGET;
        stateTicks = 0;
        return;
    }

    // 出井：井口地表 +6 格才算真正出来，然后交给起飞段继续顶到拉升高度
    if (mc.player.getY() >= shaftTopY + 6) {
        releaseForward();
        state = State.DECIDE;
        stateTicks = 0;
        statusText = "判断下一步";
        return;
    }

    switch (ascendPhase) {
        case CENTER -> {
            double dx = mc.player.getX() - (shaftColumn.getX() + 0.5);
            double dz = mc.player.getZ() - (shaftColumn.getZ() + 0.5);
            if (Math.abs(dx) <= 0.15 && Math.abs(dz) <= 0.15) {
                releaseForward();
                ascendPhase = AscendPhase.LAUNCH;
                return;
            }
            mc.player.setYaw(yawTo(shaftColumn.getX() + 0.5, shaftColumn.getZ() + 0.5));
            mc.options.forwardKey.setPressed(true);
            if (ascendTicks > 20 * 10) {
                releaseForward();
                ascendPhase = AscendPhase.LAUNCH;
            }
        }
        case LAUNCH -> {
            releaseForward();
            mc.player.setPitch(-90.0f);
            if (mc.player.isOnGround()) {
                mc.player.jump();
                return;
            }
            if (!mc.player.isGliding()) {
                sendStartGliding();
                return;
            }
            useFirework();
            ascendPhase = AscendPhase.GLIDE;
        }
        case GLIDE -> {
            mc.player.setPitch(-90.0f);
            mc.options.forwardKey.setPressed(true);
            if (!mc.player.isGliding() && !mc.player.isOnGround()) {
                sendStartGliding();
                return;
            }
            if (ascendBurst > 0) {
                useFirework();
                ascendBurst--;
                return;
            }
            if (mc.player.getVelocity().y < ascendThrustSetting.get()) {
                // 掉速就一次补 2 发
                ascendBurst = 2;
            }
        }
    }
}

/** 这一次落地要做什么：存盒 / 补物资 / 修装备，全是纯判断。 */
ResupplyGateLogic.Need resupplyNeed() {
    return ResupplyGateLogic.decide(
        autoPackSetting.get(), countApples(), packThresholdSetting.get(),
        autoSupplyBottlesSetting.get(), countBottles(), minBottlesSetting.get(),
        countFireworks(), minFireworksSetting.get(),
        countTotems(), minTotemsSetting.get(), totemSupplyUnavailable,
        hasEnoughFood(),
        autoRepairSetting.get() && elytraNeedsRepair());
}

/** 出井后的分支口：要存盒/修鞘翅/补物资就落地，不然直接飞下一个。 */
void onDecide() {
    if (pauseAfterAscent) {
        pauseAfterAscent = false;
        pause("竖井/通道遇到流体，已安全升井；按设置未拉黑，任务暂停");
        return;
    }
    if (needPackAfterAscent) {
        needPackAfterAscent = false;
        forcePackOnce = true;
        enterLowFuelLanding();
        return;
    }
    if (resupplyNeed().shouldLand()) {
        enterLowFuelLanding();
        return;
    }
    state = State.NEXT_TARGET;
    stateTicks = 0;
    statusText = "前往下一个";
}

/** 落地补给：落到离本次下降井 8 格外的平地，落地后再决定存盒/修鞘翅/补物资。 */
void onSupplyLanding() {
    if (mc.player.isOnGround()) {
        releaseForward();
        PathManagers.get().stop();
        landingFailures = 0;
        if (pauseAfterAscent) {
            pauseAfterAscent = false;
            pause("竖井/通道遇到流体，已安全升井；按设置未拉黑，任务暂停");
            return;
        }
        if (fakeCityBlacklistPending) {
            fakeCityBlacklistPending = false;
            if (currentCity != null) {
                store.blacklistCity(scope(), currentCity.centerX(), currentCity.centerZ(),
                    EnchantedGoldStore.REASON_FAKE_CITY);
                saveStore();
                warning("同一座城连续 3 个目标失真，判定假城，整城拉黑。");
            }
            fakeCityFailures = 0;
            currentChest = null;
            state = State.NEXT_TARGET;
            stateTicks = 0;
            return;
        }
        ResupplyGateLogic.Need need = resupplyNeed();
        if (need.needsStorage() || forcePackOnce) {
            stationNeedPack = need.pack() || forcePackOnce;
            stationNeedSupply = need.supply();
            startStation();
            return;
        }
        if (need.repair()) {
            state = State.REPAIR;
            stateTicks = 0;
            statusText = "修复鞘翅";
            return;
        }
        state = State.NEXT_TARGET;
        stateTicks = 0;
        return;
    }

    if (mc.player.isInLava()) {
        pause("补给落点在岩浆里，已暂停；请先回到安全地面");
        return;
    }
    if (mc.player.isTouchingWater()) {
        // 还在空中就换下一个候选落点；已经掉水里了就走岸上，不硬起飞
        if (!mc.player.isOnGround() && landingCandidateIndex + 1 < landingCandidates.size()) {
            landingCandidateIndex++;
            supplySpot = landingCandidates.get(landingCandidateIndex);
            stateTicks = 0;
            statusText = "换补给落点";
            return;
        }
        if (stateTicks % 40 == 1) {
            BlockPos safe = findSafeLandingSpot();
            if (safe != null) {
                statusText = "离开水域";
                PathManagers.get().moveTo(safe, false);
            }
        }
        if (stateTicks > 20 * 60) pause("补给点落进水里，1 分钟没能上岸");
        return;
    }
    if (!mc.player.isGliding()) {
        if (stateTicks % 4 == 0) sendStartGliding();
        return;
    }
    // 缓降：远了对准 + 压俯角，近了抬头垂直落
    double dist = supplySpot == null ? 0
        : Math.sqrt(Math.pow(supplySpot.getX() + 0.5 - mc.player.getX(), 2)
            + Math.pow(supplySpot.getZ() + 0.5 - mc.player.getZ(), 2));
    double dy = supplySpot == null ? 0 : mc.player.getY() - supplySpot.getY();
    if (supplySpot != null && dist > 3.0) {
        mc.player.setYaw(stepAngle(mc.player.getYaw(),
            yawTo(supplySpot.getX() + 0.5, supplySpot.getZ() + 0.5), 8.0f));
        mc.player.setPitch(dy > 40 ? 30.0f : dy > 12 ? 12.0f : 4.0f);
        mc.options.forwardKey.setPressed(true);
    } else {
        mc.player.setPitch(0.0f);
        releaseForward();
        if (stateTicks % 2 == 0) mc.player.setYaw(mc.player.getYaw() + 180.0f);
    }
    if (stateTicks > 20 * 120) {
        pause("落地补给 2 分钟没落下来，已暂停");
    }
}

/** 空中转场：换城或换箱子，然后直接起飞，全程不主动落地。 */
void onNextTarget() {
    if (totalCollected >= targetApplesSetting.get()) {
        info("任务完成：共取到 " + totalCollected + " 个附魔金苹果。");
        state = State.DONE;
        statusText = "完成";
        return;
    }
    currentChest = null;
    if (openedInCity >= maxChestsPerCitySetting.get()) {
        if (advanceCity()) beginTakeoff();
        return;
    }
    if (pickChestInCity()) {
        beginTakeoff();
        return;
    }
    if (advanceCity()) beginTakeoff();
}
}
