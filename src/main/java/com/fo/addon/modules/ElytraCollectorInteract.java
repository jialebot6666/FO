
package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.elytra.pure.EndLocator;
import com.fo.addon.pathing.PathManagers;
import com.seedfinding.mcbiome.source.BiomeSource;
import com.seedfinding.mcbiome.source.EndBiomeSource;
import com.seedfinding.mccore.rand.ChunkRand;
import com.seedfinding.mccore.util.block.BlockRotation;
import com.seedfinding.mccore.util.data.Pair;
import com.seedfinding.mccore.util.pos.BPos;
import com.seedfinding.mccore.util.pos.CPos;
import com.seedfinding.mccore.version.MCVersion;
import com.seedfinding.mcfeature.structure.EndCity;
import com.seedfinding.mcfeature.structure.generator.Generator;
import com.seedfinding.mcfeature.structure.generator.structure.EndCityGenerator;
import com.seedfinding.mcnoise.simplex.SimplexNoiseSampler;
import com.seedfinding.mcseed.lcg.LCG;
import com.seedfinding.mcseed.rand.JRand;
import com.seedfinding.mcterrain.TerrainGenerator;
import com.seedfinding.mcterrain.terrain.EndTerrainGenerator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringListSetting;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.world.BlockView;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.registry.Registry;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3i;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.network.packet.Packet;
import net.minecraft.block.BlockState;
import net.minecraft.state.property.Properties;
import net.minecraft.state.property.Property;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.world.Heightmap;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.util.math.noise.InterpolatedNoiseSampler;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.DataComponentTypes;

public abstract class ElytraCollectorInteract extends ElytraCollectorBase {
    protected ElytraCollectorInteract(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void click(net.minecraft.screen.slot.SlotActionType type, int slotId) {
    net.minecraft.screen.ScreenHandler sh = this.mc.player.currentScreenHandler;
    if (sh == null) {
        return;
    }
    this.mc.interactionManager.clickSlot(sh.syncId, slotId, 0, type, (net.minecraft.entity.player.PlayerEntity)this.mc.player);
}

void interactAt(net.minecraft.util.math.BlockPos pos) {
    this.interactAt(pos, net.minecraft.util.math.Direction.UP);
}

void interactAt(net.minecraft.util.math.BlockPos pos, net.minecraft.util.math.Direction face) {
    net.minecraft.util.hit.BlockHitResult hit = new net.minecraft.util.hit.BlockHitResult(net.minecraft.util.math.Vec3d.ofCenter((net.minecraft.util.math.Vec3i)pos), face, pos, false);
    this.mc.interactionManager.interactBlock(this.mc.player, net.minecraft.util.Hand.MAIN_HAND, hit);
}

void faceBlockForPlace(net.minecraft.util.math.BlockPos target, net.minecraft.util.math.Direction face) {
    double cx = (double)target.getX() + 0.5 + (double)face.getOffsetX() * 0.5;
    double cy = (double)target.getY() + 0.5 + (double)face.getOffsetY() * 0.5;
    double cz = (double)target.getZ() + 0.5 + (double)face.getOffsetZ() * 0.5;
    double dx = cx - this.mc.player.getX();
    double dy = cy - (this.mc.player.getY() + (double)this.mc.player.getStandingEyeHeight());
    double dz = cz - this.mc.player.getZ();
    float yaw = (float)Math.toDegrees(Math.atan2(-dx, dz));
    float pitch = (float)(-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
    this.mc.player.setYaw(yaw);
    this.mc.player.setPitch(pitch);
    this.mc.player.networkHandler.sendPacket((net.minecraft.network.packet.Packet)new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch, this.mc.player.isOnGround(), false));
}

void lookAtBoxCenter() {
    double cx = (double)this.boxPos.getX() + 0.5;
    double cy = (double)this.boxPos.getY() + 0.5;
    double cz = (double)this.boxPos.getZ() + 0.5;
    double dx = cx - this.mc.player.getX();
    double dy = cy - (this.mc.player.getY() + (double)this.mc.player.getStandingEyeHeight());
    double dz = cz - this.mc.player.getZ();
    float yaw = (float)Math.toDegrees(Math.atan2(-dx, dz));
    float pitch = (float)(-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
    this.mc.player.setYaw(yaw);
    this.mc.player.setPitch(pitch);
    this.mc.player.networkHandler.sendPacket((net.minecraft.network.packet.Packet)new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch, this.mc.player.isOnGround(), false));
}

boolean isLookingAtBox() {
    net.minecraft.util.hit.BlockHitResult bhr;
    net.minecraft.util.hit.HitResult hit = this.mc.crosshairTarget;
    return hit instanceof net.minecraft.util.hit.BlockHitResult && (bhr = (net.minecraft.util.hit.BlockHitResult)hit).getBlockPos().equals(this.boxPos);
}

boolean isStandingOnBlock(net.minecraft.util.math.BlockPos pos) {
    if (pos == null) {
        return false;
    }
    net.minecraft.util.math.BlockPos feet = this.mc.player.getBlockPos();
    return feet.getX() == pos.getX() && feet.getY() == pos.getY() + 1 && feet.getZ() == pos.getZ();
}

net.minecraft.util.math.BlockPos findStandOffSpot(net.minecraft.util.math.BlockPos pos) {
    if (pos == null) {
        return null;
    }
    net.minecraft.util.math.BlockPos.Mutable m = new net.minecraft.util.math.BlockPos.Mutable();
    for (int dx = -2; dx <= 2; ++dx) {
        for (int dz = -2; dz <= 2; ++dz) {
            if (dx == 0 && dz == 0) continue;
            m.set(pos.getX() + dx, pos.getY() + 1, pos.getZ() + dz);
            if (!this.mc.world.getBlockState((net.minecraft.util.math.BlockPos)m).isReplaceable() || this.mc.world.getBlockState(m.down()).isReplaceable()) continue;
            return m.toImmutable();
        }
    }
    return null;
}

boolean isContainerOpen() {
    net.minecraft.screen.ScreenHandler sh = this.mc.player.currentScreenHandler;
    return sh != null && !(sh instanceof net.minecraft.screen.PlayerScreenHandler);
}

int currentRows() {
    net.minecraft.screen.ScreenHandler sh = this.mc.player.currentScreenHandler;
    if (sh instanceof net.minecraft.screen.GenericContainerScreenHandler) {
        net.minecraft.screen.GenericContainerScreenHandler g = (net.minecraft.screen.GenericContainerScreenHandler)sh;
        return g.getRows();
    }
    if (sh instanceof net.minecraft.screen.ShulkerBoxScreenHandler) {
        return 3;
    }
    return -1;
}

int containerLast(int rows) {
    return rows * 9 - 1;
}

int playerFirst(int rows) {
    return rows * 9;
}

int playerLast(int rows) {
    return rows * 9 + 35;
}

int mainLast(int rows) {
    return rows * 9 + 26;
}

int hotbarScreen(int rows, int invSlot) {
    return rows * 9 + 27 + invSlot;
}

int ensureItemSelected(int invSlot) {
    if (invSlot <= 8) {
        InvUtils.swap((int)invSlot, (boolean)false);
        return invSlot;
    }
    InvUtils.move().from(invSlot).toHotbar(0);
    InvUtils.swap((int)0, (boolean)false);
    return 0;
}

void execMoves() {
    if (this.moveState == 0) {
        if (this.moveQueue.isEmpty()) {
            return;
        }
        MoveOp op = this.moveQueue.poll();
        this.moveSrc = op.source();
        this.moveDst = op.target();
        if (this.moveSrc == -1) {
            this.click(net.minecraft.screen.slot.SlotActionType.PICKUP, this.moveDst);
            this.moveState = 2;
        } else {
            this.click(net.minecraft.screen.slot.SlotActionType.PICKUP, this.moveSrc);
            this.moveState = this.moveDst == -1 ? 3 : 1;
        }
        return;
    }
    net.minecraft.screen.ScreenHandler sh = this.mc.player.currentScreenHandler;
    if (sh == null) {
        return;
    }
    net.minecraft.item.ItemStack cursor = sh.getCursorStack();
    if (this.moveState == 3) {
        if (!cursor.isEmpty()) {
            this.moveState = 0;
        }
    } else if (this.moveState == 1) {
        if (!cursor.isEmpty()) {
            this.click(net.minecraft.screen.slot.SlotActionType.PICKUP, this.moveDst);
            this.moveState = 2;
        }
    } else if (this.moveState == 2 && cursor.isEmpty()) {
        this.moveState = 0;
    }
}

boolean moveIdle() {
    return this.moveState == 0 && this.moveQueue.isEmpty();
}

int invSlotToScreen(int rows, int invSlot) {
    return invSlot <= 8 ? this.hotbarScreen(rows, invSlot) : rows * 9 + (invSlot - 9);
}

int firstEmptyContainerSlot(net.minecraft.screen.ScreenHandler sh, int rows) {
    for (int i = 0; i <= this.containerLast(rows); ++i) {
        if (!sh.getSlot(i).getStack().isEmpty()) continue;
        return i;
    }
    return -1;
}

int firstEmptyPlayerScreenSlot(net.minecraft.screen.ScreenHandler sh, int rows) {
    for (int i = this.playerFirst(rows); i <= this.playerLast(rows); ++i) {
        if (!sh.getSlot(i).getStack().isEmpty()) continue;
        return i;
    }
    return -1;
}

int findMergeSlotInPlayer(net.minecraft.screen.ScreenHandler sh, int rows, net.minecraft.item.Item item) {
    for (int i = this.playerFirst(rows); i <= this.playerLast(rows); ++i) {
        net.minecraft.item.ItemStack st = sh.getSlot(i).getStack();
        if (st.getItem() != item || st.getCount() >= st.getMaxCount()) continue;
        return i;
    }
    return -1;
}

int findEcBoxWithSpace(net.minecraft.screen.ScreenHandler sh, int rows) {
    for (int i = 0; i <= this.containerLast(rows); ++i) {
        net.minecraft.item.ItemStack st = sh.getSlot(i).getStack();
        if (!this.isShulkerBox(st) || this.shulkerUsedSlots(st) >= 27) continue;
        return i;
    }
    return -1;
}

int findBackpackBoxWithSpace() {
    for (int i = 0; i < 36; ++i) {
        net.minecraft.item.ItemStack st = (net.minecraft.item.ItemStack)this.mc.player.getInventory().getStack(i);
        if (!this.isShulkerBox(st) || this.shulkerUsedSlots(st) >= 27) continue;
        return i;
    }
    return -1;
}

int findUnwornElytraSlot(net.minecraft.screen.ScreenHandler sh, int rows) {
    for (int i = this.playerFirst(rows); i <= this.playerLast(rows); ++i) {
        if (sh.getSlot(i).getStack().getItem() != net.minecraft.item.Items.ELYTRA) continue;
        return i;
    }
    return -1;
}

int findJunkSlotInPlayer(net.minecraft.screen.ScreenHandler sh, int rows, List<SupplyRule> rules) {
    HashSet<net.minecraft.item.Item> keep = new HashSet<net.minecraft.item.Item>();
    for (SupplyRule r : rules) {
        keep.add(r.item());
    }
    keep.add(net.minecraft.item.Items.ELYTRA);
    keep.add(net.minecraft.item.Items.ENDER_CHEST);
    int silkSlot = this.findSilkTouchSlot();
    for (int i = this.playerFirst(rows); i <= this.playerLast(rows); ++i) {
        net.minecraft.item.ItemStack st = sh.getSlot(i).getStack();
        if (st.isEmpty() || this.isShulkerBox(st) || keep.contains(st.getItem()) || silkSlot != -1 && i == this.invSlotToScreen(rows, silkSlot)) continue;
        return i;
    }
    return -1;
}

boolean isShulkerBox(net.minecraft.item.ItemStack stack) {
    net.minecraft.item.BlockItem bi;
    net.minecraft.item.Item v17922 = stack.getItem();
    return v17922 instanceof net.minecraft.item.BlockItem && (bi = (net.minecraft.item.BlockItem)v17922).getBlock() instanceof net.minecraft.block.ShulkerBoxBlock;
}

boolean isShulkerBlock(net.minecraft.block.BlockState state) {
    return state.getBlock() instanceof net.minecraft.block.ShulkerBoxBlock;
}

boolean isEnderChestBlock(net.minecraft.block.BlockState state) {
    return state.getBlock() == net.minecraft.block.Blocks.ENDER_CHEST;
}

int shulkerUsedSlots(net.minecraft.item.ItemStack box) {
    net.minecraft.component.type.ContainerComponent container = (net.minecraft.component.type.ContainerComponent)box.get(net.minecraft.component.DataComponentTypes.CONTAINER);
    if (container == null) {
        return 0;
    }
    return (int)container.streamNonEmpty().count();
}

Set<net.minecraft.item.Item> shulkerItems(net.minecraft.item.ItemStack box) {
    HashSet<net.minecraft.item.Item> out = new HashSet<net.minecraft.item.Item>();
    net.minecraft.component.type.ContainerComponent container = (net.minecraft.component.type.ContainerComponent)box.get(net.minecraft.component.DataComponentTypes.CONTAINER);
    if (container == null) {
        return out;
    }
    for (net.minecraft.item.ItemStack st : container.streamNonEmpty().toList()) {
        out.add(st.getItem());
    }
    return out;
}

void hitItemFrame() {
    net.minecraft.entity.decoration.ItemFrameEntity frame = this.getNearestItemFrame(this.killAuraReach.get());
    if (frame == null) {
        if (this.waypoints != null) {
            this.faceDirection(this.waypoints.facing());
        }
        frame = this.getNearestItemFrame(this.killAuraReach.get() + 2.0);
    }
    if (frame != null) {
        this.mc.interactionManager.attackEntity((net.minecraft.entity.player.PlayerEntity)this.mc.player, (net.minecraft.entity.Entity)frame);
        this.info("攻击展示框.", new Object[0]);
    } else {
        this.info("未找到展示框.", new Object[0]);
    }
}

void pickUpElytra() {
    net.minecraft.entity.ItemEntity item = this.findDroppedElytra();
    if (item != null) {
        PathManagers.get().moveTo(item.getBlockPos(), false);
    }
}

void equipElytra() {
    if (this.isWearingFullDurabilityElytra()) {
        return;
    }
    int slot = this.findFullDurabilityElytraSlot();
    if (slot == -1) {
        return;
    }
    InvUtils.move().from(slot).toArmor(2);
    this.info("已穿上鞘翅.", new Object[0]);
}

boolean isWearingFullDurabilityElytra() {
    net.minecraft.item.ItemStack chest = (net.minecraft.item.ItemStack)this.mc.player.getInventory().getStack(38);
    return chest.getItem() == net.minecraft.item.Items.ELYTRA && chest.getDamage() == 0;
}

void walkTowards(double x, double z) {
    double dx = x - this.mc.player.getX();
    double dz = z - this.mc.player.getZ();
    this.mc.player.setYaw((float)Math.toDegrees(Math.atan2(-dx, dz)));
    this.mc.options.forwardKey.setPressed(true);
}

boolean useFirework() {
    FindItemResult fw = InvUtils.findInHotbar((net.minecraft.item.Item[])new net.minecraft.item.Item[]{net.minecraft.item.Items.FIREWORK_ROCKET});
    if (!fw.found()) {
        FindItemResult inv = InvUtils.find((net.minecraft.item.Item[])new net.minecraft.item.Item[]{net.minecraft.item.Items.FIREWORK_ROCKET});
        if (inv.found()) {
            InvUtils.move().from(inv.slot()).toHotbar(1);
            this.info("物品栏没有烟花，从背包调取放到第 2 个槽位.", new Object[0]);
        }
        return false;
    }
    if (fw.isOffhand()) {
        this.mc.interactionManager.interactItem((net.minecraft.entity.player.PlayerEntity)this.mc.player, net.minecraft.util.Hand.OFF_HAND);
    } else {
        InvUtils.swap((int)fw.slot(), (boolean)true);
        this.mc.interactionManager.interactItem((net.minecraft.entity.player.PlayerEntity)this.mc.player, net.minecraft.util.Hand.MAIN_HAND);
        InvUtils.swapBack();
    }
    return true;
}

/** 统计烟花总数（背包 36 格 + 副手）。 */
int countFireworks() {
    int n = this.countItem(net.minecraft.item.Items.FIREWORK_ROCKET);
    net.minecraft.item.ItemStack off = this.mc.player.getOffHandStack();
    if (off.getItem() == net.minecraft.item.Items.FIREWORK_ROCKET) {
        n += off.getCount();
    }
    return n;
}
    abstract int countItem(net.minecraft.item.Item item);
    abstract int findSilkTouchSlot();
    abstract void faceDirection(net.minecraft.util.math.Direction d);
    abstract net.minecraft.entity.decoration.ItemFrameEntity getNearestItemFrame(double reach);
    abstract net.minecraft.entity.ItemEntity findDroppedElytra();
    abstract int findFullDurabilityElytraSlot();
}
