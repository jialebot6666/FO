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

public abstract class FOHellFlightRepair extends FOHellFlightFly {
    protected FOHellFlightRepair(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void repairTick() {
    switch (machine.repairStep()) {
        case LANDING -> {
            if (elytraProcess().isActive()) {
                if (phaseTicks > 600) throw new IllegalStateException("修复着陆超时");
                return;
            }
            if (!mc.player.isOnGround()) {
                if (phaseTicks > 200) throw new IllegalStateException("等待修复落地超时");
                return;
            }
            PathManagers.get().stop();
            enterRepairStep(RepairStep.PREPARE);
        }
        case PREPARE -> {
            if (xpStacks.get() <= 0) throw new IllegalStateException("经验瓶组数为 0，无法修复鞘翅");
            if (countItem(Items.EXPERIENCE_BOTTLE) < HellFlightLogic.LAND_XP) {
                landingPos = mc.player.getBlockPos();
                machine.repairNeedsSupply();
                phaseTicks = 0;
                info("经验瓶不足，转进补给流程");
                return;
            }
            repairBottleSlot = findHotbar(Items.EXPERIENCE_BOTTLE);
            if (repairBottleSlot < 0) {
                ensureHotbar(Items.EXPERIENCE_BOTTLE, 5);
                repairBottleSlot = findHotbar(Items.EXPERIENCE_BOTTLE);
            }
            if (repairBottleSlot < 0) throw new IllegalStateException("没有可用经验瓶");
            repairAttempts = 0;
            enterRepairStep(RepairStep.THROWING);
        }
        case THROWING -> {
            ItemStack chest = mc.player.getEquippedStack(EquipmentSlot.CHEST);
            if (!chest.isOf(Items.ELYTRA)) throw new IllegalStateException("未穿戴鞘翅");
            if (chest.getDamage() < 25) {
                enterRepairStep(RepairStep.RETURN);
                return;
            }
            if (repairAttempts >= 40) throw new IllegalStateException("经验瓶修复鞘翅失败");
            if (phaseTicks % 4 == 0) {
                mc.player.setPitch(90);
                selectSlot(repairBottleSlot);
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
                repairAttempts++;
            }
        }
        case RETURN -> {
            mc.options.useKey.setPressed(false);
            int fireworkSlot = findHotbar(Items.FIREWORK_ROCKET);
            if (fireworkSlot >= 0) selectSlot(fireworkSlot);
            enterRepairStep(RepairStep.RESUME);
        }
        case RESUME -> {
            startBaritoneFlight();
            machine.resumeFlight();
            phaseTicks = 0;
            info("鞘翅修复完成，继续飞行");
        }
    }
}

void enterRepairStep(RepairStep step) {
    if (step != machine.repairStep() && !machine.setRepairStep(step)) {
        throw new IllegalStateException("修复状态转换无效");
    }
    phaseTicks = 0;
    if (debug.get()) info("修复状态：" + step.label());
}
    abstract void ensureHotbar(Item item, int preferredSlot);
}
