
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

public abstract class ElytraCollectorSearch extends ElytraCollectorFlightB {
    protected ElytraCollectorSearch(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void launchSearch() {
    this.searchCancelled = false;
    int gen = ++this.searchGeneration;
    Thread t = new Thread(() -> this.searchShips(gen), "ElytraCollector-Search");
    t.setDaemon(true);
    this.searchThread = t;
    t.start();
}

/*
 * WARNING - Removed try catching itself - possible behaviour change.
 */
/** 搜索入口：末地环模式优先走 26.3 原生定位器，否则走旧版种子推算。 */
void searchShips(int generation) {
    if ((this.ringSearch.get()).booleanValue()) {
        this.searchShipsRing(generation);
        return;
    }
    this.searchShipsLegacy(generation);
}

void searchShipsLegacy(int generation) {
    block18: {
        try {
            if (this.searchCancelled || generation != this.searchGeneration) {
                return;
            }
            this.worldSeed = this.parseSeed((String)this.seedSetting.get());
            EndCity endCity = new EndCity(VERSION);
            EndCityGenerator generator = new EndCityGenerator(VERSION);
            ChunkRand rand = new ChunkRand();
            EndBiomeSource biomeSource = new EndBiomeSource(VERSION, this.worldSeed);
            this.islandNoise = ElytraCollector.createIslandNoise(this.worldSeed);
            this.base3dNoise = new net.minecraft.util.math.noise.InterpolatedNoiseSampler((net.minecraft.util.math.random.Random)new net.minecraft.util.math.random.CheckedRandom(this.worldSeed), 0.25, 0.25, 80.0, 160.0, 4.0);
            EndTerrainGenerator terrainGen = new EndTerrainGenerator(biomeSource);
            int px = (int)Math.floor(this.mc.player.getX());
            int pz = (int)Math.floor(this.mc.player.getZ());
            int spacing = endCity.getSpacing();
            int range = this.searchRange.get() + this.searchExtends * 500;
            int regionRange = range / (spacing * 16) + 1;
            int prx = Math.floorDiv(px >> 4, spacing);
            int prz = Math.floorDiv(pz >> 4, spacing);
            ArrayList<ShipTarget> found = new ArrayList<ShipTarget>();
            for (int drx = -regionRange; drx <= regionRange; ++drx) {
                if (this.searchCancelled || generation != this.searchGeneration) {
                    return;
                }
                for (int drz = -regionRange; drz <= regionRange; ++drz) {
                    ShipTarget t;
                    int rx = prx + drx;
                    int rz = prz + drz;
                    CPos city = endCity.getInRegion(this.worldSeed, rx, rz, rand);
                    if (city == null || !endCity.canSpawn(city, (BiomeSource)biomeSource) || !endCity.canGenerate(city, (TerrainGenerator)terrainGen)) continue;
                    generator.generate(terrainGen, city.getX(), city.getZ(), rand);
                    boolean hasShip = generator.hasShip();
                    if (hasShip && (t = this.extractShip(generator, city)) != null && !this.isBlacklisted(t.headPos()) && !this.sessionSkip.contains(this.blacklistKey(t.headPos()))) {
                        found.add(t);
                        if ((this.debugSetting.get()).booleanValue()) {
                            this.debugLog("船 城=(" + city.getX() + "," + city.getZ() + ") 龙头=(" + t.headPos().getX() + "," + t.headPos().getY() + "," + t.headPos().getZ() + ") 朝向=" + String.valueOf(t.facing()) + " E=" + String.format("%.4f", this.endIslandDensity(city.getX() * 16 + 8, city.getZ() * 16 + 8)));
                        }
                    }
                    generator.reset();
                }
            }
            if (this.searchCancelled || generation != this.searchGeneration) {
                return;
            }
            this.applySearchResults(found, range, generation);
        }
        catch (Exception e) {
            if (this.searchCancelled || generation != this.searchGeneration) break block18;
            this.error("搜索失败: " + e.getMessage(), new Object[0]);
            this.state = State.IDLE;
            this.btnStart.set(false);
        }
    }
}

/**
 * 末地环模式：用 cubiomes 26.3（末地环修复版）原生定位器搜索末地城。
 * 原生库提供城市候选、地形可行性、船 piece 包围盒；展示框坐标由包围盒 + 朝向换算
 *（公式已与 seedfinding 321/321 实测对齐：x/z 端点、y=baseY+bb0.y+5、rot→朝向）。
 */
void searchShipsRing(int generation) {
    try {
        if (this.searchCancelled || generation != this.searchGeneration) {
            return;
        }
        this.worldSeed = this.parseSeed((String)this.seedSetting.get());
        int px = (int)Math.floor(this.mc.player.getX());
        int pz = (int)Math.floor(this.mc.player.getZ());
        int spacing = 20;
        int range = this.searchRange.get() + this.searchExtends * 500;
        int regionRange = range / (spacing * 16) + 1;
        int prx = Math.floorDiv(px >> 4, spacing);
        int prz = Math.floorDiv(pz >> 4, spacing);
        ArrayList<ShipTarget> found = new ArrayList<ShipTarget>();
        EndLocator locator = new EndLocator(EndLocator.MC_1_26_3, this.worldSeed);
        try {
            int[] out = new int[2];
            int[] ship = new int[7];
            for (int drx = -regionRange; drx <= regionRange; ++drx) {
                if (this.searchCancelled || generation != this.searchGeneration) {
                    return;
                }
                for (int drz = -regionRange; drz <= regionRange; ++drz) {
                    int rx = prx + drx;
                    int rz = prz + drz;
                    if (locator.getEndCityAt(rx, rz, out) == 0) {
                        continue;
                    }
                    int bx = out[0];
                    int bz = out[1];
                    if (!locator.isViableEndCity(bx, bz)) {
                        continue;
                    }
                    int cx = bx >> 4;
                    int cz = bz >> 4;
                    if (locator.getEndCityShip(cx, cz, ship) == 0) {
                        continue;
                    }
                    int baseY = locator.getAverageY(cx, cz);
                    int[] f = ElytraCollector.frameFromShipBB(ship);
                    if (f == null) {
                        continue;
                    }
                    net.minecraft.util.math.BlockPos framePos = new net.minecraft.util.math.BlockPos(f[0], baseY + f[1], f[2]);
                    Direction facing = ElytraCollector.facingFromRot(ship[6]);
                    net.minecraft.util.math.BlockPos head = framePos.offset(facing, 7).offset(Direction.UP, 3);
                    if (this.isBlacklisted(head) || this.sessionSkip.contains(this.blacklistKey(head))) {
                        continue;
                    }
                    found.add(new ShipTarget(new CPos(cx, cz), head, facing));
                    if ((this.debugSetting.get()).booleanValue()) {
                        this.debugLog("环船 城=(" + bx + "," + bz + ") 龙头=(" + head.getX() + "," + head.getY() + "," + head.getZ() + ") 朝向=" + String.valueOf(facing) + " rot=" + ship[6] + " bb0Y=" + ship[1] + " baseY=" + baseY);
                    }
                }
            }
        }
        finally {
            locator.free();
        }
        this.applySearchResults(found, range, generation);
    }
    catch (Exception e) {
        if (this.searchCancelled || generation != this.searchGeneration) {
            return;
        }
        this.error("末地环搜索失败: " + e.getMessage() + "；回退旧版种子推算.", new Object[0]);
        this.searchShipsLegacy(generation);
    }
}

/** 搜索结果统一收尾：排序、写列表、没船则扩范围、有船则进入起飞。 */
void applySearchResults(List<ShipTarget> found, int range, int generation) {
    if (this.searchCancelled || generation != this.searchGeneration) {
        return;
    }
    int px = (int)Math.floor(this.mc.player.getX());
    int pz = (int)Math.floor(this.mc.player.getZ());
    found.sort(Comparator.comparingInt(s -> (s.headPos().getX() - px) * (s.headPos().getX() - px) + (s.headPos().getZ() - pz) * (s.headPos().getZ() - pz)));
    this.ships.clear();
    this.ships.addAll(found);
    this.targetIndex = 0;
    List list = (List)this.searchResults.get();
    synchronized (list) {
        ((List)this.searchResults.get()).clear();
        for (ShipTarget t : found) {
            ((List)this.searchResults.get()).add(t.headPos().getX() + "," + t.headPos().getY() + "," + t.headPos().getZ() + "," + String.valueOf(t.facing()));
        }
    }
    this.info("找到 " + this.ships.size() + " 艘带船末地城 (已排除黑名单, 范围=" + range + ((this.ringSearch.get()).booleanValue() ? ", 末地环模式 26.3" : "") + ").", new Object[0]);
    if (this.ships.isEmpty()) {
        if (this.searchExtends < 10) {
            ++this.searchExtends;
            this.info("范围内没有末地船，扩大范围 +" + this.searchExtends * 500 + " 格重新搜索...", new Object[0]);
            this.launchSearch();
        } else {
            this.searchExtends = 0;
            this.completeTask("范围内没有末地船，任务完成.");
        }
    } else {
        this.searchExtends = 0;
        if (this.state == State.SEARCHING) {
            this.firstFireworkDone = false;
            this.state = State.RISING;
            this.stateTick = 0;
        }
    }
}

/**
 * 由船 piece 包围盒 + rot 推展示框坐标（相对城市基准 y）。
 * 局部偏移 (6,5,7) 来自船模板；返回 {worldX, relY, worldZ}，世界 y = baseY + relY。
 */
static int[] frameFromShipBB(int[] s) {
    int ox = 6;
    int oy = 5;
    int oz = 7;
    switch (s[6]) {
        case 0: return new int[]{s[0] + ox, s[1] + oy, s[2] + oz};
        case 1: return new int[]{s[3] - oz, s[1] + oy, s[2] + ox};
        case 2: return new int[]{s[3] - ox, s[1] + oy, s[5] - oz};
        case 3: return new int[]{s[0] + oz, s[1] + oy, s[5] - ox};
        default: return null;
    }
}

/** cubiomes rot（0=NONE 1=CW90 2=180 3=CCW90）→ 船头朝向。 */
static Direction facingFromRot(int rot) {
    switch (rot) {
        case 1: return Direction.EAST;
        case 2: return Direction.SOUTH;
        case 3: return Direction.WEST;
        default: return Direction.NORTH;
    }
}

ShipTarget extractShip(EndCityGenerator generator, CPos chunk) {
    try {
        net.minecraft.util.math.BlockPos itemFrame = null;
        int sternX = 0;
        int sternZ = 0;
        int sternCount = 0;
        for (Pair<Generator.ILootType, BPos> p : generator.getChestsPos()) {
            Generator.ILootType lt = p.getFirst();
            BPos b = p.getSecond();
            if (lt == EndCityGenerator.LootType.SHIP_ELYTRA) {
                itemFrame = new net.minecraft.util.math.BlockPos(b.getX(), b.getY(), b.getZ());
                continue;
            }
            if (lt != EndCityGenerator.LootType.SHIP_SENTRY_2 && lt != EndCityGenerator.LootType.SHIP_SENTRY_3) continue;
            sternX += b.getX();
            sternZ += b.getZ();
            ++sternCount;
        }
        if (itemFrame == null || sternCount == 0) {
            return null;
        }
        int dx = sternX / sternCount - itemFrame.getX();
        int dz = sternZ / sternCount - itemFrame.getZ();
        net.minecraft.util.math.Direction behind = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? net.minecraft.util.math.Direction.EAST : net.minecraft.util.math.Direction.WEST) : (dz > 0 ? net.minecraft.util.math.Direction.SOUTH : net.minecraft.util.math.Direction.NORTH);
        net.minecraft.util.math.Direction facing = behind.getOpposite();
        net.minecraft.util.math.BlockPos head = itemFrame.offset(facing, 7).offset(net.minecraft.util.math.Direction.UP, 3);
        return new ShipTarget(chunk, head, facing);
    }
    catch (Exception e) {
        return null;
    }
}
}
