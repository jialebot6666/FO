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

public abstract class FOEnchantedGoldConfig extends meteordevelopment.meteorclient.systems.modules.Module {
    protected FOEnchantedGoldConfig(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** 主状态机。基座照鞘翅采集：起飞 → 巡航 → 降落 → 作业 → 补给 → 再起飞。 */
enum State {
    IDLE, CHECK, TAKEOFF, CRUISE, HOVER, DROP, DIG, LOOT,
    ASCEND, DECIDE, SUPPLY_LANDING, STORAGE, REPAIR, NEXT_TARGET, DONE, PAUSE
}

/** 升井子阶段：对中 → 起跳 → 滑翔上升。 */
enum AscendPhase { CENTER, LAUNCH, GLIDE }

/** 地表存储会话子步骤，与鞘翅采集的 StoragePhase 一一对应。 */
enum StationStep {
    NONE, PLACE_EC, OPEN_EC, TAKE_BOX, CLOSE_EC, PLACE_BOX, OPEN_BOX, FILL_BOX,
    CLOSE_BOX, MINE_BOX, REOPEN_EC, STORE_BOX, TAKE_SUPPLIES, MINE_EC, FINISH
}

/** 存盒方式。 */
public enum StorageMode {
    ENDER_CHEST("末影箱加潜影盒"),
    BACKPACK("随身潜影盒");

    private final String label;

    StorageMode(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}

static final String STORE_FILE_NAME = "fo-enchanted-gold-auto.json";

SettingGroup sgGeneral = settings.getDefaultGroup();
SettingGroup sgFlight = settings.createGroup("飞行");
SettingGroup sgShaft = settings.createGroup("竖井");
SettingGroup sgStorage = settings.createGroup("存盒");
SettingGroup sgRepair = settings.createGroup("耐久与补给");
SettingGroup sgSafety = settings.createGroup("安全");

Setting<Boolean> linkSearchSetting;
Setting<Boolean> autoSearchSetting;
Setting<Integer> targetApplesSetting;
Setting<Integer> maxChestsPerCitySetting;

Setting<Integer> minHeightSetting;
Setting<Integer> maxHeightSetting;
Setting<Integer> riseHeightSetting;
Setting<Integer> minFireworksSetting;
Setting<Integer> landingRetriesSetting;
Setting<Double> fireworkIntervalSetting;
Setting<Boolean> pitchSmoothSetting;
/** 俯仰平滑：抬头速率（度/刻）。 */
Setting<Double> pitchRotateUpSetting;
/** 俯仰平滑：低头速率（度/刻）。 */
Setting<Double> pitchRotateDownSetting;
/** 抬头阶段垂直速度低于此值才补烟花。 */
Setting<Double> fireworkVelocityThresholdSetting;
Setting<Integer> fireworkBoostCooldownSetting;
Setting<Boolean> autoFireworkBoostSetting;
/** 降到落点 3 格内时每 2 刻反向一次，原地荡着下降。 */
Setting<Boolean> slowFallBoostSetting;

Setting<Integer> fluidLookaheadSetting;
Setting<Boolean> blacklistOnFluidSetting;
Setting<Boolean> abandonUnderwaterSetting;
Setting<Integer> wardenDistanceSetting;
/** 升井时竖直速度低于此值就补烟花。 */
Setting<Double> ascendThrustSetting;

Setting<Boolean> autoPackSetting;
Setting<StorageMode> storageModeSetting;
Setting<Integer> minEmptyBoxesSetting;
/** 攒够多少附魔金苹果才停靠存盒。 */
Setting<Integer> packThresholdSetting;

Setting<Boolean> autoRepairSetting;
Setting<Double> elytraThresholdSetting;
Setting<Double> pickaxeThresholdSetting;
Setting<Double> repairTargetSetting;
Setting<Integer> minSafeDurabilitySetting;
Setting<Boolean> autoSupplyBottlesSetting;
Setting<Integer> minBottlesSetting;
Setting<Integer> targetBottlesSetting;
Setting<Integer> minTotemsSetting;
Setting<Integer> maxBottlesPerRepairSetting;
Setting<Boolean> mainHandPickaxeSetting;
Setting<Boolean> pauseWithoutBottlesSetting;

Setting<Integer> stageTimeoutSetting;
Setting<Boolean> returnWhenFullSetting;
Setting<Integer> chestTimeoutSetting;
}
