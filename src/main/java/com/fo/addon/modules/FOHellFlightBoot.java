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

public abstract class FOHellFlightBoot extends FOHellFlightRepair {
    protected FOHellFlightBoot(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void startFlight() {
    if (machine.active()) {
        start.set(false);
        return;
    }
    if (mc.player == null || mc.world == null) {
        error("请先进入游戏");
        start.set(false);
        return;
    }
    if (!BaritonePathManager.isBaritonePresent()) {
        error("未检测到 Baritone，无法执行地面补给与起飞寻路");
        start.set(false);
        return;
    }

    destination = new Vec3d(targetX.get(), 0, targetZ.get());
    startPos = mc.player.getBlockPos();
    lastPosition = mc.player.getEntityPos();
    distanceTraveled = 0;
    totalTicks = 0;
    segmentStartTick = 0;
    lastDistanceTick = 0;
    slowChunkStrikes = 0;
    takeoffStage = 0;
    takeoffStartY = mc.player.getY();
    takeoffBoostUsed = false;
    lavaTicks = 0;
    boxIndex = 0;
    boxInventorySlot = -1;
    pickedBoxSlot = -1;
    supplyBoxes.clear();
    shulkerSlotBaseline.clear();
    badLandingSpots.clear();
    ignoredFireballs.clear();
    repairBottleSlot = -1;
    repairAttempts = 0;
    if (!machine.start()) {
        start.set(false);
        return;
    }
    HellFlightRuntime.configure(true, kineticProtection.get());
    mc.setScreen(null);
    start.set(true);
    info("任务开始，目标 " + targetX.get() + ", " + targetZ.get());
}

void stopFlight() {
    if (!machine.active() && machine.phase() != Phase.FAILED && machine.phase() != Phase.COMPLETE) {
        start.set(false);
        stop.set(false);
        return;
    }
    machine.stop();
    cleanup();
}

void cleanup() {
    releaseKeys();
    if (mc.player != null && mc.player.currentScreenHandler != mc.player.playerScreenHandler) {
        mc.player.closeHandledScreen();
    }
    PathManagers.get().stop();
    HellFlightRuntime.configure(false, false);
    HellFlightRuntime.reset();
    clickQueue.clear();
    supplyBoxes.clear();
    shulkerSlotBaseline.clear();
    afterClicks = null;
    clicksQueued = false;
    chunkWaiting = false;
    eatTicks = 0;
    eatSlot = -1;
    walkTarget = null;
    walkIssued = false;
    landingPos = null;
    machine.finishStop();
    start.set(false);
    stop.set(false);
    updateStatusWidgets();
}

void fail(String reason) {
    if (!machine.active()) return;
    warning("任务失败：" + reason);
    boolean shouldLogout = autoLog.get() && (machine.segment() > 0 || firstSegmentAutoLog.get());
    machine.fail();
    if (shouldLogout && mc.player != null) {
        mc.player.networkHandler.getConnection().disconnect(Text.literal("【地狱飞行】" + reason));
    }
    cleanup();
}

void prepareTick() {
    ensureElytra();
    if (countItem(Items.ENDER_CHEST) < 3) throw new IllegalStateException("至少需要 3 个末影箱");
    if (!hasPickaxe()) throw new IllegalStateException("需要钻石镐或合金镐");
    if (!hasSword()) throw new IllegalStateException("需要钻石剑或合金剑");
    if (inspectArmor.get() && !hasStrongArmor()) throw new IllegalStateException("盔甲检查未通过");
    ensureHotbar(Items.ENDER_CHEST, 0);
    ensureHotbar(pickaxeItem(), 1);
    ensureHotbar(swordItem(), 2);
    if (countItem(foodItem()) > 0) ensureHotbar(foodItem(), 3);
    if (countItem(Items.TOTEM_OF_UNDYING) > 0) ensureHotbar(Items.TOTEM_OF_UNDYING, 4);
    if (countItem(Items.EXPERIENCE_BOTTLE) > 0) ensureHotbar(Items.EXPERIENCE_BOTTLE, 5);
    supplyHealthBaseline = (int) mc.player.getHealth();
    machine.beginSupply();
    enterSupplyStep(SupplyStep.CENTER);
}

void ensureElytra() {
    if (mc.player.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA)) return;
    FindItemResult found = InvUtils.find(Items.ELYTRA);
    if (!found.found()) throw new IllegalStateException("背包中没有鞘翅");
    InvUtils.move().from(found.slot()).toArmor(2);
}

boolean hasPickaxe() {
    return countItem(Items.DIAMOND_PICKAXE) > 0 || countItem(Items.NETHERITE_PICKAXE) > 0;
}

Item pickaxeItem() {
    return countItem(Items.DIAMOND_PICKAXE) > 0 ? Items.DIAMOND_PICKAXE : Items.NETHERITE_PICKAXE;
}

boolean hasSword() {
    return countItem(Items.DIAMOND_SWORD) > 0 || countItem(Items.NETHERITE_SWORD) > 0;
}

Item swordItem() {
    return countItem(Items.DIAMOND_SWORD) > 0 ? Items.DIAMOND_SWORD : Items.NETHERITE_SWORD;
}

void ensureHotbar(Item item, int preferredSlot) {
    if (findHotbar(item) >= 0) return;
    FindItemResult found = InvUtils.find(item);
    if (!found.found()) throw new IllegalStateException("无法整理快捷栏物资");
    InvUtils.move().from(found.slot()).toHotbar(preferredSlot);
}

boolean hasStrongArmor() {
    ItemStack helmet = mc.player.getEquippedStack(EquipmentSlot.HEAD);
    ItemStack legs = mc.player.getEquippedStack(EquipmentSlot.LEGS);
    ItemStack boots = mc.player.getEquippedStack(EquipmentSlot.FEET);
    return (helmet.isOf(Items.DIAMOND_HELMET) || helmet.isOf(Items.NETHERITE_HELMET))
        && (legs.isOf(Items.DIAMOND_LEGGINGS) || legs.isOf(Items.NETHERITE_LEGGINGS))
        && (boots.isOf(Items.DIAMOND_BOOTS) || boots.isOf(Items.NETHERITE_BOOTS))
        && mc.player.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA);
}
}
