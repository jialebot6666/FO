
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

public abstract class ElytraCollectorConfig extends meteordevelopment.meteorclient.systems.modules.Module {
    protected ElytraCollectorConfig(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }
static final MCVersion VERSION = MCVersion.v1_21;
volatile SimplexNoiseSampler islandNoise;
volatile net.minecraft.util.math.noise.InterpolatedNoiseSampler base3dNoise;
SettingGroup sgGeneral;
SettingGroup sgFlight;
Setting<String> seedSetting;
Setting<Integer> searchRange;
/** 搜索末地环内鞘翅：用 26.3 修复版 cubiomes 原生定位器搜索末地城（适配 Folia 等已修复末地环的服务端） */
Setting<Boolean> ringSearch;
Setting<Integer> minHeight;
Setting<Integer> maxHeight;
Setting<Integer> riseHeight;
Setting<Double> pitchSpeed;
Setting<Double> yawSpeed;
Setting<Double> killAuraReach;
Setting<Double> fireworkInterval;
Setting<List<String>> blacklist;
Setting<List<String>> searchResults;
Setting<Boolean> btnStart;
Setting<Boolean> debugSetting;
SettingGroup sgStorage;
Setting<Integer> freeSlotDump;
Setting<List<String>> supplies;
Setting<Boolean> lowYExit;
Setting<Integer> lowYThreshold;
// ===== 防卡区块 + 俯仰平滑（内嵌自 Ying 0.7.2 Pitch40Fly，不新增模块）=====
SettingGroup sgAntiChunk;
Setting<Boolean> antiChunkClimb;
Setting<Integer> chunkLookahead;
Setting<Integer> minClimbTicks;
Setting<Integer> resumeMargin;
Setting<Boolean> pitchSmooth;
Setting<Double> pitchRotateUp;
Setting<Double> pitchRotateDown;
// ===== 绕圈扫图 + 缓降增强（内嵌自 Ying 0.7.2 ScanSweep / ElytraSlowFall）=====
SettingGroup sgHelpers;
Setting<Boolean> sweepScan;
Setting<Integer> sweepCenterX;
Setting<Integer> sweepCenterZ;
Setting<SweepSide> sweepSide;
Setting<Double> sweepOffset;
Setting<Boolean> slowFallBoost;
// ===== 起跳防卡（内嵌自 Ying 0.7.2 ElytraJump）=====
Setting<Boolean> antiStuckJump;
Setting<Integer> antiStuckInterval;
Setting<Integer> antiStuckOffset;
Setting<Integer> antiStuckResumeTicks;
// ===== 强制拉升（内嵌自 Ying 0.7.2 PullUp / 界面名 Full Up）=====
Setting<Boolean> pullUp;
Setting<Integer> pullUpDangerY;
Setting<Integer> pullUpTargetY;
Setting<Double> pullUpPitch;
// ===== 自动补烟花（内嵌自 Jeff Mod Pitch40Util）+ 滑翔失效恢复 =====
Setting<Boolean> autoFireworkBoost;
Setting<Double> fireworkVelocityThreshold;
Setting<Integer> fireworkBoostCooldownTicks;
Setting<Integer> lowHeightRocketGap;

static enum SweepSide {
    LEFT("左边"),
    RIGHT("右边");

    private final String label;

    private SweepSide(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return this.label;
    }
}

static enum State {
    IDLE("空闲"),
    SEARCHING("搜索"),
    RISING("起飞"),
    FLYING("飞行"),
    LANDING("降落"),
    COLLECTING("采集"),
    DONE("完成"),
    SUPPLY_LANDING("补给降落");

    private final String label;

    private State(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return this.label;
    }
}

static enum CollectStep {
    TO_P1("前往P1"),
    TO_P2("前往P2"),
    WAIT_SHULKER("等待潜影盒"),
    TO_P3("前往P3"),
    HIT_FRAME("打展示框"),
    PICK_UP("拾取鞘翅"),
    EQUIP("穿鞘翅"),
    EXIT_P1("撤离P1"),
    EXIT_LANDING("撤离降落点"),
    LEAVE_SHIP("离开船");

    private final String label;

    private CollectStep(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return this.label;
    }
}

static enum StoragePhase {
    NONE("无"),
    PLACE_EC("放置末影箱"),
    OPEN_EC("打开末影箱"),
    PICK_BOX("取潜影盒"),
    CLOSE_SCREEN("关界面"),
    PLACE_BOX("放置潜影盒"),
    OPEN_BOX("打开潜影盒"),
    FILL_BOX("装盒"),
    TAKE_SUPPLIES("取物资"),
    MINE_BOX("挖潜影盒"),
    MINE_EC("挖末影箱");

    private final String label;

    private StoragePhase(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return this.label;
    }
}

record ShipTarget(CPos chunk, net.minecraft.util.math.BlockPos headPos, net.minecraft.util.math.Direction facing) {
}

record ShipWaypoints(net.minecraft.util.math.BlockPos landing, net.minecraft.util.math.BlockPos p1, net.minecraft.util.math.BlockPos p2, net.minecraft.util.math.BlockPos p3, net.minecraft.util.math.BlockPos guard, net.minecraft.util.math.Direction facing) {
    static ShipWaypoints from(net.minecraft.util.math.BlockPos head, net.minecraft.util.math.Direction facing) {
        return new ShipWaypoints(ShipWaypoints.waypoint(head, facing, 7, 0, 4), ShipWaypoints.waypoint(head, facing, 23, -1, -1), ShipWaypoints.waypoint(head, facing, 9, -1, -4), ShipWaypoints.waypoint(head, facing, 7, 0, -3), ShipWaypoints.waypoint(head, facing, 8, 0, -4), facing);
    }

    static net.minecraft.util.math.BlockPos waypoint(net.minecraft.util.math.BlockPos head, net.minecraft.util.math.Direction facing, int behind, int left, int dy) {
        return head.offset(facing.getOpposite(), behind).offset(facing.rotateYCounterclockwise(), left).offset(net.minecraft.util.math.Direction.UP, dy);
    }
}

record DragonHead(net.minecraft.util.math.BlockPos pos, net.minecraft.util.math.Direction facing) {
}

record MoveOp(int source, int target) {
}

record SupplyRule(net.minecraft.item.Item item, int min, int batch) {
}
}
