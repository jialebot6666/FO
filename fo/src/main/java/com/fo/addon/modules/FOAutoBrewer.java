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

/**
 * FO 炼药大管家（可管理多个酿造台，手长版 / 多台并行）。
 *
 * <p>只做 <b>神龟</b> 或 <b>力量</b>（二选一），变体三选一：普通 / 强化 / 延长。
 *
 * <p><b>手长操作</b>（用户口径）：所有目标（酿造台、材料容器、水瓶桶、成品箱、展示框）
 * 都必须在「手长 <b>4.5 格（固定，不可调）</b>」以内；模块<b>不寻路、不走路</b>，
 * 只在你站的位置手能够得到的地方操作。超出距离会提示站近一点。
 *
 * <p><b>多台同时炼药 + 计时</b>：半径内的<b>所有</b>酿造台都纳入任务列表，
 * 逐台开界面装料后离开；每台独立计时（读界面 brewTime 倒计时 + 实测每刻耗时自适应），
 * 到点再回去收/上下一道材料，所以多台可以同时咕嘟。
 *
 * <p><b>燃料</b>：烈焰粉由漏斗自动送进酿造台，模块只等待、不自己放；烈焰粉在材料侧只作为力量的主材料。
 *
 * <p>展示框自动配置：材料（地狱疣 / 烈焰粉 / 萤石粉 / 红石 / 海龟壳）→ 离框最近的木桶或潜影盒；
 * 水瓶 → 离框最近的木桶；成品 → 离玩家最近的箱子或潜影盒（单点位）。
 */
public class FOAutoBrewer extends Module {
    private static final int SLOT_INGREDIENT = 3;
    private static final int SCAN_INTERVAL_TICKS = 200;
    private static final int BREW_TICKS = 400;
    /** 手长固定 4.5 格（不可调、设置页隐藏）。 */
    private static final double REACH = 4.5;
    /** 清空模式固定一次清 4 台后倒一次废品箱（不可调、设置页隐藏）。 */
    private static final int CLEANUP_BATCH = 4;

    private final MinecraftClient mc = MinecraftClient.getInstance();

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // ---------- 设置 ----------

    public enum Target {
        TURTLE_MASTER("神龟"),
        STRENGTH("力量");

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

    private final Setting<Target> target = sgGeneral.add(new EnumSetting.Builder<Target>()
        .name("药水品种")
        .description("药水品种")
        .defaultValue(Target.TURTLE_MASTER)
        .build());

    private final Setting<VariantMode> variantMode = sgGeneral.add(new EnumSetting.Builder<VariantMode>()
        .name("强化")
        .description("普通 延长 强化该药水")
        .defaultValue(VariantMode.BASE)
        .build());

    private final Setting<Boolean> splashMode = sgGeneral.add(new BoolSetting.Builder()
        .name("喷溅型")
        .description("打开后做成喷溅型")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> cleanup = sgGeneral.add(new BoolSetting.Builder()
        .name("清空一次附近酿造台")
        .description("清空酿造台里面的残留")
        .defaultValue(false)
        .build());

    private final Setting<Integer> supplyMultiplier = sgGeneral.add(new IntSetting.Builder()
        .name("取料倍数")
        .description("默认1是两台的材料，增加为倍数增长")
        .defaultValue(1)
        .min(1).max(8)
        .sliderMin(1).sliderMax(8)
        .build());

    private final Setting<RunMode> runMode = sgGeneral.add(new EnumSetting.Builder<RunMode>()
        .name("运行次数")
        .description("仅炼一次是对附近酿造台酿造一次目标药水，一直是根据计刻计算每个酿造台都不会有空闲")
        .defaultValue(RunMode.ONCE)
        .build());

    private final Setting<Boolean> autoDisable = sgGeneral.add(new BoolSetting.Builder()
        .name("完成后自动关闭")
        .description("「仅炼一次」跑完一轮后自动关闭模块。")
        .defaultValue(true)
        .visible(() -> runMode.get() == RunMode.ONCE)
        .build());

    private final Setting<Keybind> closeKey = sgGeneral.add(new KeybindSetting.Builder()
        .name("快捷关闭键")
        .description("快速关闭")
        .defaultValue(Keybind.fromKey(GLFW.GLFW_KEY_ESCAPE))
        .action(this::toggle)
        .build());

    // ---------- 运行期 ----------

    private enum State {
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

    private enum VisitKind {
        START,
        ADVANCE
    }

    /** 一次扫描的结果。 */
    private record Site(
        List<BlockPos> stands,
        BlockPos waterBarrel,
        Map<Item, BlockPos> materialContainers,
        BlockPos output,
        int frames
    ) {
    }

    /** 一台酿造台的任务与计时。 */
    private static final class StandJob {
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

    private State state = State.SCAN;
    private State lastState = State.SCAN;
    private int stateTicks;
    private boolean pendingStart = true;

    private Site site;
    private final List<StandJob> jobs = new ArrayList<>();

    private int scanCooldown;
    private int closeWait;
    private int waitTicks;
    private int openRetries;
    private int reachWarnTicks;
    private boolean reachWarned;

    private StandJob currentJob;
    private VisitKind visitKind;
    private BlockPos visitPos;

    private BlockPos supplyPos;
    private Item supplyItem; // null = 水瓶
    private int supplyNeed;

    private double tickMsEma = 50.0;
    private int scanCount;
    /** 取料完成后回到的状态（通常是继续刚才那台酿造台）。 */
    private State afterSupplyState = State.SCAN;
    /** 取料时「已经点了、但客户端还没同步到」的期望数量（防止同一格重复点）。 */
    private int supplyPendingTarget;
    private int supplyPendingTicks;
    /** 当前第几轮（「一直」模式会一直加）。 */
    private int round = 1;
    /** 上一次提示过的「缺少材料/位置」清单（内容不变就不重复刷聊天栏）。 */
    private String lastMissingNotice = "";

    // ---------- 一次性清空模式 ----------
    private boolean cleanupActive;
    private final List<BlockPos> cleanupStands = new ArrayList<>();
    private int cleanupIndex;
    private int cleanupStandsSinceDump;
    private final List<ItemStack> junkSamples = new ArrayList<>();
    private BlockPos junkChest;
    /** 容器里已经取不到够用的量（打完这批就标记，下次扫描再重试，避免反复开空桶）。 */
    private final Set<Item> exhaustedItems = new HashSet<>();
    private boolean exhaustedWater;

    public FOAutoBrewer() {
        super(AddonTemplate.CATEGORY, "FO 炼药大管家",
            "可管理多个酿造台，酿造神龟和力量的大部分款式。");
    }

    // ---------- 生命周期 ----------

    @Override
    public void onActivate() {
        state = State.SCAN;
        lastState = State.SCAN;
        stateTicks = 0;
        pendingStart = true;
        site = null;
        jobs.clear();
        currentJob = null;
        visitKind = null;
        visitPos = null;
        supplyPos = null;
        supplyItem = null;
        supplyNeed = 0;
        scanCooldown = 0;
        closeWait = 0;
        waitTicks = 0;
        openRetries = 0;
        reachWarnTicks = 0;
        reachWarned = false;
        tickMsEma = 50.0;
        exhaustedItems.clear();
        exhaustedWater = false;
        afterSupplyState = State.SCAN;
        supplyPendingTarget = 0;
        supplyPendingTicks = 0;
        round = 1;
        cleanupActive = false;
        cleanupStands.clear();
        cleanupIndex = 0;
        cleanupStandsSinceDump = 0;
        junkSamples.clear();
        junkChest = null;
    }

    // ---------- 主循环 ----------

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        if (mc.player.isDead() || mc.player.getHealth() <= 0) {
            fail("玩家死亡，停止自动炼药");
            return;
        }

        if (scanCooldown > 0) scanCooldown--;

        if (pendingStart) {
            startRun();
            if (state == State.FAILED) return;
        }

        // 一次性清空模式：勾上就执行，做完自动关掉
        if (cleanup.get()) {
            if (!cleanupActive) startCleanup();
        } else if (cleanupActive) {
            abortCleanup();
        }

        if (closeWait > 0) {
            closeWait--;
            return;
        }

        if (isContainerOpen() && !stateExpectsGui()) {
            closeScreen();
            return;
        }

        if (state != lastState) {
            lastState = state;
            stateTicks = 0;
        } else if (state != State.WAIT && state != State.SCAN && state != State.CLEAN_WAIT
                && state != State.DONE && state != State.FAILED) {
            if (++stateTicks > 20 * 20) {
                fail("卡在状态 %s 超过 20 秒", state.name());
                return;
            }
        }

        if (scanCooldown <= 0) {
            scan();
            scanCooldown = state == State.WAIT_SCAN ? 20 : SCAN_INTERVAL_TICKS;
        }

        // 清空模式期间接管全部动作（做完/中止后再回到正常炼药）
        if (cleanupActive) {
            tickCleanup();
            return;
        }

        switch (state) {
            case WAIT_SCAN -> tickWaitScan();
            case SCAN, WAIT -> plan();
            case SUPPLY_GO -> tickSupplyGo();
            case SUPPLY_OPEN -> tickSupplyOpen();
            case SUPPLY_TAKE -> tickSupplyTake();
            case STAND_GO -> tickStandGo();
            case STAND_OPEN -> tickStandOpen();
            case STAND_STEP -> tickStandStep();
            case DEPOSIT_GO -> tickDepositGo();
            case DEPOSIT_OPEN -> tickDepositOpen();
            case DEPOSIT_STEP -> tickDepositStep();
            case DONE, FAILED -> {
            }
        }
    }

    // ---------- 启动 ----------

    private void startRun() {
        pendingStart = false;
        state = State.WAIT_SCAN;
        scanCooldown = 0;
        waitTicks = 0;
        jobs.clear();
    }

    /** 扫描阶段：一直重扫，直到「酿造台 + 水瓶桶 + 所有材料容器」都扫到才开始干活。 */
    private void tickWaitScan() {
        if (site == null) {
            if (scanCooldown <= 0) scan();
            return;
        }

        List<String> missing = missingForStart();
        if (missing.isEmpty()) {
            lastMissingNotice = "";
            state = State.SCAN;
            return;
        }

        // 缺什么材料/位置就在聊天栏报一次（清单变了才再报，避免每 tick 刷屏）
        String key = String.join("、", missing);
        if (!key.equals(lastMissingNotice)) {
            lastMissingNotice = key;
            warning("缺少材料/位置：%s（补好后会自动继续）", key);
        }
    }

    /** 开始前必须已经扫到的位置；返回缺失项（空 = 齐了）。 */
    private List<String> missingForStart() {
        List<String> missing = new ArrayList<>();
        if (jobs.isEmpty()) missing.add("酿造台");

        if (site != null) {
            if (site.waterBarrel() == null) missing.add("水瓶展示框对应的木桶");

            Batch batch = batch();
            Item base = BrewPotionChain.baseIngredient(batch.family());
            if (!site.materialContainers().containsKey(Items.NETHER_WART)) {
                missing.add("「地狱疣」展示框对应的容器");
            }
            if (!site.materialContainers().containsKey(base)) {
                missing.add("「" + BrewPotionChain.name(base) + "」展示框对应的容器");
            }
            Item variant = BrewPotionChain.variantIngredient(batch.variant());
            if (variant != null && !site.materialContainers().containsKey(variant)) {
                missing.add("「" + BrewPotionChain.name(variant) + "」展示框对应的容器");
            }
            if (splash() && !site.materialContainers().containsKey(Items.GUNPOWDER)) {
                missing.add("「火药」展示框对应的容器");
            }
        } else {
            missing.add("扫描结果");
        }
        return missing;
    }

    private Batch batch() {
        Family family = switch (target.get()) {
            case TURTLE_MASTER -> Family.TURTLE_MASTER;
            case STRENGTH -> Family.STRENGTH;
        };
        Variant variant = switch (variantMode.get()) {
            case BASE -> Variant.BASE;
            case STRONG -> Variant.STRONG;
            case LONG -> Variant.LONG;
        };
        return new Batch(family, variant);
    }

    /** 清空一台的任务状态，让它可以从头再酿一批。 */
    private void resetJob(StandJob job) {
        job.phase = 0;
        job.brewing = false;
        job.pendingNext = false;
        job.skipped = false;
        job.done = false;
        job.dueMs = 0;
        job.lastCheckMs = 0;
        job.lastBrewTime = -1;
        job.brewStartMs = 0;
        job.totalBrewMs = 0;
        job.fuelWaitTicks = 0;
        job.fuelWarned = false;
    }

    private void finishRun() {
        state = State.DONE;
        if (autoDisable.get() && runMode.get() == RunMode.ONCE) toggle();
    }

    private void fail(String message, Object... args) {
        // 聊天日志已按用户要求全部关闭（失败仍会停止模块）
        state = State.FAILED;
        toggle();
    }

    // ---------- 调度 ----------

    private void plan() {
        if (jobs.isEmpty()) {
            fail("手长 %.1f 格内没找到酿造台", REACH);
            return;
        }

        // 1) 成品入箱：背包里攒够一批就去存（或全部做完后收尾）
        int potions = countPlayer(stack -> isProducedPotion(stack));
        boolean allDone = jobs.stream().allMatch(job -> job.done);
        boolean hasOutput = site != null && site.output() != null;
        if (potions > 0 && hasOutput && (potions >= 6 || allDone)) {
            beginDeposit();
            return;
        }
        if (allDone) {
            if (potions > 0 && hasOutput) {
                beginDeposit();
            } else if (potions > 0) {
                finishRun();
            } else if (runMode.get() == RunMode.FOREVER) {
                // 一直模式：正常情况下每台收完就立刻重启（不会走到这里）；
                // 走到这里说明所有台都被跳过了，等 10 秒后的重扫自动重试。
                state = State.WAIT;
            } else {
                finishRun();
            }
            return;
        }

        long now = System.currentTimeMillis();

        // 3) 还没开始过的台子：优先开酿
        for (StandJob job : jobs) {
            if (job.done || job.brewing) continue;
            beginStand(job, VisitKind.START);
            return;
        }

        // 4) 到点的台子：回去看结果 / 上下一道材料 / 收
        StandJob earliest = null;
        for (StandJob job : jobs) {
            if (job.done || !job.brewing) continue;
            if (job.dueMs <= now) {
                beginStand(job, VisitKind.ADVANCE);
                return;
            }
            if (earliest == null || job.dueMs < earliest.dueMs) earliest = job;
        }

        // 5) 都在等：睡到最早到期
        if (earliest != null) {
            state = State.WAIT;
            return;
        }

        // 理论上到不了这里
        finishRun();
    }

    private void beginStand(StandJob job, VisitKind kind) {
        currentJob = job;
        visitKind = kind;
        visitPos = job.pos;
        state = State.STAND_GO;
        openRetries = 0;
        waitTicks = 0;
        reachWarnTicks = 0;
        reachWarned = false;
    }

    private void beginSupply(BlockPos container, Item item, int need) {
        beginSupply(container, item, need, State.SCAN);
    }

    private void beginSupply(BlockPos container, Item item, int need, State after) {
        afterSupplyState = after;
        supplyPos = container;
        supplyItem = item;
        supplyNeed = need;
        state = State.SUPPLY_GO;
        openRetries = 0;
        waitTicks = 0;
        reachWarnTicks = 0;
        reachWarned = false;
    }

    private void beginDeposit() {
        state = State.DEPOSIT_GO;
        openRetries = 0;
        waitTicks = 0;
        reachWarnTicks = 0;
        reachWarned = false;
    }

    // ---------- 补给 ----------

    /** 还差多少件这个材料（按未完成的步骤估算，只用于决定一次取多少）。 */
    private int pendingCount(Item item) {
        List<Item> steps = brewSteps();
        int index = steps.indexOf(item);
        if (index < 0) return 0;
        int n = 0;
        for (StandJob job : jobs) {
            if (job.done) continue;
            boolean started = job.phase > 0 || job.brewing || job.pendingNext;
            int next;
            if (!started) {
                next = 0;
            } else if (job.pendingNext) {
                next = job.phase;
            } else {
                next = job.phase + 1;
            }
            if (index >= next) n++;
        }
        return n;
    }

    /** 这一趟取多少：强化材料/火药补一组；可堆叠按剩余需求；不可堆叠按「2 台用量 × 倍数」。 */
    private int amountToFetch(Item item) {
        Batch batch = batch();
        int per = Math.max(1, BrewPotionChain.requirements(batch).getOrDefault(item, 1));
        int pending = Math.max(per, pendingCount(item));
        int maxStack = Math.max(1, new ItemStack(item).getMaxCount());
        if (item == BrewPotionChain.variantIngredient(batch.variant()) || item == Items.GUNPOWDER) {
            return maxStack;
        }
        if (maxStack > 1) {
            return Math.max(per, Math.min(pending, maxStack));
        }
        return Math.max(per, per * 2 * supplyMultiplier.get());
    }

    /**
     * 手里没有 / 快用完某个材料：关掉酿造台界面，去对应容器取一批，取完自动回到刚才那台继续。
     *
     * @param item null = 水瓶
     */
    private boolean fetchMissing(Item item) {
        if (item == null) {
            if (exhaustedWater) {
                warning("缺少材料：水瓶（请补充水瓶桶）");
                fail("水瓶不够了，请补充水瓶桶");
                return false;
            }
            BlockPos barrel = site == null ? null : site.waterBarrel();
            if (barrel == null) {
                warning("缺少材料：水瓶（没找到水瓶展示框对应的木桶）");
                fail("没找到水瓶展示框对应的木桶");
                return false;
            }
            closeScreen();
            beginSupply(barrel, null, BrewPotionChain.BOTTLES_PER_BATCH * 2 * supplyMultiplier.get(), State.STAND_GO);
            return true;
        }

        if (exhaustedItems.contains(item)) {
            warning("缺少材料：%s（容器里取不到了，请补充）", BrewPotionChain.name(item));
            fail("容器里没有「%s」了，请补充", BrewPotionChain.name(item));
            return false;
        }
        BlockPos container = site == null ? null : site.materialContainers().get(item);
        if (container == null) {
            warning("缺少材料：%s（没找到它的展示框对应的木桶/潜影盒）", BrewPotionChain.name(item));
            fail("没找到「%s」展示框对应的木桶/潜影盒", BrewPotionChain.name(item));
            return false;
        }
        closeScreen();
        beginSupply(container, item, amountToFetch(item), State.STAND_GO);
        return true;
    }

    private void tickSupplyGo() {
        if (supplyPos == null) {
            state = State.SCAN;
            return;
        }
        if (!reachable(supplyPos)) {
            warnReach(supplyPos, "材料容器");
            return;
        }
        openBlock(supplyPos);
        state = State.SUPPLY_OPEN;
        waitTicks = 0;
        openRetries = 0;
    }

    private void tickSupplyOpen() {
        if (isStorageOpen()) {
            state = State.SUPPLY_TAKE;
            return;
        }
        if (++waitTicks > 40) {
            if (++openRetries > 3 || supplyPos == null) {
                fail("打不开材料容器");
                return;
            }
            openBlock(supplyPos);
            waitTicks = 0;
        }
    }

    private void tickSupplyTake() {
        if (!isStorageOpen()) {
            state = State.SCAN;
            return;
        }

        int actual = countTarget(supplyItem);
        // 上一 tick 已经点过：等服务器把槽位同步回客户端再点下一次，避免同一格重复点
        if (supplyPendingTarget > 0) {
            if (actual >= supplyPendingTarget || actual >= supplyNeed) {
                supplyPendingTarget = 0;
                supplyPendingTicks = 0;
            } else if (++supplyPendingTicks > 40) {
                supplyPendingTarget = 0;
                supplyPendingTicks = 0;
            } else {
                return;
            }
        }

        if (actual >= supplyNeed) {
            closeScreen();
            state = afterSupplyState;
            afterSupplyState = State.SCAN;
            return;
        }
        if (freeSlots() <= 0) {
            closeScreen();
            fail("背包没有空位，无法继续取料（请清理背包后重开）");
            return;
        }
        ScreenHandler handler = handler();
        if (handler == null) return;
        int containerSize = handler.slots.size() - 36;

        // 一次快照收集所有匹配槽位，本 tick 把所有缺的都点掉（频率固定 Max）
        List<Integer> candidates = new ArrayList<>();
        for (int i = 0; i < containerSize; i++) {
            ItemStack stack = handler.getSlot(i).getStack();
            if (supplyItem == null ? BrewPotionChain.isWaterBottle(stack) : stack.isOf(supplyItem)) {
                candidates.add(i);
            }
        }
        if (candidates.isEmpty()) {
            closeScreen();
            if (actual <= 0) {
                String missingName = supplyItem == null ? "水瓶" : BrewPotionChain.name(supplyItem);
                warning("缺少材料：%s（请补充）", missingName);
                fail("容器里没有「%s」了，请补充", missingName);
                return;
            }
            // 已经拿到一部分：先用手上的，标记耗尽，下次扫描（10 秒后）再试
            if (supplyItem == null) exhaustedWater = true;
            else exhaustedItems.add(supplyItem);
            state = afterSupplyState;
            afterSupplyState = State.SCAN;
            return;
        }

        int deficit = supplyNeed - actual;
        int limit = actionLimit();
        int clicks = 0;
        int gain = 0;
        for (int idx : candidates) {
            if (deficit <= 0 || clicks >= limit) break;
            int count = Math.max(1, handler.getSlot(idx).getStack().getCount());
            quickMove(idx);
            deficit -= count;
            gain += count;
            clicks++;
        }
        if (clicks > 0) {
            supplyPendingTarget = actual + gain;
            supplyPendingTicks = 0;
            acted();
        }
    }

    // ---------- 酿造台 ----------

    private void tickStandGo() {
        if (visitPos == null) {
            state = State.SCAN;
            return;
        }
        if (!reachable(visitPos)) {
            warnReach(visitPos, "酿造台");
            return;
        }
        openBlock(visitPos);
        state = State.STAND_OPEN;
        waitTicks = 0;
        openRetries = 0;
    }

    private void tickStandOpen() {
        if (handler() instanceof BrewingStandScreenHandler) {
            state = State.STAND_STEP;
            waitTicks = 0;
            openRetries = 0;
            return;
        }
        if (++waitTicks > 40) {
            if (++openRetries > 3 || visitPos == null) {
                fail("打不开酿造台");
                return;
            }
            openBlock(visitPos);
            waitTicks = 0;
        }
    }

    private void tickStandStep() {
        BrewingStandScreenHandler stand = brewingHandler();
        if (stand == null || currentJob == null) {
            finishVisit();
            return;
        }
switch (visitKind) {
            case START -> stepStart(stand);
            case ADVANCE -> stepAdvance(stand);
        }
    }

    /**
     * 第一次装料 / 中断后恢复：先看 3 个药水槽里已经有什么，再决定从哪一步接着酿。
     * <p>不把半成品（粗制药水等）搬回背包——那会把背包塞满、模块卡住（用户实机报的 bug）。
     */
    private void stepStart(BrewingStandScreenHandler stand) {
        Batch batch = batch();
        List<Item> steps = brewSteps();

        int empty = 0;
        int water = 0;
        int awkward = 0;
        int preSplash = 0;
        int target = 0;
        int baseOnly = 0;
        int other = 0;
        for (int i = 0; i < 3; i++) {
            ItemStack s = stand.getSlot(i).getStack();
            if (s.isEmpty()) {
                empty++;
            } else if (BrewPotionChain.isWaterBottle(s)) {
                water++;
            } else if (BrewPotionChain.isAwkward(s)) {
                awkward++;
            } else if (isTargetPotion(s)) {
                target++;
            } else if (splash() && BrewPotionChain.isNormalPotionOf(s, batch.family(), batch.variant())) {
                preSplash++;
            } else if (BrewPotionChain.isFamilyPotion(s, batch.family(), false)) {
                baseOnly++;
            } else {
                other++;
            }
        }

        // 不认识的药水：什么都不动，跳过这台（请用户自己清理），绝不搬回背包
        if (other > 0) {
            currentJob.done = true;
            currentJob.skipped = true;
            if (!currentJob.skipWarned) {
                currentJob.skipWarned = true;
            }
            finishVisit();
            return;
        }

        int nonEmpty = 3 - empty;
        // 有药水且全是成品：直接收（频率 Max，一次收完）
        if (nonEmpty > 0 && target == nonEmpty) {
            List<Integer> slots = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                if (isTargetPotion(stand.getSlot(i).getStack())) slots.add(i);
            }
            if (slots.isEmpty()) {
                currentJob.done = true;
                finishVisit();
                return;
            }
            int limit = Math.min(actionLimit(), slots.size());
            for (int k = 0; k < limit; k++) {
                quickMove(slots.get(k));
            }
            acted();
            return;
        }

        // 从哪一步接着酿
        int startStep;
        if (water > 0 || empty == 3) {
            startStep = 0;
        } else if (awkward > 0) {
            startStep = 1;
        } else if (preSplash > 0) {
            startStep = steps.size() - 1;                                   // 药水已到目标，只差火药
        } else if (baseOnly > 0) {
            int variantIndex = steps.indexOf(BrewPotionChain.variantIngredient(batch.variant()));
            startStep = variantIndex >= 0 ? variantIndex : steps.size() - 1;
        } else {
            startStep = 0;
        }

        // 阶段 0 才需要补水瓶（频率 Max，一次放完，用不同的玩家槽位避免重复点）
        if (startStep == 0) {
            List<Integer> emptySlots = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                if (stand.getSlot(i).getStack().isEmpty()) emptySlots.add(i);
            }
            if (!emptySlots.isEmpty()) {
                List<Integer> bottleSlots = findPlayerIndices(BrewPotionChain::isWaterBottle, emptySlots.size());
                if (bottleSlots.isEmpty()) {
                    fetchMissing(null);
                    return;
                }
                int ops = Math.min(Math.min(actionLimit(), emptySlots.size()), bottleSlots.size());
                for (int k = 0; k < ops; k++) {
                    placeFromInventory(bottleSlots.get(k), emptySlots.get(k), 1);
                }
                acted();
                return;
            }
        }

        // 等漏斗燃料
        if (stand.getFuel() <= 0) {
            if (++currentJob.fuelWaitTicks > 20 * 15) {
                warning("缺少燃料：烈焰粉（漏斗没有送进酿造台，请检查漏斗）");
                fail("等待燃料超时：酿造台燃料槽一直没有烈焰粉，请检查漏斗");
                return;
            }
            if (!currentJob.fuelWarned && currentJob.fuelWaitTicks > 20 * 5) {
                currentJob.fuelWarned = true;
                warning("缺少燃料：烈焰粉（酿造台燃料槽是空的，等待漏斗供料）");
            }
            return;
        }

        // 槽里已经有材料 = 上次刚投完料就被中断，直接当已开始
        if (!stand.getSlot(SLOT_INGREDIENT).getStack().isEmpty()) {
            currentJob.phase = startStep;
            finishBrewStart();
            return;
        }

        Item ingredient = startStep >= 0 && startStep < steps.size() ? steps.get(startStep) : null;
        if (ingredient == null) {
            currentJob.done = true;
            finishVisit();
            return;
        }
        // 强化材料 / 火药：少于 10 个先补一组
        if ((ingredient == BrewPotionChain.variantIngredient(batch.variant()) || ingredient == Items.GUNPOWDER)
            && countPlayerItem(ingredient) < 10) {
            fetchMissing(ingredient);
            return;
        }
        int playerIndex = findPlayerIndex(stack -> stack.isOf(ingredient));
        if (playerIndex < 0) {
            fetchMissing(ingredient);
            return;
        }
        placeFromInventory(playerIndex, SLOT_INGREDIENT, 1);
        acted();
        currentJob.phase = startStep;
        finishBrewStart();
    }

    /** 回来查看：还在咕嘟→更新计时；已完成→上下一道材料，或收成品。 */
    private void stepAdvance(BrewingStandScreenHandler stand) {
        StandJob job = currentJob;
        int brewTime = stand.getBrewTime();
        long now = System.currentTimeMillis();

        if (brewTime > 0) {
            // 用两次观测的 brewTime 差值实测「每刻多少毫秒」，掉刻也能自适应
            if (job.lastBrewTime > 0 && job.lastBrewTime > brewTime) {
                double measured = (now - job.lastCheckMs) / (double) (job.lastBrewTime - brewTime);
                if (measured >= 20 && measured <= 500) {
                    tickMsEma = tickMsEma * 0.7 + measured * 0.3;
                }
            }
            job.lastBrewTime = brewTime;
            job.lastCheckMs = now;
            job.dueMs = now + (long) (brewTime * tickMsEma * 1.05);
            closeScreen();
            state = State.SCAN;
            return;
        }

        // brewTime == 0
        List<Item> steps = brewSteps();

        // 已经判定本阶段完成、只差放下一道材料（可能在等漏斗燃料）
        if (job.pendingNext) {
            Item ingredient = stepIngredient(job.phase);
            if (ingredient == null) {
                fail("内部错误：阶段 %d 材料为空", job.phase);
                return;
            }
            if (stand.getFuel() <= 0) {
                if (++job.fuelWaitTicks > 20 * 15) {
                    warning("缺少燃料：烈焰粉（漏斗没有送进酿造台，请检查漏斗）");
                    fail("等待燃料超时：酿造台燃料槽一直没有烈焰粉，请检查漏斗");
                    return;
                }
                if (!job.fuelWarned && job.fuelWaitTicks > 20 * 5) {
                    job.fuelWarned = true;
                    warning("缺少燃料：烈焰粉（酿造台燃料槽是空的，等待漏斗供料）");
                }
                return;
            }
            if (!stand.getSlot(SLOT_INGREDIENT).getStack().isEmpty()) return;
            if ((ingredient == BrewPotionChain.variantIngredient(batch().variant()) || ingredient == Items.GUNPOWDER)
                && countPlayerItem(ingredient) < 10) {
                if (fetchMissing(ingredient)) return;
                return;
            }
            int playerIndex = findPlayerIndex(stack -> stack.isOf(ingredient));
            if (playerIndex < 0) {
                if (fetchMissing(ingredient)) return;
                return;
            }
            placeFromInventory(playerIndex, SLOT_INGREDIENT, 1);
            acted();
            job.pendingNext = false;
            finishBrewStart();
            return;
        }

        if (!stand.getSlot(SLOT_INGREDIENT).getStack().isEmpty()) {
            // 材料还在槽里 = 还没开始（多半在等漏斗燃料，或服务器下一 tick 才拉满 brewTime）
            if (stand.getFuel() <= 0) {
                if (++job.fuelWaitTicks > 20 * 15) {
                    warning("缺少燃料：烈焰粉（漏斗没有送进酿造台，请检查漏斗）");
                fail("等待燃料超时：酿造台燃料槽一直没有烈焰粉，请检查漏斗");
                    return;
                }
                if (!job.fuelWarned && job.fuelWaitTicks > 20 * 5) {
                    job.fuelWarned = true;
                    warning("缺少燃料：烈焰粉（酿造台燃料槽是空的，等待漏斗供料）");
                }
                return;
            }
            // 有燃料：等 brewTime 起来（掉刻时可能 1 秒才一 tick，给足 10 秒）
            if (++waitTicks > 20 * 10) {
                fail("酿造没有开始，请检查材料配方/燃料");
            }
            return;
        }

        // 材料被消耗、brewTime 归零 = 这一阶段完成
        job.totalBrewMs += Math.max(0, now - job.brewStartMs);
        job.lastBrewTime = -1;
        job.fuelWaitTicks = 0;
        job.fuelWarned = false;

        if (job.phase < steps.size() - 1) {
            job.phase++;
            job.pendingNext = true;
            // 下一 tick 走 pendingNext 分支（先等燃料再放料）
            return;
        }

        // 最后一道也完成：收成品（频率 Max，一次收完）
        List<Integer> filled = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            if (!stand.getSlot(i).getStack().isEmpty()) filled.add(i);
        }
        if (!filled.isEmpty()) {
            int limit = Math.min(actionLimit(), filled.size());
            for (int k = 0; k < limit; k++) {
                quickMove(filled.get(k));
            }
            acted();
            return;
        }
        job.done = true;
        job.brewing = false;
        if (runMode.get() == RunMode.FOREVER) {
            // 流水线：这台收完立刻清空状态，下一 tick 就能重新装水开酿，不等其它台
            resetJob(job);
        }
        finishVisit();
    }

    private void finishBrewStart() {
        StandJob job = currentJob;
        long now = System.currentTimeMillis();
        job.brewing = true;
        job.pendingNext = false;
        job.brewStartMs = now;
        job.lastCheckMs = now;
        job.lastBrewTime = -1;
        job.dueMs = now + (long) (BREW_TICKS * tickMsEma * 1.05);
        job.fuelWaitTicks = 0;
        job.fuelWarned = false;
        closeScreen();
        state = State.SCAN;
    }

    private void finishVisit() {
        closeScreen();
        currentJob = null;
        visitKind = null;
        visitPos = null;
        state = State.SCAN;
    }

    // ---------- 批次辅助 ----------

    private boolean splash() {
        return splashMode.get();
    }

    /** 当前批次要走的全部步骤材料（喷溅款最后多一步火药）。 */
    private List<Item> brewSteps() {
        return BrewPotionChain.steps(batch(), splash());
    }

    /** 当前阶段对应的材料；越界返回 null。 */
    private Item stepIngredient(int step) {
        List<Item> steps = brewSteps();
        return step >= 0 && step < steps.size() ? steps.get(step) : null;
    }

    /** 每个 tick 槽位操作上限：频率固定 Max（不可调、设置页隐藏），本 tick 能拿多少拿多少。 */
    private int actionLimit() {
        // 频率固定 Max（不可调、设置页隐藏）：每个 tick 能操作多少就操作多少
        return Integer.MAX_VALUE;
    }

    private int countTarget(Item item) {
        return item == null ? countPlayer(BrewPotionChain::isWaterBottle) : countPlayerItem(item);
    }

    /** 找出前 max 个满足条件的玩家背包槽位（同一 tick 批量操作时避免重复点同一格）。 */
    private List<Integer> findPlayerIndices(Predicate<ItemStack> filter, int max) {
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < 36 && result.size() < max; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (!stack.isEmpty() && filter.test(stack)) result.add(i);
        }
        return result;
    }

    private boolean isTargetPotion(ItemStack stack) {
        Batch b = batch();
        return BrewPotionChain.isTargetPotion(stack, b.family(), b.variant(), splash());
    }

    private boolean isProducedPotion(ItemStack stack) {
        return isTargetPotion(stack);
    }

    // ---------- 成品存放 ----------

    private void tickDepositGo() {
        if (site == null || site.output() == null) {
            fail("没有可用的成品箱");
            return;
        }
        if (!reachable(site.output())) {
            warnReach(site.output(), "成品箱");
            return;
        }
        openBlock(site.output());
        state = State.DEPOSIT_OPEN;
        waitTicks = 0;
        openRetries = 0;
    }

    private void tickDepositOpen() {
        if (isStorageOpen()) {
            state = State.DEPOSIT_STEP;
            return;
        }
        if (++waitTicks > 40) {
            if (++openRetries > 3 || site == null || site.output() == null) {
                fail("打不开成品箱");
                return;
            }
            openBlock(site.output());
            waitTicks = 0;
        }
    }

    private void tickDepositStep() {
        if (!isStorageOpen()) {
            state = State.SCAN;
            return;
        }
ScreenHandler handler = handler();
        if (handler == null) return;

        List<Integer> potionSlots = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            if (isProducedPotion(mc.player.getInventory().getStack(i))) potionSlots.add(i);
        }
        if (potionSlots.isEmpty()) {
            closeScreen();
            state = State.SCAN;
            return;
        }
        int limit = Math.min(actionLimit(), potionSlots.size());
        for (int k = 0; k < limit; k++) {
            quickMove(playerSlotId(handler, potionSlots.get(k)));
        }
        acted();
    }

    // ---------- 一次性清空模式（废品箱） ----------

    private void startCleanup() {
        cleanupActive = true;
        cleanupIndex = 0;
        cleanupStandsSinceDump = 0;
        cleanupStands.clear();
        junkSamples.clear();
        currentJob = null;
        visitKind = null;
        visitPos = null;
        closeScreen();
        // 清空后让正常流程从「按现有内容续酿」重新判断，避免旧任务状态错乱
        for (StandJob job : jobs) resetJob(job);
        state = State.CLEAN_WAIT;
        waitTicks = 0;
    }

    private void abortCleanup() {
        cleanupActive = false;
        cleanupStands.clear();
        junkSamples.clear();
        closeScreen();
        state = State.SCAN;
    }

    private void finishCleanup() {
        int cleaned = cleanupIndex;
        cleanupActive = false;
        cleanupStands.clear();
        junkSamples.clear();
        closeScreen();
        state = State.SCAN;
        cleanup.set(false);
    }

    private void tickCleanup() {
        switch (state) {
            case CLEAN_WAIT -> tickCleanWait();
            case CLEAN_GO -> tickCleanGo();
            case CLEAN_OPEN -> tickCleanOpen();
            case CLEAN_STEP -> tickCleanStep();
            case JUNK_GO -> tickJunkGo();
            case JUNK_OPEN -> tickJunkOpen();
            case JUNK_STEP -> tickJunkStep();
            default -> finishCleanup();
        }
    }

    private void tickCleanWait() {
        boolean hasStands = !jobs.isEmpty();
        if (hasStands && junkChest != null) {
            cleanupStands.clear();
            for (StandJob job : jobs) cleanupStands.add(job.pos);
            state = State.CLEAN_GO;
            waitTicks = 0;
            return;
        }
        if (++waitTicks % 100 == 1) {
            List<String> missing = new ArrayList<>();
            if (!hasStands) missing.add("手长内的酿造台");
            if (junkChest == null) missing.add("「腐肉」展示框最近的箱子（废品箱）");
        }
    }

    private void tickCleanGo() {
        if (cleanupStandsSinceDump >= CLEANUP_BATCH && !junkSamples.isEmpty()) {
            beginJunkDump();
            return;
        }
        if (cleanupIndex >= cleanupStands.size()) {
            beginJunkDump();
            return;
        }
        BlockPos pos = cleanupStands.get(cleanupIndex);
        if (!reachable(pos)) {
            cleanupIndex++;
            cleanupStandsSinceDump++;
            return;
        }
        openBlock(pos);
        state = State.CLEAN_OPEN;
        waitTicks = 0;
        openRetries = 0;
    }

    private void tickCleanOpen() {
        if (handler() instanceof BrewingStandScreenHandler) {
            state = State.CLEAN_STEP;
            waitTicks = 0;
            openRetries = 0;
            return;
        }
        if (++waitTicks > 40) {
            cleanupIndex++;
            cleanupStandsSinceDump++;
            state = State.CLEAN_GO;
            waitTicks = 0;
            openRetries = 0;
        }
    }

    private void tickCleanStep() {
        BrewingStandScreenHandler stand = brewingHandler();
        if (stand == null) {
            closeScreen();
            cleanupIndex++;
            cleanupStandsSinceDump++;
            state = State.CLEAN_GO;
            return;
        }

        // 背包满了先把垃圾倒进废品箱腾地方
        if (freeSlots() <= 0 && !junkSamples.isEmpty()) {
            closeScreen();
            beginJunkDump();
            return;
        }

        // 频率固定 Max（不可调、设置页隐藏）：本 tick 把这台能清的全清掉
        boolean cleared = false;
        // 1) 材料槽：全部清出
        ItemStack ingredient = stand.getSlot(SLOT_INGREDIENT).getStack();
        if (!ingredient.isEmpty()) {
            addJunk(ingredient);
            quickMove(SLOT_INGREDIENT);
            cleared = true;
        }
        // 2) 药水槽：全部清出（不管水瓶/粗制/成品的什么药水都丢，燃料槽不动）
        for (int i = 0; i < 3; i++) {
            ItemStack stack = stand.getSlot(i).getStack();
            if (stack.isEmpty()) continue;
            addJunk(stack);
            quickMove(i);
            cleared = true;
        }
        if (cleared) {
            acted();
            return;
        }

        // 这台清完了
        closeScreen();
        cleanupIndex++;
        cleanupStandsSinceDump++;
        state = State.CLEAN_GO;
    }

    private void beginJunkDump() {
        if (junkSamples.isEmpty()) {
            afterDump();
            return;
        }
        if (junkChest == null) {
            junkSamples.clear();
            afterDump();
            return;
        }
        state = State.JUNK_GO;
        waitTicks = 0;
        openRetries = 0;
    }

    private void afterDump() {
        cleanupStandsSinceDump = 0;
        if (cleanupIndex >= cleanupStands.size()) {
            finishCleanup();
        } else {
            state = State.CLEAN_GO;
        }
    }

    private void tickJunkGo() {
        if (junkChest == null) {
            junkSamples.clear();
            afterDump();
            return;
        }
        if (!reachable(junkChest)) {
            junkSamples.clear();
            afterDump();
            return;
        }
        openBlock(junkChest);
        state = State.JUNK_OPEN;
        waitTicks = 0;
        openRetries = 0;
    }

    private void tickJunkOpen() {
        if (isStorageOpen()) {
            state = State.JUNK_STEP;
            waitTicks = 0;
            openRetries = 0;
            return;
        }
        if (++waitTicks > 40) {
            if (++openRetries > 3) {
                junkSamples.clear();
                afterDump();
                return;
            }
            openBlock(junkChest);
            waitTicks = 0;
        }
    }

    private void tickJunkStep() {
        if (!isStorageOpen()) {
            junkSamples.clear();
            afterDump();
            return;
        }
        ScreenHandler handler = handler();
        if (handler == null) return;

        // 频率固定 Max：本 tick 把所有垃圾堆都点到
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.isEmpty()) continue;
            if (findJunkSample(stack) != null) slots.add(i);
        }
        if (slots.isEmpty()) {
            closeScreen();
            junkSamples.clear();
            afterDump();
            return;
        }
        for (int slot : slots) {
            ItemStack stack = mc.player.getInventory().getStack(slot);
            ItemStack sample = findJunkSample(stack);
            if (sample == null) continue;
            int count = stack.getCount();
            quickMove(playerSlotId(handler, slot));
            sample.setCount(Math.max(0, sample.getCount() - count));
            if (sample.getCount() <= 0) junkSamples.remove(sample);
        }
        acted();
    }

    private void addJunk(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        for (ItemStack sample : junkSamples) {
            if (ItemStack.areItemsAndComponentsEqual(sample, stack)) {
                sample.setCount(sample.getCount() + stack.getCount());
                return;
            }
        }
        junkSamples.add(stack.copy());
    }

    private ItemStack findJunkSample(ItemStack stack) {
        for (ItemStack sample : junkSamples) {
            if (sample.getCount() <= 0) continue;
            if (ItemStack.areItemsAndComponentsEqual(sample, stack)) return sample;
        }
        return null;
    }

    // ---------- 手长判定 ----------

    private void warnReach(BlockPos pos, String what) {
        if (!reachWarned) {
            reachWarned = true;
        }
        if (++reachWarnTicks > 20 * 15) {
            fail("%s 一直不在手长范围内", what);
        }
    }

    private boolean reachable(BlockPos pos) {
        if (mc.player == null || pos == null) return false;
        // 用「眼睛到方块包围盒最近点」的距离判定，阈值取 min(模块 4.5, 服务端同步来的实际交互距离)，
        // 再留 0.05 格余量：客户端放宽会出现「以为够得着、实际服务端拒绝交互」→ 容器永远打不开。
        double range = Math.min(REACH, BlockClicker.interactionRange());
        double r = Math.max(1.0, range - 0.05);
        Vec3d eye = mc.player.getEyePos();
        double dx = Math.max(Math.max(pos.getX() - eye.x, 0.0), eye.x - (pos.getX() + 1.0));
        double dy = Math.max(Math.max(pos.getY() - eye.y, 0.0), eye.y - (pos.getY() + 1.0));
        double dz = Math.max(Math.max(pos.getZ() - eye.z, 0.0), eye.z - (pos.getZ() + 1.0));
        return dx * dx + dy * dy + dz * dz <= r * r;
    }

    // ---------- 扫描 ----------

    private void scan() {
        if (mc.player == null || mc.world == null) return;

        BlockPos playerPos = mc.player.getBlockPos();
        double radius = REACH;
        // 展示框/容器只是「标记」：允许比手长稍微远一点也能被识别到；
        // 真正取料/开界面时再按手长判定（够不着会提示站近点，而不是直接说"找不到"）。
        double markerRange = radius + 4.0;
        List<BlockPos> stands = new ArrayList<>();
        Map<Item, BlockPos> materials = new HashMap<>();
        BlockPos waterBarrel = null;
        BlockPos junkChestFound = null;
        int frames = 0;

        scanCount++;
        exhaustedItems.clear();
        exhaustedWater = false;

        for (Entity entity : mc.world.getEntities()) {
            if (!(entity instanceof ItemFrameEntity frame)) continue;
            double frameDist = Math.sqrt(frame.squaredDistanceTo(mc.player));
            if (frameDist > markerRange) continue;

            ItemStack marker = frame.getHeldItemStack();
            if (marker.isEmpty()) continue;
            frames++;

            BlockPos anchor = frame.getBlockPos();

            // 腐肉标记 = 废品箱（清空模式把垃圾丢进离它最近的箱子）
            if (marker.isOf(Items.ROTTEN_FLESH)) {
                BlockPos found = nearestBlock(anchor, markerRange,
                    state -> state.getBlock() == Blocks.CHEST || state.getBlock() == Blocks.TRAPPED_CHEST);
                if (found != null) {
                    junkChestFound = closer(junkChestFound, found, anchor);
                }
                continue;
            }

            if (BrewPotionChain.isWaterBottle(marker)) {
                BlockPos found = nearestBlock(anchor, markerRange, state -> state.getBlock() == Blocks.BARREL);
                if (found != null) {
                    waterBarrel = closer(waterBarrel, found, anchor);
                }
                continue;
            }
            boolean handled = false;
            for (Item material : BrewPotionChain.MATERIAL_MARKERS) {
                if (!marker.isOf(material)) continue;
                handled = true;
                BlockPos found = nearestBlock(anchor, markerRange,
                    state -> state.getBlock() == Blocks.BARREL || state.getBlock() instanceof ShulkerBoxBlock);
                if (found == null) continue;
                BlockPos best = closer(materials.get(material), found, anchor);
                if (best != null) materials.put(material, best);
            }
            // 常见误放：海龟鳞甲（scute）不是炼药材料，炼药要海龟壳（头盔）；仍按海龟壳的来源兜底
            if (!handled && marker.isOf(Items.TURTLE_SCUTE) && !materials.containsKey(Items.TURTLE_HELMET)) {
                BlockPos found = nearestBlock(anchor, markerRange,
                    state -> state.getBlock() == Blocks.BARREL || state.getBlock() instanceof ShulkerBoxBlock);
                if (found != null) {
                    materials.put(Items.TURTLE_HELMET, found);
                }
            }
        }

        for (BlockPos pos : nearestBlocks(playerPos, radius, state -> state.getBlock() == Blocks.BREWING_STAND)) {
            stands.add(pos);
        }

        List<BlockPos> outputs = nearestBlocks(playerPos, radius,
            state -> state.getBlock() == Blocks.CHEST
                || state.getBlock() == Blocks.TRAPPED_CHEST
                || state.getBlock() instanceof ShulkerBoxBlock);
        BlockPos output = outputs.isEmpty() ? null : outputs.get(0);

        site = new Site(stands, waterBarrel, materials, output, frames);
        junkChest = junkChestFound;

        // 第一次扫描时建立任务列表；后续重扫只更新容器位置、不重复建台子
        if (jobs.isEmpty()) {
            for (BlockPos pos : stands) jobs.add(new StandJob(pos));
        }

        // 一直模式：被跳过的台每 10 秒重试一次（用户清理掉别的药水后能自动接上）
        if (runMode.get() == RunMode.FOREVER) {
            for (StandJob job : jobs) {
                if (job.skipped && !job.brewing) {
                    job.skipped = false;
                    job.done = false;
                }
            }
        }

    }

    private List<BlockPos> nearestBlocks(BlockPos center, double radius, Predicate<BlockState> filter) {
        List<BlockPos> result = new ArrayList<>();
        if (mc.world == null) return result;
        int r = (int) Math.ceil(radius);
        BlockPos min = center.add(-r, -r, -r);
        BlockPos max = center.add(r, r, r);
        for (BlockPos pos : BlockPos.iterate(min, max)) {
            double dist = center.getSquaredDistance(pos);
            if (dist > radius * radius) continue;
            if (!filter.test(mc.world.getBlockState(pos))) continue;
            result.add(pos.toImmutable());
        }
        result.sort((a, b) -> Double.compare(center.getSquaredDistance(a), center.getSquaredDistance(b)));
        return result;
    }

    private BlockPos nearestBlock(BlockPos center, double radius, Predicate<BlockState> filter) {
        List<BlockPos> found = nearestBlocks(center, radius, filter);
        return found.isEmpty() ? null : found.get(0);
    }

    private BlockPos closer(BlockPos a, BlockPos b, BlockPos anchor) {
        if (a == null) return b;
        if (b == null) return a;
        return anchor.getSquaredDistance(a) <= anchor.getSquaredDistance(b) ? a : b;
    }

    // ---------- 交互与点击 ----------

    /**
     * 打开容器界面。
     *
     * <p>⚠️ 旧实现用 {@code Direction.getFacing(中心 - 眼睛)} 选面，选出来的是<b>背向玩家</b>的那面
     * （站在方块旁边时就是底面/命中点在地板里的那面），服务器/反作弊会判定无效交互 → 界面打不开。
     * 现在交给 {@link BlockClicker#clickBlockForContainer}：优先朝向玩家的水平面、避开被相邻方块挡住的面，
     * 重试时自动换下一个面（底面永不使用）。
     */
    private void openBlock(BlockPos pos) {
        if (mc.player == null || pos == null) return;
        BlockClicker.clickBlockForContainer(pos, openRetries, Hand.MAIN_HAND);
    }

    /** 兼容旧调用点：动作间隔固定 0（不可调、设置页隐藏），每 tick 都能操作。 */
    private void acted() {
    }

    private ScreenHandler handler() {
        return mc.player == null ? null : mc.player.currentScreenHandler;
    }

    private BrewingStandScreenHandler brewingHandler() {
        ScreenHandler handler = handler();
        return handler instanceof BrewingStandScreenHandler stand ? stand : null;
    }

    private boolean isContainerOpen() {
        if (mc.player == null || mc.currentScreen == null) return false;
        if (!(mc.currentScreen instanceof HandledScreen<?>)) return false;
        ScreenHandler handler = handler();
        return handler != null && handler != mc.player.playerScreenHandler;
    }

    private boolean isStorageOpen() {
        if (!isContainerOpen()) return false;
        return !(handler() instanceof BrewingStandScreenHandler);
    }

    private boolean stateExpectsGui() {
        return switch (state) {
            case SUPPLY_OPEN, SUPPLY_TAKE, STAND_OPEN, STAND_STEP, DEPOSIT_OPEN, DEPOSIT_STEP,
                 CLEAN_OPEN, CLEAN_STEP, JUNK_OPEN, JUNK_STEP -> true;
            default -> false;
        };
    }

    private void closeScreen() {
        if (mc.player != null && mc.currentScreen != null) {
            mc.player.closeHandledScreen();
            closeWait = 3;
        }
    }

    private void click(int slotId, int button, SlotActionType type) {
        ScreenHandler handler = handler();
        if (handler == null || mc.interactionManager == null || mc.player == null) return;
        mc.interactionManager.clickSlot(handler.syncId, slotId, button, type, mc.player);
    }

    private void quickMove(int slotId) {
        click(slotId, 0, SlotActionType.QUICK_MOVE);
    }

    private int playerSlotId(ScreenHandler handler, int playerIndex) {
        if (handler == null) return -1;
        int start = handler.slots.size() - 36;
        if (start < 0) return -1;
        return playerIndex < 9 ? start + 27 + playerIndex : start + playerIndex - 9;
    }

    private void placeFromInventory(int playerIndex, int targetSlot, int count) {
        ScreenHandler handler = handler();
        if (handler == null) return;
        int from = playerSlotId(handler, playerIndex);
        if (from < 0) return;
        click(from, 0, SlotActionType.PICKUP);
        for (int i = 0; i < count; i++) {
            click(targetSlot, 1, SlotActionType.PICKUP);
        }
        click(from, 0, SlotActionType.PICKUP);
    }

    // ---------- 背包 ----------

    private int countPlayer(Predicate<ItemStack> filter) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (!stack.isEmpty() && filter.test(stack)) count += stack.getCount();
        }
        return count;
    }

    private int countPlayerItem(Item item) {
        return countPlayer(stack -> stack.isOf(item));
    }

    /** 背包（0~35）里空格数量。 */
    private int freeSlots() {
        int empty = 0;
        for (int i = 0; i < 36; i++) {
            if (mc.player.getInventory().getStack(i).isEmpty()) empty++;
        }
        return empty;
    }

    private int findPlayerIndex(Predicate<ItemStack> filter) {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (!stack.isEmpty() && filter.test(stack)) return i;
        }
        return -1;
    }
}
