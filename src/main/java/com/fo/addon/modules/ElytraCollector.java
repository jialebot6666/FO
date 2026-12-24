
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


public class ElytraCollector extends ElytraCollectorStorageB {

public ElytraCollector() {
    super(AddonTemplate.CATEGORY, "FO 鞘翅采集", "全自动找末地城鞘翅：种子定位 + 龙头精确定位 + 高度保持飞行 + 缓降 + 寻路 + 打展示框捡鞘翅.");
    this.sgGeneral = this.settings.createGroup("通用");
    this.sgFlight = this.settings.createGroup("飞行");
    this.sgAntiChunk = this.settings.createGroup("防卡区块");
    this.seedSetting = this.sgGeneral.add((((new StringSetting.Builder().name("世界种子")).description("世界种子 (0 = 当前世界). 默认 -7346913998703726680 为本服种子.")).defaultValue("-7346913998703726680")).build());
    this.searchRange = this.sgGeneral.add((((new IntSetting.Builder().name("搜索半径")).description("搜索半径，单位方块 (从玩家位置).")).defaultValue(5000)).range(320, 100000).sliderRange(320, 20000).build());
    this.ringSearch = this.sgGeneral.add((((new BoolSetting.Builder().name("搜索末地环内鞘翅")).description("用 26.3 修复版 cubiomes 原生定位器搜索末地城，末地环 (外岛) 的船也能定位；适配 Folia 等已修复末地环的服务端。关闭则用旧版 1.21 种子推算.")).defaultValue(true)).build());
    this.minHeight = this.sgFlight.add((((new IntSetting.Builder().name("最低高度")).description("飞行中低于此高度时触发爬升；低于此高度才补烟花.")).defaultValue(160)).range(100, 300).sliderRange(120, 260).build());
    this.maxHeight = this.sgFlight.add((((new IntSetting.Builder().name("最高高度")).description("飞行中高于此高度时停止爬升、转为平缓下滑 (与 最低高度 组成滞回区间).")).defaultValue(220)).range(120, 320).sliderRange(140, 300).build());
    this.riseHeight = this.sgFlight.add((((new IntSetting.Builder().name("拉升高度")).description("起飞后抬头爬升到的目标高度 (需高于 最高高度).")).defaultValue(230)).range(200, 320).sliderRange(200, 300).build());
    this.pitchSpeed = this.sgFlight.add(((new DoubleSetting.Builder().name("俯仰速度")).description("飞行 (俯冲巡航) 时上下转动视角 (俯仰角) 的速度 (度/游戏刻).")).defaultValue(10.0).min(1.0).sliderMax(45.0).build());
    this.yawSpeed = this.sgFlight.add(((new DoubleSetting.Builder().name("转向速度")).description("左右转动视角 (偏航角) 及鞘翅缓降的转向速度 (度/游戏刻).")).defaultValue(30.0).min(1.0).sliderMax(90.0).build());
    this.killAuraReach = this.sgFlight.add(((new DoubleSetting.Builder().name("攻击距离")).description("攻击展示框 (展示框) 的判定距离.")).defaultValue(3.0).min(1.0).sliderMax(6.0).build());
    this.fireworkInterval = this.sgFlight.add(((new DoubleSetting.Builder().name("烟花间隔")).description("展开鞘翅后立即使用第一个烟花，之后每隔这么多秒再用一个 (秒).")).defaultValue(2.0).min(0.5).sliderRange(0.5, 10.0).build());
    this.blacklist = this.sgGeneral.add(((((new StringListSetting.Builder().name("黑名单")).description("黑名单：已经去过的船 (x,z)，搜索时会自动跳过. 自动维护.")).defaultValue(new ArrayList())).visible(() -> false)).build());
    this.searchResults = this.sgGeneral.add((((new StringListSetting.Builder().name("搜索结果")).description("上次搜索结果列表 (x,y,z,朝向)，下一次搜索完成后覆盖.")).defaultValue(new ArrayList())).build());
    this.btnStart = this.sgGeneral.add(((((new BoolSetting.Builder().name("开始采集")).description("开始自动采集.")).defaultValue(false)).onChanged(b -> {
        if (b.booleanValue()) {
            this.start();
        }
    })).build());
    this.debugSetting = this.sgGeneral.add((((new BoolSetting.Builder().name("调试日志")).description("输出调试日志 (用于校准高度公式).")).defaultValue(false)).build());
    this.sgStorage = this.settings.createGroup("存储");
    this.freeSlotDump = this.sgStorage.add((((new IntSetting.Builder().name("存盒空格阈值")).description("背包可用空格 ≤ 此值时，拿到鞘翅后自动去末影箱存鞘翅.")).defaultValue(3)).range(0, 36).sliderRange(0, 36).build());
    this.supplies = this.sgStorage.add((((new StringListSetting.Builder().name("物资列表")).description("物资列表，格式: 物品代号;最低值;目标库存 (如 minecraft:firework_rocket;32;256). 背包物资低于最低值时自动从末影箱补货，拿到目标库存为止.")).defaultValue(new ArrayList<String>(List.of("minecraft:firework_rocket;4;256", "minecraft:golden_carrot;8;32")))).build());
    this.lowYExit = this.sgStorage.add((((new BoolSetting.Builder().name("低Y自动退出")).description("Y 低于阈值时自动退出游戏 (断开服务器，防虚空掉物).")).defaultValue(true)).build());
    this.lowYThreshold = this.sgStorage.add((((new IntSetting.Builder().name("低Y阈值")).description("低于此 Y 自动退出游戏.")).defaultValue(20)).range(-64, 100).sliderRange(-64, 100).build());
    // 防卡区块（内嵌自 Ying 0.7.2 Pitch40Fly）
    this.antiChunkClimb = this.sgAntiChunk.add((((new BoolSetting.Builder().name("防卡区块")).description("面向方向前方未加载区块太近时，强制抬头爬升，避免被服务端拉回。")).defaultValue(true)).build());
    this.chunkLookahead = this.sgAntiChunk.add((((new IntSetting.Builder().name("检测距离")).description("面向方向上前方多少格内出现未加载区块就触发爬升 (格).")).defaultValue(32)).range(4, 128).sliderRange(4, 128).build());
    this.minClimbTicks = this.sgAntiChunk.add((((new IntSetting.Builder().name("最短爬升")).description("触发防卡拉升后至少保持多少 游戏刻，防止一抖一抖。")).defaultValue(10)).range(0, 100).sliderRange(0, 100).build());
    this.resumeMargin = this.sgAntiChunk.add((((new IntSetting.Builder().name("恢复余量")).description("未加载区块距离要大于 检测距离+该值 且连续 3 游戏刻 满足，才结束拉升。")).defaultValue(16)).range(0, 64).sliderRange(0, 64).build());
    // 俯仰平滑（内嵌自 Ying 0.7.2 Pitch40Fly）
    this.pitchSmooth = this.sgFlight.add((((new BoolSetting.Builder().name("俯仰平滑")).description("爬升/俯冲时按固定角速度平滑过渡，不硬切 37.72/-54.77。")).defaultValue(true)).build());
    this.pitchRotateUp = this.sgFlight.add((((new DoubleSetting.Builder().name("抬头速度")).description("俯仰平滑开启时，爬升抬头速度 (度/游戏刻).")).defaultValue(5.45)).min(1.0).sliderMax(20.0).build());
    this.pitchRotateDown = this.sgFlight.add((((new DoubleSetting.Builder().name("低头速度")).description("俯仰平滑开启时，俯冲低头速度 (度/游戏刻).")).defaultValue(0.9)).min(0.5).sliderMax(2.0).build());
    // 绕圈扫图（内嵌自 Ying 0.7.2 ScanSweep）
    this.sgHelpers = this.settings.createGroup("辅助");
    this.sweepScan = this.sgHelpers.add((((new BoolSetting.Builder().name("绕圈扫图")).description("未确认龙头时绕中心点扫图：视角始终垂直于「中心点→当前位置」连线。")).defaultValue(false)).build());
    this.sweepCenterX = this.sgHelpers.add((((new IntSetting.Builder().name("扫图中心X")).description("扫图中心点 X 坐标 (方块).")).defaultValue(0)).range(-30000000, 30000000).sliderRange(-10000, 10000).build());
    this.sweepCenterZ = this.sgHelpers.add((((new IntSetting.Builder().name("扫图中心Z")).description("扫图中心点 Z 坐标 (方块).")).defaultValue(0)).range(-30000000, 30000000).sliderRange(-10000, 10000).build());
    this.sweepSide = this.sgHelpers.add((((new EnumSetting.Builder<SweepSide>().name("扫图方向")).description("取垂线的哪个方向：直线的左边 / 右边。")).defaultValue(SweepSide.LEFT)).build());
    this.sweepOffset = this.sgHelpers.add((((new DoubleSetting.Builder().name("扫图偏移")).description("偏移角 (度)：在垂线朝向上再转这么多度，范围 -30 ~ 30。")).defaultValue(0.0)).range(-30.0, 30.0).sliderRange(-30.0, 30.0).decimalPlaces(4).build());
    this.slowFallBoost = this.sgHelpers.add((((new BoolSetting.Builder().name("缓降增强")).description("缓降增强：平视 + 每 2 游戏刻 翻转 偏航角 180° 抵消水平速度。")).defaultValue(true)).build());
    // 起跳防卡（内嵌自 Ying 0.7.2 ElytraJump）
    this.antiStuckJump = this.sgHelpers.add((((new BoolSetting.Builder().name("起跳防卡")).description("起跳防卡：连续两次检测在同一位置时用 寻路绕开。")).defaultValue(false)).build());
    this.antiStuckInterval = this.sgHelpers.add((((new IntSetting.Builder().name("防卡检测间隔")).description("防卡住检测间隔 (游戏刻).")).defaultValue(20)).range(2, 200).build());
    this.antiStuckOffset = this.sgHelpers.add((((new IntSetting.Builder().name("绕行偏移")).description("防卡住目标点偏移 (沿运动方向，格).")).defaultValue(4)).range(1, 30).sliderRange(1, 30).build());
    this.antiStuckResumeTicks = this.sgHelpers.add((((new IntSetting.Builder().name("恢复等待")).description("触发后等待多少 游戏刻 恢复鞘翅跳跃 (寻路期间保持暂停)。")).defaultValue(80)).range(10, 600).build());
    // 强制拉升（内嵌自 Ying 0.7.2 PullUp / 界面名 Full Up）
    this.pullUp = this.sgHelpers.add((((new BoolSetting.Builder().name("强制拉升")).description("低于危险 Y 时无条件强制拉升 (抬头 + 烟花)，升到目标高度自动停止。")).defaultValue(true)).build());
    this.pullUpDangerY = this.sgHelpers.add((((new IntSetting.Builder().name("危险Y")).description("低于此 Y 时强制拉升 (降落/恢复期间除外)。默认 40，高于低Y退出线 20。")).defaultValue(40)).range(-64, 260).sliderRange(-64, 260).build());
    this.pullUpTargetY = this.sgHelpers.add((((new IntSetting.Builder().name("目标Y")).description("拉升到该高度后停止。")).defaultValue(200)).range(-20, 320).sliderRange(-20, 320).build());
    this.pullUpPitch = this.sgHelpers.add((((new DoubleSetting.Builder().name("拉升俯仰")).description("拉升时抬头俯仰角 (负值=抬头)。")).defaultValue(-37.72)).min(-90.0).max(-10.0).sliderRange(-80.0, -20.0).build());
    // 自动补烟花（内嵌自 Jeff Mod Pitch40Util）+ 滑翔失效恢复
    this.autoFireworkBoost = this.sgHelpers.add((((new BoolSetting.Builder().name("自动补烟花")).description("抬头速度不足或高度过低时自动补一发烟花 (借鉴 Jeff Mod Pitch40Util)。")).defaultValue(true)).build());
    this.fireworkVelocityThreshold = this.sgHelpers.add((((new DoubleSetting.Builder().name("补烟花速度阈值")).description("抬头阶段垂直速度低于此值就补烟花 (负值=已在下坠)。")).defaultValue(-0.35)).range(-0.5, 1.0).sliderRange(-0.5, 0.5).build());
    this.fireworkBoostCooldownTicks = this.sgHelpers.add((((new IntSetting.Builder().name("补烟花冷却")).description("两发补烟花之间至少间隔多少 游戏刻。")).defaultValue(10)).range(0, 100).sliderRange(0, 100).build());
    this.lowHeightRocketGap = this.sgHelpers.add((((new IntSetting.Builder().name("低空补烟花高度差")).description("(保留项) 低空补烟花高度差；当前以「最低高度」为界，此值暂不参与。")).defaultValue(20)).range(0, 100).sliderRange(0, 100).build());
    this.state = State.IDLE;
    this.collectStep = CollectStep.TO_P1;
    this.ships = Collections.synchronizedList(new ArrayList());
    this.targetIndex = 0;
    this.searchCancelled = true;
    this.searchGeneration = 0;
    this.stateTick = 0;
    this.lastGotoTick = 0;
    this.worldSeed = 0L;
    this.climbing = false;
    this.headFound = false;
    this.exactHead = null;
    this.nearTicks = 0;
    this.scanAttempts = 0;
    this.pullUpSuppressed = false;
    this.pullUpActive = false;
    this.pullUpTick = 0;
    this.fireworkBoostCooldown = 0;
    this.glideFailTicks = 0;
    this.glideRecoverTicks = 0;
    this.glideRecovering = false;
    this.fuelEmpty = false;
    this.supplyLandingResume = false;
    this.supplySpot = null;
    this.supplyFailCount = 0;
    this.sessionSkip = Collections.synchronizedSet(new HashSet());
    this.searchExtends = 0;
    this.takeoffFacing = null;
    this.noElytraTicks = 0;
    this.frameHadElytra = false;
    this.frameAirChecked = false;
    this.frameAirEmpty = false;
    this.frameAirScanTicks = 0;
    this.pickupSessionDone = false;
    this.firstFireworkDone = false;
    this.lastFireworkTick = 0;
    this.landingRecover = false;
    this.recoveryTargetY = 0.0;
    this.recoveryYaw = 0.0f;
    this.recoverStageTick = 0;
    this.recoverCount = 0;
    this.storagePhase = StoragePhase.NONE;
    this.storageTick = 0;
    this.pickupWaitStart = -1;
    this.boxFromInventory = false;
    this.boxInventorySlot = -1;
    this.boxBaseline = 0;
    this.ecBaseline = 0;
    this.dumpNeeded = false;
    this.resupplyNeeded = false;
    this.afterClose = StoragePhase.NONE;
    this.elytraBeforeFrame = 0;
    this.placeCandidates = new ArrayList<net.minecraft.util.math.BlockPos>();
    this.placeIndex = 0;
    this.lastPlaceClick = -100;
    this.placeClickAttempts = 0;
    this.moveQueue = new ArrayDeque();
    this.moveState = 0;
    this.moveSrc = -1;
    this.moveDst = -1;
    this.pickStep = 0;
    this.pickEcSlot = -1;
    this.pickInvSlot = -1;
    this.fillIndex = -1;
    this.takeRule = 0;
    this.takeSlot = -1;
    this.takeNeed = 0;
    this.takeStuckSlot = -1;
    this.takeStuckTicks = 0;
    this.takeEmptyTicks = 0;
    this.takeFailedItems = new HashSet<net.minecraft.item.Item>();
    this.fillStuckSlot = -1;
    this.fillStuckTicks = 0;
    this.openRetry = 0;
    this.boxOpenClickTick = -1;
    this.boxPurposeSupply = false;
    this.boxPlaceFloorFallback = false;
    this.recoverStage = 0;
    this.ecOpenFailCount = 0;
    this.supplyScanStart = 0;
    this.supplyPauseDump = false;
    this.resupplyRescan = false;
    this.standingMovedOff = false;
    this.debugLock = new Object();

    FoStopKey.install(this);
}

public WWidget getWidget(GuiTheme theme) {
    WSection section = theme.section("黑名单", true);
    WButton clear = (WButton)section.add((WWidget)theme.button("清除黑名单")).expandX().widget();
    clear.action = () -> {
        List list = (List)this.blacklist.get();
        synchronized (list) {
            ((List)this.blacklist.get()).clear();
        }
        this.info("黑名单已清空.", new Object[0]);
    };
    return section;
}

public void onDeactivate() {
    this.searchCancelled = true;
    ++this.searchGeneration;
    this.searchThread = null;
    this.state = State.IDLE;
    this.ships.clear();
    this.pullUpSuppressed = false;
    this.pullUpActive = false;
    this.pullUpTick = 0;
    this.fireworkBoostCooldown = 0;
    this.glideFailTicks = 0;
    this.glideRecoverTicks = 0;
    this.glideRecovering = false;
    this.fuelEmpty = false;
    this.supplyLandingResume = false;
    this.supplySpot = null;
    this.supplyFailCount = 0;
    this.landingRecover = false;
    this.recoveryYaw = 0.0f;
    this.recoverStageTick = 0;
    this.storagePhase = StoragePhase.NONE;
    this.storageTick = 0;
    this.boxInventorySlot = -1;
    this.resetStorageClick();
    this.releaseForward();
    PathManagers.get().stop();
}

void start() {
    if (this.state != State.IDLE && this.state != State.DONE) {
        this.btnStart.set(false);
        return;
    }
    this.state = State.SEARCHING;
    this.searchExtends = 0;
    this.takeoffFacing = null;
    this.landingRecover = false;
    this.recoveryYaw = 0.0f;
    this.recoverStageTick = 0;
    this.storagePhase = StoragePhase.NONE;
    this.storageTick = 0;
    this.boxInventorySlot = -1;
    this.info("开始搜索末地城 (范围=" + String.valueOf(this.searchRange.get()) + " 方块)...", new Object[0]);
    if ((this.debugSetting.get()).booleanValue()) {
        this.info("调试日志文件: " + String.valueOf(this.debugFilePath().toAbsolutePath()), new Object[0]);
    }
    this.launchSearch();
}

@EventHandler
void onTick(TickEvent.Pre event) {
    try {
        if (this.mc.player == null || this.mc.world == null) {
            return;
        }
        ++this.stateTick;
        this.updatePullUp();
        // 低 Y 硬底线：低于阈值直接断开服务器退出游戏（防掉虚空丢物品）
        if (this.state != State.IDLE && this.state != State.DONE && (this.lowYExit.get()).booleanValue() && this.mc.player.getY() < (double)(this.lowYThreshold.get()).intValue()) {
            this.warning("当前高度低于阈值 " + String.valueOf(this.lowYThreshold.get()) + "，自动退出游戏.", new Object[0]);
            this.emergencyExit("FO 鞘翅采集: Y 低于阈值 " + String.valueOf(this.lowYThreshold.get()) + "，自动退出游戏保护");
            return;
        }
        if (this.pullUpActive && !this.mc.player.isOnGround()) {
            this.applyPullUp();
            return;
        }
        if (this.pullUpSuppressed) {
            return;
        }
        if (this.storagePhase != StoragePhase.NONE) {
            this.onStorageTick();
            return;
        }
        switch (this.state.ordinal()) {
            case 2: {
                this.onRising();
                break;
            }
            case 3: {
                this.onFlying();
                break;
            }
            case 4: {
                this.onLanding();
                break;
            }
            case 5: {
                this.onCollecting();
                break;
            }
            case 7: {
                this.onSupplyLanding();
                break;
            }
        }
    }
    catch (Throwable t) {
        this.error("任务异常: " + String.valueOf(t), new Object[0]);
        t.printStackTrace();
        this.stopTask("任务异常，停止任务.");
    }
}
}
