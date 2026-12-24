package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.FoStopKey;
import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.process.IElytraProcess;
import com.fo.addon.elytra.hell.HellFlightLogic;
import com.fo.addon.elytra.hell.HellFlightRuntime;
import com.fo.addon.elytra.hell.HellFlightStateMachine;
import com.fo.addon.elytra.hell.HellFlightStateMachine.Phase;
import com.fo.addon.elytra.hell.HellFlightStateMachine.RepairStep;
import com.fo.addon.elytra.hell.HellFlightStateMachine.SupplyStep;
import com.fo.addon.pathing.BaritonePathManager;
import com.fo.addon.pathing.PathManagers;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.world.biome.Biome;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public abstract class FOHellFlightFly extends FOHellFlightSupply {
    protected FOHellFlightFly(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void takeoffTick() {
    ensureElytra();
    if (mc.player.isInLava()) {
        escapeLava();
        return;
    }
    if (mc.player.isGliding()) {
        releaseKeys();
        startBaritoneFlight();
        machine.beginFlight();
        phaseTicks = 0;
        info("鞘翅已展开，开始飞行");
        return;
    }
    if (phaseTicks > 240) throw new IllegalStateException("起飞超时");

    if (mc.player.isOnGround()) {
        if (!mc.world.getBlockState(mc.player.getBlockPos().up(2)).getCollisionShape(mc.world, mc.player.getBlockPos().up(2)).isEmpty()) {
            walkForTakeoff();
            return;
        }
        if (takeoffStage == 0) {
            takeoffStartY = mc.player.getY();
            mc.options.jumpKey.setPressed(true);
            takeoffStage = 1;
        } else if (mc.player.getY() <= takeoffStartY + 0.5) {
            mc.options.jumpKey.setPressed(true);
        } else {
            mc.options.jumpKey.setPressed(false);
            mc.player.setPitch(-90);
            mc.player.networkHandler.sendPacket(new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
            if (!takeoffBoostUsed) {
                useFirework(true);
                takeoffBoostUsed = true;
            }
            takeoffStage = 2;
        }
    } else {
        mc.options.jumpKey.setPressed(false);
        if (takeoffStage < 2 || phaseTicks % 5 == 0) {
            mc.player.networkHandler.sendPacket(new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
            takeoffStage = 2;
        }
    }
}

void walkForTakeoff() {
    if (walkTarget == null || !walkIssued) {
        walkTarget = findTakeoffSpot();
        if (walkTarget == null) throw new IllegalStateException("附近没有可起飞位置");
        PathManagers.get().moveToPrecise(walkTarget);
        walkIssued = true;
    }
    if (horizontalDistance(mc.player.getEntityPos(), Vec3d.ofCenter(walkTarget)) < 1.0
        && Math.abs(mc.player.getY() - walkTarget.getY()) < 2.0) {
        PathManagers.get().stop();
        walkTarget = null;
        walkIssued = false;
        takeoffStage = 0;
    }
}

void flightTick() {
    if (mc.player.isInLava()) {
        escapeLava();
        return;
    }
    if (!mc.player.isGliding()) {
        if (tick - baritoneStartTick <= 15) return;
        requestBaritoneLanding("鞘翅飞行中断，准备着陆");
        return;
    }
    if (autoEatTick()) return;
    if (chunkLoadTick()) return;

    if (elytraNearlyBroken()) {
        if (!mc.world.getBiome(mc.player.getBlockPos()).matchesKey(NETHER_WASTES)) {
            throw new IllegalStateException("鞘翅耐久过低，只能在地狱荒野修复");
        }
        elytraProcess().pathTo(mc.player.getBlockPos());
        machine.requestRepair();
        phaseTicks = 0;
        info("鞘翅耐久不足，准备经验瓶修复");
        return;
    }
    if (HellFlightLogic.shouldLandForSupply(
        countItem(Items.FIREWORK_ROCKET), countItem(Items.EXPERIENCE_BOTTLE),
        countItem(foodItem()), countItem(Items.TOTEM_OF_UNDYING), false)) {
        requestBaritoneLanding("物资不足，准备着陆补给");
        return;
    }
    if (horizontalDistance(mc.player.getEntityPos(), destination) < 300
        || tick - baritoneStartTick > 15 && !elytraProcess().isActive()) {
        requestBaritoneLanding("已接近目的地或 Baritone 路径完成，准备着陆");
        return;
    }

    Vec3d velocity = mc.player.getVelocity();
    boolean boosted = hasAttachedFirework();
    boolean descendingNearTarget = velocity.y < 0.5;
    boolean farFromTarget = horizontalDistance(mc.player.getEntityPos(), destination) > 5;
    if (HellFlightLogic.shouldUseFirework(
        velocity.horizontalLengthSquared(), fireworkSpeed.get(), boosted, fireworkCooldown == 0,
        descendingNearTarget, farFromTarget)) {
        useFirework(false);
    }
    if (mc.player.getY() < 20) throw new IllegalStateException("飞行高度过低");
}

IElytraProcess elytraProcess() {
    IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
    return baritone.getElytraProcess();
}

void startBaritoneFlight() {
    IElytraProcess process = elytraProcess();
    process.repackChunks();
    process.pathTo(BlockPos.ofFloored(destination));
    baritoneStartTick = tick;
}

void requestBaritoneLanding(String reason) {
    elytraProcess().pathTo(mc.player.getBlockPos());
    machine.requestLandingSearch();
    phaseTicks = 0;
    info(reason);
}

boolean autoEatTick() {
    if (eatTicks > 0) {
        eatTicks++;
        boolean abort = mc.player.isInLava() || mc.player.isOnGround() || mc.player.getVelocity().length() < 0.7;
        if (abort || eatTicks > 35) {
            stopEating();
            return false;
        }
        selectSlot(eatSlot);
        mc.options.useKey.setPressed(true);
        return true;
    }
    boolean hungry = mc.player.getHungerManager().getFoodLevel() < 16
        || mc.player.getHealth() < 15 && mc.player.getHungerManager().getFoodLevel() < 20;
    if (!hungry || mc.player.getVelocity().length() <= 1.3 || mc.player.isUsingItem()) return false;
    eatSlot = findHotbar(foodItem());
    if (eatSlot < 0) throw new IllegalStateException("没有可用食物");
    selectSlot(eatSlot);
    mc.options.useKey.setPressed(true);
    eatTicks = 1;
    return true;
}

void stopEating() {
    mc.options.useKey.setPressed(false);
    mc.interactionManager.stopUsingItem(mc.player);
    eatTicks = 0;
    eatSlot = -1;
}

boolean chunkLoadTick() {
    float unloaded = unloadedChunkRatio();
    if (!chunkWaiting && tick % 10 == 5 && unloaded > 0.4f && hasAirBubble(mc.player.getBlockPos())) {
        chunkWaiting = true;
        slowChunkStrikes++;
        if (dynamicTimer.get()) HellFlightRuntime.lowerTimer();
        info("区块加载缓慢，暂停等待");
    }
    if (!chunkWaiting) {
        if (slowChunkStrikes == 0 && tick % 120 == 0 && dynamicTimer.get()) HellFlightRuntime.recoverTimer();
        return false;
    }
    mc.options.forwardKey.setPressed(false);
    mc.player.setYaw(mc.player.getYaw() + 180);
    mc.player.setPitch(0);
    if (unloaded <= 0.05f || !hasAirBubble(mc.player.getBlockPos())) {
        chunkWaiting = false;
        info("区块加载恢复");
    }
    return true;
}

float unloadedChunkRatio() {
    int radius = Math.min(5, Math.max(1, mc.options.getClampedViewDistance()));
    int total = 0;
    int unloaded = 0;
    int centerX = mc.player.getChunkPos().x;
    int centerZ = mc.player.getChunkPos().z;
    for (int dx = -radius; dx <= radius; dx++) {
        for (int dz = -radius; dz <= radius; dz++) {
            total++;
            if (!mc.world.getChunkManager().isChunkLoaded(centerX + dx, centerZ + dz)) unloaded++;
        }
    }
    return total == 0 ? 0 : (float) unloaded / total;
}

void escapeLava() {
    if (lavaTicks == 0) {
        info("检测到岩浆，尝试脱离");
        mc.player.setPitch(-90);
        useFirework(true);
        if (mc.player.isOnGround()) mc.options.jumpKey.setPressed(true);
    }
    lavaTicks++;
    mc.player.setPitch(-90);
    if (!mc.player.isInLava()) {
        mc.options.jumpKey.setPressed(false);
        lavaTicks = 0;
        return;
    }
    if (lavaTicks > 40) {
        mc.options.jumpKey.setPressed(false);
        lavaTicks = 0;
        throw new IllegalStateException("逃离岩浆超时");
    }
}

void landingSearchTick() {
    releaseKeys();
    if (!mc.world.getBiome(mc.player.getBlockPos()).matchesKey(NETHER_WASTES)) {
        throw new IllegalStateException("只有地狱荒野可执行安全着陆补给");
    }
    if (elytraProcess().isActive()) {
        if (phaseTicks > 600) throw new IllegalStateException("Baritone 着陆超时");
        return;
    }
    if (!mc.player.isOnGround()) {
        if (phaseTicks > 200) throw new IllegalStateException("等待落地超时");
        return;
    }
    landingPos = validLandingSpot(mc.player.getBlockPos()) ? mc.player.getBlockPos() : findLandingSpot();
    if (landingPos == null) throw new IllegalStateException("附近没有安全着陆点");
    PathManagers.get().stop();
    machine.beginLanding();
    phaseTicks = 0;
    info("已安全着陆");
}

void landingTick() {
    if (landingPos == null) {
        machine.landingFailed();
        phaseTicks = 0;
        return;
    }
    Vec3d target = Vec3d.ofCenter(landingPos);
    double horizontal = horizontalDistance(mc.player.getEntityPos(), target);
    if (mc.player.isOnGround() && horizontal <= 2.0) {
        boolean arrived = HellFlightLogic.arrived(Math.sqrt(mc.player.getBlockPos().getSquaredDistance(BlockPos.ofFloored(destination))));
        releaseKeys();
        if (arrived) {
            info("已到达目的地，任务完成");
            machine.landed(true);
            cleanup();
        } else {
            info("本段着陆完成，进入下一段补给");
            machine.landed(false);
            segmentStartTick = tick;
            phaseTicks = 0;
            landingPos = null;
            takeoffStage = 0;
            takeoffBoostUsed = false;
        }
        return;
    }
    if (mc.player.getY() < landingPos.getY() - 24 || phaseTicks > 400) {
        badLandingSpots.add(landingPos);
        warning("着陆失败，重新寻找落点");
        machine.landingFailed();
        phaseTicks = 0;
        landingPos = null;
        return;
    }
    releaseKeys();
    if (!mc.player.isOnGround() && phaseTicks > 200) {
        badLandingSpots.add(landingPos);
        machine.landingFailed();
        phaseTicks = 0;
        landingPos = null;
    }
}
    abstract void ensureElytra();
    abstract void cleanup();
}
