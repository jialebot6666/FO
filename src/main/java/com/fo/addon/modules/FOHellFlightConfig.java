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

public abstract class FOHellFlightConfig extends meteordevelopment.meteorclient.systems.modules.Module {
    protected FOHellFlightConfig(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }
static final RegistryKey<Biome> NETHER_WASTES = RegistryKey.of(
    RegistryKeys.BIOME, Identifier.of("minecraft", "nether_wastes")
);

SettingGroup sgGeneral = settings.getDefaultGroup();
SettingGroup sgSafety = settings.createGroup("安全");
SettingGroup sgFlight = settings.createGroup("飞行");

Setting<Integer> targetX = sgGeneral.add(new IntSetting.Builder()
    .name("目的地X").description("目的地方块 X 坐标。").defaultValue(0)
    .range(-30000000, 30000000).sliderRange(-10000, 10000).build());
Setting<Integer> targetZ = sgGeneral.add(new IntSetting.Builder()
    .name("目的地Z").description("目的地方块 Z 坐标。").defaultValue(0)
    .range(-30000000, 30000000).sliderRange(-10000, 10000).build());
Setting<Boolean> start = sgGeneral.add(new BoolSetting.Builder()
    .name("开始飞行").description("开启完整补给、飞行和着陆流程。").defaultValue(false)
    .onChanged(value -> {
        if (value) startFlight();
    }).build());
Setting<Boolean> stop = sgGeneral.add(new BoolSetting.Builder()
    .name("停止飞行").description("停止当前任务并释放按键、寻路和界面。").defaultValue(false)
    .onChanged(value -> {
        if (value) stopFlight();
    }).build());
Setting<Boolean> debug = sgGeneral.add(new BoolSetting.Builder()
    .name("调试日志").description("输出状态切换和超时诊断信息。").defaultValue(false).build());
Setting<HellFlightLogic.Food> food = sgGeneral.add(new EnumSetting.Builder<HellFlightLogic.Food>()
    .name("食物").description("自动进食和补给使用的食物，默认金苹果。").defaultValue(HellFlightLogic.DEFAULT_FOOD).build());

Setting<Boolean> autoLog = sgSafety.add(new BoolSetting.Builder()
    .name("自动退出").description("后续段失败时断开服务器，避免角色继续遇险。").defaultValue(true).build());
Setting<Boolean> firstSegmentAutoLog = sgSafety.add(new BoolSetting.Builder()
    .name("第一段自动退出").description("第一段失败时也断开服务器。").defaultValue(false).build());
Setting<Boolean> fireballProtect = sgSafety.add(new BoolSetting.Builder()
    .name("火球保护").description("补给时自动击退靠近的恶魂火球。").defaultValue(true).build());

SettingGroup sgSupply = settings.createGroup("补给");
Setting<Integer> fireworkStacks = sgSupply.add(new IntSetting.Builder()
    .name("烟花组数").description("目标烟花库存，1 组为 64 个；背包给 2 把备用鞘翅留位后最多按 25 组计算。").defaultValue(HellFlightLogic.DEFAULT_FIREWORK_STACKS)
    .range(0, 64).sliderRange(0, 40).build());
Setting<Integer> xpStacks = sgSupply.add(new IntSetting.Builder()
    .name("经验瓶组数").description("目标经验瓶库存，1 组为 64 个；默认 2 组用于修复 3 把鞘翅。").defaultValue(HellFlightLogic.DEFAULT_XP_STACKS)
    .range(0, 64).sliderRange(0, 20).build());
Setting<Integer> foodStacks = sgSupply.add(new IntSetting.Builder()
    .name("食物组数").description("目标食物库存，1 组为 64 个。").defaultValue(HellFlightLogic.DEFAULT_FOOD_STACKS)
    .range(0, 64).sliderRange(0, 10).build());
Setting<Integer> totemTarget = sgSupply.add(new IntSetting.Builder()
    .name("图腾数量").description("目标不死图腾数量，图腾每组只有 1 个。").defaultValue(HellFlightLogic.DEFAULT_TOTEMS)
    .range(0, 64).sliderRange(0, 10).build());
Setting<Integer> elytraThreshold = sgFlight.add(new IntSetting.Builder()
    .name("鞘翅耐久阈值").description("鞘翅剩余耐久低于此值时切换备用，全部低于后落地修复。")
    .defaultValue(HellFlightLogic.DEFAULT_ELYTRA_THRESHOLD)
    .range(HellFlightLogic.MIN_ELYTRA_THRESHOLD, HellFlightLogic.MAX_ELYTRA_THRESHOLD)
    .sliderRange(HellFlightLogic.MIN_ELYTRA_THRESHOLD, HellFlightLogic.MAX_ELYTRA_THRESHOLD).build());
Setting<Double> fireworkSpeed = sgFlight.add(new DoubleSetting.Builder()
    .name("烟花速度阈值").description("水平速度平方低于此值时补烟花。").defaultValue(1.5)
    .min(0.1).max(5.0).sliderRange(0.1, 3.0).build());
Setting<Boolean> kineticProtection = sgFlight.add(new BoolSetting.Builder()
    .name("防撞墙损伤").description("预测到撞墙时临时调整朝向，降低动能伤害。").defaultValue(true).build());
Setting<Boolean> dynamicTimer = sgFlight.add(new BoolSetting.Builder()
    .name("动态计时").description("区块加载缓慢时降低计时倍率，恢复后逐步回升。").defaultValue(true).build());

HellFlightStateMachine machine = new HellFlightStateMachine();
Set<BlockPos> badLandingSpots = new HashSet<>();
Set<UUID> ignoredFireballs = new HashSet<>();
Deque<ClickOp> clickQueue = new ArrayDeque<>();
List<BoxSupply> supplyBoxes = new ArrayList<>();
Map<Integer, Integer> shulkerSlotBaseline = new HashMap<>();

long tick;
long phaseTicks;
long totalTicks;
long segmentStartTick;
long lastDistanceTick;
double distanceTraveled;
Vec3d lastPosition;
Vec3d destination;
BlockPos startPos;
BlockPos enderPos;
BlockPos boxPos;
BlockPos landingPos;
BlockPos walkTarget;
int boxInventorySlot = -1;
int pickedBoxSlot = -1;
int boxPickupBaseline;
int enderPickupBaseline;
int boxIndex;
int takeoffStage;
double takeoffStartY;
boolean takeoffBoostUsed;
int lavaTicks;
int eatTicks;
int eatSlot = -1;
int repairBottleSlot = -1;
int repairAttempts;
int fireworkCooldown;
int slowChunkStrikes;
boolean supplyActionStarted;
boolean placementPrepared;
boolean placementClicked;
long supplyActionTick;
long baritoneStartTick;
boolean walkIssued;
boolean chunkWaiting;
boolean clicksQueued;
Runnable afterClicks;
HellFlightLogic.Needs needs;
WLabel statusLabel;
WLabel segmentLabel;
WLabel distanceLabel;
WLabel remainingLabel;
WLabel speedLabel;
WLabel etaLabel;

record ClickOp(int slot, int button, SlotActionType type) {
}

record BoxSupply(int slot, int fireworks, int xp, int food, int totems) {
}
    abstract void startFlight();
    abstract void stopFlight();
}
