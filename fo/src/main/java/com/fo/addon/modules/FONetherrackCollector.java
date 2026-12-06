package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.NetherrackPointLogic;
import com.fo.addon.utils.NetherrackStoreLogic;
import com.fo.addon.utils.NetherrackTargetLogic;
import com.fo.addon.utils.NukerSphericalLogic;
import com.fo.addon.utils.PickaxeBoxLogic;
import com.fo.addon.utils.PickaxeBoxLogic.BoxCandidate;
import com.fo.addon.utils.PickaxeBoxLogic.PickCandidate;
import com.fo.addon.utils.PickaxeModeLogic;
import com.fo.addon.utils.PickaxeModeLogic.Mode;
import meteordevelopment.meteorclient.events.entity.player.BlockBreakingCooldownEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.AutoTool;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * FO 下界岩采集（7.5）。
 *
 * <p>以自动挖矿残骸模式状态机为骨架：固定点 3×3 地板 + 3×3×2 站立空间，
 * 清完一点存盒再换下一点；Nuker 只挖下界岩 Y 40~100，关闭后由 Baritone 寻路逐块挖。
 * 镐子模式分普通/多镐：普通单镐不换盒、低耐久自动挖石英修这一把；多镐扫描镐盒、低于 4% 一次 SWAP 换新镐；
 * 盒内每把都低于 4% 才逐把挖石英修到满耐久。不改 AutoMining 钻石模式。
 */
public class FONetherrackCollector extends Module {

    private static final int NUKER_RANGE = 4;
    private static final int NUKER_MAX_INSTA = 30;
    private static final int QUARTZ_MIN_Y = 10;
    private static final int QUARTZ_MAX_Y = 117;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgStore = settings.createGroup("存盒");

    private final Setting<Boolean> nuker = sgGeneral.add(new BoolSetting.Builder()
        .name("核爆挖掘（Nuker）")
        .description("开启：固定点极速挖下界岩；关闭：Baritone 寻路逐块挖。两种方式 Y 都限 40~100")
        .defaultValue(true)
        .build());

    private final Setting<Mode> pickaxeMode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("镐子模式")
        .description("普通模式：单镐，低耐久自动挖石英修镐；多镐模式：扫描镐盒自动换镐、修镐")
        .defaultValue(Mode.MULTI)
        .build());

    private final Setting<Boolean> autoTrash = sgGeneral.add(new BoolSetting.Builder()
        .name("自动扔垃圾")
        .description("联动 FO 自动扔垃圾白名单，保留下界岩、时运镐、镐盒、潜影盒、食物、图腾、石英")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> debugOutput = sgGeneral.add(new BoolSetting.Builder()
        .name("调试输出")
        .description("在聊天栏输出状态切换与目标信息")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> autoStore = sgStore.add(new BoolSetting.Builder()
        .name("自动存盒")
        .description("背包空槽不足或清完一个点时，放下界岩到潜影盒")
        .defaultValue(true)
        .build());

    private final Setting<Integer> storeEmptySlots = sgStore.add(new IntSetting.Builder()
        .name("存盒空槽阈值")
        .description("主背包空格少于等于该值时提前存盒，不等到满")
        .defaultValue(6)
        .min(0)
        .max(9)
        .sliderMin(0)
        .sliderMax(9)
        .build());

    private enum State {
        IDLE,
        FIND_POINT,
        PATH_TO_POINT,
        CLEAR_POINT,
        MINING_POINT,
        NUKER,
        BARITONE_MINE,
        COLLECT_DROPS,
        STORE_PLACE_BOX,
        STORE_OPEN_BOX,
        STORE_MINE_BOX,
        STORE_PLACE_ENDER,
        STORE_ENDER,
        STORE_MINE_ENDER,
        STORE_PICKUP,
        PICK_PLACE_BOX,
        PICK_OPEN_BOX,
        PICK_CLOSE_BOX,
        PICK_MINE_BOX,
        PICK_PICKUP,
        REPAIR_START,
        REPAIR_MINING,
        REPAIR_RETURN,
        REPAIR_NEXT,
        REPAIR_MINE_BOX,
        REPAIR_FINISH_PICKUP,
        REPAIR_FINISH,
        RETURN_TO_RANGE,
        CLEANUP_STOP,
        WAITING
    }

    private enum PickupKind {
        STORE_BOX,
        ENDER_CHEST,
        PICK_BOX,
        PICK_BOX_REPAIR,
        CLEANUP
    }

    private State state = State.IDLE;
    private State previousState = State.IDLE;
    private int stateWaitTicks;
    private int tickCount;

    private BlockPos pointOrigin;
    private BlockPos pointCenter;
    private List<NetherrackPointLogic.Offset> pointOffsets = List.of();
    private int pointIndex;
    private int pointPathFails;
    private int pointNoTargetTicks;
    private int pointBatchMisses;
    private int collectTicks;
    private boolean collectAdvancePoint;

    private BlockPos nukerTarget;
    private BlockPos baritoneTarget;
    private BlockPos baritoneStand;
    private final Set<BlockPos> baritoneBlacklist = new HashSet<>();
    private int pathTimeoutTicks;
    private int baritoneIdleTicks;
    private int baritoneRestartTick;
    private boolean bootstrapPick;

    private BlockPos safeSpot;
    private BlockPos placedPos;
    private BlockPos minePos;
    private int mineRestoreHotbar = -1;
    private BlockPos placeTarget;
    private Predicate<BlockState> placeExpected;
    private State placeNextState;
    private int placeVerifyTicks;
    private int placeFailCount;
    private int placeRetryTicks;
    private BlockPos lastPlaceFailPos;
    private BlockPos standingTarget;
    private int standWaitTicks;
    private int openContainerTicks;
    private int lastOpenTick = -100;

    private boolean storingToEnder;
    private boolean storeAdvancePoint;
    private PickupKind pickupKind;
    private int pickupBaseCount;
    private int pickupTimeoutTicks;

    private int pickSwapHotbar = -1;
    private int pickSwapBoxSlot = -1;
    private int pickPlaceHotbar = -1;
    private int pickOldDamage;
    private int pickOldRemaining;

    private int repairHotbar = -1;
    private int repairOriginBoxSlot = -1;
    private boolean normalRepair;
    private int repairMineRestartTick;
    private int repairLastDamage;
    private int repairLastProgressTick;
    private boolean repairFullBox;

    private int clearIndex;
    private final List<BlockPos> clearBlocks = new ArrayList<>();

    private int cleanupTicks;
    private boolean cleanupPickupStarted;

    public FONetherrackCollector() {
        super(AddonTemplate.CATEGORY, "FO 下界岩采集",
            "固定点扫荡下界岩：Nuker/Baritone 双模式，只挖 Y40~100 下界岩，自动存盒、换镐、修镐。");
    }

    // ================= 生命周期 =================

    @Override
    public void onActivate() {
        if (mc.player == null || mc.world == null) return;
        if (mc.world.getRegistryKey() != World.NETHER) {
            error("FO 下界岩采集仅限下界使用");
            toggle();
            return;
        }
        boolean hasLoosePick = findFortunePickaxeSlot() != -1;
        boolean hasPickBox = findPickaxeBoxSlot() != -1;
        if (PickaxeModeLogic.requiresPickaxeBox(pickaxeMode.get())) {
            if (!hasPickBox) {
                error("多镐模式缺少装时运镐的镐盒，已停止");
                toggle();
                return;
            }
        } else if (!hasLoosePick) {
            error("普通模式缺少时运镐，已停止");
            toggle();
            return;
        }
        if (autoStore.get() && findStorageBoxSlot(Items.NETHERRACK) == -1
            && findSlot(Items.ENDER_CHEST) == -1) {
            error("自动存盒已开启，但背包没有可用空盒或末影箱，已停止");
            toggle();
            return;
        }

        PathManagers.get().applyMiningAvoidance(true, true);
        PathManagers.get().setAutoTool(false);
        PathManagers.get().setAssumeExternalAutoTool(true);
        PathManagers.get().setAllowPlace(false);
        PathManagers.get().setProtectedBlocks(protectedBlocks());
        PathManagers.get().setMineScanDroppedItems(true);
        PathManagers.get().setMiningYRange(NetherrackTargetLogic.MIN_Y, NetherrackTargetLogic.MAX_Y);

        if (autoTrash.get()) {
            AutoTrash trash = Modules.get().get(AutoTrash.class);
            if (trash != null) trash.enableForNetherrackLink();
        }

        resetRunState();
        bootstrapPick = !hasLoosePick;
        pointOrigin = mc.player.getBlockPos();
        if (!NetherrackTargetLogic.isYInRange(pointOrigin.getY())) {
            info("当前 Y=" + pointOrigin.getY() + " 不在 40~100，先回到作业范围");
            pointOrigin = null;
            state = State.RETURN_TO_RANGE;
            return;
        }
        pointOffsets = NetherrackPointLogic.spiral(64, NUKER_RANGE * 2);
        pointIndex = 0;
        state = State.FIND_POINT;
        info("已启动：镐子模式=" + pickaxeMode.get() + "，Nuker=" + (nuker.get() ? "开" : "关"));
    }

    @Override
    public void onDeactivate() {
        if (mc.player != null && mc.currentScreen != null) {
            mc.player.closeHandledScreen();
        }
        PathManagers.get().stop();
        PathManagers.get().restoreProtectedBlocks();
        PathManagers.get().setAllowPlace(true);
        PathManagers.get().resetMiningAvoidance();

        AutoTrash trash = Modules.get().get(AutoTrash.class);
        if (trash != null) trash.disableForNetherrackLink();
        if (placedPos != null) {
            info("已停止，现场有放置的潜影盒，请手动回收");
        }
        resetRunState();
        state = State.IDLE;
    }

    private void resetRunState() {
        tickCount = 0;
        stateWaitTicks = 0;
        pointOrigin = null;
        pointCenter = null;
        pointOffsets = List.of();
        pointIndex = 0;
        pointPathFails = 0;
        pointNoTargetTicks = 0;
        pointBatchMisses = 0;
        collectTicks = 0;
        collectAdvancePoint = false;
        nukerTarget = null;
        baritoneTarget = null;
        baritoneStand = null;
        baritoneBlacklist.clear();
        pathTimeoutTicks = 0;
        baritoneIdleTicks = 0;
        baritoneRestartTick = 0;
        bootstrapPick = false;
        safeSpot = null;
        placedPos = null;
        minePos = null;
        mineRestoreHotbar = -1;
        placeTarget = null;
        placeExpected = null;
        placeNextState = null;
        placeVerifyTicks = 0;
        placeFailCount = 0;
        placeRetryTicks = 0;
        lastPlaceFailPos = null;
        standingTarget = null;
        standWaitTicks = 0;
        openContainerTicks = 0;
        lastOpenTick = -100;
        storingToEnder = false;
        storeAdvancePoint = false;
        pickupKind = null;
        pickupBaseCount = 0;
        pickupTimeoutTicks = 0;
        pickSwapHotbar = -1;
        pickSwapBoxSlot = -1;
        pickPlaceHotbar = -1;
        pickOldDamage = 0;
        pickOldRemaining = 0;
        repairHotbar = -1;
        repairOriginBoxSlot = -1;
        normalRepair = false;
        repairMineRestartTick = 0;
        repairLastDamage = 0;
        repairLastProgressTick = 0;
        repairFullBox = false;
        clearIndex = 0;
        clearBlocks.clear();
        cleanupTicks = 0;
        cleanupPickupStarted = false;
    }

    // ================= 主循环 =================

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;
        tickCount++;

        switch (state) {
            case IDLE -> {
            }
            case FIND_POINT -> findingPoint();
            case PATH_TO_POINT -> pathingToPoint();
            case CLEAR_POINT -> clearingPoint();
            case MINING_POINT -> miningPoint();
            case NUKER -> nukerTick();
            case BARITONE_MINE -> baritoneMineTick();
            case COLLECT_DROPS -> collectingDrops();
            case STORE_PLACE_BOX -> placingStoreBox();
            case STORE_OPEN_BOX -> storingItems();
            case STORE_MINE_BOX -> miningStoreBox();
            case STORE_PLACE_ENDER -> placingEnderChest();
            case STORE_ENDER -> storingInEnderChest();
            case STORE_MINE_ENDER -> miningEnderChest();
            case STORE_PICKUP -> pickingUpItem();
            case PICK_PLACE_BOX -> placingPickBox();
            case PICK_OPEN_BOX -> openingPickBox();
            case PICK_CLOSE_BOX -> closingPickBox();
            case PICK_MINE_BOX -> miningPickBox();
            case PICK_PICKUP -> pickingUpItem();
            case REPAIR_START -> repairStart();
            case REPAIR_MINING -> repairMining();
            case REPAIR_RETURN -> repairReturn();
            case REPAIR_NEXT -> repairNext();
            case REPAIR_MINE_BOX -> miningRepairBox();
            case REPAIR_FINISH_PICKUP -> pickingUpItem();
            case REPAIR_FINISH -> repairFinish();
            case RETURN_TO_RANGE -> returnToRange();
            case CLEANUP_STOP -> cleanupStop();
            case WAITING -> waiting();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onBlockBreakingCooldown(BlockBreakingCooldownEvent event) {
        if (nuker.get() && state == State.NUKER && mc.currentScreen == null) {
            event.cooldown = 0;
        }
    }

    // ================= 固定点 =================

    private void findingPoint() {
        if (!NetherrackTargetLogic.isYInRange(mc.player.getBlockPos().getY())) {
            state = State.RETURN_TO_RANGE;
            return;
        }
        if (pointOrigin == null) {
            pointOrigin = mc.player.getBlockPos();
        }
        if (pointOffsets.isEmpty()) {
            pointOffsets = NetherrackPointLogic.spiral(64, NUKER_RANGE * 2);
        }
        if (pointIndex >= pointOffsets.size()) {
            if (++pointBatchMisses >= 3) {
                fail("连续 3 批固定点都找不到可用位置，已停止");
                return;
            }
            pointOrigin = mc.player.getBlockPos();
            pointOffsets = NetherrackPointLogic.spiral(64, NUKER_RANGE * 2);
            pointIndex = 0;
            info("64 个固定点已扫完，围绕当前位置展开下一批");
        }
        while (pointIndex < pointOffsets.size()) {
            NetherrackPointLogic.Offset o = pointOffsets.get(pointIndex++);
            for (int yOffset : new int[]{0, 1, -1, 2, -2, 3, -3, 4, -4}) {
                BlockPos center = pointOrigin.add(o.dx(), yOffset, o.dz());
                if (isPointValid(center)) {
                    pointCenter = center;
                    pointPathFails = 0;
                    pointNoTargetTicks = 0;
                    pointBatchMisses = 0;
                    baritoneBlacklist.clear();
                    debug("固定点 " + pointCenter.toShortString());
                    state = State.PATH_TO_POINT;
                    return;
                }
            }
        }
        if (++pointBatchMisses >= 3) {
            fail("连续 3 批固定点都找不到可用位置，已停止");
            return;
        }
        pointOrigin = mc.player.getBlockPos();
        pointOffsets = NetherrackPointLogic.spiral(64, NUKER_RANGE * 2);
        pointIndex = 0;
        info("本批固定点没有可用位置，围绕当前位置换一批");
    }

    private void pathingToPoint() {
        if (pointCenter == null) {
            state = State.FIND_POINT;
            return;
        }
        if (mc.player.getBlockPos().getSquaredDistance(pointCenter) < 9.0) {
            PathManagers.get().stop();
            state = State.CLEAR_POINT;
            return;
        }
        pathTimeoutTicks++;
        if (!PathManagers.get().isPathing() && pathTimeoutTicks % 40 == 1) {
            PathManagers.get().moveTo(pointCenter, false);
        }
        if (pathTimeoutTicks > 800) {
            PathManagers.get().stop();
            pointPathFails++;
            pointCenter = null;
            if (pointPathFails >= 5) {
                fail("连续 5 个固定点寻路超时，已停止");
            } else {
                info("固定点寻路超时，换下一个点");
                state = State.FIND_POINT;
            }
        }
    }

    private void clearingPoint() {
        if (pointCenter == null) {
            state = State.FIND_POINT;
            return;
        }
        if (!NetherrackTargetLogic.isYInRange(mc.player.getBlockPos().getY())) {
            state = State.RETURN_TO_RANGE;
            return;
        }
        if (mc.currentScreen != null) return;
        if (bootstrapPick) {
            // 没有散装时运镐时先用空手/现有工具清点，清完再放镐盒取镐。
            if (ensureFortuneInHand()) bootstrapPick = false;
        } else {
            if (!ensureFortuneInHand()) {
                fail("背包没有可用的时运镐，已停止");
                return;
            }
            if (checkLowPickaxe()) {
                return;
            }
        }
        if (clearBlocks.isEmpty()) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = 0; dy <= 1; dy++) {
                        BlockPos p = pointCenter.add(dx, dy, dz);
                        if (p.equals(mc.player.getBlockPos()) || p.equals(mc.player.getBlockPos().up())
                            || p.equals(pointCenter.down())) {
                            continue;
                        }
                        if (!mc.world.getBlockState(p).isAir()
                            && mc.world.getBlockState(p).getBlock() != Blocks.ANCIENT_DEBRIS) {
                            clearBlocks.add(p);
                        }
                    }
                }
            }
            clearIndex = 0;
        }
        if (clearIndex < clearBlocks.size()) {
            BlockPos p = clearBlocks.get(clearIndex);
            if (mineBlockKeepingHand(p)) {
                clearIndex++;
                minePos = null;
            }
            return;
        }
        clearBlocks.clear();
        clearIndex = 0;
        state = State.MINING_POINT;
    }

    private void miningPoint() {
        if (pointCenter == null) {
            state = State.FIND_POINT;
            return;
        }
        if (mc.player.getBlockPos().getSquaredDistance(pointCenter) > 16.0) {
            state = State.PATH_TO_POINT;
            return;
        }
        if (!NetherrackTargetLogic.isYInRange(mc.player.getBlockPos().getY())) {
            state = State.RETURN_TO_RANGE;
            return;
        }

        if (tryBootstrapPick()) return;
        if (!ensureFortuneInHand()) {
            fail("背包没有可用的时运镐，已停止");
            return;
        }
        craftQuartzBlock();

        if (checkLowPickaxe()) {
            return;
        }

        int netherrack = countItem(Items.NETHERRACK);
        if (autoStore.get() && NetherrackStoreLogic.shouldStore(emptySlots(), storeEmptySlots.get(), false, netherrack)) {
            startStore(false);
            return;
        }

        if (nuker.get()) {
            PathManagers.get().setAllowPlace(false);
            state = State.NUKER;
        } else {
            PathManagers.get().setAllowPlace(true);
            PathManagers.get().mine(Blocks.NETHERRACK);
            baritoneIdleTicks = 0;
            baritoneRestartTick = tickCount;
            state = State.BARITONE_MINE;
        }
    }

    private void pointComplete() {
        nukerTarget = null;
        baritoneTarget = null;
        collectAdvancePoint = true;
        collectTicks = 0;
        PathManagers.get().stop();
        state = State.COLLECT_DROPS;
    }

    private void collectingDrops() {
        PathManagers.get().pickupItems(stack -> stack.getItem() == Items.NETHERRACK);
        if (++collectTicks <= 100) return;
        PathManagers.get().stop();
        if (autoStore.get() && countItem(Items.NETHERRACK) > 0) {
            startStore(collectAdvancePoint);
        } else {
            pointCenter = null;
            state = State.FIND_POINT;
        }
    }

    // ================= Nuker / Baritone 单目标 =================

    private void nukerTick() {
        if (!nuker.get()) {
            state = State.MINING_POINT;
            return;
        }
        if (pointCenter == null) {
            state = State.FIND_POINT;
            return;
        }
        if (!NetherrackTargetLogic.isYInRange(mc.player.getBlockPos().getY())) {
            state = State.RETURN_TO_RANGE;
            return;
        }
        if (mc.currentScreen != null) return;
        if (tryBootstrapPick()) return;
        if (!ensureFortuneInHand()) {
            fail("背包没有可用的时运镐，已停止");
            return;
        }
        if (checkLowPickaxe()) {
            return;
        }
        craftQuartzBlock();
        if (mc.player.getBlockPos().getSquaredDistance(pointCenter) > 25.0) {
            state = State.PATH_TO_POINT;
            return;
        }

        int tryMine = 0;
        do {
            if (nukerTarget == null || !isLegalTarget(nukerTarget, true)) {
                nukerTarget = findNextTarget(pointCenter, NUKER_RANGE, true);
            }
            if (nukerTarget == null) {
                if (++pointNoTargetTicks >= 40) {
                    pointComplete();
                }
                return;
            }
            pointNoTargetTicks = 0;

            Vec3d targetCenter = Vec3d.ofCenter(nukerTarget);
            Direction dir = Direction.getFacing(targetCenter.subtract(mc.player.getEyePos())).getOpposite();
            mc.interactionManager.updateBlockBreakingProgress(nukerTarget, dir);

            if (!isInstantBreak(nukerTarget)) break;
            tryMine++;
        } while (!mc.interactionManager.isBreakingBlock() && tryMine < NUKER_MAX_INSTA);
    }

    private void baritoneMineTick() {
        if (pointCenter == null) {
            state = State.FIND_POINT;
            return;
        }
        if (nuker.get()) {
            state = State.MINING_POINT;
            return;
        }
        if (!NetherrackTargetLogic.isYInRange(mc.player.getBlockPos().getY())) {
            state = State.RETURN_TO_RANGE;
            return;
        }
        if (mc.currentScreen != null) return;
        if (tryBootstrapPick()) return;
        if (!ensureFortuneInHand()) {
            fail("背包没有可用的时运镐，已停止");
            return;
        }
        if (checkLowPickaxe()) {
            return;
        }
        craftQuartzBlock();
        int netherrack = countItem(Items.NETHERRACK);
        if (autoStore.get() && NetherrackStoreLogic.shouldStore(emptySlots(), storeEmptySlots.get(), false, netherrack)) {
            PathManagers.get().stop();
            startStore(false);
            return;
        }

        // 关闭 Nuker 后交给 Baritone 的 MineProcess：自己寻路、搭桥、挖下界岩。
        // FO 不再自己找站位/手动发包。
        PathManagers.get().setAllowPlace(true);
        PathManagers.get().setMiningYRange(NetherrackTargetLogic.MIN_Y, NetherrackTargetLogic.MAX_Y);
        if (!PathManagers.get().isMining()) {
            if (++baritoneIdleTicks >= 100) {
                pointComplete();
                return;
            }
            if (tickCount - baritoneRestartTick >= 40) {
                PathManagers.get().mine(Blocks.NETHERRACK);
                baritoneRestartTick = tickCount;
            }
            return;
        }
        baritoneIdleTicks = 0;
    }

    private BlockPos findNextTarget(BlockPos center, int range, boolean requireReach) {
        for (int[] v : NukerSphericalLogic.offsets(range)) {
            BlockPos p = center.add(v[0], v[1], v[2]);
            if (!isLegalTarget(p, requireReach)) continue;
            if (baritoneBlacklist.contains(p)) continue;
            return p;
        }
        return null;
    }

    private boolean isLegalTarget(BlockPos pos, boolean requireReach) {
        BlockState state = mc.world.getBlockState(pos);
        if (state.isAir() || state.getBlock() != Blocks.NETHERRACK) return false;
        if (!NetherrackTargetLogic.isYInRange(pos.getY())) return false;
        if (isProtected(pos)) return false;
        if (touchesLava(pos)) return false;
        if (hasAncientDebrisNearby(pos)) return false;
        if (requireReach && !isWithinReach(pos)) return false;
        return true;
    }

    private boolean isProtected(BlockPos pos) {
        BlockPos feet = mc.player.getBlockPos();
        if (pos.equals(feet) || pos.equals(feet.up()) || pos.equals(feet.down())) return true;
        if (pointCenter == null) return false;
        int dx = Math.abs(pos.getX() - pointCenter.getX());
        int dz = Math.abs(pos.getZ() - pointCenter.getZ());
        if (dx > 1 || dz > 1) return false;
        int dy = pos.getY() - pointCenter.getY();
        // 3×3 地板（支撑）与 3×3×2 站立空间都不许 Nuker 动
        return dy == -1 || dy == 0 || dy == 1;
    }

    private boolean touchesLava(BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockState s = mc.world.getBlockState(pos.offset(d));
            if (s.getBlock() == Blocks.LAVA || !s.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    private boolean hasAncientDebrisNearby(BlockPos pos) {
        // 只跳过残骸本身，周围下界岩照常挖，不再留 3×3×3 的壳。
        return mc.world.getBlockState(pos).getBlock() == Blocks.ANCIENT_DEBRIS;
    }

    private BlockPos findStandPosFor(BlockPos target) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos p = target.add(dx, dy, dz);
                    if (p.equals(target)) continue;
                    if (!isStandable(p)) continue;
                    if (!isWithinReachFrom(p.getX() + 0.5, p.getY() + 1.62, p.getZ() + 0.5, target)) continue;
                    double dist = mc.player.getBlockPos().getSquaredDistance(p);
                    if (dist < bestDist) {
                        bestDist = dist;
                        best = p;
                    }
                }
            }
        }
        return best;
    }

    private boolean isStandable(BlockPos p) {
        if (!NetherrackTargetLogic.isYInRange(p.getY())) return false;
        BlockState floor = mc.world.getBlockState(p.down());
        if (floor.isAir() || !floor.getFluidState().isEmpty()) return false;
        if (floor.getBlock() == Blocks.LAVA || floor.getBlock() == Blocks.MAGMA_BLOCK) return false;
        if (!mc.world.getBlockState(p).isAir() || !mc.world.getBlockState(p.up()).isAir()) return false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockState s = mc.world.getBlockState(p.add(dx, dy, dz));
                    if (s.getBlock() == Blocks.LAVA || !s.getFluidState().isEmpty()) return false;
                }
            }
        }
        return true;
    }

    private boolean isInstantBreak(BlockPos pos) {
        return mc.world.getBlockState(pos).calcBlockBreakingDelta(mc.player, mc.world, pos) >= 1.0F;
    }

    private boolean isWithinReach(BlockPos pos) {
        return isWithinReachFrom(mc.player.getEyePos().x, mc.player.getEyePos().y, mc.player.getEyePos().z, pos);
    }

    private boolean isWithinReachFrom(double x, double y, double z, BlockPos pos) {
        double reach = mc.player.getAttributeValue(EntityAttributes.BLOCK_INTERACTION_RANGE);
        return new Vec3d(x, y, z).squaredDistanceTo(Vec3d.ofCenter(pos)) <= reach * reach;
    }

    private boolean isPointValid(BlockPos center) {
        if (!NetherrackTargetLogic.isYInRange(center.getY())) return false;
        BlockPos floor = center.down();
        BlockState fs = mc.world.getBlockState(floor);
        if (fs.isAir() || !fs.getFluidState().isEmpty()) return false;
        if (fs.getBlock() == Blocks.LAVA || fs.getBlock() == Blocks.MAGMA_BLOCK) return false;
        if (!fs.isSolidBlock(mc.world, floor)) return false;
        if (fs.getBlock() == Blocks.ANCIENT_DEBRIS) return false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 1; dy++) {
                    BlockPos p = center.add(dx, dy, dz);
                    BlockState s = mc.world.getBlockState(p);
                    if (s.getBlock() == Blocks.ANCIENT_DEBRIS) return false;
                    if (dx == 0 && dz == 0 && !s.isAir()) return false;
                    if (!s.isAir() && s.getBlock() != Blocks.NETHERRACK) return false;
                }
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockState s = mc.world.getBlockState(center.add(dx, dy, dz));
                    if (s.getBlock() == Blocks.LAVA || !s.getFluidState().isEmpty()) return false;
                }
            }
        }
        return true;
    }

    // ================= 存盒 =================

    private void startStore(boolean advancePoint) {
        if (!autoStore.get()) {
            if (advancePoint) {
                pointCenter = null;
                state = State.FIND_POINT;
            }
            return;
        }
        if (countItem(Items.NETHERRACK) <= 0) {
            if (advancePoint) {
                pointCenter = null;
                state = State.FIND_POINT;
            }
            return;
        }
        storeAdvancePoint = advancePoint;
        safeSpot = pointCenter;
        storingToEnder = false;
        PathManagers.get().stop();
        state = State.STORE_PLACE_BOX;
    }

    private void placingStoreBox() {
        if (handlePlacement()) return;
        if (safeSpot == null) {
            fail("存盒缺少安全点，已停止");
            return;
        }
        if (!ensureStandingAt(safeSpot)) return;

        int slot = findStorageBoxSlot(Items.NETHERRACK);
        if (slot == -1) {
            if (!storingToEnder) {
                storingToEnder = true;
                info("背包没有可用空盒，去末影箱取盒");
                state = State.STORE_PLACE_ENDER;
                return;
            }
            fail("没有可用的空潜影盒，已停止");
            return;
        }
        BlockPos target = findPlacePosition(safeSpot);
        if (target == null) {
            if (!retryPlaceMove()) return;
            fail("找不到合适的放盒位置，已停止");
            return;
        }
        placeRetryTicks = 0;
        placeTarget = target;
        if (!placeBlockAtKeepingSelected(target, slot)) return;
        storingToEnder = false;
        beginPlacement(target, st -> st.getBlock() instanceof ShulkerBoxBlock, State.STORE_OPEN_BOX);
    }

    private void storingItems() {
        if (placedPos == null) {
            state = State.STORE_PLACE_BOX;
            return;
        }
        if (!(mc.currentScreen instanceof ShulkerBoxScreen)) {
            closeScreenIfOpen(ShulkerBoxScreen.class);
            openContainer(placedPos);
            if (++openContainerTicks >= AutoMining.OPEN_CONTAINER_TIMEOUT_TICKS) {
                fail("打开存盒超时，已停止");
            }
            return;
        }
        openContainerTicks = 0;

        ShulkerBoxScreenHandler h = (ShulkerBoxScreenHandler) mc.player.currentScreenHandler;
        int invSlot = findInvSlot(Items.NETHERRACK);
        if (isShulkerFull(h) || invSlot == -1) {
            mc.player.closeHandledScreen();
            minePos = placedPos;
            placedPos = null;
            mineRestoreHotbar = mc.player.getInventory().getSelectedSlot();
            state = State.STORE_MINE_BOX;
            return;
        }

        int screenSlot = invSlot < 9 ? invSlot + 54 : invSlot + 18;
        mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
        waitTicks(State.STORE_OPEN_BOX, 5);
    }

    private void miningStoreBox() {
        if (minePos == null) {
            state = State.STORE_PLACE_BOX;
            return;
        }
        if (mineBlock(minePos)) {
            if (mineRestoreHotbar >= 0) {
                selectHotbar(mineRestoreHotbar);
                mineRestoreHotbar = -1;
            }
            minePos = null;
            startPickup(PickupKind.STORE_BOX, Items.SHULKER_BOX);
            state = State.STORE_PICKUP;
        }
    }

    private void placingEnderChest() {
        if (handlePlacement()) return;
        if (safeSpot == null) {
            fail("末影箱缺少安全点，已停止");
            return;
        }
        if (!ensureStandingAt(safeSpot)) return;

        int slot = findSlot(Items.ENDER_CHEST);
        if (slot == -1) {
            fail("背包没有末影箱，已停止");
            return;
        }
        if (findSilkTouchPickaxeSlot() == -1) {
            fail("背包缺少精准采集镐，无法回收末影箱");
            return;
        }
        BlockPos target = findPlacePosition(safeSpot);
        if (target == null) {
            if (!retryPlaceMove()) return;
            fail("找不到合适的末影箱位置，已停止");
            return;
        }
        placeTarget = target;
        if (!placeBlockAtKeepingSelected(target, slot)) return;
        beginPlacement(target, st -> st.isOf(Blocks.ENDER_CHEST), State.STORE_ENDER);
    }

    private void storingInEnderChest() {
        if (placedPos == null) {
            state = State.STORE_PLACE_BOX;
            return;
        }
        if (!(mc.currentScreen instanceof GenericContainerScreen)) {
            closeScreenIfOpen(GenericContainerScreen.class);
            openContainer(placedPos);
            if (++openContainerTicks >= AutoMining.OPEN_CONTAINER_TIMEOUT_TICKS) {
                fail("打开末影箱超时，已停止");
            }
            return;
        }
        openContainerTicks = 0;

        GenericContainerScreenHandler h = (GenericContainerScreenHandler) mc.player.currentScreenHandler;

        int fullBox = findFullTargetBoxSlot(Items.NETHERRACK);
        if (fullBox != -1) {
            int emptyEc = findEmptyContainerSlot(h, 0, 26);
            if (emptyEc != -1) {
                int screenSlot = invSlotToContainerScreen(fullBox);
                mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
                mc.interactionManager.clickSlot(h.syncId, emptyEc, 0, SlotActionType.PICKUP, mc.player);
                waitTicks(State.STORE_ENDER, 4);
                return;
            }
            int emptyBoxEc = findEmptyShulkerInContainer(h);
            if (emptyBoxEc != -1) {
                int screenSlot = invSlotToContainerScreen(fullBox);
                mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
                mc.interactionManager.clickSlot(h.syncId, emptyBoxEc, 0, SlotActionType.PICKUP, mc.player);
                int invEmpty = findEmptyInvSlot();
                if (invEmpty == -1) {
                    fail("末影箱已满、背包也没有空位放取出的空盒，已停止");
                    return;
                }
                mc.interactionManager.clickSlot(h.syncId, invSlotToContainerScreen(invEmpty), 0,
                    SlotActionType.PICKUP, mc.player);
                waitTicks(State.STORE_ENDER, 4);
                return;
            }
            fail("末影箱已满且没有可交换的空盒，已停止");
            return;
        }

        int boxSlot = findTakableShulkerInContainer(h, Items.NETHERRACK);
        if (boxSlot == -1) {
            fail("末影箱里没有可用的潜影盒，已停止");
            return;
        }
        if (hasEmptyInventorySlot()) {
            mc.interactionManager.clickSlot(h.syncId, boxSlot, 0, SlotActionType.QUICK_MOVE, mc.player);
        } else if (!takeShulkerWithTrade(h, boxSlot, Items.NETHERRACK)) {
            fail("背包已满且没有下界岩可交换潜影盒，已停止");
            return;
        }
        mc.player.closeHandledScreen();
        minePos = placedPos;
        placedPos = null;
        mineRestoreHotbar = mc.player.getInventory().getSelectedSlot();
        state = State.STORE_MINE_ENDER;
    }

    private void miningEnderChest() {
        if (minePos == null) {
            state = State.STORE_PLACE_BOX;
            return;
        }
        if (mineBlockWithSilkTouch(minePos)) {
            if (mineRestoreHotbar >= 0) {
                selectHotbar(mineRestoreHotbar);
                mineRestoreHotbar = -1;
            }
            minePos = null;
            startPickup(PickupKind.ENDER_CHEST, Items.ENDER_CHEST);
            state = State.STORE_PICKUP;
        }
    }

    private void startPickup(PickupKind kind, Item item) {
        pickupKind = kind;
        pickupBaseCount = countItem(item);
        pickupTimeoutTicks = 200;
        PathManagers.get().stop();
    }

    private void pickingUpItem() {
        if (pickupKind == null) {
            state = State.MINING_POINT;
            return;
        }
        Item item = switch (pickupKind) {
            case STORE_BOX, PICK_BOX, PICK_BOX_REPAIR, CLEANUP -> Items.SHULKER_BOX;
            case ENDER_CHEST -> Items.ENDER_CHEST;
        };
        if (countPickupItem(item) > pickupBaseCount) {
            completePickup();
            return;
        }

        PathManagers.get().pickupItems(stack -> isPickupItem(stack.getItem(), pickupKind));
        if (--pickupTimeoutTicks <= 0) {
            PathManagers.get().stop();
            fail("拾取超时，请手动捡起现场方块，模块已停止");
        }
    }

    private int countPickupItem(Item item) {
        if (item == Items.SHULKER_BOX) {
            int count = 0;
            for (int i = 0; i < 36; i++) {
                ItemStack s = mc.player.getInventory().getStack(i);
                if (AutoMining.isShulkerBoxItem(s.getItem())) count += s.getCount();
            }
            return count;
        }
        return countItem(item);
    }

    private boolean isPickupItem(Item item, PickupKind kind) {
        return switch (kind) {
            case ENDER_CHEST -> item == Items.ENDER_CHEST;
            default -> AutoMining.isShulkerBoxItem(item);
        };
    }

    private void completePickup() {
        PathManagers.get().stop();
        PickupKind done = pickupKind;
        pickupKind = null;
        switch (done) {
            case STORE_BOX -> {
                if (countItem(Items.NETHERRACK) > 0) {
                    state = State.STORE_PLACE_BOX;
                } else {
                    finishStore();
                }
            }
            case ENDER_CHEST -> state = State.STORE_PLACE_BOX;
            case PICK_BOX -> {
                ItemStack held = mc.player.getInventory().getStack(pickSwapHotbar);
                if (bootstrapPick) {
                    if (!isFortunePickaxe(held)) {
                        fail("从镐盒取镐失败，已停止");
                        return;
                    }
                    bootstrapPick = false;
                    info("已从镐盒取出时运镐，继续采集");
                    state = State.PATH_TO_POINT;
                    return;
                }
                int newRemaining = held.isEmpty() ? 0
                    : NetherrackTargetLogic.remainingDurability(held.getMaxDamage(), held.getDamage());
                if (!isFortunePickaxe(held) || newRemaining <= pickOldRemaining) {
                    fail("换镐后手持镐异常，已停止");
                } else {
                    info("换镐完成，继续采集");
                    state = State.PATH_TO_POINT;
                }
            }
            case PICK_BOX_REPAIR -> state = State.REPAIR_FINISH;
            case CLEANUP -> {
                info("现场镐盒已拾取");
                toggle();
            }
        }
    }

    private void finishStore() {
        if (storeAdvancePoint) {
            pointCenter = null;
            state = State.FIND_POINT;
        } else {
            state = State.PATH_TO_POINT;
        }
    }

    // ================= 镐盒 =================

    /**
     * 启动时所有时运镐都在镐盒里：先按正常换镐流程放下镐盒，取一把再继续。
     * 只负责进入 PICK_PLACE_BOX；真正取镐在 openingPickBox 的 bootstrap 分支。
     */
    private boolean tryBootstrapPick() {
        if (!bootstrapPick) return false;
        if (ensureFortuneInHand()) {
            bootstrapPick = false;
            return false;
        }
        if (pointCenter == null) return false;
        int boxSlot = findPickaxeBoxSlot();
        if (boxSlot == -1) {
            fail("背包找不到装时运镐的镐盒，已停止");
            return true;
        }
        int hotbarSlot = mc.player.getInventory().getSelectedSlot();
        ItemStack held = mc.player.getInventory().getStack(hotbarSlot);
        pickSwapHotbar = hotbarSlot;
        pickSwapBoxSlot = boxSlot;
        pickOldDamage = held.getDamage();
        pickOldRemaining = 0;
        safeSpot = pointCenter;
        PathManagers.get().stop();
        nukerTarget = null;
        baritoneTarget = null;
        info("背包没有散装时运镐，先从镐盒取一把");
        state = State.PICK_PLACE_BOX;
        return true;
    }

    private boolean ensureFortuneInHand() {
        int selected = mc.player.getInventory().getSelectedSlot();
        if (isFortunePickaxe(mc.player.getInventory().getStack(selected))) return true;
        int slot = findFortunePickaxeSlot();
        if (slot == -1) return false;
        if (slot <= 8) {
            selectHotbar(slot);
        } else {
            InvUtils.move().from(slot).toHotbar(selected);
            selectHotbar(selected);
        }
        return isFortunePickaxe(mc.player.getInventory().getStack(selected));
    }

    private boolean checkLowPickaxe() {
        int selected = mc.player.getInventory().getSelectedSlot();
        ItemStack held = mc.player.getInventory().getStack(selected);
        if (!isFortunePickaxe(held)) return false;
        boolean low = NetherrackTargetLogic.isLowDurability(held.getMaxDamage(), held.getDamage());
        if (!low) return false;
        if (pickaxeMode.get() == Mode.NORMAL) {
            startNormalRepair(selected);
            return true;
        }
        startPickSwap(selected, held);
        return true;
    }

    /** 普通模式：单镐原地挖石英修满，不碰镐盒。 */
    private void startNormalRepair(int hotbarSlot) {
        normalRepair = true;
        repairHotbar = hotbarSlot;
        repairOriginBoxSlot = -1;
        PathManagers.get().stop();
        nukerTarget = null;
        baritoneTarget = null;
        info("普通模式：时运镐剩余耐久低于 4%，开始自动修镐");
        state = State.REPAIR_START;
    }

    private void startPickSwap(int hotbarSlot, ItemStack held) {
        int boxSlot = findPickaxeBoxSlot();
        if (boxSlot == -1) {
            fail("找不到装时运镐的镐盒，已停止");
            return;
        }
        pickSwapHotbar = hotbarSlot;
        pickSwapBoxSlot = boxSlot;
        pickOldDamage = held.getDamage();
        pickOldRemaining = NetherrackTargetLogic.remainingDurability(held.getMaxDamage(), held.getDamage());
        PathManagers.get().stop();
        nukerTarget = null;
        baritoneTarget = null;
        safeSpot = pointCenter;
        info("时运镐剩余耐久低于 4%，开始换镐");
        state = State.PICK_PLACE_BOX;
    }

    private void placingPickBox() {
        if (handlePlacement()) return;
        if (safeSpot == null) {
            fail("换镐缺少安全点，已停止");
            return;
        }
        if (!ensureStandingAt(safeSpot)) return;

        int freeHotbar;
        if (pickSwapBoxSlot <= 8) {
            // 镐盒本来就在快捷栏：直接选中它，不需要再找一个空位。
            freeHotbar = pickSwapBoxSlot;
        } else {
            freeHotbar = findEmptyHotbarExcept(pickSwapHotbar);
            if (freeHotbar == -1) {
                // 快捷栏全满：把镐盒和手里低耐久镐交换，先把盒放下去。
                // 低耐久镐会留在背包，后面 ensureFortuneInHand 会处理，不再直接停模块。
                freeHotbar = pickSwapHotbar;
                InvUtils.move().from(pickSwapBoxSlot).toHotbar(pickSwapHotbar);
                if (!AutoMining.isShulkerBoxItem(mc.player.getInventory().getStack(pickSwapHotbar).getItem())) {
                    fail("快捷栏没有空位放镐盒，已停止");
                    return;
                }
                pickSwapBoxSlot = pickSwapHotbar;
            }
        }
        pickPlaceHotbar = freeHotbar;

        BlockPos target = findPlacePosition(safeSpot);
        if (target == null) {
            if (!retryPlaceMove()) return;
            fail("找不到合适的镐盒位置，已停止");
            return;
        }
        placeTarget = target;
        placeBlockAt(target, pickSwapBoxSlot, pickPlaceHotbar);
        selectHotbar(pickSwapHotbar);
        beginPlacement(target, st -> st.getBlock() instanceof ShulkerBoxBlock, State.PICK_OPEN_BOX);
    }

    private void openingPickBox() {
        if (placedPos == null) {
            fail("镐盒没有放好，已停止");
            return;
        }
        if (!(mc.currentScreen instanceof ShulkerBoxScreen)) {
            closeScreenIfOpen(ShulkerBoxScreen.class);
            openContainer(placedPos);
            if (++openContainerTicks >= AutoMining.OPEN_CONTAINER_TIMEOUT_TICKS) {
                fail("打开镐盒超时，已停止");
            }
            return;
        }
        openContainerTicks = 0;

        ShulkerBoxScreenHandler h = (ShulkerBoxScreenHandler) mc.player.currentScreenHandler;
        List<PickCandidate> picks = readPicksFromScreen(h);
        if (picks.isEmpty()) {
            fail("镐盒里没有时运镐，已停止");
            return;
        }

        if (bootstrapPick) {
            int boxSlot = PickaxeBoxLogic.selectBestPickSlot(picks);
            if (boxSlot == -1) {
                fail("镐盒里没有可用的时运镐，已停止");
                return;
            }
            mc.interactionManager.clickSlot(h.syncId, boxSlot, pickSwapHotbar, SlotActionType.SWAP, mc.player);
            info("已从镐盒取出一把时运镐，等待同步");
            waitTicks(State.PICK_CLOSE_BOX, 4);
            return;
        }

        if (PickaxeBoxLogic.shouldRepair(picks)) {
            int empty = findEmptyShulkerSlot(h);
            if (empty == -1) {
                // 镐盒满格时没有空槽可用：先和盒内一把低耐久镐 SWAP，
                // 手里修复的这把以后直接和盒内下一把低耐久镐轮换，不再要求空槽。
                int first = PickaxeBoxLogic.selectRepairSlot(picks);
                if (first == -1) {
                    fail("镐盒里没有可修复的时运镐，已停止");
                    return;
                }
                mc.interactionManager.clickSlot(h.syncId, first, pickSwapHotbar, SlotActionType.SWAP, mc.player);
                repairHotbar = pickSwapHotbar;
                repairOriginBoxSlot = first;
                repairFullBox = true;
                info("盒内时运镐都低于 4%，镐盒已满，开始轮换修复");
                waitTicks(State.REPAIR_START, 4);
                return;
            }
            mc.interactionManager.clickSlot(h.syncId, empty, pickSwapHotbar, SlotActionType.SWAP, mc.player);
            repairHotbar = pickSwapHotbar;
            repairOriginBoxSlot = -1;
            repairFullBox = false;
                info("盒内时运镐都低于 4%，先收手持镐再逐把修复");
            waitTicks(State.REPAIR_NEXT, 4);
            return;
        }

        int boxSlot = PickaxeBoxLogic.selectBestPickSlot(picks);
        if (boxSlot == -1) {
            fail("镐盒里没有可用时运镐，已停止");
            return;
        }
        mc.interactionManager.clickSlot(h.syncId, boxSlot, pickSwapHotbar, SlotActionType.SWAP, mc.player);
        info("已用一次 SWAP 换镐，等待同步");
        waitTicks(State.PICK_CLOSE_BOX, 4);
    }

    private void closingPickBox() {
        if (mc.currentScreen != null) {
            mc.player.closeHandledScreen();
        }
        minePos = placedPos;
        placedPos = null;
        state = State.PICK_MINE_BOX;
    }

    private void miningPickBox() {
        if (minePos == null) {
            state = State.PATH_TO_POINT;
            return;
        }
        if (mineBlockKeepingHand(minePos)) {
            minePos = null;
            startPickup(PickupKind.PICK_BOX, Items.SHULKER_BOX);
            state = State.PICK_PICKUP;
        }
    }

    // ================= 修复 =================

    private void repairStart() {
        if (mc.currentScreen != null) {
            mc.player.closeHandledScreen();
        }
        if (repairHotbar < 0) {
            fail("修复缺少手持镐槽位，已停止");
            return;
        }
        selectHotbar(repairHotbar);
        ItemStack held = mc.player.getInventory().getStack(repairHotbar);
        if (!isFortunePickaxe(held)) {
            fail("修复时手持不是时运镐，已停止");
            return;
        }
        PathManagers.get().setMiningYRange(QUARTZ_MIN_Y, QUARTZ_MAX_Y);
        PathManagers.get().mine(Blocks.NETHER_QUARTZ_ORE);
        repairMineRestartTick = tickCount;
        repairLastDamage = held.getDamage();
        repairLastProgressTick = tickCount;
        info("开始挖石英修复时运镐（石英不受 Y40~100 限制）");
        state = State.REPAIR_MINING;
    }

    private void repairMining() {
        craftQuartzBlock();
        ItemStack held = mc.player.getInventory().getStack(repairHotbar);
        if (!isFortunePickaxe(held)) {
            fail("修复过程中手持时运镐丢失，已停止");
            return;
        }
        if (NetherrackTargetLogic.isFullyRepaired(held.getDamage())) {
            PathManagers.get().stop();
            if (normalRepair) {
                info("普通模式：时运镐已修满，恢复采集");
                state = State.REPAIR_FINISH;
            } else {
                info("一把时运镐已修满，放回镐盒");
                state = State.REPAIR_RETURN;
            }
            return;
        }
        if (held.getDamage() < repairLastDamage) {
            repairLastDamage = held.getDamage();
            repairLastProgressTick = tickCount;
        } else if (tickCount - repairLastProgressTick > 2400) {
            fail("挖石英 2 分钟耐久不变，可能没有石英，已停止");
            return;
        }
        if (mc.player.getInventory().getSelectedSlot() != repairHotbar) {
            selectHotbar(repairHotbar);
        }
        if (!PathManagers.get().isMining() && tickCount - repairMineRestartTick >= 100) {
            PathManagers.get().mine(Blocks.NETHER_QUARTZ_ORE);
            repairMineRestartTick = tickCount;
        }
    }

    private void repairReturn() {
        if (placedPos == null) {
            fail("修复回盒时镐盒不在了，已停止");
            return;
        }
        if (!(mc.currentScreen instanceof ShulkerBoxScreen)) {
            closeScreenIfOpen(ShulkerBoxScreen.class);
            openContainer(placedPos);
            if (++openContainerTicks >= AutoMining.OPEN_CONTAINER_TIMEOUT_TICKS) {
                fail("修复回盒打开超时，已停止");
            }
            return;
        }
        openContainerTicks = 0;

        ShulkerBoxScreenHandler h = (ShulkerBoxScreenHandler) mc.player.currentScreenHandler;
        List<PickCandidate> picks = readPicksFromScreen(h);
        boolean lastPick = true;
        for (PickCandidate p : picks) {
            if (p.damage() > 0) {
                lastPick = false;
                break;
            }
        }
        if (lastPick) {
            // 最后一把修满的镐留在手里，直接关盒挖盒；否则收盒后会空手恢复采集。
            mc.player.closeHandledScreen();
            minePos = placedPos;
            placedPos = null;
            repairFullBox = false;
            info("最后一把时运镐已修满，留在手中收盒");
            state = State.REPAIR_MINE_BOX;
            return;
        }

        if (repairFullBox) {
            // 满盒轮换：手里是刚修好的镐，直接和盒内下一把低耐久镐 SWAP，
            // 修好的进盒、低耐久的到手里继续修，全程不需要空槽。
            int nextSlot = PickaxeBoxLogic.selectRepairSlot(picks);
            if (nextSlot == -1) {
                mc.player.closeHandledScreen();
                minePos = placedPos;
                placedPos = null;
                repairFullBox = false;
                info("盒内时运镐全部修满，收盒");
                state = State.REPAIR_MINE_BOX;
                return;
            }
            mc.interactionManager.clickSlot(h.syncId, nextSlot, repairHotbar, SlotActionType.SWAP, mc.player);
            repairOriginBoxSlot = nextSlot;
            waitTicks(State.REPAIR_START, 4);
            return;
        }

        int targetSlot = repairOriginBoxSlot;
        if (targetSlot < 0) {
            targetSlot = findEmptyShulkerSlot(h);
            if (targetSlot == -1) {
                fail("镐盒没有空位放回修好的镐，已停止");
                return;
            }
        }
        mc.interactionManager.clickSlot(h.syncId, targetSlot, repairHotbar, SlotActionType.SWAP, mc.player);
        repairOriginBoxSlot = -1;
        waitTicks(State.REPAIR_NEXT, 4);
    }

    private void repairNext() {
        if (!(mc.currentScreen instanceof ShulkerBoxScreen)) {
            fail("修复选下一把时镐盒界面丢失，已停止");
            return;
        }
        ShulkerBoxScreenHandler h = (ShulkerBoxScreenHandler) mc.player.currentScreenHandler;
        List<PickCandidate> picks = readPicksFromScreen(h);
        if (picks.isEmpty()) {
            fail("修复时镐盒里没有时运镐，已停止");
            return;
        }
        if (!PickaxeBoxLogic.hasDamagedPick(picks)) {
            mc.player.closeHandledScreen();
            info("盒内时运镐全部修满，收盒");
            minePos = placedPos;
            placedPos = null;
            state = State.REPAIR_MINE_BOX;
            return;
        }

        ItemStack hand = mc.player.getInventory().getStack(repairHotbar);
        if (!hand.isEmpty()) {
            fail("修复周转槽不是空的，已停止（未丢镐）");
            return;
        }

        int boxSlot = PickaxeBoxLogic.selectRepairSlot(picks);
        if (boxSlot == -1) {
            fail("修复时找不到待修时运镐，已停止");
            return;
        }
        mc.interactionManager.clickSlot(h.syncId, boxSlot, repairHotbar, SlotActionType.SWAP, mc.player);
        repairOriginBoxSlot = boxSlot;
        waitTicks(State.REPAIR_START, 4);
    }

    private void miningRepairBox() {
        if (minePos == null) {
            state = State.REPAIR_FINISH;
            return;
        }
        if (mineBlockKeepingHand(minePos)) {
            minePos = null;
            startPickup(PickupKind.PICK_BOX_REPAIR, Items.SHULKER_BOX);
            state = State.REPAIR_FINISH_PICKUP;
        }
    }

    private void repairFinish() {
        normalRepair = false;
        if (NetherrackTargetLogic.isYInRange(mc.player.getBlockPos().getY())) {
            PathManagers.get().setMiningYRange(NetherrackTargetLogic.MIN_Y, NetherrackTargetLogic.MAX_Y);
            info("修复完成，恢复下界岩采集");
            state = State.PATH_TO_POINT;
        } else {
            info("修复完成，但当前 Y=" + mc.player.getBlockPos().getY() + " 不在 40~100，Nuker 保持关闭");
            state = State.RETURN_TO_RANGE;
        }
    }

    private List<PickCandidate> readPicksFromScreen(ShulkerBoxScreenHandler h) {
        List<PickCandidate> picks = new ArrayList<>();
        for (int i = 0; i < 27; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (isFortunePickaxe(s)) {
                picks.add(new PickCandidate(i, s.getMaxDamage(), s.getDamage()));
            }
        }
        return picks;
    }

    private int findEmptyShulkerSlot(ShulkerBoxScreenHandler h) {
        for (int i = 0; i < 27; i++) {
            if (h.getSlot(i).getStack().isEmpty()) return i;
        }
        return -1;
    }

    private void returnToRange() {
        // 回程允许 Baritone 搭桥/挖掘，修完镐不再被 24 格水平 / 64 格垂直的搜索框卡死。
        PathManagers.get().setAllowPlace(true);
        if (NetherrackTargetLogic.isYInRange(mc.player.getBlockPos().getY()) && mc.player.isOnGround()) {
            PathManagers.get().stop();
            PathManagers.get().setMiningYRange(NetherrackTargetLogic.MIN_Y, NetherrackTargetLogic.MAX_Y);
            PathManagers.get().setAllowPlace(!nuker.get());
            if (pointOrigin == null || !NetherrackTargetLogic.isYInRange(pointOrigin.getY())) {
                pointOrigin = mc.player.getBlockPos();
            }
            standingTarget = null;
            info("已回到 Y40~100，恢复 Nuker 采集");
            state = State.FIND_POINT;
            return;
        }
        if (standingTarget != null) {
            if (mc.player.getBlockPos().getSquaredDistance(standingTarget) < 4.0) {
                PathManagers.get().stop();
                if (NetherrackTargetLogic.isYInRange(mc.player.getBlockPos().getY())) {
                    standingTarget = null;
                    return;
                }
                standingTarget = null;
            } else {
                if (++pathTimeoutTicks > 1600) {
                    fail("修完后回到 Y40~100 超时，已停止");
                    return;
                }
                if (!PathManagers.get().isPathing()) {
                    PathManagers.get().moveTo(standingTarget, false);
                }
                return;
            }
        }
        BlockPos target = findStandablePosInYRange();
        if (target == null) {
            fail("修完后找不到通往 Y40~100 的落脚点，已停止");
            return;
        }
        standingTarget = target;
        pathTimeoutTicks = 0;
        PathManagers.get().moveTo(target, false);
    }

    private BlockPos findStandablePosInYRange() {
        BlockPos origin = mc.player.getBlockPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        int minDy = NetherrackTargetLogic.MIN_Y - origin.getY();
        int maxDy = NetherrackTargetLogic.MAX_Y - origin.getY();
        for (int r = 0; r <= 64; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (r > 0 && Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    for (int dy = minDy; dy <= maxDy; dy++) {
                        BlockPos p = origin.add(dx, dy, dz);
                        if (!isStandable(p)) continue;
                        double dist = origin.getSquaredDistance(p);
                        if (dist < bestDist) {
                            bestDist = dist;
                            best = p;
                        }
                    }
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    // ================= 异常清理 =================

    private void fail(String message) {
        error(message);
        PathManagers.get().stop();
        if (mc.player != null && mc.currentScreen != null) {
            mc.player.closeHandledScreen();
        }
        if (placedPos != null) {
            minePos = placedPos;
            placedPos = null;
            cleanupTicks = 0;
            cleanupPickupStarted = false;
            state = State.CLEANUP_STOP;
        } else {
            toggle();
        }
    }

    private void cleanupStop() {
        if (minePos != null) {
            if (mineBlockWithSilkTouch(minePos)) {
                minePos = null;
                cleanupTicks = 0;
                cleanupPickupStarted = true;
            }
            return;
        }
        if (!cleanupPickupStarted) {
            cleanupPickupStarted = true;
            cleanupTicks = 0;
        }
        PathManagers.get().pickupItems(stack -> AutoMining.isShulkerBoxItem(stack.getItem())
            || stack.getItem() == Items.ENDER_CHEST);
        if (++cleanupTicks > 120) {
            info("请手动拾取现场方块，模块已停止");
            toggle();
        }
    }

    // ================= 放置 / 打开 / 挖掘 =================

    private void beginPlacement(BlockPos target, Predicate<BlockState> expected, State nextState) {
        placedPos = target;
        placeExpected = expected;
        placeNextState = nextState;
        placeVerifyTicks = 10;
    }

    private boolean handlePlacement() {
        if (placeVerifyTicks <= 0) return false;
        if (--placeVerifyTicks > 0) return true;

        BlockState actual = placedPos == null ? null : mc.world.getBlockState(placedPos);
        if (actual != null && placeExpected != null && placeExpected.test(actual)) {
            placeVerifyTicks = 0;
            placeFailCount = 0;
            lastPlaceFailPos = null;
            State next = placeNextState;
            placeExpected = null;
            placeNextState = null;
            waitTicks(next, 10);
            return true;
        }

        BlockPos failed = placedPos;
        placeVerifyTicks = 0;
        placeExpected = null;
        placeNextState = null;
        placedPos = null;
        lastPlaceFailPos = failed;
        placeFailCount++;
        if (placeFailCount >= 3) {
            fail("放置方块连续失败 3 次，已停止");
            return true;
        }
        info("方块没有放下，换位置重试");
        return false;
    }

    private void placeBlockAt(BlockPos target, int invSlot) {
        int selected = mc.player.getInventory().getSelectedSlot();
        selectOrMoveToHotbar(invSlot, selected);
        interactPlace(target);
    }

    /** 放存储盒/末影箱时保住手持时运镐：优先挪到空快捷栏，放完切回原槽。 */
    private boolean placeBlockAtKeepingSelected(BlockPos target, int invSlot) {
        int selected = mc.player.getInventory().getSelectedSlot();
        int hotbar = selected;
        if (invSlot > 8 && isFortunePickaxe(mc.player.getInventory().getStack(selected))) {
            int free = findEmptyHotbarExcept(selected);
            if (free == -1) {
                fail("快捷栏没有空位放方块，已停止");
                return false;
            }
            hotbar = free;
        }
        placeBlockAt(target, invSlot, hotbar);
        if (mc.player.getInventory().getSelectedSlot() != selected) {
            selectHotbar(selected);
        }
        return true;
    }

    private void placeBlockAt(BlockPos target, int invSlot, int hotbarSlot) {
        selectOrMoveToHotbar(invSlot, hotbarSlot);
        interactPlace(target);
    }

    private void selectOrMoveToHotbar(int invSlot, int hotbarSlot) {
        if (invSlot > 8) {
            InvUtils.move().from(invSlot).toHotbar(hotbarSlot);
            selectHotbar(hotbarSlot);
        } else if (invSlot != hotbarSlot) {
            InvUtils.swap(invSlot, false);
            mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(invSlot));
        } else {
            selectHotbar(hotbarSlot);
        }
    }

    private void interactPlace(BlockPos target) {
        BlockPos below = target.down();
        InteractionUtils.interactBlockSafely(below, Direction.UP);
    }

    private void openContainer(BlockPos pos) {
        if (pos == null || mc.currentScreen != null) return;
        if (mc.player.getBlockPos().getSquaredDistance(pos) > 9.0) {
            PathManagers.get().moveTo(pos, false);
            return;
        }
        if (tickCount - lastOpenTick < 4) return;
        lastOpenTick = tickCount;
        int faceIdx = com.fo.addon.utils.FacingLogic.bestFaceIndex(
            mc.player.getEyePos().x, mc.player.getEyePos().y, mc.player.getEyePos().z,
            pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        Direction face = Direction.values()[faceIdx];
        InteractionUtils.interactBlockSafely(pos, face);
    }

    private void closeScreenIfOpen(Class<?> target) {
        if (mc.currentScreen != null && !target.isInstance(mc.currentScreen)) {
            mc.player.closeHandledScreen();
        }
    }

    private boolean ensureStandingAt(BlockPos stand) {
        if (mc.player.getBlockPos().getSquaredDistance(stand) <= 2.25) {
            standWaitTicks = 0;
            return true;
        }
        if (!stand.equals(standingTarget)) {
            standingTarget = stand;
            standWaitTicks = 0;
            PathManagers.get().moveTo(stand, false);
            info("返回安全点: " + stand.toShortString());
            return false;
        }
        if (++standWaitTicks > 400) {
            fail("回到放置安全点超时，已停止");
            return false;
        }
        if (!PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(stand, false);
        }
        return false;
    }

    private boolean retryPlaceMove() {
        if (placeRetryTicks <= 0) {
            placeRetryTicks = 40;
            BlockPos p = mc.player.getBlockPos().add(1, 0, 0);
            PathManagers.get().moveTo(p, false);
            info("放置位置被占用，挪开一格后重试");
            return false;
        }
        placeRetryTicks--;
        return placeRetryTicks <= 0;
    }

    private BlockPos findPlacePosition(BlockPos center) {
        BlockPos playerFeet = mc.player.getBlockPos();
        BlockPos playerHead = playerFeet.up();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = center.add(dx, dy, dz);
                    if (isPlaceableSlot(canPlaceAt(p),
                        p.equals(playerFeet) || p.equals(playerHead) || p.equals(lastPlaceFailPos))) {
                        return p;
                    }
                }
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = playerFeet.add(dx, dy, dz);
                    if (isPlaceableSlot(canPlaceAt(p),
                        p.equals(playerFeet) || p.equals(playerHead) || p.equals(lastPlaceFailPos))) {
                        return p;
                    }
                }
            }
        }
        return null;
    }

    private boolean isPlaceableSlot(boolean placeable, boolean blocked) {
        return placeable && !blocked;
    }

    private boolean canPlaceAt(BlockPos p) {
        BlockState target = mc.world.getBlockState(p);
        BlockState below = mc.world.getBlockState(p.down());
        return target.isAir() && !below.isAir() && below.getFluidState().isEmpty();
    }

    private boolean mineBlock(BlockPos pos) {
        return mineBlockWithTool(pos, findBestToolSlot(pos));
    }

    private boolean mineBlockKeepingHand(BlockPos pos) {
        return mineBlockWithTool(pos, -1);
    }

    private boolean mineBlockWithSilkTouch(BlockPos pos) {
        int silk = findSilkTouchPickaxeSlot();
        int tool = silk != -1 ? silk : findBestToolSlot(pos);
        return mineBlockWithTool(pos, tool);
    }

    private boolean mineBlockWithTool(BlockPos pos, int toolSlot) {
        if (mc.world.getBlockState(pos).isAir()) return true;
        if (mc.world.getBlockState(pos).getHardness(mc.world, pos) < 0) return true;

        if (mc.player.getBlockPos().getSquaredDistance(pos) > 25.0) {
            if (minePos == null || !minePos.equals(pos)) {
                minePos = pos;
                PathManagers.get().moveTo(pos, false);
            }
            return false;
        }

        if (toolSlot != -1 && toolSlot != mc.player.getInventory().getSelectedSlot()) {
            if (toolSlot > 8) {
                int target = findEmptyHotbarExcept(mc.player.getInventory().getSelectedSlot());
                if (target == -1) target = mc.player.getInventory().getSelectedSlot();
                InvUtils.move().from(toolSlot).toHotbar(target);
                selectHotbar(target);
            } else {
                selectHotbar(toolSlot);
            }
        }

        int faceIdx = com.fo.addon.utils.FacingLogic.bestFaceIndex(
            mc.player.getEyePos().x, mc.player.getEyePos().y, mc.player.getEyePos().z,
            pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        Direction face = Direction.values()[faceIdx];
        mc.player.swingHand(Hand.MAIN_HAND);
        mc.interactionManager.updateBlockBreakingProgress(pos, face);
        return mc.world.getBlockState(pos).isAir();
    }

    private int findBestToolSlot(BlockPos target) {
        BlockState state = mc.world.getBlockState(target);
        int bestSlot = -1;
        double bestScore = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.isEmpty()) continue;
            double score = AutoTool.getScore(stack, state, true, true, AutoTool.EnchantPreference.Fortune, s -> true);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    private int findEmptyHotbarExcept(int except) {
        for (int i = 0; i < 9; i++) {
            if (i == except) continue;
            if (mc.player.getInventory().getStack(i).isEmpty()) return i;
        }
        return -1;
    }

    private void selectHotbar(int slot) {
        if (slot < 0 || slot > 8) return;
        InvUtils.swap(slot, false);
        mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
    }

    // ================= 石英 =================

    private void craftQuartzBlock() {
        if (mc.currentScreen != null) return;
        PlayerScreenHandler h = mc.player.playerScreenHandler;

        ItemStack out = h.getSlot(0).getStack();
        if (!out.isEmpty() && out.getItem() == Items.QUARTZ_BLOCK) {
            mc.interactionManager.clickSlot(h.syncId, 0, 0, SlotActionType.PICKUP, mc.player);
            mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.PICKUP, mc.player);
            returnCursorStackPlayer(h);
            info("丢弃石英块");
            return;
        }

        if (countQuartz(h) < 4) return;

        int gridQuartz = 0;
        for (int i = 1; i <= 4; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (s.getItem() == Items.QUARTZ) gridQuartz += s.getCount();
        }
        if (gridQuartz > 0 && gridQuartz < 4) {
            for (int i = 1; i <= 4; i++) {
                if (!h.getSlot(i).getStack().isEmpty()) {
                    mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.QUICK_MOVE, mc.player);
                    return;
                }
            }
            return;
        }
        if (gridQuartz >= 4) return;

        int quartzSlot = findQuartzScreenSlot(h);
        if (quartzSlot == -1) return;

        mc.interactionManager.clickSlot(h.syncId, quartzSlot, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.QUICK_CRAFT, mc.player);
        for (int i = 1; i <= 4; i++) {
            mc.interactionManager.clickSlot(h.syncId, i, 1, SlotActionType.QUICK_CRAFT, mc.player);
        }
        mc.interactionManager.clickSlot(h.syncId, -999, 2, SlotActionType.QUICK_CRAFT, mc.player);
        if (!h.getCursorStack().isEmpty()) {
            mc.interactionManager.clickSlot(h.syncId, quartzSlot, 0, SlotActionType.PICKUP, mc.player);
        }
        returnCursorStackPlayer(h);
    }

    private int countQuartz(PlayerScreenHandler h) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (s.getItem() == Items.QUARTZ) count += s.getCount();
        }
        for (int i = 1; i <= 4; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (s.getItem() == Items.QUARTZ) count += s.getCount();
        }
        return count;
    }

    private int findQuartzScreenSlot(PlayerScreenHandler h) {
        for (int i = 9; i <= 35; i++) {
            if (h.getSlot(i).getStack().getItem() == Items.QUARTZ) return i;
        }
        for (int i = 36; i <= 44; i++) {
            if (h.getSlot(i).getStack().getItem() == Items.QUARTZ) return i;
        }
        return -1;
    }

    private void returnCursorStackPlayer(PlayerScreenHandler h) {
        if (h.getCursorStack().isEmpty()) return;
        for (int i = 9; i <= 35; i++) {
            if (h.getSlot(i).getStack().isEmpty()) {
                mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.PICKUP, mc.player);
                return;
            }
        }
        for (int i = 36; i <= 44; i++) {
            if (h.getSlot(i).getStack().isEmpty()) {
                mc.interactionManager.clickSlot(h.syncId, i, 0, SlotActionType.PICKUP, mc.player);
                return;
            }
        }
        mc.interactionManager.clickSlot(h.syncId, -999, 0, SlotActionType.PICKUP, mc.player);
    }

    // ================= 镐与背包 =================

    private int getFortuneLevel(ItemStack stack) {
        if (mc.world == null) return 0;
        var reg = mc.world.getRegistryManager().getOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT);
        var entry = reg.getEntry(reg.get(Enchantments.FORTUNE));
        return EnchantmentHelper.getLevel(entry, stack);
    }

    private boolean isFortunePickaxe(ItemStack stack) {
        return !stack.isEmpty() && AutoMining.isPickaxe(stack.getItem()) && getFortuneLevel(stack) > 0;
    }

    private int findFortunePickaxeSlot() {
        for (int i = 0; i < 36; i++) {
            if (isFortunePickaxe(mc.player.getInventory().getStack(i))) return i;
        }
        return -1;
    }

    private int findSilkTouchPickaxeSlot() {
        if (mc.world == null) return -1;
        var reg = mc.world.getRegistryManager().getOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT);
        var entry = reg.getEntry(reg.get(Enchantments.SILK_TOUCH));
        for (int i = 0; i < 36; i++) {
            ItemStack st = mc.player.getInventory().getStack(i);
            if (st.isEmpty()) continue;
            if (AutoMining.isPickaxe(st.getItem()) && EnchantmentHelper.getLevel(entry, st) > 0) return i;
        }
        return -1;
    }

    private int findPickaxeBoxSlot() {
        List<BoxCandidate> boxes = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (!AutoMining.isShulkerBoxItem(s.getItem())) continue;
            ContainerComponent c = s.get(DataComponentTypes.CONTAINER);
            if (c == null) continue;
            int count = 0;
            int totalRemaining = 0;
            for (ItemStack inner : c.iterateNonEmpty()) {
                if (isFortunePickaxe(inner)) {
                    count++;
                    totalRemaining += NetherrackTargetLogic.remainingDurability(inner.getMaxDamage(), inner.getDamage());
                }
            }
            if (count > 0) boxes.add(new BoxCandidate(i, count, totalRemaining));
        }
        return PickaxeBoxLogic.selectBestBox(boxes);
    }

    private int findSlot(Item item) {
        for (int i = 0; i < 36; i++) {
            if (mc.player.getInventory().getStack(i).getItem() == item) return i;
        }
        return -1;
    }

    private int findInvSlot(Item item) {
        return findSlot(item);
    }

    private int countItem(Item item) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (s.getItem() == item) count += s.getCount();
        }
        return count;
    }

    private int emptySlots() {
        int empty = 0;
        for (int i = 0; i < 36; i++) {
            if (mc.player.getInventory().getStack(i).isEmpty()) empty++;
        }
        return empty;
    }

    private boolean hasEmptyInventorySlot() {
        return emptySlots() > 0;
    }

    private int findStorageBoxSlot(Item target) {
        int size = 36;
        int[] targetCounts = new int[size];
        boolean[] isEmpty = new boolean[size];
        boolean[] isAllTarget = new boolean[size];
        for (int i = 0; i < size; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (!AutoMining.isShulkerBoxItem(s.getItem())) continue;
            ContainerComponent c = s.get(DataComponentTypes.CONTAINER);
            if (c == null) {
                isEmpty[i] = true;
                continue;
            }
            boolean allTarget = true;
            int count = 0;
            for (ItemStack inner : c.iterateNonEmpty()) {
                if (inner.getItem() == target) {
                    count += inner.getCount();
                } else {
                    allTarget = false;
                }
            }
            isAllTarget[i] = allTarget;
            targetCounts[i] = count;
        }
        return AutoMining.pickStorageBox(targetCounts, isEmpty, isAllTarget);
    }

    private boolean isShulkerFull(ShulkerBoxScreenHandler h) {
        int[] counts = new int[27];
        int[] maxCounts = new int[27];
        for (int i = 0; i < 27; i++) {
            ItemStack s = h.getSlot(i).getStack();
            counts[i] = s.getCount();
            maxCounts[i] = s.getMaxCount();
        }
        return AutoMining.isShulkerFull(counts, maxCounts);
    }

    private int findFullTargetBoxSlot(Item target) {
        boolean[] fullStack = new boolean[36];
        boolean[] containsTarget = new boolean[36];
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (!AutoMining.isShulkerBoxItem(s.getItem())) continue;
            ContainerComponent c = s.get(DataComponentTypes.CONTAINER);
            if (c == null) continue;
            int count = 0;
            boolean allFull = true;
            boolean hasTarget = false;
            for (ItemStack inner : c.iterateNonEmpty()) {
                count++;
                if (inner.getCount() < inner.getMaxCount()) allFull = false;
                if (inner.getItem() == target) hasTarget = true;
            }
            if (count >= 27 && allFull) fullStack[i] = true;
            containsTarget[i] = hasTarget;
        }
        return AutoMining.findFullTargetBoxSlotPure(fullStack, containsTarget);
    }

    private int findEmptyInvSlot() {
        for (int i = 0; i < 36; i++) {
            if (mc.player.getInventory().getStack(i).isEmpty()) return i;
        }
        return -1;
    }

    private int findEmptyContainerSlot(GenericContainerScreenHandler h, int from, int to) {
        for (int i = from; i <= to; i++) {
            if (h.getSlot(i).getStack().isEmpty()) return i;
        }
        return -1;
    }

    private int findEmptyShulkerInContainer(GenericContainerScreenHandler h) {
        for (int i = 0; i < 27; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (AutoMining.isShulkerBoxItem(s.getItem()) && AutoMining.isShulkerEmpty(s)) return i;
        }
        return -1;
    }

    private int findTakableShulkerInContainer(GenericContainerScreenHandler h, Item target) {
        boolean[] isEmpty = new boolean[27];
        boolean[] isAllTarget = new boolean[27];
        int[] filledCounts = new int[27];
        for (int i = 0; i < 27; i++) {
            ItemStack s = h.getSlot(i).getStack();
            if (!AutoMining.isShulkerBoxItem(s.getItem())) continue;
            ContainerComponent c = s.get(DataComponentTypes.CONTAINER);
            if (c == null) {
                isEmpty[i] = true;
                continue;
            }
            boolean allTarget = true;
            int filled = 0;
            for (ItemStack inner : c.iterateNonEmpty()) {
                filled++;
                if (inner.getItem() != target) {
                    allTarget = false;
                    break;
                }
            }
            isAllTarget[i] = allTarget;
            filledCounts[i] = filled;
        }
        return AutoMining.pickTakableShulker(isEmpty, isAllTarget, filledCounts);
    }

    private boolean takeShulkerWithTrade(GenericContainerScreenHandler h, int ecSlot, Item target) {
        boolean[] matches = new boolean[36];
        for (int i = 0; i < 36; i++) {
            matches[i] = mc.player.getInventory().getStack(i).getItem() == target;
        }
        int tradeSlot = AutoMining.findTradeSlot(matches);
        if (tradeSlot == -1) return false;
        int screenSlot = invSlotToContainerScreen(tradeSlot);
        // 先取盒到光标，再用背包目标物换下光标里的盒，最后把目标物放回末影箱空槽。
        // 这样结束时光标为空，不会在关界面时把盒丢到地上。
        mc.interactionManager.clickSlot(h.syncId, ecSlot, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(h.syncId, ecSlot, 0, SlotActionType.PICKUP, mc.player);
        return true;
    }

    private int invSlotToContainerScreen(int invSlot) {
        return invSlot < 9 ? invSlot + 54 : invSlot + 18;
    }

    // ================= 工具 =================

    private void waitTicks(State backTo, int ticks) {
        previousState = backTo;
        stateWaitTicks = ticks;
        state = State.WAITING;
    }

    private void waiting() {
        if (stateWaitTicks > 0) {
            stateWaitTicks--;
            return;
        }
        state = previousState;
    }

    private void debug(String msg) {
        if (debugOutput.get()) info(msg);
    }

    private List<Block> protectedBlocks() {
        List<Block> list = new ArrayList<>();
        list.add(Blocks.ANCIENT_DEBRIS);
        list.add(Blocks.BEDROCK);
        list.add(Blocks.ENDER_CHEST);
        list.add(Blocks.CRAFTING_TABLE);
        list.add(Blocks.LAVA);
        list.add(Blocks.WATER);
        list.add(Blocks.MAGMA_BLOCK);
        list.add(Blocks.SHULKER_BOX);
        list.add(Blocks.WHITE_SHULKER_BOX);
        list.add(Blocks.ORANGE_SHULKER_BOX);
        list.add(Blocks.MAGENTA_SHULKER_BOX);
        list.add(Blocks.LIGHT_BLUE_SHULKER_BOX);
        list.add(Blocks.YELLOW_SHULKER_BOX);
        list.add(Blocks.LIME_SHULKER_BOX);
        list.add(Blocks.PINK_SHULKER_BOX);
        list.add(Blocks.GRAY_SHULKER_BOX);
        list.add(Blocks.LIGHT_GRAY_SHULKER_BOX);
        list.add(Blocks.CYAN_SHULKER_BOX);
        list.add(Blocks.PURPLE_SHULKER_BOX);
        list.add(Blocks.BLUE_SHULKER_BOX);
        list.add(Blocks.BROWN_SHULKER_BOX);
        list.add(Blocks.GREEN_SHULKER_BOX);
        list.add(Blocks.RED_SHULKER_BOX);
        list.add(Blocks.BLACK_SHULKER_BOX);
        return list;
    }
}
