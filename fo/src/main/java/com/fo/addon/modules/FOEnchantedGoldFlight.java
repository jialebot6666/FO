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

public abstract class FOEnchantedGoldFlight extends FOEnchantedGoldStationB {
    protected FOEnchantedGoldFlight(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** 起飞：这一程的飞行变量全部重置，不继承上一程。 */
void beginTakeoff() {
    if (currentChest == null) {
        state = State.DONE;
        return;
    }
    PathManagers.get().setAllowBreak(true);
    flightTargetX = currentChest.x() + 0.5;
    flightTargetZ = currentChest.z() + 0.5;
    landingTargetY = surfaceY(currentChest.x(), currentChest.z());
    climbing = mc.player.getY() <= minHeightSetting.get();
    firstFireworkDone = false;
    lastFireworkTick = 0;
    fireworkBoostCooldown = 0;
    fireworkCooldown = 0;
    glideFailTicks = 0;
    glideRecoverTicks = 0;
    glideRecovering = false;
    landingRecover = false;
    recoverStageTick = 0;
    recoverCount = 0;
    landingFailures = 0;
    legTicks = 0;
    hoverTicks = 0;
    dropTicks = 0;
    chestTicks = 0;
    needPackAfterAscent = false;
    forcePackOnce = false;
    smoothedPitch = mc.player.getPitch();
    state = State.TAKEOFF;
    stateTicks = 0;
    statusText = "起飞";
    info("目标箱已选定，水平距离 "
        + (int) Math.sqrt(horizontalDistanceSq(flightTargetX, flightTargetZ)) + " 格。");
}

/** 起飞段：-85° 垂直上冲，不转视角，到拉升高度转巡航。 */
void onTakeoff() {
    if (legTicks > 20 * 60) {
        pause("起飞 60 秒仍未到拉升高度，已暂停");
        return;
    }
    if (stateTicks % 20 == 0 && countFireworks() < 4) {
        warning("烟花剩余 " + countFireworks() + " 发，先落地补给。");
        enterLowFuelLanding();
        return;
    }
    if (!mc.player.isGliding()) {
        mc.player.setPitch(-85.0f);
        mc.options.forwardKey.setPressed(true);
        if (mc.player.isOnGround()) {
            if (!canTakeOffHere()) {
                BlockPos spot = findTakeoffSpot();
                if (spot != null && stateTicks % 20 == 1 && !PathManagers.get().isPathing()) {
                    statusText = "走到开阔点";
                    PathManagers.get().moveTo(spot, false);
                }
                if (stateTicks > 20 * 10) {
                    pause("起飞点头顶被挡，找不到开阔位置");
                }
                return;
            }
            PathManagers.get().stop();
            mc.player.jump();
        } else if (stateTicks % 4 == 0) {
            sendStartGliding();
        }
        return;
    }
    // 已展翅：首发立即打，之后按烟花间隔顶到拉升高度
    if (!firstFireworkDone) {
        useFirework();
        firstFireworkDone = true;
        lastFireworkTick = stateTicks;
    } else if (stateTicks - lastFireworkTick >= fireworkTicks()) {
        useFirework();
        lastFireworkTick = stateTicks;
    }
    mc.player.setPitch(-85.0f);
    mc.options.forwardKey.setPressed(true);
    if (mc.player.getY() >= riseHeightSetting.get()) {
        state = State.CRUISE;
        stateTicks = 0;
        statusText = "巡航";
    }
}

/** P40 巡航：低处抬头、高处低头、中间俯冲；离目标 12 格转盘旋。 */
void onCruise() {
    if (legTicks > 20 * 60 * 5) {
        warning("本程飞了 5 分钟还没到，拉黑当前箱。");
        blacklistCurrentChest(EnchantedGoldStore.REASON_UNREACHABLE);
        return;
    }
    if (stateTicks % 20 == 0 && countFireworks() < 4) {
        warning("烟花剩余 " + countFireworks() + " 发，先落地补给。");
        enterLowFuelLanding();
        return;
    }
    if (!mc.player.isGliding()) {
        if (mc.player.isOnGround()) {
            // 半路落地：原地重新起飞
            firstFireworkDone = false;
            state = State.TAKEOFF;
            stateTicks = 0;
            return;
        }
        handleGlideFailure();
        return;
    }
    glideFailTicks = 0;
    glideRecoverTicks = 0;
    glideRecovering = false;

    double dist = Math.sqrt(horizontalDistanceSq(flightTargetX, flightTargetZ));

    if (climbing) {
        if (mc.player.getY() >= maxHeightSetting.get()) climbing = false;
    } else if (mc.player.getY() <= minHeightSetting.get()) {
        climbing = true;
    }
    climbing = FlightHysteresisLogic.nextClimbing(mc.player.getY(),
        minHeightSetting.get(), maxHeightSetting.get(), climbing);

    float pitch = FlightHysteresisLogic.pitch(climbing);
    if (pitchSmoothSetting.get()) {
        float step = pitch < smoothedPitch
            ? pitchRotateUpSetting.get().floatValue()
            : pitchRotateDownSetting.get().floatValue();
        smoothedPitch = stepAngle(smoothedPitch, pitch, step);
        pitch = smoothedPitch;
    } else {
        smoothedPitch = pitch;
    }
    mc.player.setYaw(stepAngle(mc.player.getYaw(),
        yawTo(flightTargetX, flightTargetZ), 6.0f));
    mc.player.setPitch(pitch);
    mc.options.forwardKey.setPressed(true);

    if (fireworkBoostCooldown > 0) fireworkBoostCooldown--;
    // 巡航攀升不再补烟花，只有掉到最低高度 -15 格以下才兜底一发
    if (autoFireworkBoostSetting.get()
        && FireworkPolicyLogic.shouldBoostHolding(mc.player.getY(),
            minHeightSetting.get(), dist, fireworkBoostCooldown)) {
        useFirework();
        fireworkBoostCooldown = Math.max(fireworkBoostCooldownSetting.get(), fireworkTicks());
    }

    if (dist <= 12.0) {
        state = State.HOVER;
        stateTicks = 0;
        hoverTicks = 0;
        chestTicks = 0;
        statusText = "目标上空盘旋";
    }
}

/** 目标正上方盘旋：半径 2~4 格每刻 35° 快速转圈，边转边压到地表 +6。 */
void onHover() {
    hoverTicks++;
    double dist = Math.sqrt(horizontalDistanceSq(flightTargetX, flightTargetZ));
    boolean loaded = isChunkLoaded((int) flightTargetX, (int) flightTargetZ);
    // 区块没加载时 surfaceY 兜底 64，按 64 算高差会一路压到地下
    double surface = loaded ? surfaceY((int) flightTargetX, (int) flightTargetZ) : mc.player.getY() - 20;
    double dy = mc.player.getY() - (surface + 6);

    if (!mc.player.isGliding()) {
        if (mc.player.isOnGround()) {
            firstFireworkDone = false;
            state = State.TAKEOFF;
            stateTicks = 0;
            return;
        }
        handleGlideFailure();
        return;
    }
    if (hoverTicks > 20 * 90) {
        warning("盘旋 90 秒没压到落点，拉黑当前箱。");
        blacklistCurrentChest(EnchantedGoldStore.REASON_UNREACHABLE);
        return;
    }
    if (dist > 3.0) {
        // 平滑俯冲：先对准目标，俯角按高差给，避免一头扎地
        mc.player.setYaw(stepAngle(mc.player.getYaw(),
            yawTo(flightTargetX, flightTargetZ), 8.0f));
        mc.player.setPitch(dy > 60 ? 35.0f : dy > 25 ? 18.0f : dy > 8 ? 6.0f : 2.0f);
        mc.options.forwardKey.setPressed(true);
        return;
    }
    // 已到箱子正上方：每刻 35° 快速旋转，边转边往下压
    mc.player.setYaw(mc.player.getYaw() + 35.0f);
    mc.player.setPitch(dy > 30 ? 20.0f : dy > 12 ? 12.0f : 5.0f);
    mc.options.forwardKey.setPressed(true);

    if (dy <= 0) {
        state = State.DROP;
        stateTicks = 0;
        dropTicks = 0;
        statusText = "垂直落点";
    }
}

/** 精确落点：俯仰 0，隔刻翻 180° 抵水平速度，垂直落到井口正上方。 */
void onDrop() {
    dropTicks++;
    if (currentChest == null) {
        state = State.NEXT_TARGET;
        stateTicks = 0;
        return;
    }
    double dx = mc.player.getX() - (currentChest.x() + 0.5);
    double dz = mc.player.getZ() - (currentChest.z() + 0.5);
    double off = Math.sqrt(dx * dx + dz * dz);
    boolean loaded = isChunkLoaded(currentChest.x(), currentChest.z());
    int surf = loaded ? surfaceY(currentChest.x(), currentChest.z()) : (int) mc.player.getY();

    if (mc.player.isInLava()) {
        pause("落点在岩浆里，已暂停；请先回到安全地面");
        return;
    }
    if (mc.player.isOnGround()) {
        releaseForward();
        PathManagers.get().stop();
        landingFailures = LandingAttemptLogic.onTouchdown(landingFailures, off);
        if (LandingAttemptLogic.shouldBlacklist(landingFailures)) {
            warning("连续 " + landingFailures + " 次落点偏出 "
                + LandingAttemptLogic.TOLERANCE + " 格，拉黑当前箱。");
            blacklistCurrentChest(EnchantedGoldStore.REASON_UNREACHABLE);
            return;
        }
        if (off <= LandingAttemptLogic.TOLERANCE) {
            landingFailures = 0;
            startDig(surf);
            return;
        }
        statusText = "走回井口";
        if (dropTicks % 20 == 1) {
            PathManagers.get().setAllowBreak(false);
            PathManagers.get().moveToPrecise(
                new BlockPos(currentChest.x(), surf + 1, currentChest.z()));
        }
        if (dropTicks > 20 * 20) {
            PathManagers.get().setAllowBreak(true);
            warning("落地后 20 秒没走回井口，按当前位置开挖。");
            startDig(surf);
        }
        return;
    }
    if (!mc.player.isGliding()) {
        sendStartGliding();
        return;
    }
    // 正上方：俯仰 0，每 2 刻翻 180°，靠反向抵消水平速度垂直落
    mc.player.setPitch(0.0f);
    if (slowFallBoostSetting.get() && dropTicks % 2 == 0) {
        mc.player.setYaw(mc.player.getYaw() + 180.0f);
    }
    releaseForward();

    if (mc.player.getY() < surf - 2) {
        state = State.HOVER;
        stateTicks = 0;
        hoverTicks = 0;
        statusText = "高度掉了，重新盘旋";
        return;
    }
    if (dropTicks > 20 * 40) {
        warning("落地 40 秒没落下，拉黑当前箱。");
        blacklistCurrentChest(EnchantedGoldStore.REASON_UNREACHABLE);
    }
}

/** 落到井口正上方：建立竖井上下文，做水下城兜底，然后进 DIG。 */
void startDig(int surface) {
    if (currentChest == null) {
        state = State.NEXT_TARGET;
        return;
    }
    shaftColumn = new BlockPos(currentChest.x(), 0, currentChest.z());
    shaftTopY = surface;
    shaftChestY = currentChest.y();
    shaftDigY = surface;
    lastShaftColumn = shaftColumn;
    lastShaftTopY = surface;
    precheckDone = false;
    precheckVerdict = null;

    boolean[] column = sampleFluidColumn(
        currentChest.x(), currentChest.y() + 1, surface, currentChest.z());
    if (abandonUnderwaterSetting.get() && FluidColumnLogic.isUnderwaterCity(column)) {
        if (currentCity != null) {
            store.blacklistCity(scope(), currentCity.centerX(), currentCity.centerZ(),
                EnchantedGoldStore.REASON_UNDERWATER_CITY);
            saveStore();
        }
        warning("目标上方整列被水淹，判定水下古城，整城放弃。");
        currentChest = null;
        state = State.NEXT_TARGET;
        stateTicks = 0;
        return;
    }
    state = State.DIG;
    stateTicks = 0;
    statusText = "井道预检";
}

/** 滑翔意外中断：前 20 刻每 4 刻重发，之后抬头 + 烟花恢复，200 刻不行就停。 */
void handleGlideFailure() {
    glideFailTicks++;
    if (glideFailTicks <= 20) {
        if (glideFailTicks % 4 == 0) sendStartGliding();
        return;
    }
    glideRecovering = true;
    glideRecoverTicks++;
    mc.player.setPitch(-30.0f);
    mc.options.forwardKey.setPressed(true);
    if (glideRecoverTicks % 10 == 0) sendStartGliding();
    if (glideRecoverTicks % 40 == 0) useFirework();
    if (glideRecoverTicks > 200) {
        pause("滑翔 200 刻仍无法恢复，判定服务端拒绝起飞");
    }
}

/** 起飞点头顶 3×3×4 是否全空气。 */
boolean canTakeOffHere() {
    BlockPos p = mc.player.getBlockPos();
    boolean[] blocks = new boolean[72];
    int i = 0;
    for (int dy = 1; dy <= 8; dy++) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                blocks[i++] = mc.world.getBlockState(p.add(dx, dy, dz)).isAir();
            }
        }
    }
    return TakeoffClearanceLogic.canTakeOffTall(blocks);
}

/** 半径 8 内找一个头顶开阔的落脚点。 */
BlockPos findTakeoffSpot() {
    BlockPos center = mc.player.getBlockPos();
    for (int r = 1; r <= 8; r++) {
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                if (!isChunkLoaded(x, z)) continue;
                BlockPos ground = new BlockPos(x, surfaceY(x, z), z);
                if (!mc.world.getBlockState(ground).isSolidBlock(mc.world, ground)) continue;
                if (!canTakeOffAt(ground.up())) continue;
                return ground.up();
            }
        }
    }
    return null;
}

boolean canTakeOffAt(BlockPos feet) {
    for (int dy = 0; dy <= 7; dy++) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!mc.world.getBlockState(feet.add(dx, dy, dz)).isAir()) return false;
            }
        }
    }
    return true;
}

/** 烟花不够/满包要存盒：按「落点重选次数」挑离本次下降井 8 格外的平地。 */
void enterLowFuelLanding() {
    landingCandidates = findLandingCandidates(shaftColumn, landingRetriesSetting.get());
    landingCandidateIndex = 0;
    supplySpot = landingCandidates.isEmpty() ? null : landingCandidates.get(0);
    if (supplySpot == null) supplySpot = findSafeLandingSpot();
    landingRecover = false;
    state = State.SUPPLY_LANDING;
    stateTicks = 0;
    statusText = "落地补给";
}

/**
 * 按「落点重选次数」挑补给候选：离井 ≥8 格、半径 8~64、地表实心、脚头两格空气、不碰液体。
 * 先近后远，最多取 {@code max} 个；区块没加载的列直接跳过。
 */
List<BlockPos> findLandingCandidates(BlockPos shaft, int max) {
    BlockPos center = mc.player.getBlockPos();
    BlockPos ref = shaft == null ? center : shaft;
    int limit = Math.max(1, max);
    List<BlockPos> spots = new ArrayList<>();
    for (int r = 8; r <= 64 && spots.size() < 64; r += 2) {
        for (int dx = -r; dx <= r; dx += 2) {
            for (int dz = -r; dz <= r; dz += 2) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                if (!isChunkLoaded(x, z)) continue;
                int y = surfaceY(x, z);
                if (y <= mc.world.getBottomY() + 2) continue;
                BlockPos feet = new BlockPos(x, y + 1, z);
                double ddx = x + 0.5 - (ref.getX() + 0.5);
                double ddz = z + 0.5 - (ref.getZ() + 0.5);
                LandingSpotLogic.Verdict verdict = LandingSpotLogic.check(
                    true,
                    mc.world.getBlockState(feet.down()).isSolidBlock(mc.world, feet.down()),
                    mc.world.getBlockState(feet).isAir(),
                    mc.world.getBlockState(feet.up()).isAir(),
                    isFluid(feet) || isFluid(feet.down()),
                    ddx * ddx + ddz * ddz);
                if (verdict != LandingSpotLogic.Verdict.OK) continue;
                spots.add(feet);
            }
        }
    }
    spots.sort(Comparator.comparingDouble(p ->
        mc.player.squaredDistanceTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5)));
    return spots.size() <= limit ? spots : new ArrayList<>(spots.subList(0, limit));
}

/** 扫一列：从井口地表到箱子层，返回最严重的阻断类型。 */
ShaftPrecheckLogic.ColumnScan scanColumn(int x, int z) {
    if (currentChest == null) return ShaftPrecheckLogic.ColumnScan.clean();
    // 井只挖到箱子正上方一格，箱子本身和下面两格根本挖不到，那里有流体也不算
    int from = currentChest.y() + 1;
    int to = Math.max(shaftTopY, from);
    ShaftPrecheckLogic.Blocker worst = ShaftPrecheckLogic.Blocker.NONE;
    int worstY = 0;
    for (int y = from; y <= to; y++) {
        BlockPos p = new BlockPos(x, y, z);
        BlockState st = mc.world.getBlockState(p);
        ShaftPrecheckLogic.Blocker b = ShaftPrecheckLogic.Blocker.NONE;
        if (isFluid(p)) {
            b = ShaftPrecheckLogic.Blocker.FLUID;
        } else if (isUnbreakable(p, st)) {
            b = ShaftPrecheckLogic.Blocker.UNBREAKABLE;
        } else if (st.getBlock() == Blocks.SCULK_SHRIEKER) {
            b = ShaftPrecheckLogic.Blocker.SHRIEKER;
        } else if (st.getBlock() instanceof FallingBlock) {
            b = ShaftPrecheckLogic.Blocker.FALLING;
        } else if (st.getBlock() == Blocks.BUDDING_AMETHYST
            || st.getBlock() == Blocks.AMETHYST_BLOCK
            || st.getBlock() instanceof AmethystClusterBlock) {
            b = ShaftPrecheckLogic.Blocker.AMETHYST;
        }
        if (b != ShaftPrecheckLogic.Blocker.NONE
            && ShaftPrecheckLogic.worst(java.util.List.of(worst, b)) == b) {
            worst = b;
            worstY = y;
        }
    }
    return new ShaftPrecheckLogic.ColumnScan(worst, worstY);
}
}
