package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.ancient.core.AncientChestStore;
import com.fo.addon.ancient.core.ChestTimeBudgetLogic;
import com.fo.addon.ancient.core.EnchantedGoldCityLogic;
import com.fo.addon.ancient.core.EnchantedGoldStore;
import com.fo.addon.ancient.core.FatFilterLogic;
import com.fo.addon.ancient.core.FireworkPolicyLogic;
import com.fo.addon.ancient.core.FlightHysteresisLogic;
import com.fo.addon.ancient.core.LandingPitchLogic;
import com.fo.addon.ancient.core.LandingAttemptLogic;
import com.fo.addon.ancient.core.LandingSpotLogic;
import com.fo.addon.ancient.core.LootBackpackPolicy;
import com.fo.addon.ancient.core.PackGateLogic;
import com.fo.addon.ancient.core.TakeoffClearanceLogic;
import com.fo.addon.ancient.core.FatChestLogic;
import com.fo.addon.ancient.core.FluidColumnLogic;
import com.fo.addon.ancient.core.GearRepairLogic;
import com.fo.addon.ancient.core.GearSupplyLogic;
import com.fo.addon.ancient.core.RepairSessionLogic;
import com.fo.addon.ancient.core.ResupplyGateLogic;
import com.fo.addon.ancient.core.ShaftColumnLogic;
import com.fo.addon.ancient.core.ShaftFluidLogic;
import com.fo.addon.ancient.core.ShaftPrecheckLogic;
import com.fo.addon.ancient.core.SurfaceStopLogic;
import com.fo.addon.ancient.modules.FOAncientCitySearch;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.StashChestSpotLogic;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.AmethystClusterBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public abstract class FOEnchantedGoldBase extends FOEnchantedGoldConfig {
    protected FOEnchantedGoldBase(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

FOAncientCitySearch searchModule;
EnchantedGoldStore store = new EnchantedGoldStore();
boolean storeLoaded;

State state = State.IDLE;
int stateTicks;
String statusText = "未启动";

List<EnchantedGoldCityLogic.City> cities = List.of();
EnchantedGoldCityLogic.City currentCity;
AncientChestStore.Mark currentChest;
int cityIndex;
int openedInCity;
int fakeCityFailures;
boolean fakeCityBlacklistPending;
int totalCollected;
int packedTotal;
int openedTotal;
int failedTotal;
int repairCount;
boolean autoSearchRequested;
int searchWaitTicks;
int rescanAttempts;

BlockPos shaftColumn;
BlockPos lastShaftColumn;
int lastShaftTopY;
int shaftTopY;
int shaftChestY;
int shaftDigY;
boolean needRepairAfterAscent;
boolean pauseAfterAscent;

/** 井道 5 列预检：每个箱子只做一次。 */
boolean precheckDone;
ShaftPrecheckLogic.Verdict precheckVerdict;

/** 升井子阶段与连发计数。 */
AscendPhase ascendPhase = AscendPhase.CENTER;
int ascendBurst;
int ascendTicks;

float smoothedPitch;
int fireworkCooldown;
int landingFailures;
/** 单箱作业计时：从盘旋开始算，换目标清零。 */
int chestTicks;
/** 开箱满包：先升井存一次盒，再飞回来取剩下的。 */
boolean needPackAfterAscent;
/** 本次停靠强制装盒（满包兜底，不足 64 也装）。 */
boolean forcePackOnce;
/** 补给落点候选表与游标。 */
List<BlockPos> landingCandidates = new ArrayList<>();
int landingCandidateIndex;
double flightTargetX;
double flightTargetZ;
double landingTargetY;

/** 高度滞回：true=正在抬头爬升，false=正在 p40 俯冲。只在到顶/到底时翻转。 */
boolean climbing;
/** 展翅后是否已经打过第一发烟花。 */
boolean firstFireworkDone;
int lastFireworkTick;
int fireworkBoostCooldown;
/** 滑翔意外中断的恢复计数。 */
int glideFailTicks;
int glideRecoverTicks;
boolean glideRecovering;
/** 低于降落点时反向拉升。 */
boolean landingRecover;
int recoverStageTick;
float recoveryYaw;
int recoverCount;

/** 单程飞行计时：每次 beginTakeoff 清零，不跨目标累计。 */
int legTicks;
/** 盘旋/缓降各自计时。 */
int hoverTicks;
int dropTicks;
/** 补给降落目标点（已避开本次下降井 8 格以上）。 */
BlockPos supplySpot;

StationStep stationStep = StationStep.NONE;
BlockPos stationEcPos;
BlockPos stationBoxPos;
int stationTicks;
int stationRetry;
int stationBoxSlot = -1;
boolean stationNeedPack;
boolean stationNeedSupply;
int stationPackBefore;
boolean stationFromEc;
boolean stationEcOwned;
boolean stationBoxTakeMode;
boolean stationSupplyBoxPending;
boolean stationSupplyBoxDone;
int stationApplesBefore;
int lootApplesBefore = -1;
int lootCooldown;

/** 放置多候选：一次算好 8 个点，每个点点 2 次不中换下一个。 */
List<BlockPos> placeCandidates = new ArrayList<>();
int placeIndex;
int placeClickAttempts;
int lastPlaceClick;
/** 打开箱子前是否已经把「站在箱子上」这件事处理掉了。 */
boolean standingMovedOff;
int ecOpenFailCount;
/** 装盒卡槽检测：同一个背包槽连续这么久还被点，说明盒子其实满了。 */
int fillStuckSlot = -1;
int fillStuckTicks;
/** 补给时连续这么久没取到东西，就判定拿完了。 */
int supplyEmptyTicks;
/** 这次补给没拿到图腾（末影箱里可能没有），本轮不再因为图腾反复停靠。 */
boolean totemSupplyUnavailable;
int stationFinishChecks;
int supplyTakenCount;
ItemStack stationOriginalOffhand = ItemStack.EMPTY;

WLabel statusStage;
WLabel statusCity;
WLabel statusOpened;
WLabel statusCollected;
WLabel statusPacked;
WLabel statusRepair;
WLabel statusElytra;
WLabel statusPickaxe;
WLabel statusBottles;
WLabel statusFailed;
WLabel statusBlacklist;

int repairUsed;
boolean repairThenSelect;
int repairAttempts;
boolean repairModeB;
boolean repairTriedFallback;
}
