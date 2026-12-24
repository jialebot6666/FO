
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

public abstract class ElytraCollectorMove extends ElytraCollectorCount {
    protected ElytraCollectorMove(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** 烟花耗尽：中止巡航，切到补给降落。 */
void enterSupplyLanding() {
    if (this.state == State.SUPPLY_LANDING) {
        return;
    }
    if (++this.supplyFailCount > 2) {
        this.warning("烟花多次补给后仍不足，停止任务 (请检查末影箱烟花库存).", new Object[0]);
        this.stopTask("烟花补给失败，停止任务.");
        return;
    }
    this.fuelEmpty = true;
    this.pullUpActive = false;
    this.pullUpTick = 0;
    this.supplySpot = null;
    this.landingRecover = false;
    this.state = State.SUPPLY_LANDING;
    this.stateTick = 0;
    this.info("烟花剩余 " + this.countFireworks() + " 发，判定燃料耗尽，改为缓降寻找陆地补给.", new Object[0]);
    PathManagers.get().stop();
}

/** 补给降落：缓降找最近已加载的陆地，落地后走存储会话补货。 */
void onSupplyLanding() {
    if (this.mc.player.isOnGround()) {
        this.info("燃料耗尽: 已落地，开始从末影箱补给.", new Object[0]);
        this.fuelEmpty = false;
        this.supplyLandingResume = true;
        this.supplySpot = null;
        this.releaseForward();
        PathManagers.get().stop();
        this.dumpNeeded = false;
        this.resupplyNeeded = true;
        this.storagePhase = StoragePhase.PLACE_EC;
        this.storageTick = 0;
        this.ecPos = null;
        this.boxPos = null;
        this.boxInventorySlot = -1;
        this.boxFromInventory = false;
        this.supplyScanStart = 0;
        this.supplyPauseDump = false;
        this.resupplyRescan = false;
        return;
    }
    if (!this.mc.player.isGliding()) {
        this.mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket(this.mc.player, net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket.Mode.START_FALL_FLYING));
        return;
    }
    if (this.stateTick % 40 == 0 || this.supplySpot == null) {
        this.supplySpot = this.findLandingSpotAhead();
    }
    if (this.supplySpot != null) {
        this.rotateTo(this.yawTowards(this.supplySpot), 30.0f);
    } else {
        this.rotateTo(this.mc.player.getYaw(), 20.0f);
    }
    this.mc.options.forwardKey.setPressed(true);
}

/** 沿当前朝向向前扫 160 格，找第一处已加载且有地表的落点。 */
net.minecraft.util.math.BlockPos findLandingSpotAhead() {
    double yawRad = Math.toRadians((double)this.mc.player.getYaw());
    double dx = -Math.sin(yawRad);
    double dz = Math.cos(yawRad);
    for (int d = 0; d <= 160; d += 8) {
        int x = (int)Math.floor(this.mc.player.getX() + dx * (double)d);
        int z = (int)Math.floor(this.mc.player.getZ() + dz * (double)d);
        if (!this.mc.world.getChunkManager().isChunkLoaded(x >> 4, z >> 4)) {
            continue;
        }
        int top = this.mc.world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, x, z);
        if (top >= 30) {
            return new net.minecraft.util.math.BlockPos(x, top, z);
        }
    }
    return null;
}

void releaseForward() {
    this.mc.options.forwardKey.setPressed(false);
}

void faceDirection(net.minecraft.util.math.Direction d) {
    float yaw = switch (d) {
        case net.minecraft.util.math.Direction.SOUTH -> 0.0f;
        case net.minecraft.util.math.Direction.WEST -> 90.0f;
        case net.minecraft.util.math.Direction.NORTH -> 180.0f;
        case net.minecraft.util.math.Direction.EAST -> -90.0f;
        default -> 0.0f;
    };
    this.rotateFastTo(yaw, this.mc.player.getPitch());
}

float yawTowards(net.minecraft.util.math.BlockPos pos) {
    double dx = (double)pos.getX() + 0.5 - this.mc.player.getX();
    double dz = (double)pos.getZ() + 0.5 - this.mc.player.getZ();
    return (float)Math.toDegrees(Math.atan2(-dx, dz));
}

double horizontalDistance(net.minecraft.util.math.BlockPos pos) {
    double dx = (double)pos.getX() + 0.5 - this.mc.player.getX();
    double dz = (double)pos.getZ() + 0.5 - this.mc.player.getZ();
    return Math.sqrt(dx * dx + dz * dz);
}

// ===== 防卡区块 + 俯仰平滑（内嵌自 Ying 0.7.2 Pitch40Fly）=====

/** 面向方向上前方最近未加载区块的距离；-1 表示前方全部已加载 */
double distanceToUnloadedAhead() {
    float yaw = this.mc.player.getYaw();
    double rad = Math.toRadians(yaw);
    double dirX = -Math.sin(rad);
    double dirZ = Math.cos(rad);
    double px = this.mc.player.getX();
    double pz = this.mc.player.getZ();
    int max = Math.max(this.chunkLookahead.get() + 32, 192);
    for (int d = 0; d <= max; d++) {
        int bx = (int) Math.floor(px + dirX * d);
        int bz = (int) Math.floor(pz + dirZ * d);
        if (!this.mc.world.getChunkManager().isChunkLoaded(bx >> 4, bz >> 4)) return d;
    }
    return -1;
}

/** 防卡状态机：前方未加载区块太近就强制爬升，满足最短时长 + 连续 3 tick 余量才恢复 */
void updateAntiChunkClimb(net.minecraft.util.math.BlockPos lp) {
    if (!this.antiChunkClimb.get()) {
        this.antiClimbActive = false;
        this.antiClimbTicks = 0;
        this.antiClearStreak = 0;
        return;
    }
    // 接近降落点 (48 格内) 不做防卡，否则会被迫拉升导致无法降落
    if (this.horizontalDistance(lp) <= 48.0) {
        this.antiClimbActive = false;
        this.antiClimbTicks = 0;
        this.antiClearStreak = 0;
        return;
    }
    double ahead = this.distanceToUnloadedAhead();
    if (this.antiClimbActive) {
        ++this.antiClimbTicks;
        boolean clear = ahead < 0.0 || ahead > (double)(this.chunkLookahead.get() + this.resumeMargin.get());
        this.antiClearStreak = clear ? this.antiClearStreak + 1 : 0;
        this.climbing = true;
        if (this.antiClimbTicks >= this.minClimbTicks.get() && this.antiClearStreak >= 3) {
            this.antiClimbActive = false;
            this.antiClimbTicks = 0;
            this.antiClearStreak = 0;
            this.debugLog("前方区块已加载，结束防卡拉升，恢复 俯冲巡航 飞行.");
        }
    } else if (ahead >= 0.0 && ahead <= (double)this.chunkLookahead.get()) {
        this.antiClimbActive = true;
        this.antiClimbTicks = 0;
        this.antiClearStreak = 0;
        this.climbing = true;
        this.debugLog("前方 " + String.format("%.0f", ahead) + " 格有未加载区块 (阈值 " + this.chunkLookahead.get() + ")，触发拉升.");
    }
}

/** 绕圈扫图 yaw：视角垂直于「中心点→当前位置」连线（内嵌自 Ying 0.7.2 ScanSweep） */
float sweepYaw() {
    double dx = this.mc.player.getX() - ((double)this.sweepCenterX.get() + 0.5);
    double dz = this.mc.player.getZ() - ((double)this.sweepCenterZ.get() + 0.5);
    if (dx * dx + dz * dz < 1.0E-6) {
        return this.mc.player.getYaw();
    }
    float lineYaw = (float)Math.toDegrees(Math.atan2(-dx, dz));
    float perpYaw = lineYaw + (this.sweepSide.get() == SweepSide.LEFT ? -90.0f : 90.0f);
    return perpYaw + this.sweepOffset.get().floatValue();
}

/** 角速度限幅逼近目标角 */
static float stepToward(float current, float target, float speed) {
    float d = target - current;
    if (Math.abs(d) <= speed) return target;
    return current + Math.signum(d) * speed;
}

void rotateTo(float targetYaw, float targetPitch) {
    this.mc.player.setYaw(ElytraCollector.stepAngle(this.mc.player.getYaw(), targetYaw, (this.yawSpeed.get()).floatValue()));
    this.mc.player.setPitch(ElytraCollector.stepAngle(this.mc.player.getPitch(), targetPitch, (this.pitchSpeed.get()).floatValue()));
}

void rotateFastTo(float targetYaw, float targetPitch) {
    float speed = (this.yawSpeed.get()).floatValue();
    this.mc.player.setYaw(ElytraCollector.stepAngle(this.mc.player.getYaw(), targetYaw, speed));
    this.mc.player.setPitch(ElytraCollector.stepAngle(this.mc.player.getPitch(), targetPitch, speed));
}

static float stepAngle(float current, float target, float speed) {
    float d;
    for (d = target - current; d > 180.0f; d -= 360.0f) {
    }
    while (d < -180.0f) {
        d += 360.0f;
    }
    if (Math.abs(d) <= speed) {
        return target;
    }
    return current + Math.signum(d) * speed;
}

static boolean isDragonHead(net.minecraft.block.BlockState state) {
    String id = net.minecraft.registry.Registries.BLOCK.getId(state.getBlock()).getPath();
    return id.equals("dragon_head") || id.equals("dragon_wall_head");
}

DragonHead findDragonHead(net.minecraft.util.math.BlockPos center, int radius, int yRange) {
    net.minecraft.util.math.BlockPos.Mutable pos = new net.minecraft.util.math.BlockPos.Mutable();
    for (int dx = -radius; dx <= radius; ++dx) {
        for (int dz = -radius; dz <= radius; ++dz) {
            for (int dy = -yRange; dy <= yRange; ++dy) {
                pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                net.minecraft.block.BlockState s = this.mc.world.getBlockState((net.minecraft.util.math.BlockPos)pos);
                if (!ElytraCollector.isDragonHead(s)) continue;
                net.minecraft.util.math.Direction facing = s.contains((net.minecraft.state.property.Property)net.minecraft.state.property.Properties.FACING) ? (net.minecraft.util.math.Direction)s.get((net.minecraft.state.property.Property)net.minecraft.state.property.Properties.FACING) : net.minecraft.util.math.Direction.NORTH;
                return new DragonHead(pos.toImmutable(), facing);
            }
        }
    }
    return null;
}

net.minecraft.entity.decoration.ItemFrameEntity getNearestItemFrame(double reach) {
    net.minecraft.util.math.Box box = this.mc.player.getBoundingBox().expand(reach);
    net.minecraft.entity.decoration.ItemFrameEntity best = null;
    double bestD = Double.MAX_VALUE;
    for (net.minecraft.entity.Entity entity : this.mc.world.getOtherEntities((net.minecraft.entity.Entity)this.mc.player, box, e -> true)) {
        net.minecraft.entity.decoration.ItemFrameEntity frame;
        double d;
        if (!(entity instanceof net.minecraft.entity.decoration.ItemFrameEntity) || !((d = (frame = (net.minecraft.entity.decoration.ItemFrameEntity)entity).squaredDistanceTo((net.minecraft.entity.Entity)this.mc.player)) < bestD)) continue;
        bestD = d;
        best = frame;
    }
    return best;
}

/** 在目标点周围 radius 格内找展示框：优先持有鞘翅的，其次取最近（解决种子坐标 ±1 偏差扫不到） */
net.minecraft.entity.decoration.ItemFrameEntity findFrameNear(net.minecraft.util.math.BlockPos pos, double radius) {
    net.minecraft.util.math.Box box = new net.minecraft.util.math.Box(pos).expand(radius);
    net.minecraft.entity.decoration.ItemFrameEntity best = null;
    double bestD = Double.MAX_VALUE;
    net.minecraft.entity.decoration.ItemFrameEntity fallback = null;
    double fallbackD = Double.MAX_VALUE;
    for (net.minecraft.entity.Entity entity : this.mc.world.getOtherEntities(null, box, e -> e instanceof net.minecraft.entity.decoration.ItemFrameEntity)) {
        if (!(entity instanceof net.minecraft.entity.decoration.ItemFrameEntity)) continue;
        net.minecraft.entity.decoration.ItemFrameEntity frame = (net.minecraft.entity.decoration.ItemFrameEntity)entity;
        double d = frame.squaredDistanceTo((double)pos.getX() + 0.5, (double)pos.getY() + 0.5, (double)pos.getZ() + 0.5);
        if (frame.getHeldItemStack().getItem() == net.minecraft.item.Items.ELYTRA) {
            if (d < bestD) {
                bestD = d;
                best = frame;
            }
        } else if (d < fallbackD) {
            fallbackD = d;
            fallback = frame;
        }
    }
    return best != null ? best : fallback;
}

net.minecraft.entity.decoration.ItemFrameEntity findFrameAt(net.minecraft.util.math.BlockPos pos) {
    for (net.minecraft.entity.Entity entity : this.mc.world.getOtherEntities(null, new net.minecraft.util.math.Box(pos), e -> e instanceof net.minecraft.entity.decoration.ItemFrameEntity)) {
        if (!(entity instanceof net.minecraft.entity.decoration.ItemFrameEntity)) continue;
        net.minecraft.entity.decoration.ItemFrameEntity frame = (net.minecraft.entity.decoration.ItemFrameEntity)entity;
        return frame;
    }
    return null;
}

boolean hasShulkerAtGuard() {
    if (this.waypoints == null) {
        return false;
    }
    net.minecraft.util.math.Box box = new net.minecraft.util.math.Box(this.waypoints.guard());
    for (net.minecraft.entity.Entity entity : this.mc.world.getOtherEntities(null, box, e -> e.getType() == net.minecraft.entity.EntityType.SHULKER)) {
        if (!entity.getBlockPos().equals(this.waypoints.guard())) continue;
        return true;
    }
    return false;
}

net.minecraft.entity.ItemEntity findDroppedElytra() {
    net.minecraft.util.math.Box box = this.mc.player.getBoundingBox().expand(32.0);
    net.minecraft.entity.ItemEntity best = null;
    double bestD = Double.MAX_VALUE;
    for (net.minecraft.entity.Entity entity : this.mc.world.getOtherEntities((net.minecraft.entity.Entity)this.mc.player, box, e -> true)) {
        double d;
        net.minecraft.entity.ItemEntity item;
        if (!(entity instanceof net.minecraft.entity.ItemEntity) || (item = (net.minecraft.entity.ItemEntity)entity).getStack().getItem() != net.minecraft.item.Items.ELYTRA || !((d = item.squaredDistanceTo((net.minecraft.entity.Entity)this.mc.player)) < bestD)) continue;
        bestD = d;
        best = item;
    }
    return best;
}

boolean hasElytraInInventory() {
    return this.findFullDurabilityElytraSlot() != -1 || this.findAnyElytraSlot() != -1;
}

boolean hasElytraEquipped() {
    return this.mc.player.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST).getItem() == net.minecraft.item.Items.ELYTRA;
}

int findAnyElytraSlot() {
    for (int i = 0; i < this.mc.player.getInventory().size(); ++i) {
        if (((net.minecraft.item.ItemStack)this.mc.player.getInventory().getStack(i)).getItem() != net.minecraft.item.Items.ELYTRA) continue;
        return i;
    }
    return -1;
}

int findFullDurabilityElytraSlot() {
    for (int i = 0; i < this.mc.player.getInventory().size(); ++i) {
        net.minecraft.item.ItemStack s = (net.minecraft.item.ItemStack)this.mc.player.getInventory().getStack(i);
        if (s.getItem() != net.minecraft.item.Items.ELYTRA || s.getDamage() != 0) continue;
        return i;
    }
    return -1;
}

long parseSeed(String s) {
    if (s == null || s.equals("0") || s.isEmpty()) {
        if (this.mc.getServer() != null) {
            return this.mc.getServer().getOverworld().getSeed();
        }
        return 0L;
    }
    try {
        return Long.parseLong(s);
    }
    catch (NumberFormatException e) {
        return s.hashCode();
    }
}
    abstract void stopTask(String reason);
}
