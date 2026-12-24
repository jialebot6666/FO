package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.BrewPotionChain;
import com.fo.addon.utils.BrewPotionChain.Batch;
import com.fo.addon.utils.BrewPotionChain.Family;
import com.fo.addon.utils.BrewPotionChain.Variant;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.KeybindSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.BrewingStandScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public abstract class FOAutoBrewerConfig extends meteordevelopment.meteorclient.systems.modules.Module {
    protected FOAutoBrewerConfig(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }
static final int SLOT_INGREDIENT = 3;
static final int SCAN_INTERVAL_TICKS = 200;
static final int BREW_TICKS = 400;
/** 手长固定 4.5 格（不可调、设置页隐藏）。 */
static final double REACH = 4.5;
/** 清空模式固定一次清 4 台后倒一次废品箱（不可调、设置页隐藏）。 */
static final int CLEANUP_BATCH = 4;

MinecraftClient mc = MinecraftClient.getInstance();

SettingGroup sgGeneral = settings.getDefaultGroup();

// ---------- 设置 ----------

public enum Target {
    TURTLE_MASTER("神龟"),
    STRENGTH("力量"),
    FIRE_RESISTANCE("抗火");

    private final String cn;

    Target(String cn) {
        this.cn = cn;
    }

    @Override
    public String toString() {
        return cn;
    }
}

public enum VariantMode {
    BASE("普通"),
    STRONG("强化"),
    LONG("延长");

    private final String cn;

    VariantMode(String cn) {
        this.cn = cn;
    }

    @Override
    public String toString() {
        return cn;
    }
}

/** 抗火变体：原版没有抗火 II，只有普通 / 延长。 */
public enum FireVariantMode {
    BASE("普通"),
    LONG("延长");

    private final String cn;

    FireVariantMode(String cn) {
        this.cn = cn;
    }

    @Override
    public String toString() {
        return cn;
    }
}

public enum RunMode {
    ONCE("仅炼一次"),
    FOREVER("一直");

    private final String cn;

    RunMode(String cn) {
        this.cn = cn;
    }

    @Override
    public String toString() {
        return cn;
    }
}

Setting<Target> target = sgGeneral.add(new EnumSetting.Builder<Target>()
    .name("药水品种")
    .description("药水品种")
    .defaultValue(Target.TURTLE_MASTER)
    .build());

Setting<VariantMode> variantMode = sgGeneral.add(new EnumSetting.Builder<VariantMode>()
    .name("强化")
    .description("普通 延长 强化该药水")
    .defaultValue(VariantMode.BASE)
    .visible(() -> target.get() != Target.FIRE_RESISTANCE)
    .build());

/** 抗火专用变体：没有强化档，只有普通 / 延长。 */
Setting<FireVariantMode> fireVariantMode = sgGeneral.add(new EnumSetting.Builder<FireVariantMode>()
    .name("变体")
    .description("抗火只有 普通 和 延长（红石），没有强化")
    .defaultValue(FireVariantMode.BASE)
    .visible(() -> target.get() == Target.FIRE_RESISTANCE)
    .build());

Setting<Boolean> splashMode = sgGeneral.add(new BoolSetting.Builder()
    .name("喷溅型")
    .description("打开后做成喷溅型")
    .defaultValue(false)
    .build());

Setting<Boolean> cleanup = sgGeneral.add(new BoolSetting.Builder()
    .name("清空一次附近酿造台")
    .description("清空酿造台里面的残留")
    .defaultValue(false)
    .build());

Setting<Integer> supplyMultiplier = sgGeneral.add(new IntSetting.Builder()
    .name("取料倍数")
    .description("默认1是两台的材料，增加为倍数增长")
    .defaultValue(1)
    .min(1).max(8)
    .sliderMin(1).sliderMax(8)
    .build());

Setting<RunMode> runMode = sgGeneral.add(new EnumSetting.Builder<RunMode>()
    .name("运行次数")
    .description("仅炼一次是对附近酿造台酿造一次目标药水，一直是根据计刻计算每个酿造台都不会有空闲")
    .defaultValue(RunMode.ONCE)
    .build());

Setting<Boolean> autoDisable = sgGeneral.add(new BoolSetting.Builder()
    .name("完成后自动关闭")
    .description("「仅炼一次」跑完一轮后自动关闭模块。")
    .defaultValue(true)
    .visible(() -> runMode.get() == RunMode.ONCE)
    .build());

Setting<Keybind> closeKey = sgGeneral.add(new KeybindSetting.Builder()
    .name("快捷关闭键")
    .description("快速关闭")
    .defaultValue(Keybind.fromKey(GLFW.GLFW_KEY_ESCAPE))
    .action(this::toggle)
    .build());

// ---------- 运行期 ----------

enum State {
    WAIT_SCAN,
    CLEAN_WAIT,
    CLEAN_GO,
    CLEAN_OPEN,
    CLEAN_STEP,
    JUNK_GO,
    JUNK_OPEN,
    JUNK_STEP,
    SCAN,
    SUPPLY_GO,
    SUPPLY_OPEN,
    SUPPLY_TAKE,
    STAND_GO,
    STAND_OPEN,
    STAND_STEP,
    DEPOSIT_GO,
    DEPOSIT_OPEN,
    DEPOSIT_STEP,
    WAIT,
    DONE,
    FAILED
}

enum VisitKind {
    START,
    ADVANCE
}

/** 一次扫描的结果。 */
record Site(
    List<BlockPos> stands,
    BlockPos waterBarrel,
    Map<Item, BlockPos> materialContainers,
    BlockPos output,
    int frames
) {
}

/** 一台酿造台的任务与计时。 */
static final class StandJob {
    final BlockPos pos;
    int phase;                  // 0=地狱疣 1=主材料 2=变体
    boolean brewing;            // 已经把某道材料放进去、正在等 brewTime 走完
    boolean pendingNext;        // 已判定本阶段完成，正在等燃料放下一道材料
    boolean skipped;            // 台里有不认识的药水，本轮先跳过（「一直」模式会定期重试）
    boolean skipWarned;
    boolean done;
    long dueMs;                 // 预计这一阶段酿好、该回去看的时间
    long lastCheckMs;
    int lastBrewTime = -1;      // 上次看到的 brewTime（400→0 倒计时）
    long brewStartMs;           // 这一阶段开始时间（放材料的时刻）
    long totalBrewMs;           // 该台已累计的酿造时长（计时用）
    int fuelWaitTicks;
    boolean fuelWarned;

    StandJob(BlockPos pos) {
        this.pos = pos;
    }
}

State state = State.SCAN;
State lastState = State.SCAN;
int stateTicks;
boolean pendingStart = true;

Site site;
List<StandJob> jobs = new ArrayList<>();

int scanCooldown;
int closeWait;
int waitTicks;
int openRetries;
int reachWarnTicks;
boolean reachWarned;

StandJob currentJob;
VisitKind visitKind;
BlockPos visitPos;

BlockPos supplyPos;
Item supplyItem; // null = 水瓶
int supplyNeed;

double tickMsEma = 50.0;
int scanCount;
/** 取料完成后回到的状态（通常是继续刚才那台酿造台）。 */
State afterSupplyState = State.SCAN;
/** 取料时「已经点了、但客户端还没同步到」的期望数量（防止同一格重复点）。 */
int supplyPendingTarget;
int supplyPendingTicks;
/** 当前第几轮（「一直」模式会一直加）。 */
int round = 1;
/** 上一次提示过的「缺少材料/位置」清单（内容不变就不重复刷聊天栏）。 */
String lastMissingNotice = "";

// ---------- 一次性清空模式 ----------
boolean cleanupActive;
List<BlockPos> cleanupStands = new ArrayList<>();
int cleanupIndex;
int cleanupStandsSinceDump;
List<ItemStack> junkSamples = new ArrayList<>();
BlockPos junkChest;
/** 容器里已经取不到够用的量（打完这批就标记，下次扫描再重试，避免反复开空桶）。 */
Set<Item> exhaustedItems = new HashSet<>();
boolean exhaustedWater;
}
