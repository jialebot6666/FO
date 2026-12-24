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


/**
 * FO 附魔金采集。
 *
 * <p>联动「FO 古城战利品搜索」的命中记录，自动飞向古城、下竖井、横向通道、只取附魔金苹果，
 * 满 64 自动进潜影盒；途中按阈值补给经验瓶并修复鞘翅与镐子。
 *
 * <p>安全底线：竖井每下挖一格都检查下方 + 四邻 + 前瞻流体，遇水/岩浆立即停止并升井；
 * 水下古城整城拉黑；附魔金上方有小水塘的箱子单独拉黑。所有黑名单独立存
 * {@code fo-enchanted-gold-auto.json}，不修改古城搜索的记录文件。
 */
public class FOEnchantedGoldCollector extends FOEnchantedGoldRepair {

public FOEnchantedGoldCollector() {
    super(AddonTemplate.CATEGORY, "FO 附魔金采集",
        "自动飞向古城、下竖井、只取附魔金苹果；满 64 自动存潜影盒，"
            + "并按阈值补给经验瓶、修复鞘翅与镐子。需先关闭古城搜索的自动偷取。");

    linkSearchSetting = sgGeneral.add(new BoolSetting.Builder()
        .name("联动古城搜索")
        .description("读取古城战利品搜索的附魔金/两者标记，只处理这些箱子")
        .defaultValue(true)
        .build());

    autoSearchSetting = sgGeneral.add(new BoolSetting.Builder()
        .name("无标记自动搜索")
        .description("没有可用标记时，调用古城搜索模块跑一次搜索；对方模块未启用则暂停提示")
        .defaultValue(true)
        .build());

    targetApplesSetting = sgGeneral.add(new IntSetting.Builder()
        .name("目标数量")
        .description("累计拿到多少个附魔金苹果后停机（入盒后仍计入）")
        .defaultValue(64)
        .min(1).max(576)
        .sliderMin(1).sliderMax(256)
        .build());

    maxChestsPerCitySetting = sgGeneral.add(new IntSetting.Builder()
        .name("每城最多开箱")
        .description("同一座城最多处理多少个目标箱，防止单城耗尽时间")
        .defaultValue(8)
        .min(1).max(64)
        .sliderMin(1).sliderMax(32)
        .build());

    minHeightSetting = sgFlight.add(new IntSetting.Builder()
        .name("巡航最低高度")
        .description("低于此高度改用抬头爬升；默认 215，再低就可能撞山")
        .defaultValue(215)
        .min(-32).max(320)
        .sliderMin(0).sliderMax(320)
        .build());

    maxHeightSetting = sgFlight.add(new IntSetting.Builder()
        .name("巡航最高高度")
        .description("高于此高度改用滑翔下降；默认 300（世界顶 320）")
        .defaultValue(300)
        .min(0).max(320)
        .sliderMin(0).sliderMax(320)
        .build());

    riseHeightSetting = sgFlight.add(new IntSetting.Builder()
        .name("提升高度")
        .description("起飞后先爬到此高度再巡航（默认 300）")
        .defaultValue(300)
        .min(0).max(320)
        .sliderMin(0).sliderMax(320)
        .build());

    pitchRotateUpSetting = sgFlight.add(new DoubleSetting.Builder()
        .name("抬头速度")
        .description("俯仰平滑开启时，抬头爬升每游戏刻转多少度（默认 5.45）")
        .defaultValue(5.45)
        .min(1.0).max(20.0)
        .sliderMin(1.0).sliderMax(12.0)
        .build());

    pitchRotateDownSetting = sgFlight.add(new DoubleSetting.Builder()
        .name("低头速度")
        .description("俯仰平滑开启时，俯冲低头每游戏刻转多少度（默认 0.9）")
        .defaultValue(0.9)
        .min(0.5).max(2.0)
        .sliderMin(0.5).sliderMax(2.0)
        .build());

    autoFireworkBoostSetting = sgFlight.add(new BoolSetting.Builder()
        .name("自动补烟花")
        .description("只在抬头速度不足或低于最低高度时补，俯冲段不烧烟花")
        .defaultValue(true)
        .build());

    fireworkVelocityThresholdSetting = sgFlight.add(new DoubleSetting.Builder()
        .name("补烟花速度阈值")
        .description("抬头阶段垂直速度低于此值才补烟花（负值=已在下坠）")
        .defaultValue(-0.35)
        .min(-0.5).max(1.0)
        .sliderMin(-0.5).sliderMax(0.5)
        .build());

    fireworkBoostCooldownSetting = sgFlight.add(new IntSetting.Builder()
        .name("补烟花冷却")
        .description("两发补烟花之间至少间隔多少游戏刻")
        .defaultValue(10)
        .min(0).max(100)
        .sliderMin(0).sliderMax(100)
        .build());

    slowFallBoostSetting = sgFlight.add(new BoolSetting.Builder()
        .name("缓降辅助")
        .description("降到落点 3 格内时每 2 刻反向一次，原地荡着下降")
        .defaultValue(true)
        .build());

    ascendThrustSetting = sgFlight.add(new DoubleSetting.Builder()
        .name("升井补烟花速度")
        .description("竖井内垂直上升速度低于此值就补烟花（一次补 2 发）")
        .defaultValue(0.3)
        .min(0.0).max(1.5)
        .sliderMin(0.0).sliderMax(1.0)
        .build());

    minFireworksSetting = sgFlight.add(new IntSetting.Builder()
        .name("最低烟花数量")
        .description("少于这个数量拒绝起飞")
        .defaultValue(64)
        .min(1).max(512)
        .sliderMin(1).sliderMax(256)
        .build());

    landingRetriesSetting = sgFlight.add(new IntSetting.Builder()
        .name("落点重选次数")
        .description("落点是水/岩浆/悬空时最多换几个落点")
        .defaultValue(3)
        .min(1).max(10)
        .sliderMin(1).sliderMax(10)
        .build());

    fireworkIntervalSetting = sgFlight.add(new DoubleSetting.Builder()
        .name("烟花间隔")
        .description("巡航时两发烟花之间至少间隔多少秒（p40 默认 2.0）")
        .defaultValue(2.0)
        .min(0.5).max(10.0)
        .sliderMin(0.5).sliderMax(5.0)
        .build());

    pitchSmoothSetting = sgFlight.add(new BoolSetting.Builder()
        .name("俯仰平滑")
        .description("俯仰角逐游戏刻过渡，避免瞬间抬头/低头触发反作弊")
        .defaultValue(true)
        .build());

    fluidLookaheadSetting = sgShaft.add(new IntSetting.Builder()
        .name("流体前瞻格数")
        .description("每下挖一格，额外向下检查多少格")
        .defaultValue(2)
        .min(0).max(6)
        .sliderMin(0).sliderMax(6)
        .build());

    blacklistOnFluidSetting = sgShaft.add(new BoolSetting.Builder()
        .name("遇流体拉黑当前箱")
        .description("竖井或通道遇水/岩浆时，拉黑当前箱子并换位置")
        .defaultValue(true)
        .build());

    abandonUnderwaterSetting = sgShaft.add(new BoolSetting.Builder()
        .name("水下古城自动放弃")
        .description("从城顶到地表整列被水淹时，整城拉黑放弃")
        .defaultValue(true)
        .build());

    wardenDistanceSetting = sgShaft.add(new IntSetting.Builder()
        .name("监守者安全距离")
        .description("监守者进入此范围立即暂停作业（0 表示不检测）")
        .defaultValue(24)
        .min(0).max(64)
        .sliderMin(0).sliderMax(64)
        .build());

    autoPackSetting = sgStorage.add(new BoolSetting.Builder()
        .name("自动存盒")
        .description("附魔金达到目标或背包满时，自动装进潜影盒")
        .defaultValue(true)
        .build());

    storageModeSetting = sgStorage.add(new EnumSetting.Builder<StorageMode>()
        .name("存盒方式")
        .description("末影箱加潜影盒：存完把盒子放回末影箱；随身潜影盒：盒子留在背包")
        .defaultValue(StorageMode.ENDER_CHEST)
        .build());

    minEmptyBoxesSetting = sgStorage.add(new IntSetting.Builder()
        .name("最少空潜影盒")
        .description("背包/末影箱里少于这个数量时暂停提示")
        .defaultValue(1)
        .min(1).max(16)
        .sliderMin(1).sliderMax(8)
        .build());

    packThresholdSetting = sgStorage.add(new IntSetting.Builder()
        .name("存盒门槛")
        .description("背包里攒够多少个附魔金苹果才停靠存盒（不满不存）")
        .defaultValue(64)
        .min(1).max(576)
        .sliderMin(1).sliderMax(256)
        .build());

    autoRepairSetting = sgRepair.add(new BoolSetting.Builder()
        .name("自动修复装备")
        .description("鞘翅或镐子低于阈值时，用地表停靠投附魔之瓶修复")
        .defaultValue(true)
        .build());

    elytraThresholdSetting = sgRepair.add(new DoubleSetting.Builder()
        .name("鞘翅修复阈值")
        .description("鞘翅剩余耐久低于此百分比触发修复")
        .defaultValue(20.0)
        .min(1.0).max(90.0)
        .sliderMin(1.0).sliderMax(90.0)
        .build());

    pickaxeThresholdSetting = sgRepair.add(new DoubleSetting.Builder()
        .name("镐子修复阈值")
        .description("镐子剩余耐久低于此百分比触发修复")
        .defaultValue(20.0)
        .min(1.0).max(90.0)
        .sliderMin(1.0).sliderMax(90.0)
        .build());

    repairTargetSetting = sgRepair.add(new DoubleSetting.Builder()
        .name("修复目标")
        .description("修到此百分比以上停止投瓶（默认 100：鞘翅低于 20% 就一次修满）")
        .defaultValue(100.0)
        .min(30.0).max(100.0)
        .sliderMin(30.0).sliderMax(100.0)
        .build());

    minSafeDurabilitySetting = sgRepair.add(new IntSetting.Builder()
        .name("最低安全耐久")
        .description("剩余耐久低于此点数时不再投瓶，先换备用装备")
        .defaultValue(8)
        .min(1).max(64)
        .sliderMin(1).sliderMax(64)
        .build());

    autoSupplyBottlesSetting = sgRepair.add(new BoolSetting.Builder()
        .name("自动补充经验瓶")
        .description("经验瓶低于最低数量时，从末影箱补到目标数量")
        .defaultValue(true)
        .build());

    minBottlesSetting = sgRepair.add(new IntSetting.Builder()
        .name("经验瓶最低数量")
        .description("低于此数量先补给，不带着几瓶硬修")
        .defaultValue(32)
        .min(1).max(512)
        .sliderMin(1).sliderMax(256)
        .build());

    targetBottlesSetting = sgRepair.add(new IntSetting.Builder()
        .name("经验瓶目标数量")
        .description("补给时补到此数量（默认约 3 组）")
        .defaultValue(192)
        .min(1).max(1024)
        .sliderMin(32).sliderMax(576)
        .build());

    minTotemsSetting = sgRepair.add(new IntSetting.Builder()
        .name("最低图腾数量")
        .description("不死图腾少于这个数量就停靠补给；任何一次停靠补给都会顺带补到该数量")
        .defaultValue(5)
        .min(1).max(64)
        .sliderMin(1).sliderMax(16)
        .build());

    maxBottlesPerRepairSetting = sgRepair.add(new IntSetting.Builder()
        .name("每次修复最多瓶数")
        .description("一次停靠最多投多少瓶，防止异常消耗")
        .defaultValue(128)
        .min(1).max(512)
        .sliderMin(1).sliderMax(256)
        .build());

    mainHandPickaxeSetting = sgRepair.add(new BoolSetting.Builder()
        .name("修复时主手镐")
        .description("开：主手镐、副手投瓶；服务器不认副手时自动回退主手投瓶、副手镐")
        .defaultValue(true)
        .build());

    pauseWithoutBottlesSetting = sgRepair.add(new BoolSetting.Builder()
        .name("无经验瓶时暂停")
        .description("关闭后允许不带病飞行；默认开启，宁停不摔")
        .defaultValue(true)
        .build());

    stageTimeoutSetting = sgSafety.add(new IntSetting.Builder()
        .name("单阶段超时")
        .description("同一阶段卡住多少秒后暂停（0 表示不检测）；飞行/降落/作业各有自己的失败出口")
        .defaultValue(120)
        .min(0).max(300)
        .sliderMin(0).sliderMax(120)
        .build());

    returnWhenFullSetting = sgSafety.add(new BoolSetting.Builder()
        .name("背包满自动返航")
        .description("背包没有空位时先升井存盒再回来取；关掉则原地暂停")
        .defaultValue(true)
        .build());

    chestTimeoutSetting = sgSafety.add(new IntSetting.Builder()
        .name("单箱最长作业")
        .description("同一箱从盘旋到升井超过多少分钟就拉黑换下一个（0 关闭）")
        .defaultValue(8)
        .min(0).max(30)
        .sliderMin(0).sliderMax(20)
        .build());

    searchModule = Modules.get().get(FOAncientCitySearch.class);

    FoStopKey.install(this);
}

@Override
public void onActivate() {
    loadStore();
    state = State.CHECK;
    stateTicks = 0;
    statusText = "装备检查";
    cities = List.of();
    currentCity = null;
    currentChest = null;
    cityIndex = 0;
    openedInCity = 0;
    fakeCityFailures = 0;
    fakeCityBlacklistPending = false;
    totalCollected = 0;
    packedTotal = 0;
    openedTotal = 0;
    failedTotal = 0;
    repairCount = 0;
    autoSearchRequested = false;
    searchWaitTicks = 0;
    rescanAttempts = 0;
    totemSupplyUnavailable = false;
    needRepairAfterAscent = false;
    pauseAfterAscent = false;
    stationStep = StationStep.NONE;
    stationNeedPack = false;
    stationNeedSupply = false;
    stationEcPos = null;
    stationEcOwned = false;
    stationBoxTakeMode = false;
    stationSupplyBoxPending = false;
    stationSupplyBoxDone = false;
    stationBoxPos = null;
    stationBoxSlot = -1;
    stationOriginalOffhand = ItemStack.EMPTY;
    lootApplesBefore = -1;
    lootCooldown = 0;
    repairUsed = 0;
    repairAttempts = 0;
    repairModeB = false;
    repairTriedFallback = false;
    repairThenSelect = false;
    // 上一轮残留的飞行/补给中间变量全部归零，避免开模块第一 tick 就按旧数据跑
    legTicks = 0;
    hoverTicks = 0;
    dropTicks = 0;
    supplySpot = null;
    glideFailTicks = 0;
    glideRecoverTicks = 0;
    glideRecovering = false;
    landingRecover = false;
    recoverStageTick = 0;
    recoverCount = 0;
    landingFailures = 0;
    climbing = false;
    firstFireworkDone = false;
    smoothedPitch = 0f;
    info("启动：目标 " + targetApplesSetting.get() + " 个附魔金苹果。");
}

@Override
public void onDeactivate() {
    commitLootProgress();
    PathManagers.get().stop();
    PathManagers.get().setAllowBreak(true);
    releaseForward();
    if (mc.player != null && mc.player.currentScreenHandler != mc.player.playerScreenHandler) {
        mc.player.closeHandledScreen();
    }
    state = State.IDLE;
    statusText = "已关闭";
}

@Override
public WWidget getWidget(GuiTheme theme) {
    WSection section = theme.section("采集状态", true);
    WTable table = section.add(theme.table()).expandX().widget();
    statusStage = addStatusRow(theme, table, "阶段", statusText);
    statusCity = addStatusRow(theme, table, "当前城市",
        currentCity == null ? "无" : "第 " + (cityIndex + 1) + " 座");
    statusOpened = addStatusRow(theme, table, "已开箱", String.valueOf(openedTotal));
    statusCollected = addStatusRow(theme, table, "已取附魔金", String.valueOf(totalCollected));
    statusPacked = addStatusRow(theme, table, "已入盒", String.valueOf(packedTotal));
    statusRepair = addStatusRow(theme, table, "修复次数", String.valueOf(repairCount));
    statusElytra = addStatusRow(theme, table, "鞘翅耐久", "—");
    statusPickaxe = addStatusRow(theme, table, "镐子耐久", "—");
    statusBottles = addStatusRow(theme, table, "经验瓶", "—");
    statusFailed = addStatusRow(theme, table, "失败次数", String.valueOf(failedTotal));
    statusBlacklist = addStatusRow(theme, table, "黑名单",
        store.cityCount(scope()) + " 城 / " + store.chestCount(scope()) + " 箱");

    WButton clearCities = section.add(theme.button("清空城市黑名单")).expandX().widget();
    clearCities.action = () -> {
        store.clearCities(scope());
        saveStore();
        info("已清空当前作用域的城市黑名单。");
    };
    WButton clearChests = section.add(theme.button("清空箱子黑名单")).expandX().widget();
    clearChests.action = () -> {
        store.clearChests(scope());
        saveStore();
        info("已清空当前作用域的箱子黑名单。");
    };
    return section;
}

static WLabel addStatusRow(GuiTheme theme, WTable table, String name, String value) {
    table.add(theme.label(name));
    WLabel label = table.add(theme.label(value)).expandCellX().widget();
    table.row();
    return label;
}

/** 设置页打开时让状态区跟着 tick 刷新（WLabel 是可变文本，直接 set 即可）。 */
void updateStatusWidgets() {
    if (statusStage == null || mc.player == null) return;
    statusStage.set(statusText);
    statusCity.set(currentCity == null ? "无" : "第 " + (cityIndex + 1) + " 座");
    statusOpened.set(String.valueOf(openedTotal));
    statusCollected.set(String.valueOf(totalCollected));
    statusPacked.set(String.valueOf(packedTotal));
    statusRepair.set(String.valueOf(repairCount));
    statusFailed.set(String.valueOf(failedTotal));
    statusBlacklist.set(store.cityCount(scope()) + " 城 / " + store.chestCount(scope()) + " 箱");
    ItemStack elytra = elytraStack();
    statusElytra.set(elytra.getItem() == Items.ELYTRA
        ? String.format("%.0f%%", GearRepairLogic.remainingPercent(elytra.getMaxDamage(), elytra.getDamage()))
        : "未装备");
    ItemStack pick = pickaxeStack();
    statusPickaxe.set(pick.isEmpty()
        ? "无" : String.format("%.0f%%", GearRepairLogic.remainingPercent(pick.getMaxDamage(), pick.getDamage())));
    statusBottles.set(String.valueOf(countBottles()));
}

@EventHandler
void onTick(TickEvent.Pre event) {
    if (mc.player == null || mc.world == null) return;
    if (state == State.IDLE || state == State.DONE || state == State.PAUSE) return;
    if (mc.world.getRegistryKey() != World.OVERWORLD) {
        pause("已离开主世界，附魔金采集停止");
        return;
    }

    stateTicks++;
    // legTicks 只在一整段飞行里累加：起飞→巡航→盘旋→落点算同一程，换目标才清零
    if (state == State.TAKEOFF || state == State.CRUISE
        || state == State.HOVER || state == State.DROP) {
        legTicks++;
    }
    // 单箱作业计时：从盘旋开始，覆盖降落、挖井、开箱、升井；换目标在 beginTakeoff 清零
    if (state == State.HOVER || state == State.DROP || state == State.DIG
        || state == State.LOOT || state == State.ASCEND) {
        chestTicks++;
    }
    if (stateTicks % 5 == 0) updateStatusWidgets();
    if (currentChest != null
        && ChestTimeBudgetLogic.expired(chestTicks, chestTimeoutSetting.get())) {
        chestTicks = 0;
        if (state == State.DIG || state == State.LOOT || state == State.ASCEND) {
            abortShaft("单箱作业超时", false, EnchantedGoldStore.REASON_TIMEOUT);
        } else {
            blacklistCurrentChest(EnchantedGoldStore.REASON_TIMEOUT);
        }
        return;
    }
    // 只给可以「原地等」的状态做超时；飞行/作业段各有自己的失败出口
    if (stageTimeoutSetting.get() > 0
        && stateTicks > stageTimeoutSetting.get() * 20
        && (state == State.CHECK || state == State.NEXT_TARGET
            || state == State.DECIDE)) {
        pause("阶段 " + statusText + " 超时，已暂停");
        return;
    }

    try {
        switch (state) {
            case CHECK -> onCheck();
            case TAKEOFF -> onTakeoff();
            case CRUISE -> onCruise();
            case HOVER -> onHover();
            case DROP -> onDrop();
            case DIG -> onDig();
            case LOOT -> onLoot();
            case ASCEND -> onAscend();
            case DECIDE -> onDecide();
            case SUPPLY_LANDING -> onSupplyLanding();
            case STORAGE -> onStation();
            case REPAIR -> onRepair();
            case NEXT_TARGET -> onNextTarget();
            default -> {
            }
        }
    } catch (Throwable t) {
        error("任务异常：" + t);
        t.printStackTrace();
        pause("任务异常，已暂停");
    }
}

Direction directionFromShaftToChest() {
    if (shaftColumn == null || currentChest == null) return Direction.NORTH;
    int dx = currentChest.x() - shaftColumn.getX();
    int dz = currentChest.z() - shaftColumn.getZ();
    if (Math.abs(dx) >= Math.abs(dz)) {
        return dx >= 0 ? Direction.EAST : Direction.WEST;
    }
    return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
}
}
