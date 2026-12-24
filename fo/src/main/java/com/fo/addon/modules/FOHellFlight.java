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


public class FOHellFlight extends FOHellFlightBoot {

public FOHellFlight() {
    super(AddonTemplate.CATEGORY, "FO 地狱飞行", "XP 模式：可调补给、Baritone 鞘翅寻路、经验瓶修复与分段续飞。");

    FoStopKey.install(this);
}

@Override
public void onDeactivate() {
    machine.stop();
    cleanup();
}

@EventHandler
void onGameLeft(GameLeftEvent event) {
    cleanup();
}

@EventHandler
void onTick(TickEvent.Pre event) {
    if (!machine.active()) return;
    if (mc.player == null || mc.world == null) {
        cleanup();
        return;
    }

    tick++;
    phaseTicks++;
    totalTicks++;
    if (lastPosition != null) distanceTraveled += mc.player.getEntityPos().distanceTo(lastPosition);
    lastPosition = mc.player.getEntityPos();
    if (fireworkCooldown > 0) fireworkCooldown--;

    try {
        if (machine.phase() == Phase.SUPPLY || machine.phase() == Phase.REPAIR_ELYTRA) {
            protectFireball();
            if (mc.player.getHealth() < supplyHealthBaseline) {
                fail("补给过程中受伤，已停止任务");
                return;
            }
        }
        if (HellFlightLogic.lowHealthExit(mc.player.getHealth(), countItem(Items.TOTEM_OF_UNDYING))) {
            fail("血量过低且不死图腾不足");
            return;
        }

        switch (machine.phase()) {
            case PREPARE -> prepareTick();
            case SUPPLY -> supplyTick();
            case TAKEOFF -> takeoffTick();
            case FLYING -> flightTick();
            case LANDING_SEARCH -> landingSearchTick();
            case LANDING -> landingTick();
            case REPAIR_ELYTRA -> repairTick();
            case STOPPING -> cleanup();
            default -> {
            }
        }
    } catch (Exception exception) {
        AddonTemplate.LOG.warn("地狱飞行运行异常", exception);
        String message = exception.getMessage();
        fail(message == null || message.matches(".*[A-Za-z].*") ? "运行异常，请查看调试日志" : message);
    }

    if (tick % 5 == 0) updateStatusWidgets();
}

@Override
public WWidget getWidget(GuiTheme theme) {
    WSection section = theme.section("飞行状态", true);
    WTable table = section.add(theme.table()).expandX().widget();
    statusLabel = addRow(theme, table, "当前状态", "空闲");
    segmentLabel = addRow(theme, table, "当前段数", "0");
    distanceLabel = addRow(theme, table, "已飞距离", "0 格");
    remainingLabel = addRow(theme, table, "剩余距离", "0 格");
    speedLabel = addRow(theme, table, "平均速度", "0 格/秒");
    etaLabel = addRow(theme, table, "预计剩余", "0 秒");
    updateStatusWidgets();
    return section;
}

WLabel addRow(GuiTheme theme, WTable table, String name, String value) {
    table.add(theme.label(name));
    WLabel label = table.add(theme.label(value)).expandCellX().widget();
    table.row();
    return label;
}
}
