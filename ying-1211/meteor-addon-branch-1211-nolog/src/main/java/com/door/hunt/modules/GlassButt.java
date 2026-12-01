package com.door.hunt.modules;

import com.door.hunt.AddonTemplate;
import com.door.hunt.mixin.PlayerMoveC2SPacketMixin;
import com.door.hunt.utils.PlayerInputUtils;
import com.door.hunt.utils.VItem;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.BlockListSetting;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.network.SequencedPacketCreator;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static meteordevelopment.meteorclient.MeteorClient.mc;


public class GlassButt extends Module {
    private static final int MAX_DEBUG_LOG = 1000;
    private static final File DEBUG_FILE = new File(MeteorClient.FOLDER, "glass-butt-debug.txt");
    private static final int MAX_ENTRIES = 8;

    private enum TargetPriority {
        LowestHealth("血量最低"),
        HighestHealth("血量最高"),
        ClosestCrosshair("准心最近"),
        FurthestCrosshair("准心最远"),
        ClosestDistance("距离最近"),
        FurthestDistance("距离最远");

        private final String label;

        TargetPriority(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private enum TargetStage {
        SEARCH,
        COUNT_ITEMS,
        READY
    }

    private enum ModuleStage {
        SEARCH,
        PLACING
    }

    private enum RotationMode {
        LegacySilentRot("低版本静默转头"),
        FullRotAfterPlace("先放后转(Full包)"),
        DelayMovement("合法(滞后移动)");

        private final String label;

        RotationMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private enum PlaceMode {
        Simulate("客户端模拟(现状)"),
        Direct("直接发包(绕过预检)");

        private final String label;

        PlaceMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static class TargetEntry {
        PlayerEntity target;
        BlockPos side;
        TargetStage stage = TargetStage.SEARCH;
        int itemCount;
    }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> items = sgGeneral.add(new BoolSetting.Builder()
        .name("items")
        .description("检测敌人四周的掉落物 (与实体互斥)。")
        .defaultValue(true)
        .onChanged(v -> onItemsChanged(v))
        .build()
    );

    private final Setting<Boolean> detectDrops = sgGeneral.add(new BoolSetting.Builder()
        .name("detect-drops")
        .description("检测掉落物触发：打开 = 检测敌人四周掉落物持续确认后进入放置循环；关闭 = 不检测掉落物，直接监听方块3破坏结束包 (STOP_DESTROY_BLOCK 且目标格是 block-3)，命中即发放置包塞入方块1。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> forceAdapt = sgGeneral.add(new BoolSetting.Builder()
        .name("force-adapt")
        .description("强制立即适配：打开后检测到挖掘结束包时立即把重试计数器置为特殊值 (-1)，下一个 tick 跳过目标格 isAir 检查直接强行发放置包（不等待客户端方块状态更新，用于客户端同步慢/服务端先处理的场景）。关闭时维持原行为：等目标格变空气才放。")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> pauseWhenEating = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-when-eating")
        .description("吃东西时暂停：吃金苹果等食物期间暂停放置循环/适配填充/掉落物检测 (转头覆盖窗口仍正常衰减)。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> entities = sgGeneral.add(new BoolSetting.Builder()
        .name("entities")
        .description("检测敌人四周的实体 (与掉落物互斥)。")
        .defaultValue(false)
        .onChanged(v -> onEntitiesChanged(v))
        .build()
    );

    private final Setting<TargetPriority> priority = sgGeneral.add(new EnumSetting.Builder<TargetPriority>()
        .name("target-priority")
        .description("敌人筛选优先级：决定放置循环中先塞谁。")
        .defaultValue(TargetPriority.ClosestDistance)
        .build()
    );

    private final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder()
        .name("range")
        .description("敌人的检测范围 (方块)。")
        .defaultValue(5)
        .range(1, 128)
        .sliderRange(1, 32)
        .build()
    );

    private final Setting<Integer> checkInterval = sgGeneral.add(new IntSetting.Builder()
        .name("check-interval")
        .description("每 x tick 检测一次方块/掉落物状态。")
        .defaultValue(5)
        .range(1, 200)
        .sliderRange(1, 60)
        .build()
    );

    private final Setting<Integer> detectCount = sgGeneral.add(new IntSetting.Builder()
        .name("detect-count")
        .description("掉落物持续存在的确认次数 (每次检测间隔 check-interval tick)：四周任一格有掉落物连续 x 次时进入放置循环。")
        .defaultValue(5)
        .range(1, 100)
        .sliderRange(1, 30)
        .build()
    );

    private final Setting<List<Block>> block1 = sgGeneral.add(new BlockListSetting.Builder()
        .name("block-1")
        .description("塞方块1：触发时塞入的方块候选列表，按顺序取玩家背包里有的第一个 (默认玻璃)。")
        .defaultValue(new ArrayList<>(List.of(Blocks.GLASS)))
        .build()
    );

    private final Setting<List<Block>> block2 = sgGeneral.add(new BlockListSetting.Builder()
        .name("block-2")
        .description("塞方块2：反穿墙时替换使用的方块候选列表，按顺序取玩家背包里有的第一个 (默认黑曜石)。")
        .defaultValue(new ArrayList<>(List.of(Blocks.OBSIDIAN)))
        .build()
    );

    private final Setting<List<Block>> block3 = sgGeneral.add(new BlockListSetting.Builder()
        .name("block-3")
        .description("方块3：敌人下半身卡入列表中任一此方块时不塞方块1 (默认黑曜石，可自行修改)。")
        .defaultValue(new ArrayList<>(List.of(Blocks.OBSIDIAN)))
        .build()
    );

    private final Setting<Boolean> antiWall = sgGeneral.add(new BoolSetting.Builder()
        .name("anti-wall")
        .description("反穿墙：敌人下半身卡在方块3中时，不塞方块1，改用塞方块2。")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> placeCount = sgGeneral.add(new IntSetting.Builder()
        .name("place-count")
        .description("放置循环总轮数：检测到掉落物后重复放置的轮数。")
        .defaultValue(8)
        .range(1, 100)
        .sliderRange(1, 30)
        .build()
    );

    private final Setting<Integer> placeInterval = sgGeneral.add(new IntSetting.Builder()
        .name("place-interval")
        .description("放置间隔 (tick，每多少 tick 执行一轮放置)。")
        .defaultValue(1)
        .range(1, 100)
        .sliderRange(1, 60)
        .build()
    );

    private final Setting<Integer> placePerTick = sgGeneral.add(new IntSetting.Builder()
        .name("place-per-tick")
        .description("每轮放置的方块数量上限 (调 2 即可一轮同时塞 2 个敌人，每人塞 1 个)。")
        .defaultValue(1)
        .range(1, 4)
        .sliderRange(1, 4)
        .build()
    );

    private final Setting<RotationMode> rotationMode = sgGeneral.add(new EnumSetting.Builder<RotationMode>()
        .name("rotation-mode")
        .description("转头模式：低版本静默转头 = 伪造 Full 移动包转向 (与放置同 tick 发出，速度快)；先放后转 = 不提前转头，先发位置包再发放置包，放置成功后才补发转向包和挥动 (仿对方 104536 日志)；合法(滞后移动) = 提前 1 tick 本地真实转向再发包 (纯合法，慢 1 tick)。")
        .defaultValue(RotationMode.LegacySilentRot)
        .build()
    );

    private final Setting<Boolean> movementProcessing = sgGeneral.add(new BoolSetting.Builder()
        .name("movement-processing")
        .description("移动处理：转头 (合法/滞后移动模式) 期间按转向角度重映射 WASD 输入，保持玩家实际运动方向不变 (例：面向90°按 W 前进，转头到180°后自动把 W 换算为 D，以继续朝原方向移动)。")
        .defaultValue(false)
        .build()
    );

    private final Setting<PlaceMode> placeMode = sgGeneral.add(new EnumSetting.Builder<PlaceMode>()
        .name("place-mode")
        .description("放置方式：客户端模拟 = 走 interactBlock 客户端预检 (冷却/实体/方块检查，现状行为)；直接发包 = 用 PendingUpdateManager 取 sequence 直接发 PlayerInteractBlockC2SPacket，绕过客户端预检由服务端裁决 (不破坏包序)。")
        .defaultValue(PlaceMode.Simulate)
        .build()
    );

    private final Setting<Double> interceptTime = sgGeneral.add(new DoubleSetting.Builder()
        .name("intercept-time")
        .description("塞方块1后拦截 PlayerActionC2SPacket 包的秒数 (支持小数，方块2不拦截)。")
        .defaultValue(3.0)
        .min(0.1)
        .max(120)
        .sliderRange(0.1, 30)
        .decimalPlaces(1)
        .build()
    );

    private final Setting<Boolean> debug = sgGeneral.add(new BoolSetting.Builder()
        .name("debug")
        .description("将状态机每一步事件输出到聊天框，并记录到日志 (设置页可一键导出)。")
        .defaultValue(false)
        .build()
    );

    private final List<TargetEntry> entries = new ArrayList<>();
    private ModuleStage stage = ModuleStage.SEARCH;
    private int intervalTicks;
    private int cooldown;
    private int roundTicks;
    private int roundsLeft;
    private Block placingBlock;
    private boolean placingIntercept;
    private long interceptUntil;
    private boolean intercepting;
    private int lastWarnTick;
    private final List<String> debugLog = new ArrayList<>();

    private double lastServerX;
    private double lastServerY;
    private double lastServerZ;
    private float lastServerYaw;
    private float lastServerPitch;
    private boolean lastServerOnGround;
    // ===== 静默转头覆盖窗口 (参考 SlimefunHelper 的包改写方案) =====
    // 覆盖期内所有带旋转的移动包 (LookAndOnGround/Full) 原地改写为目标旋转；窗口自然衰减后恢复真实旋转，
    // 不再发额外恢复包，避免“目标→真实→目标”的旋转抖动
    private boolean rotOverrideActive;
    private float rotOverrideYaw;
    private float rotOverridePitch;
    private int rotOverrideTicks;
    private boolean inMineAdaptation;

    private boolean delayPlacing;
    private boolean pendingMineAdapt;
    private BlockPos pendingPlacePos;
    private int pendingPlaceSlot;
    private Block pendingPlaceBlock;
    private float restoreYaw;
    private float restorePitch;

    private boolean mineAdaptPending;
    private BlockPos mineAdaptPos;
    private int mineAdaptTries;
    private int mineAdaptResendTicks;
    private int restoreSlot = -1;

    public static GlassButt INSTANCE;

    // ===== 移动处理 (转头期间输入重映射) =====
    private boolean moveProcessActive = false;
    private float moveProcessOldYaw = 0f;
    private float moveProcessNewYaw = 0f;
    private int moveProcessTicks = 0;

    public GlassButt() {
        super(AddonTemplate.YING_COMBAT, "glass-butt",
            "玻璃填充对方的屁股：检测敌人四周 (加一格向上取整) 所有格子掉落物，持续 confirm 后每 x tick 检查四周放置，共 x 轮每轮最多 x 个 (可同时塞多目标)；塞脚位置以敌人向外 1 格取整计算；掉落物持续确认时适配其他模块的瞬间挖掘包，下一 tick 塞玻璃；塞方块1后拦截 PlayerActionC2SPacket 包 x 秒。");
        INSTANCE = this;
    }

    @Override
    public void onActivate() {
        entries.clear();
        stage = ModuleStage.SEARCH;
        intervalTicks = 0;
        cooldown = 0;
        roundTicks = 0;
        roundsLeft = 0;
        interceptUntil = 0;
        intercepting = false;
        resetServerState();
        rotOverrideActive = false;
        rotOverrideTicks = 0;
        delayPlacing = false;
        pendingMineAdapt = false;
        pendingPlacePos = null;
        mineAdaptPending = false;
        mineAdaptPos = null;
        mineAdaptTries = 0;
        mineAdaptResendTicks = 0;
        restoreSlot = -1;
        logDebug("模块开启，进入 SEARCH");
    }

    @Override
    public void onDeactivate() {
        entries.clear();
        stage = ModuleStage.SEARCH;
        roundsLeft = 0;
        interceptUntil = 0;
        intercepting = false;
        rotOverrideActive = false;
        rotOverrideTicks = 0;
        delayPlacing = false;
        pendingMineAdapt = false;
        pendingPlacePos = null;
        mineAdaptPending = false;
        mineAdaptPos = null;
        mineAdaptTries = 0;
        mineAdaptResendTicks = 0;
        restoreSlot = -1;
        rotOverrideActive = false;
        rotOverrideTicks = 0;
        logDebug("模块关闭");
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        WSection section = theme.section("Debug", true);
        WButton export = section.add(theme.button("导出 Debug 日志")).expandX().widget();
        export.tooltip = "导出到 " + DEBUG_FILE.getAbsolutePath();
        export.action = this::exportDebug;
        WButton clear = section.add(theme.button("清空 Debug 日志")).expandX().widget();
        clear.tooltip = "清空已记录的 debug 日志";
        clear.action = () -> {
            debugLog.clear();
            info("已清空 debug 日志.");
        };
        return section;
    }

    public void exportDebug() {
        try {
            Files.write(DEBUG_FILE.toPath(), debugLog, StandardCharsets.UTF_8);
            info("已导出 " + debugLog.size() + " 条 debug 日志到 " + DEBUG_FILE.getAbsolutePath());
        } catch (IOException e) {
            error("导出 debug 日志失败: " + e.getMessage());
        }
    }

    public void clearDebug() {
        debugLog.clear();
        info("已清空 debug 日志.");
    }

    private void logDebug(String event) {
        String line = "[" + LocalTime.now().truncatedTo(ChronoUnit.SECONDS) + "] " + event;
        debugLog.add(line);
        if (debugLog.size() > MAX_DEBUG_LOG) {
            debugLog.remove(0);
        }
        if (debug.get()) {
            info(line);
        }
    }

    private void onItemsChanged(boolean value) {
        if (value) entities.set(false);
    }

    private void onEntitiesChanged(boolean value) {
        if (value) items.set(false);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        if (mc.currentScreen != null) return;
        tickMoveProcess();

        // 吃东西暂停：吃金苹果等食物期间暂停放置循环/适配填充/掉落物检测；
        // 拦截窗口到期检查 + 转头覆盖窗口衰减照常执行 (避免服务器旋转滞留)
        if (pauseWhenEating.get() && isEating()) {
            if (intercepting && System.currentTimeMillis() >= interceptUntil) {
                intercepting = false;
                logDebug("拦截结束，PlayerActionC2SPacket 恢复正常");
            }
            resyncSnap();
            return;
        }

        if (intercepting && System.currentTimeMillis() >= interceptUntil) {
            intercepting = false;
            logDebug("拦截结束，PlayerActionC2SPacket 恢复正常");
        }

        if (mineAdaptPending) {
            if (performMineAdaptFill()) {
                mineAdaptPending = false;
                mineAdaptPos = null;
                mineAdaptTries = 0;
                mineAdaptResendTicks = 0;
            } else {
                mineAdaptTries++;
                if (mineAdaptTries > 60) {
                    logDebug("适配填充：60 tick 内目标格未变化，放弃填充 " + mineAdaptPos + "（当前="
                        + mc.world.getBlockState(mineAdaptPos).getBlock().getName().getString() + "）");
                    mineAdaptPending = false;
                    mineAdaptPos = null;
                    mineAdaptTries = 0;
                    mineAdaptResendTicks = 0;
                }
            }
        }

        resyncSnap();

        if (delayPlacing) {
            finishDelayedPlace();
        }

        if (cooldown > 0) {
            cooldown--;
            return;
        }

        if (stage == ModuleStage.PLACING) {
            placeLoop();
            return;
        }

        intervalTicks++;
        if (intervalTicks < checkInterval.get()) return;
        intervalTicks = 0;

        if (detectDrops.get()) {
            syncTargets();

            for (TargetEntry entry : entries) {
                switch (entry.stage) {
                    case SEARCH -> entrySearch(entry);
                    case COUNT_ITEMS -> entryCountItems(entry);
                    case READY -> {}
                }
            }
        }
    }

    private void resetServerState() {
        lastServerX = mc.player.getX();
        lastServerY = mc.player.getY();
        lastServerZ = mc.player.getZ();
        lastServerYaw = mc.player.getYaw();
        lastServerPitch = mc.player.getPitch();
        lastServerOnGround = mc.player.isOnGround();
    }

    private void syncTargets() {
        entries.removeIf(entry -> !isValidTarget(entry.target));

        List<PlayerEntity> targets = getTargets();
        for (PlayerEntity player : targets) {
            if (entries.size() >= MAX_ENTRIES) break;
            if (getEntry(player) != null) continue;
            TargetEntry entry = new TargetEntry();
            entry.target = player;
            entries.add(entry);
            logDebug("新增监控目标 " + player.getGameProfile().getName() + " (共 " + entries.size() + " 个)");
        }
    }

    private void entrySearch(TargetEntry entry) {
        for (BlockPos pos : getPlacementCandidates(entry.target)) {
            if (!containsDetectable(pos)) continue;
            entry.side = pos;
            entry.itemCount = 1;
            entry.stage = TargetStage.COUNT_ITEMS;
            logDebug(entry.target.getGameProfile().getName() + "：四周格 " + pos + " (" + sideName(entry.target, pos) + ") 检测到掉落物，计数 1/" + detectCount.get() + "，进入 COUNT_ITEMS");
            return;
        }
    }

    private void entryCountItems(TargetEntry entry) {
        BlockPos found = null;
        for (BlockPos pos : getPlacementCandidates(entry.target)) {
            if (containsDetectable(pos)) {
                found = pos;
                break;
            }
        }
        if (found == null) {
            entry.itemCount = 0;
            entry.side = null;
            entry.stage = TargetStage.SEARCH;
            logDebug(entry.target.getGameProfile().getName() + "：四周掉落物消失，计数清零，回到 SEARCH");
            return;
        }
        entry.side = found;
        entry.itemCount++;
        if (entry.itemCount >= detectCount.get()) {
            logDebug(entry.target.getGameProfile().getName() + "：" + found + " 掉落物持续第 " + entry.itemCount + "/" + detectCount.get() + " 次，进入 READY");
            entry.stage = TargetStage.READY;
            startPlacingLoop();
        } else {
            logDebug(entry.target.getGameProfile().getName() + "：掉落物持续，计数 " + entry.itemCount + "/" + detectCount.get() + " (" + found + ")");
        }
    }

    private void startPlacingLoop() {
        if (stage == ModuleStage.PLACING) return;

        boolean stuck = isStuckInBlock3ForAny();
        if (stuck && !antiWall.get()) {
            logDebug("有目标卡方块3且未开反穿墙，本次不塞方块，继续检测");
            return;
        }

        if (stuck) {
            placingBlock = pickAvailableBlock(block2.get());
            placingIntercept = false;
            logDebug("卡方块3 + 反穿墙 → 放置循环使用方块2 (不拦截)");
        } else {
            placingBlock = pickAvailableBlock(block1.get());
            placingIntercept = true;
            logDebug("未卡方块3 → 放置循环使用方块1 (拦截)");
        }

        roundsLeft = placeCount.get();
        roundTicks = 0;
        stage = ModuleStage.PLACING;
        logDebug("开始放置循环：共 " + roundsLeft + " 轮，每 " + placeInterval.get() + " tick 一轮，每轮最多 " + placePerTick.get() + " 个");
    }

    private boolean isStuckInBlock3ForAny() {
        for (TargetEntry entry : entries) {
            if (entry.stage == TargetStage.READY && isStuckInBlock3(entry.target)) return true;
        }
        return false;
    }

    private void placeLoop() {
        if (roundsLeft <= 0) {
            finishPlacingLoop();
            return;
        }

        roundTicks++;
        if (roundTicks < placeInterval.get()) return;
        roundTicks = 0;

        List<TargetEntry> ready = new ArrayList<>();
        for (TargetEntry entry : entries) {
            if (entry.stage == TargetStage.READY && isValidTarget(entry.target)) ready.add(entry);
        }
        ready.sort(priorityComparator());

        int placedTotal = 0;
        for (TargetEntry entry : ready) {
            if (placedTotal >= placePerTick.get()) break;

            BlockPos target = firstAirCandidate(entry.target);
            if (target == null) {
                logDebug(entry.target.getGameProfile().getName() + "：四周候选格均不为空气，本轮跳过");
                continue;
            }

            if (attemptPlace(entry, target)) {
                placedTotal++;
            }
        }

        roundsLeft--;
        logDebug("第 " + (placeCount.get() - roundsLeft) + "/" + placeCount.get() + " 轮放置完成：成功 " + placedTotal + " 个，剩余轮数 " + roundsLeft);
        if (roundsLeft <= 0) {
            finishPlacingLoop();
        }
    }

    private boolean attemptPlace(TargetEntry entry, BlockPos pos) {
        FindItemResult item = findPlacingItem(placingBlock);
        if (item == null) return false;

        boolean sent;
        switch (rotationMode.get()) {
            case LegacySilentRot -> {
                snapAt(lookAt(pos));
                sent = sendPlacePacket(pos, item, placingBlock);
                if (sent) swingHand();
            }
            case FullRotAfterPlace -> sent = placeFullRotAfter(pos, item, placingBlock);
            case DelayMovement -> {
                float yaw = vecToYaw(lookAt(pos));
                float pitch = normalizePitch(vecToPitch(lookAt(pos)));
                restoreYaw = mc.player.getYaw();
                restorePitch = mc.player.getPitch();
                mc.player.setYaw(yaw);
                mc.player.setPitch(pitch);
                // 移动处理：记录转头前后朝向，供 InputMixin 重映射输入
                activateMoveProcess(restoreYaw, yaw);
                pendingPlacePos = pos;
                pendingPlaceSlot = item.slot();
                pendingPlaceBlock = placingBlock;
                delayPlacing = true;
                logDebug(entry.target.getGameProfile().getName() + "：合法模式已转向，下 tick 发放置包到 " + pos);
                return true;
            }
            default -> sent = false;
        }
        if (sent) {
            onPlacedSuccess(entry, pos, placingBlock);
        }
        if (!delayPlacing) endPlaceFlow();
        return sent;
    }

    private boolean placeFullRotAfter(BlockPos pos, FindItemResult item, Block block) {
        if (mc.player.getItemCooldownManager().isCoolingDown(block.asItem())) {
            logDebug("先放后转跳过：" + block.getName().getString() + " 物品冷却中（服务器放置冷却），不切物品不发包");
            return false;
        }
        int prevSlot = mc.player.getInventory().selectedSlot;
        InvUtils.swap(item.slot(), false);
        if (restoreSlot == -1 && prevSlot != item.slot()) {
            restoreSlot = prevSlot;
        }

        mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.Full(
            mc.player.getX(), mc.player.getY(), mc.player.getZ(),
            mc.player.getYaw(), mc.player.getPitch(), mc.player.isOnGround()));

        Vec3d eye = mc.player.getEyePos();
        Vec3d center = pos.toCenterPos();
        Direction dir = getPlaceSide(pos);
        if (dir == null) {
            logDebug("放置包未发送：" + pos + " 四周邻居均为空气，服务端会丢弃该放置包");
            return false;
        }
        BlockPos neighbour = pos.offset(dir);
        Vec3d hitPos = center.add(dir.getOffsetX() * 0.5, dir.getOffsetY() * 0.5, dir.getOffsetZ() * 0.5);
        BlockHitResult bhr = new BlockHitResult(hitPos, dir.getOpposite(), neighbour, false);

        ActionResult result = mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, bhr);
        ItemStack handStack = mc.player.getMainHandStack();
        logDebug("先放后转: 放置 " + block.getName().getString() + " -> " + pos + " 面=" + dir + " 邻居=" + neighbour
            + " 槽位=" + item.slot() + " 结果=" + result + (result == ActionResult.PASS ? " [PASS:未发包]" : "")
            + " | 主手=" + (handStack.isEmpty() ? "空" : handStack.getItem().getName().getString() + "x" + handStack.getCount())
            + " 手冷却=" + (handStack.isEmpty() ? "-" : mc.player.getItemCooldownManager().isCoolingDown(handStack.getItem()))
            + " 玻璃冷却=" + mc.player.getItemCooldownManager().isCoolingDown(block.asItem()));

        boolean ok = result == ActionResult.SUCCESS;
        if (result == ActionResult.FAIL || result == ActionResult.PASS) {
            logDebug("先放后转: 客户端预检 " + result + "（实体阻挡/主手空/冷却），改直接发包由服务端裁决");
            ok = sendPlacePacketDirect(pos, block, dir, neighbour);
        }
        if (ok) {
            Vec3d look = lookAt(pos);
            float yaw = vecToYaw(look);
            float pitch = normalizePitch(vecToPitch(look));
            // 移动处理：先放后转的补发转向也按转向前后朝向差重映射输入
            activateMoveProcess(lastServerYaw, yaw);
            mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.Full(
                mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                yaw, pitch, mc.player.isOnGround()));
            logDebug(String.format("先放后转: 放置成功, 补发转向包 yaw %.1f pitch %.1f", yaw, pitch));
            swingHand();
        }
        return ok;
    }

    private void swingHand() {
        mc.player.swingHand(Hand.MAIN_HAND);
        logDebug("放置后挥动手臂 (HandSwing)");
    }

    private void finishDelayedPlace() {
        if (pendingPlacePos == null) return;
        Block block = pendingPlaceBlock != null ? pendingPlaceBlock : placingBlock;
        FindItemResult item = findPlacingItem(block);
        if (item != null) {
            boolean sent = sendPlacePacket(pendingPlacePos, item, block);
            if (sent && pendingMineAdapt) {
                startInterceptWindow();
            }
            pendingMineAdapt = false;
            if (sent) {
                swingHand();
                for (TargetEntry entry : entries) {
                    if (entry.stage == TargetStage.READY && isSideOf(entry.target, pendingPlacePos)) {
                        onPlacedSuccess(entry, pendingPlacePos, block);
                        break;
                    }
                }
            }
        } else {
            logDebug("合法模式：下 tick 发送放置包时背包中没有 " + block.getName().getString());
        }
        mc.player.setYaw(restoreYaw);
        mc.player.setPitch(restorePitch);
        moveProcessActive = false;
        delayPlacing = false;
        pendingPlacePos = null;
        pendingPlaceBlock = null;
        endPlaceFlow();
    }

    private void endPlaceFlow() {
        swapBackSlot();
        // 旋转覆盖窗口由 resyncSnap 自然衰减，无需恢复包
    }

    // ===== 移动处理：InputMixin (Input.tick RETURN) 调用 =====

    public static void onPostInputTickHook() {
        if (INSTANCE != null) {
            INSTANCE.applyMoveProcess();
        }
    }

    /** 激活移动处理：记录转头前后朝向差，重映射窗口默认 3 tick */
    private void activateMoveProcess(float oldYaw, float newYaw) {
        if (!movementProcessing.get()) return;
        moveProcessActive = true;
        moveProcessOldYaw = oldYaw;
        moveProcessNewYaw = newYaw;
        moveProcessTicks = 3;
    }

    /** onTick 里递减重映射窗口 (先放后转等无独立窗口的模式用) */
    private void tickMoveProcess() {
        if (moveProcessActive && moveProcessTicks > 0) {
            moveProcessTicks--;
            if (moveProcessTicks <= 0) moveProcessActive = false;
        }
    }

    private void applyMoveProcess() {
        if (mc.player == null || !isActive() || !movementProcessing.get() || !moveProcessActive) return;
        // 按转头前后朝向差重映射 WASD，保持玩家实际运动方向不变
        var input = PlayerInputUtils.of(mc.player);
        input = PlayerInputUtils.tryCorrectMovementInput(input, moveProcessOldYaw, moveProcessNewYaw);
        input.applyInput(mc.player);
    }

    private void swapBackSlot() {
        if (restoreSlot != -1) {
            InvUtils.swap(restoreSlot, false);
            logDebug("放置流程结束，主手切回槽位 " + restoreSlot);
            restoreSlot = -1;
        }
    }

    private void onPlacedSuccess(TargetEntry entry, BlockPos pos, Block block) {
        logDebug(entry.target.getGameProfile().getName() + "：已发包放置到 " + pos + " (" + block.getName().getString() + ")，封住");
        if (placingIntercept) {
            interceptUntil = System.currentTimeMillis() + (long) (interceptTime.get() * 1000);
            intercepting = true;
            logDebug("塞方块1成功，开始拦截 PlayerActionC2SPacket " + String.format("%.1f", interceptTime.get()) + " 秒");
        }
        entry.stage = TargetStage.SEARCH;
        entry.side = null;
        entry.itemCount = 0;
    }

    private boolean isEating() {
        if (mc.player == null || !mc.player.isUsingItem()) return false;
        return VItem.getInstance().isEatable(mc.player.getActiveItem());
    }

    // ===== 多选方块候选辅助 =====
    /** 从候选方块列表中取第一个玩家背包中有的方块；列表为空返回 null，都不在背包则返回第一个 (findPlacingItem 会提示缺货) */
    private Block pickAvailableBlock(List<Block> candidates) {
        if (candidates == null || candidates.isEmpty()) return null;
        for (Block b : candidates) {
            if (b == null) continue;
            if (InvUtils.findInHotbar(b.asItem()).found() || InvUtils.find(b.asItem()).found()) return b;
        }
        return candidates.get(0);
    }

    /** 目标方块是否命中候选列表 */
    private boolean isAnyOf(List<Block> candidates, Block block) {
        if (candidates == null || block == null) return false;
        for (Block b : candidates) if (b != null && b == block) return true;
        return false;
    }

    /** 候选列表名称 (日志用) */
    private String blocksName(List<Block> candidates) {
        if (candidates == null || candidates.isEmpty()) return "空";
        StringBuilder sb = new StringBuilder();
        for (Block b : candidates) {
            if (b == null) continue;
            if (sb.length() > 0) sb.append("/");
            sb.append(b.getName().getString());
        }
        return sb.length() == 0 ? "空" : sb.toString();
    }

    private FindItemResult findPlacingItem(Block block) {
        if (block == null) {
            logDebug("塞方块失败：候选方块为空");
            return null;
        }
        FindItemResult item = InvUtils.findInHotbar(block.asItem());
        if (!item.found()) {
            FindItemResult inv = InvUtils.find(block.asItem());
            if (!inv.found()) {
                if (mc.player.age - lastWarnTick > 100) {
                    warning("背包中没有方块 " + block.getName().getString() + "，请在背包中放入。");
                    lastWarnTick = mc.player.age;
                }
                logDebug("塞方块失败：背包中没有 " + block.getName().getString());
                return null;
            }
            InvUtils.move().from(inv.slot()).toHotbar(0);
            item = InvUtils.findInHotbar(block.asItem());
            logDebug("背包中找到 " + block.getName().getString() + "，已移到快捷栏第 1 格");
        }
        if (!item.found() || !item.isHotbar()) {
            if (item.found() && item.isOffhand()) {
                logDebug("塞方块失败：" + block.getName().getString() + " 在副手，不支持副手放置，请放到快捷栏");
            } else {
                logDebug("塞方块失败：方块不在快捷栏/副手");
            }
            return null;
        }
        return item;
    }

    private boolean sendPlacePacket(BlockPos pos, FindItemResult item, Block block) {
        if (mc.player.getItemCooldownManager().isCoolingDown(block.asItem())) {
            logDebug("放置跳过：" + block.getName().getString() + " 物品冷却中（服务器放置冷却），不切物品不发包");
            return false;
        }
        int prevSlot = mc.player.getInventory().selectedSlot;
        InvUtils.swap(item.slot(), false);
        if (restoreSlot == -1 && prevSlot != item.slot()) {
            restoreSlot = prevSlot;
        }

        Vec3d eye = mc.player.getEyePos();
        Vec3d center = pos.toCenterPos();
        Direction dir = getPlaceSide(pos);
        if (dir == null) {
            logDebug("放置包未发送：" + pos + " 四周邻居均为空气，服务端会丢弃该放置包");
            return false;
        }
        BlockPos neighbour = pos.offset(dir);
        Vec3d hitPos = center.add(dir.getOffsetX() * 0.5, dir.getOffsetY() * 0.5, dir.getOffsetZ() * 0.5);
        BlockHitResult bhr = new BlockHitResult(hitPos, dir.getOpposite(), neighbour, false);

        if (placeMode.get() == PlaceMode.Direct) {
            return sendPlacePacketDirect(pos, block, dir, neighbour);
        }

        ActionResult result = mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, bhr);
        logDebug("放置 " + block.getName().getString() + " -> " + pos + " 面=" + dir + " 邻居=" + neighbour
            + " 槽位=" + item.slot() + " 结果=" + result + (result == ActionResult.PASS ? " [PASS:未发包]" : ""));
        if (result == ActionResult.FAIL || result == ActionResult.PASS) {
            logDebug("放置: 客户端预检 " + result + "，改直接发包由服务端裁决");
            return sendPlacePacketDirect(pos, block, dir, neighbour);
        }
        return result == ActionResult.SUCCESS;
    }

    private boolean sendPlacePacketDirect(BlockPos pos, Block block, Direction dir, BlockPos neighbour) {
        Vec3d hitPos = pos.toCenterPos().add(dir.getOffsetX() * 0.5, dir.getOffsetY() * 0.5, dir.getOffsetZ() * 0.5);
        BlockHitResult bhr = new BlockHitResult(hitPos, dir.getOpposite(), neighbour, false);

        Box box = new Box(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1);
        int entitiesInTarget = mc.world.getEntitiesByClass(Entity.class, box, e -> e != mc.player).size();
        int itemEntitiesInTarget = mc.world.getEntitiesByClass(ItemEntity.class, box, e -> true).size();
        logDebug("直接发包放置 " + block.getName().getString() + " -> " + pos + " 面=" + dir + " 邻居=" + neighbour
            + " 目标格方块=" + mc.world.getBlockState(pos).getBlock().getName().getString() + " (空气=" + isAir(pos) + ")"
            + " 目标格实体=" + entitiesInTarget + " (掉落物" + itemEntitiesInTarget + ")");

        try {
            Method sendSequencedPacket = null;
            for (Method m : mc.interactionManager.getClass().getDeclaredMethods()) {
                Class<?>[] pts = m.getParameterTypes();
                if (pts.length == 2 && pts[0] == ClientWorld.class && pts[1] == SequencedPacketCreator.class) {
                    sendSequencedPacket = m;
                    break;
                }
            }
            if (sendSequencedPacket == null) {
                logDebug("直接发包失败: 未找到 sendSequencedPacket 方法");
                return false;
            }
            sendSequencedPacket.setAccessible(true);
            sendSequencedPacket.invoke(mc.interactionManager, mc.world,
                (SequencedPacketCreator) seq -> new PlayerInteractBlockC2SPacket(Hand.MAIN_HAND, bhr, seq));
        } catch (InvocationTargetException e) {
            logDebug("直接发包失败 (sendSequencedPacket 内部异常): " + e.getCause());
            return false;
        } catch (ReflectiveOperationException e) {
            logDebug("直接发包失败 (反射 sendSequencedPacket): " + e.getMessage());
            return false;
        }
        logDebug("直接发包完成: sequence 由 sendSequencedPacket 管理，绕过客户端预检，等待服务端裁决");
        return true;
    }

    private Direction getPlaceSide(BlockPos pos) {
        Vec3d eye = mc.player.getEyePos();
        BlockPos below = pos.down();
        if (!mc.world.getBlockState(below).isAir() && mc.world.getFluidState(below).isEmpty()) return Direction.DOWN;

        Direction best = null;
        double bestScore = -Double.MAX_VALUE;
        for (Direction d : Direction.values()) {
            BlockPos neighbor = pos.offset(d);
            if (mc.world.getBlockState(neighbor).isAir()) continue;
            if (!mc.world.getFluidState(neighbor).isEmpty()) continue;
            Vec3d toCenter = neighbor.toCenterPos().subtract(eye).normalize();
            double score = toCenter.dotProduct(Vec3d.of(d.getVector()));
            if (best == null || score > bestScore) {
                bestScore = score;
                best = d;
            }
        }
        return best;
    }

    private void finishPlacingLoop() {
        for (TargetEntry entry : entries) {
            if (entry.stage == TargetStage.READY) {
                entry.stage = TargetStage.SEARCH;
                entry.side = null;
                entry.itemCount = 0;
            }
        }
        stage = ModuleStage.SEARCH;
        cooldown = 10;
        logDebug("放置循环结束，回到 SEARCH (冷却 10 tick)");
    }

    @EventHandler
    private void onSendPacket(PacketEvent.Send event) {
        if (mc.player == null || mc.world == null) return;
        if (mc.currentScreen != null) return;

        if (event.packet instanceof PlayerMoveC2SPacket movePacket) {
            // 静默转头覆盖窗口：带旋转的移动包原地改写为目标旋转 (accessor mixin，不发额外包)
            if (rotOverrideActive && movePacket.changesLook()) {
                ((PlayerMoveC2SPacketMixin) movePacket).setYaw(rotOverrideYaw);
                ((PlayerMoveC2SPacketMixin) movePacket).setPitch(rotOverridePitch);
            }
            trackServerState(movePacket);
        }

        if (event.packet instanceof PlayerActionC2SPacket actionPacket) {
            boolean wasIntercepting = intercepting;
            tryMineAdapt(actionPacket);
            if (isActive() && wasIntercepting) {
                event.cancel();
            }
        }
    }

    private void trackServerState(PlayerMoveC2SPacket packet) {
        if (packet instanceof PlayerMoveC2SPacket.Full full) {
            lastServerX = full.getX(lastServerX);
            lastServerY = full.getY(lastServerY);
            lastServerZ = full.getZ(lastServerZ);
            lastServerYaw = full.getYaw(lastServerYaw);
            lastServerPitch = full.getPitch(lastServerPitch);
            lastServerOnGround = full.isOnGround();
        } else if (packet instanceof PlayerMoveC2SPacket.PositionAndOnGround pos) {
            lastServerX = pos.getX(lastServerX);
            lastServerY = pos.getY(lastServerY);
            lastServerZ = pos.getZ(lastServerZ);
            lastServerOnGround = pos.isOnGround();
        } else if (packet instanceof PlayerMoveC2SPacket.LookAndOnGround look) {
            lastServerOnGround = look.isOnGround();
        } else if (packet instanceof PlayerMoveC2SPacket.OnGroundOnly ground) {
            lastServerOnGround = ground.isOnGround();
        }
    }

    private void tryMineAdapt(PlayerActionC2SPacket packet) {
        BlockPos minePos = packet.getPos();
        if (packet.getAction() != PlayerActionC2SPacket.Action.STOP_DESTROY_BLOCK) return;
        if (intercepting || inMineAdaptation) return;
        // 吃东西暂停：不响应挖掘结束包，避免吃东西时误塞方块
        if (pauseWhenEating.get() && isEating()) return;

        if (!detectDrops.get()) {
            BlockState st = mc.world.getBlockState(minePos);
            boolean isB3 = isAnyOf(block3.get(), st.getBlock());
            boolean alreadyGone = st.isAir();
            logDebug("[mineAdapt] STOP " + minePos + " (方块3模式) 目标格方块="
                + st.getBlock().getName().getString() + " 是方块3=" + isB3 + " 已变空气=" + alreadyGone);
            if (!isB3 && !alreadyGone) return;

            if (mineAdaptPending) {
                logDebug("已有待执行的适配填充 " + mineAdaptPos + "，忽略本次 STOP " + minePos);
                return;
            }
            mineAdaptPos = minePos;
            mineAdaptPending = true;
            mineAdaptResendTicks = forceAdapt.get() ? -1 : 0;
            logDebug("检测到方块3破坏结束包 " + minePos + "，不检测掉落物，下一 tick 塞入 " + blocksName(block1.get()));
            return;
        }

        for (TargetEntry entry : entries) {
            if (!isValidTarget(entry.target)) continue;
            boolean side = isSideOf(entry.target, minePos);
            logDebug("[mineAdapt] STOP " + minePos + " vs " + entry.target.getGameProfile().getName() + " 状态=" + entry.stage + " 四周=" + side);
            if (!side) continue;
            if (entry.stage != TargetStage.READY) {
                logDebug("[mineAdapt] " + entry.target.getGameProfile().getName() + " 四周挖掘位置 " + minePos + " 命中，但掉落物未持续确认 (状态=" + entry.stage + ")，不跟放");
                return;
            }

            inMineAdaptation = true;
            try {
                if (mineAdaptPending) {
                    logDebug("已有待执行的适配填充 " + mineAdaptPos + "，忽略本次 STOP " + minePos);
                    return;
                }
                mineAdaptPos = minePos;
                mineAdaptPending = true;
                mineAdaptResendTicks = forceAdapt.get() ? -1 : 0;
                logDebug("检测到挖掘结束包 " + minePos + " (" + entry.target.getGameProfile().getName() + " 四周，掉落物已持续确认)，下一 tick 塞入 " + blocksName(block1.get()));
            } finally {
                inMineAdaptation = false;
            }
            return;
        }
    }

    private boolean performMineAdaptFill() {
        BlockPos pos = mineAdaptPos;
        if (pos == null) {
            endPlaceFlow();
            return true;
        }
        Block block = pickAvailableBlock(block1.get());
        if (block == null) {
            logDebug("适配填充：方块1候选列表为空，放弃填充 " + pos);
            endPlaceFlow();
            return true;
        }

        if (mineAdaptResendTicks == -1) {
            // 强制模式：跳过 isAir 检查，直接发放置包 (不等待客户端看到空气，由服务端裁决)
            logDebug("适配填充(强制模式)：跳过空气检查，直接发放置包到 " + pos);
        } else if (mineAdaptResendTicks > 0) {
            BlockState st = mc.world.getBlockState(pos);
            if (st.isOf(block)) {
                logDebug("适配填充：目标格 " + pos + " 已确认放置成功（" + block.getName().getString() + "）");
                endPlaceFlow();
                return true;
            }
            if (!st.isAir()) {
                logDebug("适配填充：重发期间目标格 " + pos + " 被重新占据（" + st.getBlock().getName().getString() + "），停止重发");
                endPlaceFlow();
                return true;
            }
            if (mineAdaptResendTicks >= 12) {
                logDebug("适配填充：已重发 12 次目标格 " + pos + " 仍是空气，放弃（服务端未接受）");
                endPlaceFlow();
                return true;
            }
            logDebug("适配填充：目标格 " + pos + " 仍是空气，第 " + (mineAdaptResendTicks + 1) + " 次重发放置包");
        } else {
            if (!isAir(pos)) {
                logDebug("适配填充：目标格 " + pos + " 客户端仍非空气（等待挖掘完成，第 " + (mineAdaptTries + 1) + " 次重试）");
                return false;
            }
            logDebug("适配填充：目标格 " + pos + " 已变空气，发放置包");
        }

        boolean ok = false;
        if (rotationMode.get() == RotationMode.LegacySilentRot) {
            snapAt(lookAt(pos));
            FindItemResult item = findPlacingItem(block);
            ok = item != null && sendPlacePacket(pos, item, block);
            if (ok && mineAdaptResendTicks <= 0) {
                swingHand();
                startInterceptWindow();
            }
        } else if (rotationMode.get() == RotationMode.FullRotAfterPlace) {
            FindItemResult item = findPlacingItem(block);
            ok = item != null && placeFullRotAfter(pos, item, block);
            if (ok && mineAdaptResendTicks <= 0) {
                startInterceptWindow();
            }
        } else {
            FindItemResult item = findPlacingItem(block);
            if (item != null) {
                float yaw = vecToYaw(lookAt(pos));
                float pitch = normalizePitch(vecToPitch(lookAt(pos)));
                restoreYaw = mc.player.getYaw();
                restorePitch = mc.player.getPitch();
                mc.player.setYaw(yaw);
                mc.player.setPitch(pitch);
                // 移动处理：记录转头前后朝向，供 InputMixin 重映射输入
                activateMoveProcess(restoreYaw, yaw);
                pendingPlacePos = pos;
                pendingPlaceSlot = item.slot();
                pendingPlaceBlock = block;
                pendingMineAdapt = true;
                delayPlacing = true;
                logDebug("适配填充：合法模式已转向，下 tick 发放置包到 " + pos);
                return true;
            }
        }
        if (ok) {
            // 强制模式 (-1) 首放成功后直接进入验证重发循环 (1)，避免 0 落入 isAir 等待分支
            if (mineAdaptResendTicks == -1) mineAdaptResendTicks = 1;
            else mineAdaptResendTicks++;
            if (mineAdaptResendTicks == 1) {
                for (TargetEntry entry : entries) {
                    if (entry.stage == TargetStage.READY && isSideOf(entry.target, pos)) {
                        onPlacedSuccess(entry, pos, block);
                        break;
                    }
                }
            }
        } else {
            endPlaceFlow();
        }
        return !ok;
    }

    private void startInterceptWindow() {
        interceptUntil = System.currentTimeMillis() + (long) (interceptTime.get() * 1000);
        intercepting = true;
        logDebug("填充成功，开始拦截 PlayerActionC2SPacket " + String.format("%.1f", interceptTime.get()) + " 秒");
    }

    private void snapAt(Vec3d look) {
        float yaw = vecToYaw(look);
        float pitch = normalizePitch(vecToPitch(look));
        float safeYaw = getSafeYaw(lastServerYaw, yaw);
        float safePitch = normalizePitch(pitch);
        if (!isRotationDifferent(lastServerYaw, lastServerPitch, safeYaw, safePitch)) return;

        // 覆盖窗口：目标旋转记录后，onSendPacket 会把窗口内所有带旋转的移动包原地改写为目标旋转，
        // 服务器在放置动作期间看到的朝向始终是目标值 (参考 SlimefunHelper 的包改写方案)
        rotOverrideYaw = safeYaw;
        rotOverridePitch = safePitch;
        rotOverrideActive = true;
        rotOverrideTicks = 2;
        // 移动处理：静默转头也按转向前后朝向差重映射输入 (服务器朝向变化期间移动跟随)
        activateMoveProcess(lastServerYaw, safeYaw);

        // 立即补发一个 Full 包 (带服务器已知位置，参考 SlimefunHelper LegacySnapRotManager.createSnapAt)：
        // 保证本 tick 放置包到达前服务器已更新朝向，且位置与服务器一致，不引入位置漂移
        mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.Full(
                lastServerX, lastServerY, lastServerZ, safeYaw, safePitch, lastServerOnGround));
        logDebug(String.format("静默转头(改写窗口+Full): yaw %.1f -> %.1f, pitch %.1f -> %.1f", lastServerYaw, safeYaw, lastServerPitch, safePitch));
    }

    private void resyncSnap() {
        if (!rotOverrideActive) return;
        if (rotOverrideTicks > 0) {
            rotOverrideTicks--;
            return;
        }
        rotOverrideActive = false;
        moveProcessActive = false; // 静默转头窗口结束，移动处理同步关闭
        // 窗口结束后：若服务器视角旋转 (lastServer*) 仍与本地真实旋转不同，显式发回真实旋转 (Full 带当前真实位置)。
        // 玩家静止时原版不会补发旋转包，不重同步会导致服务器旋转永久停留在目标值 (参考 SlimefunHelper resyncSnap)
        float yaw = normalizeYaw(mc.player.getYaw());
        float pitch = normalizePitch(mc.player.getPitch());
        if (isRotationDifferent(lastServerYaw, lastServerPitch, yaw, pitch)) {
            mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.Full(
                    mc.player.getX(), mc.player.getY(), mc.player.getZ(), yaw, pitch, mc.player.isOnGround()));
            logDebug("静默转头恢复: 发回真实旋转 " + String.format("yaw %.1f pitch %.1f", yaw, pitch));
        }
    }

    private static float getSafeYaw(float oldYaw, float newYaw) {
        float diff = newYaw - oldYaw;
        diff = (diff % 360.0F + 720.0F + 180.0F) % 360.0F - 180.0F;
        return oldYaw + diff;
    }

    private static float normalizeYaw(float yaw) {
        if (yaw > -1E-5 && yaw < 360 + 1E-5) return yaw; // 常见 [0,360) 值直接放行，避免浮点取模
        return ((yaw % 360.0F + 720.0F + 180.0F) % 360.0F) - 180.0F;
    }

    private static float normalizePitch(float pitch) {
        if (pitch < 90.0F + 1E-5 && pitch > -90.0F - 1E-5) return pitch;
        return (pitch % 180.0F + 720.0F + 90.0F) % 180.0F - 90.0F;
    }

    private static boolean isRotationDifferent(float lastYaw, float lastPitch, float yaw, float pitch) {
        return Math.abs(pitch - lastPitch) > 1e-2 || Math.abs(getSafeYawDiff(lastYaw, yaw)) > 1e-2;
    }

    private static float getSafeYawDiff(float oldYaw, float newYaw) {
        float diff = newYaw - oldYaw;
        return (diff % 360.0F + 720.0F + 180.0F) % 360.0F - 180.0F;
    }

    private Vec3d lookAt(BlockPos pos) {
        Vec3d eye = mc.player.getEyePos();
        return pos.toCenterPos().subtract(eye).normalize();
    }

    private static float vecToYaw(Vec3d vec) {
        return (float) Math.toDegrees(Math.atan2(-vec.x, vec.z));
    }

    private static float vecToPitch(Vec3d vec) {
        double xz = Math.sqrt(vec.x * vec.x + vec.z * vec.z);
        return (float) Math.toDegrees(Math.atan2(-vec.y, xz));
    }

    @Override
    public String getInfoString() {
        if (entries.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        int readyCount = 0;
        for (TargetEntry entry : entries) {
            if (entry.stage == TargetStage.READY) readyCount++;
        }
        sb.append(entries.size()).append("目标");
        if (readyCount > 0) sb.append("/").append(readyCount).append("待塞");
        return sb.toString();
    }

    private List<PlayerEntity> getTargets() {
        List<PlayerEntity> players = new ArrayList<>();
        for (PlayerEntity player : mc.world.getPlayers()) {
            if (!isValidTarget(player)) continue;
            if (mc.player.distanceTo(player) <= range.get()) players.add(player);
        }
        players.sort(priorityComparatorPlayers());
        return players;
    }

    private Comparator<PlayerEntity> priorityComparatorPlayers() {
        return switch (priority.get()) {
            case LowestHealth -> Comparator.comparingDouble(PlayerEntity::getHealth);
            case HighestHealth -> Comparator.comparingDouble(PlayerEntity::getHealth).reversed();
            case ClosestCrosshair -> Comparator.comparingDouble(this::angleTo);
            case FurthestCrosshair -> Comparator.comparingDouble(this::angleTo).reversed();
            case ClosestDistance -> Comparator.comparingDouble(p -> mc.player.distanceTo(p));
            case FurthestDistance -> Comparator.comparingDouble((PlayerEntity p) -> mc.player.distanceTo(p)).reversed();
        };
    }

    private Comparator<TargetEntry> priorityComparator() {
        return switch (priority.get()) {
            case LowestHealth -> Comparator.comparingDouble(e -> e.target.getHealth());
            case HighestHealth -> Comparator.comparingDouble((TargetEntry e) -> e.target.getHealth()).reversed();
            case ClosestCrosshair -> Comparator.comparingDouble(e -> angleTo(e.target));
            case FurthestCrosshair -> Comparator.comparingDouble((TargetEntry e) -> angleTo(e.target)).reversed();
            case ClosestDistance -> Comparator.comparingDouble(e -> mc.player.distanceTo(e.target));
            case FurthestDistance -> Comparator.comparingDouble((TargetEntry e) -> mc.player.distanceTo(e.target)).reversed();
        };
    }

    private double angleTo(PlayerEntity target) {
        Vec3d look = mc.player.getRotationVec(1.0f).normalize();
        Vec3d to = new Vec3d(
            target.getX() - mc.player.getX(),
            target.getBodyY(0.5) - mc.player.getEyeY(),
            target.getZ() - mc.player.getZ()
        ).normalize();
        return Math.acos(MathHelper.clamp(look.dotProduct(to), -1.0, 1.0));
    }

    private TargetEntry getEntry(PlayerEntity player) {
        for (TargetEntry entry : entries) {
            if (entry.target == player) return entry;
        }
        return null;
    }

    private boolean isValidTarget(PlayerEntity player) {
        return player != mc.player && player.isAlive() && !player.isSpectator();
    }

    private boolean isSideOf(PlayerEntity player, BlockPos pos) {
        for (BlockPos p : getPlacementCandidates(player)) {
            if (p.equals(pos)) return true;
        }
        return false;
    }

    private List<BlockPos> getPlacementCandidates(PlayerEntity player) {
        BlockPos center = player.getBlockPos();
        return List.of(
            center.north(),
            center.east(),
            center.south(),
            center.west()
        );
    }

    private BlockPos firstAirCandidate(PlayerEntity player) {
        for (BlockPos pos : getPlacementCandidates(player)) {
            if (isAir(pos)) return pos;
        }
        return null;
    }

    private String sideName(PlayerEntity player, BlockPos pos) {
        BlockPos c = player.getBlockPos();
        if (pos.equals(c.north())) return "北";
        if (pos.equals(c.east())) return "东";
        if (pos.equals(c.south())) return "南";
        if (pos.equals(c.west())) return "西";
        return "?";
    }

    private boolean isAir(BlockPos pos) {
        return mc.world.getBlockState(pos).isAir();
    }

    private boolean containsDetectable(BlockPos pos) {
        Box box = new Box(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1);
        if (items.get() && !mc.world.getEntitiesByClass(ItemEntity.class, box, e -> true).isEmpty()) {
            return true;
        }
        return entities.get()
            && !mc.world.getEntitiesByClass(Entity.class, box, e -> e != mc.player && !(e instanceof ItemEntity)).isEmpty();
    }

    private boolean isStuckInBlock3(PlayerEntity target) {
        List<Block> b3s = block3.get();
        BlockPos pos = target.getBlockPos();
        return isAnyOf(b3s, mc.world.getBlockState(pos).getBlock()) || isAnyOf(b3s, mc.world.getBlockState(pos.up()).getBlock());
    }

    private boolean hasSupport(BlockPos pos) {
        for (Direction dir : Direction.values()) {
            if (!mc.world.getBlockState(pos.offset(dir)).isAir()) return true;
        }
        return false;
    }
}
