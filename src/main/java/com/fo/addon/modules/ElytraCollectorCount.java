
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

public abstract class ElytraCollectorCount extends ElytraCollectorInteract {
    protected ElytraCollectorCount(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

List<net.minecraft.util.math.BlockPos> findPlaceSpots(net.minecraft.util.math.BlockPos exclude) {
    return this.findPlaceSpotsAt(this.mc.player.getBlockPos(), exclude);
}

List<net.minecraft.util.math.BlockPos> findPlaceSpotsAt(net.minecraft.util.math.BlockPos center, net.minecraft.util.math.BlockPos exclude) {
    ArrayList<net.minecraft.util.math.BlockPos> out = new ArrayList<net.minecraft.util.math.BlockPos>();
    net.minecraft.util.math.BlockPos.Mutable m = new net.minecraft.util.math.BlockPos.Mutable();
    for (int dx = -2; dx <= 2; ++dx) {
        for (int dz = -2; dz <= 2; ++dz) {
            for (int dy = 0; dy <= 2; ++dy) {
                net.minecraft.block.BlockState s;
                m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                if (exclude != null && Math.abs(m.getX() - exclude.getX()) <= 1 && Math.abs(m.getZ() - exclude.getZ()) <= 1 && Math.abs(m.getY() - exclude.getY()) <= 1 || !(s = this.mc.world.getBlockState((net.minecraft.util.math.BlockPos)m)).isReplaceable() || !this.mc.world.getBlockState(m.down()).isSolidBlock((net.minecraft.world.BlockView)this.mc.world, m.down())) continue;
                out.add(m.toImmutable());
            }
        }
    }
    out.sort(Comparator.comparingDouble(p -> this.mc.player.squaredDistanceTo((double)p.getX() + 0.5, (double)p.getY() + 0.5, (double)p.getZ() + 0.5)));
    return out;
}

List<net.minecraft.util.math.BlockPos> findBoxPlaceSpots(net.minecraft.util.math.BlockPos exclude) {
    ArrayList<net.minecraft.util.math.BlockPos> out = new ArrayList<net.minecraft.util.math.BlockPos>();
    net.minecraft.util.math.BlockPos.Mutable m = new net.minecraft.util.math.BlockPos.Mutable();
    net.minecraft.util.math.BlockPos center = this.mc.player.getBlockPos();
    for (int dx = -2; dx <= 2; ++dx) {
        for (int dz = -2; dz <= 2; ++dz) {
            for (int dy = 0; dy <= 2; ++dy) {
                m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                if (exclude != null && Math.abs(m.getX() - exclude.getX()) <= 1 && Math.abs(m.getZ() - exclude.getZ()) <= 1 && Math.abs(m.getY() - exclude.getY()) <= 1 || !this.mc.world.getBlockState((net.minecraft.util.math.BlockPos)m).isReplaceable() || !this.mc.world.getBlockState(m.up()).isSolidBlock((net.minecraft.world.BlockView)this.mc.world, m.up())) continue;
                out.add(m.toImmutable());
            }
        }
    }
    out.sort(Comparator.comparingDouble(p -> this.mc.player.squaredDistanceTo((double)p.getX() + 0.5, (double)p.getY() + 0.5, (double)p.getZ() + 0.5)));
    return out;
}

List<net.minecraft.util.math.BlockPos> findBoxFloorSpots(net.minecraft.util.math.BlockPos exclude) {
    ArrayList<net.minecraft.util.math.BlockPos> out = new ArrayList<net.minecraft.util.math.BlockPos>();
    net.minecraft.util.math.BlockPos.Mutable m = new net.minecraft.util.math.BlockPos.Mutable();
    net.minecraft.util.math.BlockPos center = this.mc.player.getBlockPos();
    for (int dx = -2; dx <= 2; ++dx) {
        for (int dz = -2; dz <= 2; ++dz) {
            for (int dy = 0; dy <= 2; ++dy) {
                m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                if (exclude != null && Math.abs(m.getX() - exclude.getX()) <= 1 && Math.abs(m.getZ() - exclude.getZ()) <= 1 && Math.abs(m.getY() - exclude.getY()) <= 1 || !this.mc.world.getBlockState((net.minecraft.util.math.BlockPos)m).isReplaceable() || !this.mc.world.getBlockState(m.down()).isSolidBlock((net.minecraft.world.BlockView)this.mc.world, m.down()) || !this.mc.world.getBlockState(m.up()).isReplaceable()) continue;
                out.add(m.toImmutable());
            }
        }
    }
    out.sort(Comparator.comparingDouble(p -> this.mc.player.squaredDistanceTo((double)p.getX() + 0.5, (double)p.getY() + 0.5, (double)p.getZ() + 0.5)));
    return out;
}

net.minecraft.entity.ItemEntity findItemEntityNear(net.minecraft.util.math.BlockPos pos, double radius) {
    net.minecraft.util.math.Box box = new net.minecraft.util.math.Box(pos).expand(radius);
    net.minecraft.entity.ItemEntity best = null;
    double bestD = Double.MAX_VALUE;
    for (net.minecraft.entity.Entity entity : this.mc.world.getOtherEntities(null, box, e -> true)) {
        net.minecraft.entity.ItemEntity item;
        double d;
        if (!(entity instanceof net.minecraft.entity.ItemEntity) || !((d = (item = (net.minecraft.entity.ItemEntity)entity).squaredDistanceTo((double)pos.getX() + 0.5, (double)pos.getY() + 0.5, (double)pos.getZ() + 0.5)) < bestD)) continue;
        bestD = d;
        best = item;
    }
    return best;
}

List<SupplyRule> parseSupplies() {
    ArrayList<SupplyRule> out = new ArrayList<SupplyRule>();
    for (String entry : (List<String>)this.supplies.get()) {
        String[] p = entry.split(";");
        if (p.length < 3) {
            this.warning("物资配置格式错误: " + entry, new Object[0]);
            continue;
        }
        net.minecraft.util.Identifier id = net.minecraft.util.Identifier.tryParse((String)p[0].trim());
        if (id == null) {
            this.warning("未知物品: " + p[0], new Object[0]);
            continue;
        }
        net.minecraft.item.Item supplyItem = net.minecraft.registry.Registries.ITEM.get(id);
        if (supplyItem == net.minecraft.item.Items.AIR) {
            this.warning("未知物品: " + p[0], new Object[0]);
            continue;
        }
        try {
            out.add(new SupplyRule(supplyItem, Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim())));
        }
        catch (NumberFormatException e) {
            this.warning("物资数量格式错误: " + entry, new Object[0]);
        }
    }
    return out;
}

boolean anyDeficit() {
    for (SupplyRule r : this.parseSupplies()) {
        if (this.countItem(r.item()) >= r.min()) continue;
        return true;
    }
    return false;
}

boolean needsItem(net.minecraft.item.Item item) {
    for (SupplyRule r : this.parseSupplies()) {
        if (r.item() != item || this.countItem(item) >= r.batch()) continue;
        return true;
    }
    return false;
}

int countItem(net.minecraft.item.Item item) {
    int n = 0;
    for (int i = 0; i < 36; ++i) {
        net.minecraft.item.ItemStack st = (net.minecraft.item.ItemStack)this.mc.player.getInventory().getStack(i);
        if (st.getItem() != item) continue;
        n += st.getCount();
    }
    return n;
}

int countElytraMain() {
    return this.countItem(net.minecraft.item.Items.ELYTRA);
}

int countBoxes() {
    int n = 0;
    for (int i = 0; i < 36; ++i) {
        if (!this.isShulkerBox((net.minecraft.item.ItemStack)this.mc.player.getInventory().getStack(i))) continue;
        ++n;
    }
    return n;
}

int findItemSlot(net.minecraft.item.Item item) {
    for (int i = 0; i < 36; ++i) {
        if (((net.minecraft.item.ItemStack)this.mc.player.getInventory().getStack(i)).getItem() != item) continue;
        return i;
    }
    return -1;
}

int findSilkTouchSlot() {
    net.minecraft.registry.Registry reg = this.mc.world.getRegistryManager().getOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT);
    net.minecraft.registry.entry.RegistryEntry entry = reg.getEntry(((net.minecraft.enchantment.Enchantment)reg.get(net.minecraft.enchantment.Enchantments.SILK_TOUCH)));
    for (int i = 0; i < 36; ++i) {
        net.minecraft.item.ItemStack st = (net.minecraft.item.ItemStack)this.mc.player.getInventory().getStack(i);
        if (net.minecraft.enchantment.EnchantmentHelper.getLevel((net.minecraft.registry.entry.RegistryEntry)entry, (net.minecraft.item.ItemStack)st) <= 0) continue;
        return i;
    }
    return -1;
}

int findBackpackShulkerBox() {
    for (int i = 0; i < 36; ++i) {
        if (!this.isShulkerBox((net.minecraft.item.ItemStack)this.mc.player.getInventory().getStack(i))) continue;
        return i;
    }
    return -1;
}

int freeSlots() {
    int n = 0;
    for (int i = 0; i < 36; ++i) {
        if (!((net.minecraft.item.ItemStack)this.mc.player.getInventory().getStack(i)).isEmpty()) continue;
        ++n;
    }
    return n;
}

boolean reached(net.minecraft.util.math.BlockPos pos, double tolerance) {
    double dz;
    if (this.stateTick < 6) {
        return false;
    }
    if (PathManagers.get().isPathing()) {
        return false;
    }
    double dx = this.mc.player.getX() - ((double)pos.getX() + 0.5);
    return dx * dx + (dz = this.mc.player.getZ() - ((double)pos.getZ() + 0.5)) * dz <= tolerance * tolerance;
}

float endIslandHeightValue(int x, int z) {
    int i = x / 2;
    int j = z / 2;
    int k = x % 2;
    int l = z % 2;
    float f = 100.0f - (float)Math.sqrt((double)x * (double)x + (double)z * (double)z) * 8.0f;
    f = ElytraCollector.clampIsland(f);
    for (int rx = -12; rx <= 12; ++rx) {
        for (int rz = -12; rz <= 12; ++rz) {
            long k1 = i + rx;
            long l1 = j + rz;
            if (this.islandNoise == null || k1 * k1 + l1 * l1 <= 4096L || !(this.islandNoise.sample2D(k1, l1) < (double)-0.9f)) continue;
            float f1 = (Math.abs((float)k1) * 3439.0f + Math.abs((float)l1) * 147.0f) % 13.0f + 9.0f;
            float f2 = k - rx * 2;
            float f3 = l - rz * 2;
            float f4 = 100.0f - (float)Math.sqrt(f2 * f2 + f3 * f3) * f1;
            f4 = ElytraCollector.clampIsland(f4);
            f = Math.max(f, f4);
        }
    }
    return f;
}

static float clampIsland(float value) {
    if (value < -100.0f) {
        return -100.0f;
    }
    return Math.min(value, 80.0f);
}

double endIslandDensity(int blockX, int blockZ) {
    return ((double)this.endIslandHeightValue(blockX / 8, blockZ / 8) - 8.0) / 128.0;
}

boolean isEndCityBiome(int chunkX, int chunkZ) {
    int blockX = chunkX * 16 + 8;
    long sx = blockX >> 4;
    int blockZ = chunkZ * 16 + 8;
    long sz = blockZ >> 4;
    if (sx * sx + sz * sz <= 4096L) {
        return false;
    }
    return this.endIslandDensity(blockX, blockZ) >= -0.0625;
}

boolean cityTerrainHigh() {
    int[][] cols;
    int chunkX = this.current.chunk().getX();
    int chunkZ = this.current.chunk().getZ();
    ChunkRand r = new ChunkRand();
    r.setSeed(this.worldSeed);
    long a = r.nextLong();
    long b = r.nextLong();
    r.setSeed((long)chunkX * a ^ (long)chunkZ * b ^ this.worldSeed);
    BlockRotation rotation = BlockRotation.getRandom(r);
    int xOff = 5;
    int zOff = 5;
    if (rotation == BlockRotation.CLOCKWISE_90) {
        xOff = -5;
    } else if (rotation == BlockRotation.CLOCKWISE_180) {
        xOff = -5;
        zOff = -5;
    } else if (rotation == BlockRotation.COUNTERCLOCKWISE_90) {
        zOff = -5;
    }
    int posX = (chunkX << 4) + 7;
    int posZ = (chunkZ << 4) + 7;
    for (int[] c : cols = new int[][]{{posX, posZ}, {posX, posZ + zOff}, {posX + xOff, posZ}, {posX + xOff, posZ + zOff}}) {
        if (this.mc.world.getChunkManager().isChunkLoaded(c[0] >> 4, c[1] >> 4)) continue;
        return true;
    }
    int h1 = this.mc.world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, cols[0][0], cols[0][1]);
    int h2 = this.mc.world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, cols[1][0], cols[1][1]);
    int h3 = this.mc.world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, cols[2][0], cols[2][1]);
    int h4 = this.mc.world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, cols[3][0], cols[3][1]);
    int min = Math.min(Math.min(h1, h2), Math.min(h3, h4));
    if ((this.debugSetting.get()).booleanValue()) {
        this.debugLog("城=(" + chunkX + "," + chunkZ + ") 旋转=" + String.valueOf(rotation) + " 最小=" + min);
        this.debugColumn(posX, posZ, h1);
        this.debugColumn(posX, posZ + zOff, h2);
        this.debugColumn(posX + xOff, posZ, h3);
        this.debugColumn(posX + xOff, posZ + zOff, h4);
    }
    return min >= 60;
}

void debugColumn(int x, int z, int realHeight) {
    float rawF = this.endIslandHeightValue(x / 8, z / 8);
    double e = ((double)rawF - 8.0) / 128.0;
    int vanilla = this.vanillaWorldSurfaceWg(x, z);
    this.debugLog("列(" + x + "," + z + ") 实际=" + realHeight + " 原版=" + vanilla + " E=" + String.format("%.4f", e) + " 原始=" + String.format("%.1f", Float.valueOf(rawF)));
}

int vanillaWorldSurfaceWg(int x, int z) {
    if (this.base3dNoise == null) {
        return 0;
    }
    int x0 = Math.floorDiv(x, 4) * 4;
    int z0 = Math.floorDiv(z, 4) * 4;
    double xf = (double)(x - x0) / 4.0;
    double zf = (double)(z - z0) / 4.0;
    double e00 = ((double)this.endIslandHeightValue(x0 / 8, z0 / 8) - 8.0) / 128.0;
    double e10 = ((double)this.endIslandHeightValue((x0 + 4) / 8, z0 / 8) - 8.0) / 128.0;
    double e01 = ((double)this.endIslandHeightValue(x0 / 8, (z0 + 4) / 8) - 8.0) / 128.0;
    double e11 = ((double)this.endIslandHeightValue((x0 + 4) / 8, (z0 + 4) / 8) - 8.0) / 128.0;
    double n00 = this.base3dNoise.sample((net.minecraft.world.gen.densityfunction.DensityFunction.NoisePos)new net.minecraft.world.gen.densityfunction.DensityFunction.UnblendedNoisePos(x0, 256, z0));
    double n10 = this.base3dNoise.sample((net.minecraft.world.gen.densityfunction.DensityFunction.NoisePos)new net.minecraft.world.gen.densityfunction.DensityFunction.UnblendedNoisePos(x0 + 4, 256, z0));
    double n01 = this.base3dNoise.sample((net.minecraft.world.gen.densityfunction.DensityFunction.NoisePos)new net.minecraft.world.gen.densityfunction.DensityFunction.UnblendedNoisePos(x0, 256, z0 + 4));
    double n11 = this.base3dNoise.sample((net.minecraft.world.gen.densityfunction.DensityFunction.NoisePos)new net.minecraft.world.gen.densityfunction.DensityFunction.UnblendedNoisePos(x0 + 4, 256, z0 + 4));
    for (int cell = 63; cell >= 0; --cell) {
        int yb = cell * 4;
        double b00 = this.base3dNoise.sample((net.minecraft.world.gen.densityfunction.DensityFunction.NoisePos)new net.minecraft.world.gen.densityfunction.DensityFunction.UnblendedNoisePos(x0, yb, z0));
        double b10 = this.base3dNoise.sample((net.minecraft.world.gen.densityfunction.DensityFunction.NoisePos)new net.minecraft.world.gen.densityfunction.DensityFunction.UnblendedNoisePos(x0 + 4, yb, z0));
        double b01 = this.base3dNoise.sample((net.minecraft.world.gen.densityfunction.DensityFunction.NoisePos)new net.minecraft.world.gen.densityfunction.DensityFunction.UnblendedNoisePos(x0, yb, z0 + 4));
        double b11 = this.base3dNoise.sample((net.minecraft.world.gen.densityfunction.DensityFunction.NoisePos)new net.minecraft.world.gen.densityfunction.DensityFunction.UnblendedNoisePos(x0 + 4, yb, z0 + 4));
        double c000 = ElytraCollector.endSlide(e00 + b00, yb);
        double c010 = ElytraCollector.endSlide(e00 + n00, yb + 4);
        double c100 = ElytraCollector.endSlide(e10 + b10, yb);
        double c110 = ElytraCollector.endSlide(e10 + n10, yb + 4);
        double c001 = ElytraCollector.endSlide(e01 + b01, yb);
        double c011 = ElytraCollector.endSlide(e01 + n01, yb + 4);
        double c101 = ElytraCollector.endSlide(e11 + b11, yb);
        double c111 = ElytraCollector.endSlide(e11 + n11, yb + 4);
        for (int y = yb + 3; y >= yb; --y) {
            double c;
            double yf = (double)(y - yb) / 4.0;
            double x0z0 = c000 + yf * (c010 - c000);
            double x1z0 = c100 + yf * (c110 - c100);
            double z0v = x0z0 + xf * (x1z0 - x0z0);
            double x0z1 = c001 + yf * (c011 - c001);
            double x1z1 = c101 + yf * (c111 - c101);
            double z1v = x0z1 + xf * (x1z1 - x0z1);
            double v = z0v + zf * (z1v - z0v);
            double d = 0.64 * v;
            c = d < -1.0 ? -1.0 : (d > 1.0 ? 1.0 : d);
            double d2 = c;
            if (!(c / 2.0 - c * c * c / 24.0 > 0.0)) continue;
            return y + 1;
        }
        n00 = b00;
        n10 = b10;
        n01 = b01;
        n11 = b11;
    }
    return 0;
}

static double endSlide(double f, int y) {
    double top = y <= 56 ? 1.0 : (y >= 312 ? 0.0 : (312.0 - (double)y) / 256.0);
    double middle = -23.4375 + top * (f + 23.4375);
    double bottom = y <= 4 ? 0.0 : (y >= 32 ? 1.0 : ((double)y - 4.0) / 28.0);
    return -0.234375 + bottom * (middle + 0.234375);
}

boolean vanillaCityTerrainOk(int chunkX, int chunkZ) {
    ChunkRand r = new ChunkRand();
    r.setSeed(this.worldSeed);
    long a = r.nextLong();
    long b = r.nextLong();
    r.setSeed((long)chunkX * a ^ (long)chunkZ * b ^ this.worldSeed);
    BlockRotation rotation = BlockRotation.getRandom(r);
    int xOff = 5;
    int zOff = 5;
    if (rotation == BlockRotation.CLOCKWISE_90) {
        xOff = -5;
    } else if (rotation == BlockRotation.CLOCKWISE_180) {
        xOff = -5;
        zOff = -5;
    } else if (rotation == BlockRotation.COUNTERCLOCKWISE_90) {
        zOff = -5;
    }
    int posX = (chunkX << 4) + 7;
    int posZ = (chunkZ << 4) + 7;
    int min = this.vanillaWorldSurfaceWg(posX, posZ);
    min = Math.min(min, this.vanillaWorldSurfaceWg(posX, posZ + zOff));
    min = Math.min(min, this.vanillaWorldSurfaceWg(posX + xOff, posZ));
    min = Math.min(min, this.vanillaWorldSurfaceWg(posX + xOff, posZ + zOff));
    if ((this.debugSetting.get()).booleanValue()) {
        this.debugLog("城=(" + chunkX + "," + chunkZ + ") 旋转=" + String.valueOf(rotation) + " 预测最小=" + min);
    }
    return min >= 60;
}

Path debugFilePath() {
    return this.mc.runDirectory.toPath().resolve("elytra-collector-debug.log");
}

/*
 * WARNING - Removed try catching itself - possible behaviour change.
 */
void debugLog(String msg) {
    if (!(this.debugSetting.get()).booleanValue()) {
        return;
    }
    try {
        String line = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + " " + msg + System.lineSeparator();
        Object object = this.debugLock;
        synchronized (object) {
            Files.writeString(this.debugFilePath(), (CharSequence)line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
    }
    catch (Exception e) {
        this.error("调试日志写入失败: " + e.getMessage(), new Object[0]);
    }
}

String blacklistKey(net.minecraft.util.math.BlockPos head) {
    return head.getX() + "," + head.getZ();
}

/*
 * WARNING - Removed try catching itself - possible behaviour change.
 */
boolean isBlacklisted(net.minecraft.util.math.BlockPos head) {
    List list = (List)this.blacklist.get();
    synchronized (list) {
        for (String entry : (List<String>)this.blacklist.get()) {
            String[] parts = entry.split(",");
            if (parts.length < 2) continue;
            try {
                int dz;
                int x = Integer.parseInt(parts[0].trim());
                int z = Integer.parseInt(parts[1].trim());
                int dx = x - head.getX();
                if (dx * dx + (dz = z - head.getZ()) * dz > 4) continue;
                return true;
            }
            catch (NumberFormatException numberFormatException) {
            }
        }
    }
    return false;
}

/*
 * WARNING - Removed try catching itself - possible behaviour change.
 */
void addBlacklist(net.minecraft.util.math.BlockPos head) {
    List list = (List)this.blacklist.get();
    synchronized (list) {
        String key = this.blacklistKey(head);
        if (!((List)this.blacklist.get()).contains(key)) {
            ((List)this.blacklist.get()).add(key);
        }
    }
}
}
