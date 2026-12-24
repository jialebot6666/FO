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

public abstract class FOHellFlightUtil extends FOHellFlightConfig {
    protected FOHellFlightUtil(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

BlockPos findLandingSpot() {
    BlockPos start = mc.player.getBlockPos();
    PriorityQueue<BlockPos> queue = new PriorityQueue<>(Comparator.<BlockPos>comparingInt(pos -> (pos.getX() - start.getX()) * (pos.getX() - start.getX())
            + (pos.getZ() - start.getZ()) * (pos.getZ() - start.getZ()))
        .thenComparingInt(pos -> -pos.getY()));
    Set<BlockPos> visited = new HashSet<>();
    visited.add(start);
    queue.add(start);
    int checked = 0;
    while (!queue.isEmpty() && checked++ < 4096) {
        BlockPos pos = queue.poll();
        if (!mc.world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)
            || pos.getY() < 32 || pos.getY() > 120 || !mc.world.getBlockState(pos).isAir()) continue;
        if (validLandingSpot(pos) && !badLandingSpots.contains(pos)) return pos;
        addNeighbor(queue, visited, pos.up());
        addNeighbor(queue, visited, pos.down());
        addNeighbor(queue, visited, pos.north());
        addNeighbor(queue, visited, pos.south());
        addNeighbor(queue, visited, pos.east());
        addNeighbor(queue, visited, pos.west());
    }
    return null;
}

boolean validLandingSpot(BlockPos pos) {
    BlockPos ground = pos.down();
    if (!mc.world.getBlockState(ground).isSolidBlock(mc.world, ground)
        || mc.world.getBlockState(ground).isOf(Blocks.LAVA)) return false;
    for (int y = 0; y < 15; y++) {
        if (!mc.world.getBlockState(pos.up(y)).isAir()) return false;
    }
    for (int dx = -4; dx <= 4; dx++) {
        for (int dz = -4; dz <= 4; dz++) {
            for (int dy = 23; dy <= 25; dy++) {
                if (!mc.world.getBlockState(pos.add(dx, dy, dz)).isAir()) return false;
            }
        }
    }
    for (Entity entity : mc.world.getEntities()) {
        if (entity instanceof Monster && !(entity instanceof ZombifiedPiglinEntity)
            && entity.getBlockPos().getSquaredDistance(pos) < 24 * 24) return false;
    }
    return true;
}

void addNeighbor(PriorityQueue<BlockPos> queue, Set<BlockPos> visited, BlockPos pos) {
    if (visited.add(pos)) queue.add(pos);
}

void protectFireball() {
    if (!fireballProtect.get()) return;
    double range = mc.player.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.ENTITY_INTERACTION_RANGE) + 1;
    Box box = new Box(
        mc.player.getX() - range, mc.player.getY() - range, mc.player.getZ() - range,
        mc.player.getX() + range, mc.player.getY() + range, mc.player.getZ() + range
    );
    List<FireballEntity> fireballs = mc.world.getEntitiesByType(EntityType.FIREBALL, box, entity -> true);
    if (fireballs.isEmpty()) {
        ignoredFireballs.clear();
        return;
    }
    if (fireballs.size() > 1) throw new IllegalStateException("附近有多个恶魂火球");
    FireballEntity fireball = fireballs.getFirst();
    if (ignoredFireballs.contains(fireball.getUuid())) return;
    ignoredFireballs.add(fireball.getUuid());
    Vec3d target = fireball.getEntityPos().add(0, 0.5, 0);
    mc.player.setYaw(yawTo(mc.player.getEyePos(), target));
    mc.player.setPitch(pitchTo(mc.player.getEyePos(), target));
    mc.player.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
        mc.player.getYaw(), mc.player.getPitch(), mc.player.isOnGround(), mc.player.horizontalCollision));
    mc.interactionManager.attackEntity(mc.player, fireball);
    mc.player.swingHand(Hand.MAIN_HAND);
}

boolean hasAttachedFirework() {
    for (Entity entity : mc.world.getEntities()) {
        if (entity instanceof FireworkRocketEntity firework && firework.getOwner() == mc.player) return true;
    }
    return false;
}

void useFirework(boolean force) {
    int slot = findHotbar(Items.FIREWORK_ROCKET);
    if (slot < 0) {
        FindItemResult found = InvUtils.find(Items.FIREWORK_ROCKET);
        if (!found.found()) throw new IllegalStateException("没有烟花");
        InvUtils.move().from(found.slot()).toHotbar(1);
        slot = findHotbar(Items.FIREWORK_ROCKET);
    }
    if (slot < 0) throw new IllegalStateException("无法把烟花放到快捷栏");
    selectSlot(slot);
    mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
    if (!force) fireworkCooldown = 10;
}

boolean elytraNearlyBroken() {
    ItemStack chest = mc.player.getEquippedStack(EquipmentSlot.CHEST);
    return chest.isOf(Items.ELYTRA) && chest.getDamage() > chest.getMaxDamage() - 40;
}

BlockPos findPlaceSpot(BlockPos exclude) {
    BlockPos origin = mc.player.getBlockPos();
    for (int dx = -1; dx <= 1; dx++) {
        for (int dy = -1; dy <= 1; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos pos = origin.add(dx, dy, dz);
                if (exclude != null && pos.isWithinDistance(exclude, 1)) continue;
                if (!mc.world.getBlockState(pos).isAir() && !mc.world.getBlockState(pos).isReplaceable()) continue;
                if (!mc.world.getBlockState(pos.down()).isSolidBlock(mc.world, pos.down())) continue;
                if (!mc.world.getBlockState(pos.up()).isAir()) continue;
                return pos;
            }
        }
    }
    return null;
}

BlockPos findTakeoffSpot() {
    BlockPos center = mc.player.getBlockPos();
    for (int radius = 1; radius <= 5; radius++) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                BlockPos pos = center.add(dx, 0, dz);
                if (!mc.world.getBlockState(pos.down()).isSolidBlock(mc.world, pos.down())) continue;
                if (!mc.world.getBlockState(pos).getCollisionShape(mc.world, pos).isEmpty()
                    || !mc.world.getBlockState(pos.up()).getCollisionShape(mc.world, pos.up()).isEmpty()) continue;
                return pos;
            }
        }
    }
    return null;
}

boolean isEnderOpen() {
    return mc.player.currentScreenHandler instanceof GenericContainerScreenHandler handler
        && handler.getRows() == 6
        && enderPos != null
        && mc.world.getBlockState(enderPos).isOf(Blocks.ENDER_CHEST);
}

boolean isBoxOpen() {
    if (boxPos == null || !(mc.world.getBlockState(boxPos).getBlock() instanceof ShulkerBoxBlock)) return false;
    return mc.player.currentScreenHandler instanceof ShulkerBoxScreenHandler
        || mc.player.currentScreenHandler instanceof GenericContainerScreenHandler handler && handler.getRows() == 3;
}

int containerRows() {
    if (mc.player.currentScreenHandler instanceof GenericContainerScreenHandler handler) return handler.getRows();
    if (mc.player.currentScreenHandler instanceof ShulkerBoxScreenHandler) return 3;
    return -1;
}

int firstEmptyContainerSlot(int size) {
    for (int slot = 0; slot < size; slot++) {
        if (mc.player.currentScreenHandler.getSlot(slot).getStack().isEmpty()) return slot;
    }
    return -1;
}

int findBoxHotbarSlot() {
    for (int slot = 0; slot < 9; slot++) {
        ItemStack stack = mc.player.getInventory().getStack(slot);
        if (stack.isEmpty() || !isSupplyItem(stack.getItem()) && stack.getItem() != Items.ENDER_CHEST
            && stack.getItem() != Items.DIAMOND_PICKAXE && stack.getItem() != Items.NETHERITE_PICKAXE
            && stack.getItem() != Items.DIAMOND_SWORD && stack.getItem() != Items.NETHERITE_SWORD) return slot;
    }
    return -1;
}

int findNewShulkerSlot() {
    for (int slot = 0; slot < 36; slot++) {
        ItemStack stack = mc.player.getInventory().getStack(slot);
        if (!(stack.getItem() instanceof BlockItem blockItem) || !(blockItem.getBlock() instanceof ShulkerBoxBlock)) continue;
        if (stack.getCount() > shulkerSlotBaseline.getOrDefault(slot, 0)) return slot;
    }
    return -1;
}

boolean isShulkerStack(ItemStack stack) {
    return stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock;
}

int countShulkers() {
    int count = 0;
    for (int slot = 0; slot < 36; slot++) {
        ItemStack stack = mc.player.getInventory().getStack(slot);
        if (stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock) {
            count += stack.getCount();
        }
    }
    return count;
}

void prepareItemAt(BlockPos pos, int inventorySlot) {
    if (inventorySlot < 0) throw new IllegalStateException("物品不在快捷栏");
    selectSlot(inventorySlot);
    face(pos);
    supplyActionTick = tick;
}

void placeBlockAt(BlockPos pos) {
    BlockPos support = pos.down();
    Vec3d hitPos = Vec3d.ofCenter(support).add(0, 0.5, 0);
    BlockHitResult hit = new BlockHitResult(hitPos, Direction.UP, support, false);
    mc.player.swingHand(Hand.MAIN_HAND);
    ActionResult result = mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hit);
    if (!result.isAccepted()) throw new IllegalStateException("方块放置被拒绝");
}

BlockPos findNearbyFire() {
    BlockPos center = mc.player.getBlockPos();
    for (int dx = -3; dx <= 3; dx++) {
        for (int dy = -3; dy <= 3; dy++) {
            for (int dz = -3; dz <= 3; dz++) {
                BlockPos pos = center.add(dx, dy, dz);
                if (mc.world.getBlockState(pos).isOf(Blocks.FIRE)) return pos;
            }
        }
    }
    return null;
}

void attackBlock(BlockPos pos) {
    face(pos);
    mc.interactionManager.attackBlock(pos, Direction.UP);
}

void face(BlockPos pos) {
    Vec3d center = Vec3d.ofCenter(pos);
    mc.player.setYaw(yawTo(mc.player.getEyePos(), center));
    mc.player.setPitch(pitchTo(mc.player.getEyePos(), center));
    mc.player.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
        mc.player.getYaw(), mc.player.getPitch(), mc.player.isOnGround(), mc.player.horizontalCollision));
}

void interactBlock(BlockPos pos) {
    face(pos);
    BlockHitResult hit = new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false);
    mc.player.swingHand(Hand.MAIN_HAND);
    ActionResult result = mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hit);
    if (!result.isAccepted()) throw new IllegalStateException("方块交互被拒绝");
}

void selectSlot(int slot) {
    if (mc.player.getInventory().getSelectedSlot() == slot) return;
    mc.player.getInventory().setSelectedSlot(slot);
    mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
}

int findHotbar(Item item) {
    for (int slot = 0; slot < 9; slot++) {
        if (mc.player.getInventory().getStack(slot).isOf(item)) return slot;
    }
    return -1;
}

int countItem(Item item) {
    int count = 0;
    for (int slot = 0; slot < 36; slot++) {
        ItemStack stack = mc.player.getInventory().getStack(slot);
        if (stack.isOf(item)) count += stack.getCount();
    }
    if (mc.player.getOffHandStack().isOf(item)) count += mc.player.getOffHandStack().getCount();
    return count;
}

Item foodItem() {
    return switch (food.get()) {
        case GOLDEN_CARROT -> Items.GOLDEN_CARROT;
        case GOLDEN_APPLE -> Items.GOLDEN_APPLE;
        case ENCHANTED_GOLDEN_APPLE -> Items.ENCHANTED_GOLDEN_APPLE;
        case COOKED_BEEF -> Items.COOKED_BEEF;
        case COOKED_PORKCHOP -> Items.COOKED_PORKCHOP;
        case COOKED_CHICKEN -> Items.COOKED_CHICKEN;
    };
}

boolean hasAirBubble(BlockPos pos) {
    for (int dx = -1; dx <= 1; dx++) {
        for (int dy = -1; dy <= 1; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!mc.world.getBlockState(pos.add(dx, dy, dz)).isAir()) return false;
            }
        }
    }
    return true;
}

void releaseKeys() {
    if (mc.options == null) return;
    mc.options.forwardKey.setPressed(false);
    mc.options.jumpKey.setPressed(false);
    mc.options.useKey.setPressed(false);
    mc.options.sneakKey.setPressed(false);
}

static double horizontalDistance(Vec3d a, Vec3d b) {
    double dx = a.x - b.x;
    double dz = a.z - b.z;
    return Math.sqrt(dx * dx + dz * dz);
}

static HellFlightLogic.Vec vec(Vec3d value) {
    return new HellFlightLogic.Vec(value.x, value.y, value.z);
}

static float yawTo(Vec3d from, Vec3d to) {
    return HellFlightLogic.yawTo(vec(from), vec(to));
}

static float pitchTo(Vec3d from, Vec3d to) {
    return HellFlightLogic.pitchTo(vec(from), vec(to));
}

void info(String message) {
    super.info("【地狱飞行】" + message);
}

void warning(String message) {
    super.warning("【地狱飞行】" + message);
}

void error(String message) {
    super.error("【地狱飞行】" + message);
}

void updateStatusWidgets() {
    if (statusLabel == null) return;
    double remaining = destination == null || mc.player == null
        ? 0 : horizontalDistance(mc.player.getEntityPos(), destination);
    double seconds = Math.max(1.0 / 20.0, totalTicks / 20.0);
    double averageSpeed = distanceTraveled / seconds;
    statusLabel.set(machine.statusText());
    segmentLabel.set(String.valueOf(machine.segment() + 1));
    distanceLabel.set(HellFlightLogic.formatDistance(distanceTraveled));
    remainingLabel.set(HellFlightLogic.formatDistance(remaining));
    speedLabel.set(String.format(Locale.CHINA, "%.1f 格/秒", averageSpeed));
    etaLabel.set(averageSpeed < 0.1 ? "未知" : HellFlightLogic.formatDuration((int) (remaining / averageSpeed * 20)));
}
    abstract boolean isSupplyItem(Item item);
}
