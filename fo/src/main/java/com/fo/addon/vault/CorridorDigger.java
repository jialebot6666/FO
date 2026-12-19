package com.fo.addon.vault;

import com.fo.addon.utils.BlockClicker;
import com.fo.addon.vault.CorridorGeometry.Axis;
import com.fo.addon.vault.CorridorGeometry.Face;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 盾构机（8.0p2）：一面一面往前挖，挖完一面墙、铺好这一面地板，才挖下一面。
 *
 * <p>一面 = 3 宽 × 2 高 = 6 格；地板 = 下方 3 格，整层换成设定方块（默认海晶灯）。
 * 宝库格永远跳过，不挖、不放。
 *
 * <p>8.0p2 的关键变化：任何“这一段做不下去”的情况都转 {@link Result#PAUSED} 等人，
 * 不再 {@code FAILED} 后由模块自动放弃当前宝库、换下一个。只有玩家/世界不可用才是 FAILED。
 * 挖用原版攻击起手 + 每 tick 进度；放走 {@link LegalPlacer} 的蹲下/支撑面/边缘命中。
 */
public final class CorridorDigger {

    /** 原版交互距离上限。 */
    public static final double MAX_REACH = 4.5;
    /** 同一个方块最多连续挖这么多 tick（按硬度/工具速度算，见 {@link #breakLimit}）。 */
    private static final int MIN_BREAK_TICKS = 20;
    private static final int MAX_BREAK_TICKS = 600;
    /** 前进一格最多等这么多 tick。 */
    private static final int ADVANCE_TIMEOUT_TICKS = 100;
    /** 同一个位置填液体最多尝试这么多次。 */
    private static final int LIQUID_RETRIES = 2;
    /** 同一个地板格最多尝试放这么多次。 */
    private static final int PLACE_RETRIES = 3;
    /** 单步模式每次动作后的停顿。 */
    private static final int STEP_DELAY_TICKS = 8;
    /** 挥手间隔。 */
    private static final int SWING_INTERVAL = 4;

    public record Options(double reach, int pickPercent, int stuckTicks, boolean autoWalk, boolean stepMode,
                          String floorBlockId, int minFloorBlocks, Set<Long> vaults, CorridorNetwork.Node target,
                          String shellBlockId, boolean replaceSolid) {
    }

    public enum Result {
        IDLE, RUNNING, FACE_DONE, FAILED, PAUSED, NEED_BACK
    }

    private enum Phase {
        DIG, FLOOR, SHELL, ADVANCE
    }

    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final Map<Long, Integer> liquidTries = new HashMap<>();
    private final LegalPlacer placer = new LegalPlacer();

    private boolean active;
    private boolean paused;
    private Face face;
    private Options options;
    private Phase phase = Phase.DIG;
    private BlockPos breaking;
    private Direction breakingSide = Direction.UP;
    private int breakTicks;
    private int breakLimit = MIN_BREAK_TICKS;
    private int swingTicks;
    private int lookTicks;
    private int toolSlot = -1;
    private int idleTicks;
    private int advanceTicks;
    private int delayTicks;
    private int placeWaitTicks;
    private int placeTries;
    private int supportTries;
    private int attackTries;
    private BlockPos placeTarget;
    private List<CorridorShellPlanner.Target> shellTargets = List.of();
    private boolean pausedByScreen;
    private String failReason = "";
    private String pauseReason = "";
    private String status = "待机";

    public boolean isActive() {
        return active;
    }

    public boolean isPaused() {
        return paused;
    }

    public String status() {
        return status;
    }

    public String failReason() {
        return failReason;
    }

    public String pauseReason() {
        return pauseReason;
    }

    public Face face() {
        return face;
    }

    public void start(Face face, Options options) {
        start(face, options, List.of());
    }

    public void start(Face face, Options options, List<CorridorShellPlanner.Target> targets) {
        releaseAll();
        this.face = face;
        this.options = options;
        this.active = true;
        this.paused = false;
        this.pausedByScreen = false;
        this.pauseReason = "";
        this.failReason = "";
        this.phase = Phase.DIG;
        this.breaking = null;
        this.breakingSide = Direction.UP;
        this.breakTicks = 0;
        this.breakLimit = MIN_BREAK_TICKS;
        this.swingTicks = 0;
        this.lookTicks = 0;
        this.toolSlot = -1;
        this.idleTicks = 0;
        this.advanceTicks = 0;
        this.delayTicks = 0;
        this.placeWaitTicks = 0;
        this.placeTries = 0;
        this.supportTries = 0;
        this.attackTries = 0;
        this.placeTarget = null;
        this.shellTargets = targets == null ? List.of() : targets;
        this.liquidTries.clear();
        this.status = "开挖";
    }

    public void stop() {
        releaseAll();
        active = false;
        paused = false;
        pausedByScreen = false;
        face = null;
        breaking = null;
        breakTicks = 0;
        status = "待机";
    }

    private void fail(String reason) {
        failReason = reason;
        active = false;
        paused = false;
        pausedByScreen = false;
        releaseAll();
        status = "停止：" + reason;
    }

    private void pause(String reason) {
        pauseReason = reason;
        paused = true;
        pausedByScreen = false;
        active = false;
        releaseAll();
        status = "暂停：" + reason;
    }

    // ==================== 主循环 ====================

    public Result tick() {
        if (!active) {
            return paused ? Result.PAUSED : Result.IDLE;
        }
        ClientPlayerEntity p = mc.player;
        ClientWorld w = mc.world;
        if (p == null || w == null || mc.interactionManager == null || face == null || options == null) {
            fail("世界或玩家不可用");
            return Result.FAILED;
        }
        if (mc.currentScreen != null || p.isUsingItem()) {
            // 界面/吃东西只是软暂停：不置 paused，关掉界面自动接着挖
            releaseAll();
            pausedByScreen = true;
            status = "暂停：界面打开 / 正在吃东西";
            return Result.PAUSED;
        }
        pausedByScreen = false;
        if (delayTicks > 0) {
            delayTicks--;
            holdMovement();
            status = "单步等待";
            return Result.RUNNING;
        }

        return switch (phase) {
            case DIG -> tickDig(p, w);
            case FLOOR -> tickFloor(p, w);
            case SHELL -> tickShell(p, w);
            case ADVANCE -> tickAdvance(p);
        };
    }

    // ==================== 挖面 ====================

    private Result tickDig(ClientPlayerEntity p, ClientWorld w) {
        List<BlockPos> targets = new ArrayList<>();
        BlockPos unreachable = null;
        for (int[] b : CorridorGeometry.faceBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (pos.equals(p.getBlockPos()) || pos.equals(p.getBlockPos().up())) {
                continue;
            }
            BlockState state = w.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            if (state.getBlock() instanceof net.minecraft.block.VaultBlock) {
                if (isTargetVault(pos)) {
                    continue;
                }
                pause("通道里有其他宝库 " + pos.toShortString() + "，不能挖，请手动处理");
                return Result.PAUSED;
            }
            String blockId = Registries.BLOCK.getId(state.getBlock()).toString();
            if (VaultGuardLogic.isForbiddenBlock(blockId)) {
                pause("保护区方块 " + blockId + " " + pos.toShortString() + "，请手动处理");
                return Result.PAUSED;
            }
            if (!state.getFluidState().isEmpty()
                && state.getCollisionShape(w, pos).isEmpty()) {
                return handleFluid(p, w, pos);
            }
            if (!breakable(state, pos)) {
                pause("挖不动 " + blockId + " " + pos.toShortString() + "，请手动处理");
                return Result.PAUSED;
            }
            if (reachable(p, pos, breakRange())) {
                targets.add(pos);
            } else if (unreachable == null) {
                unreachable = pos;
            }
        }

        for (int[] b : CorridorGeometry.stepHeadroomBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (pos.equals(p.getBlockPos()) || pos.equals(p.getBlockPos().up())) {
                continue;
            }
            BlockState state = w.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            if (state.getBlock() instanceof net.minecraft.block.VaultBlock) {
                pause("台阶头顶被宝库挡住 " + pos.toShortString() + "，请手动处理");
                return Result.PAUSED;
            }
            String blockId = Registries.BLOCK.getId(state.getBlock()).toString();
            if (VaultGuardLogic.isForbiddenBlock(blockId)) {
                pause("台阶头顶保护区 " + blockId + " " + pos.toShortString() + "，请手动处理");
                return Result.PAUSED;
            }
            if (!state.getFluidState().isEmpty()
                && state.getCollisionShape(w, pos).isEmpty()) {
                return handleFluid(p, w, pos);
            }
            if (!breakable(state, pos)) {
                pause("台阶头顶挖不动 " + blockId + " " + pos.toShortString() + "，请手动处理");
                return Result.PAUSED;
            }
            if (reachable(p, pos, breakRange())) {
                targets.add(pos);
            } else if (unreachable == null) {
                unreachable = pos;
            }
        }

        if (targets.isEmpty() && unreachable != null) {
            pause("够不到 " + unreachable.toShortString() + "，请走到位或手动挖掉后点「继续」");
            return Result.PAUSED;
        }

        if (targets.isEmpty()) {
            phase = Phase.FLOOR;
            breaking = null;
            breakTicks = 0;
            toolSlot = -1;
            attackTries = 0;
            placeTries = 0;
            supportTries = 0;
            status = "铺地板";
            return Result.RUNNING;
        }

        targets.sort(Comparator.<BlockPos>comparingInt(pos -> -pos.getY())
            .thenComparingDouble(pos -> distanceToBlock(p.getEyePos(), pos)));
        BlockPos target = breaking != null && targets.contains(breaking) ? breaking : targets.get(0);
        mineBlock(p, w, target);
        return active ? Result.RUNNING : (paused ? Result.PAUSED : Result.FAILED);
    }

    private Result handleFluid(ClientPlayerEntity p, ClientWorld w, BlockPos pos) {
        long key = pos.asLong();
        int tries = liquidTries.getOrDefault(key, 0);
        if (tries >= LIQUID_RETRIES) {
            pause("液体回流 " + pos.toShortString() + "，请手动封堵后点「继续」");
            return Result.PAUSED;
        }

        // 8.2p14：封源/填液也走自写空中放置，不找支撑面、不搭支撑。
        BlockPos source = findSource(w, pos);
        if (source != null && !source.equals(pos)) {
            if (!AirPlaceLogic.withinReach(p.getEyePos().x, p.getEyePos().y, p.getEyePos().z,
                source.getX(), source.getY(), source.getZ(), placeRange())) {
                pause("封液体源够不到 " + source.toShortString() + "，请走近或调低动作间隔后重试");
                return Result.PAUSED;
            }
            if (placeBlockAt(p, source, options.floorBlockId(), "封源")) {
                liquidTries.put(key, tries + 1);
                idleTicks = 0;
                status = "封源 " + source.toShortString();
                afterProgress();
                return Result.RUNNING;
            }
            pause("背包/快捷栏没有地板方块，无法封源");
            return Result.PAUSED;
        }

        if (!AirPlaceLogic.withinReach(p.getEyePos().x, p.getEyePos().y, p.getEyePos().z,
            pos.getX(), pos.getY(), pos.getZ(), placeRange())) {
            pause("填液体目标够不到 " + pos.toShortString() + "，请走近后重试");
            return Result.PAUSED;
        }
        if (placeBlockAt(p, pos, options.floorBlockId(), "填液")) {
            liquidTries.put(key, tries + 1);
            idleTicks = 0;
            status = "填液体 " + pos.toShortString();
            afterProgress();
            return Result.RUNNING;
        }
        pause("背包/快捷栏没有地板方块，无法填液");
        return Result.PAUSED;
    }

    /** 在液体上方 4 格内找静水源/岩浆源；找到就放方块封住。 */
    private BlockPos findSource(ClientWorld w, BlockPos pos) {
        for (int dy = 0; dy <= 4; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos q = pos.add(dx, dy, dz);
                    if (q.equals(pos)) {
                        continue;
                    }
                    FluidState fs = w.getFluidState(q);
                    if (fs.isEmpty() || !fs.isStill()) {
                        continue;
                    }
                    if (fs.getFluid() == Fluids.WATER || fs.getFluid() == Fluids.LAVA) {
                        return q;
                    }
                }
            }
        }
        return null;
    }

    // ==================== 铺地板 ====================

    private Result tickFloor(ClientPlayerEntity p, ClientWorld w) {
        // 8.2p14：原地板只用空中放置直接放主地板3格（转弯带外侧补地板）；不再铺背排/临时支撑。
        int mineable = 0;
        int placeable = 0;
        BlockPos mineTarget = null;
        BlockPos nextPlaceTarget = null;
        for (int[] b : CorridorGeometry.floorBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (isCornerFloorSupport(w, pos)) continue;
            if (!allowed(pos)) {
                if (isTargetVault(pos)) continue;
                pause("地板位置被保护方块挡住 " + pos.toShortString() + "，请手动处理");
                return Result.PAUSED;
            }
            BlockState state = w.getBlockState(pos);
            if (isFloorBlock(state)) continue;
            if (isFloorCandidate(w, pos)) {
                if (!AirPlaceLogic.withinReach(p.getEyePos().x, p.getEyePos().y, p.getEyePos().z,
                    pos.getX(), pos.getY(), pos.getZ(), placeRange())) {
                    pause("原地板够不到 " + pos.toShortString() + "，请走近或调低手长后点「继续」");
                    return Result.PAUSED;
                }
                placeable++;
                if (nextPlaceTarget == null) nextPlaceTarget = pos;
            } else if (breakable(state, pos)) {
                mineable++;
                if (mineTarget == null) mineTarget = pos;
            } else {
                pause("地板位置有挖不动的方块 " + pos.toShortString() + "，请手动处理");
                return Result.PAUSED;
            }
        }
        if (mineable == 0 && placeable == 0) {
            phase = Phase.SHELL;
            breaking = null;
            placeTarget = null;
            placeWaitTicks = 0;
            placeTries = 0;
            status = "放外壳";
            return Result.RUNNING;
        }
        if (mineTarget != null) {
            mineBlock(p, w, mineTarget);
            return active ? Result.RUNNING : (paused ? Result.PAUSED : Result.FAILED);
        }
        if (nextPlaceTarget == null) return Result.RUNNING;
        if (placeWaitTicks > 0) {
            placeWaitTicks--;
            if (placeTarget != null && isFloorBlock(w.getBlockState(placeTarget))) {
                placeTries = 0;
                idleTicks = 0;
                afterProgress();
                status = "原地板已空放 " + placeTarget.toShortString();
                return Result.RUNNING;
            }
            if (placeWaitTicks == 0 && placeTries >= PLACE_RETRIES) {
                pause("原地板连续 " + placeTries + " 次空中放置未被服务器确认 " + placeTarget.toShortString()
                    + "，请检查手长/反作弊后调低或靠近再点「继续」");
                return Result.PAUSED;
            }
            return Result.RUNNING;
        }
        if (!isTargetBlock(w.getBlockState(nextPlaceTarget), options.floorBlockId())) {
            placeTarget = nextPlaceTarget;
            if (!placeBlockAt(p, placeTarget, options.floorBlockId(), "原地板")) {
                pause("背包/快捷栏没有地板方块 " + options.floorBlockId());
                return Result.PAUSED;
            }
            placeTries++;
            idleTicks = 0;
            placeWaitTicks = 2;
            status = "空中放原地板 " + placeTarget.toShortString();
            return Result.RUNNING;
        }
        return Result.RUNNING;
    }

    // ==================== 放本面外壳（自写空中放置） ====================

    private Result tickShell(ClientPlayerEntity p, ClientWorld w) {
        BlockPos mineTarget = null;
        BlockPos nextPlaceTarget = null;
        for (CorridorShellPlanner.Target t : shellTargets) {
            BlockPos pos = new BlockPos(t.x(), t.y(), t.z());
            BlockState state = w.getBlockState(pos);
            if (isTargetBlock(state, options.shellBlockId())) continue;
            if (!allowed(pos)) {
                // 保护方块：默认跳过；开关打开也不能挖宝库/容器等，按保护规则跳过并提示一次由模块验收/播报处理。
                continue;
            }
            String id = Registries.BLOCK.getId(state.getBlock()).toString();
            boolean collisionEmpty = state.getCollisionShape(w, pos).isEmpty();
            AirPlaceLogic.Action action = AirPlaceLogic.decideShell(false, state.isReplaceable(), collisionEmpty, options.replaceSolid());
            if (action == AirPlaceLogic.Action.SKIP_SOLID) continue;
            if (action == AirPlaceLogic.Action.MINE_THEN_PLACE) {
                if (state.getBlock() instanceof net.minecraft.block.VaultBlock) continue;
                if (!breakable(state, pos)) {
                    pause("外壳目标有挖不动的方块 " + id + " " + pos.toShortString() + "，已打开替换开关但无法替换");
                    return Result.PAUSED;
                }
                if (mineTarget == null) mineTarget = pos;
                continue;
            }
            // PLACE：空气/无碰撞可替换
            if (!AirPlaceLogic.withinReach(p.getEyePos().x, p.getEyePos().y, p.getEyePos().z,
                pos.getX(), pos.getY(), pos.getZ(), placeRange())) {
                pause("外壳目标够不到 " + pos.toShortString() + "，请走近或调低手长后点「继续」");
                return Result.PAUSED;
            }
            if (nextPlaceTarget == null) nextPlaceTarget = pos;
        }
        if (mineTarget != null) {
            status = "挖外壳格 " + mineTarget.toShortString();
            mineBlock(p, w, mineTarget);
            return active ? Result.RUNNING : (paused ? Result.PAUSED : Result.FAILED);
        }
        if (nextPlaceTarget == null) {
            breaking = null;
            placeTarget = null;
            placeWaitTicks = 0;
            placeTries = 0;
            status = "外壳完成，前进";
            return tickAdvance(p);
        }
        if (placeWaitTicks > 0) {
            placeWaitTicks--;
            if (placeTarget != null && isTargetBlock(w.getBlockState(placeTarget), options.shellBlockId())) {
                placeTries = 0;
                idleTicks = 0;
                afterProgress();
                status = "外壳已空放 " + placeTarget.toShortString();
                return Result.RUNNING;
            }
            if (placeWaitTicks == 0 && placeTries >= PLACE_RETRIES) {
                pause("外壳连续 " + placeTries + " 次空中放置未被服务器确认 " + placeTarget.toShortString()
                    + "，请检查手长/反作弊后调低或靠近再点「继续」");
                return Result.PAUSED;
            }
            return Result.RUNNING;
        }
        placeTarget = nextPlaceTarget;
        if (!placeBlockAt(p, placeTarget, options.shellBlockId(), "外壳")) {
            pause("背包/快捷栏没有外壳方块 " + options.shellBlockId());
            return Result.PAUSED;
        }
        placeTries++;
        idleTicks = 0;
        placeWaitTicks = 2;
        status = "空中放外壳 " + placeTarget.toShortString();
        return Result.RUNNING;
    }

    private boolean isTargetBlock(BlockState state, String blockId) {
        return state != null && blockId != null
            && Registries.BLOCK.getId(state.getBlock()).toString().equals(blockId.trim());
    }

    /** 选快捷栏里的指定方块（背包里有就换到空快捷栏），不找支撑、不碰视角以外的客户端预测。 */
    private boolean selectBlockItem(ClientPlayerEntity p, String blockId) {
        String want = blockId == null ? "" : blockId.trim();
        for (int i = 0; i < 36; i++) {
            ItemStack st = p.getInventory().getStack(i);
            if (st.isEmpty()) continue;
            if (Registries.ITEM.getId(st.getItem()).toString().equals(want)) {
                return select(p, i);
            }
        }
        return false;
    }

    /** 自写转头 + 自写带 sequence 的 1.21.11 空中放置包（目标=空气格自身中心）。 */
    private boolean placeBlockAt(ClientPlayerEntity p, BlockPos target, String blockId, String label) {
        if (target == null || !selectBlockItem(p, blockId)) return false;
        look(p, Vec3d.ofCenter(target));
        BlockClicker.airPlace(target, Hand.MAIN_HAND);
        return true;
    }

    // ==================== 前进 ====================

    private Result tickAdvance(ClientPlayerEntity p) {
        BlockPos pos = p.getBlockPos();
        int along = coord(face.axis(), pos);
        boolean at = along == face.plane() && pos.getY() == face.footY();
        if (at) {
            releaseAll();
            if (verifyFace(p)) {
                active = false;
                face = null;
                status = "这一面完成";
                return Result.FACE_DONE;
            }
            // 人已经站在面里了，验不过就退回上一格重挖，避免在脚下挖地板
            active = false;
            releaseAll();
            status = "退回重挖";
            return Result.NEED_BACK;
        }

        advanceTicks++;
        setYaw(p);
        boolean needUp = face.footY() > pos.getY();
        mc.options.forwardKey.setPressed(options.autoWalk());
        mc.options.jumpKey.setPressed(needUp && p.isOnGround() && p.horizontalCollision);

        if (advanceTicks > ADVANCE_TIMEOUT_TICKS) {
            releaseAll();
            pause("走不到 " + face.plane() + "（被挡/掉坑/服务端拉回），请手动走到位后点「继续」");
            return Result.PAUSED;
        }
        status = "前进到 " + face.plane();
        return Result.RUNNING;
    }

    private boolean verifyFace(ClientPlayerEntity p) {
        ClientWorld w = mc.world;
        if (w == null) {
            return false;
        }
        for (int[] b : CorridorGeometry.faceBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (pos.equals(p.getBlockPos()) || pos.equals(p.getBlockPos().up())) {
                continue;
            }
            if (!allowed(pos)) {
                if (!isTargetVault(pos)) return false;
                continue;
            }
            if (!w.getBlockState(pos).isAir()) {
                return false;
            }
        }
        for (int[] b : CorridorGeometry.stepHeadroomBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (!allowed(pos)) {
                if (!isTargetVault(pos)) return false;
                continue;
            }
            if (!w.getBlockState(pos).isAir()) {
                return false;
            }
        }
        for (int[] b : CorridorGeometry.floorBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (isCornerFloorSupport(w, pos)) {
                continue;
            }
            if (!allowed(pos)) {
                return false;
            }
            if (!isFloorBlock(w.getBlockState(pos))) {
                return false;
            }
        }
        // 8.2p14：上下阶梯/平地都不再有背排支撑灯；改为检查本面外壳目标。
        for (CorridorShellPlanner.Target t : shellTargets) {
            BlockPos pos = new BlockPos(t.x(), t.y(), t.z());
            BlockState state = w.getBlockState(pos);
            if (isTargetBlock(state, options.shellBlockId())) continue;
            if (!allowed(pos)) continue;
            AirPlaceLogic.Action action = AirPlaceLogic.decideShell(false, state.isReplaceable(),
                state.getCollisionShape(w, pos).isEmpty(), options.replaceSolid());
            if (action == AirPlaceLogic.Action.PLACE || action == AirPlaceLogic.Action.MINE_THEN_PLACE) {
                return false;
            }
        }
        return true;
    }

    private void afterProgress() {
        delayTicks = options.stepMode() ? STEP_DELAY_TICKS : 0;
    }

    private void holdMovement() {
        if (mc.options == null) {
            return;
        }
        mc.options.forwardKey.setPressed(false);
        mc.options.jumpKey.setPressed(false);
    }

    private void releaseAll() {
        holdMovement();
        placer.releaseSneak();
        if (mc.interactionManager != null) {
            mc.interactionManager.cancelBlockBreaking();
        }
        breaking = null;
        breakTicks = 0;
        swingTicks = 0;
        toolSlot = -1;
        attackTries = 0;
        supportTries = 0;
        placeTries = 0;
        placeWaitTicks = 0;
        placeTarget = null;
    }

    // ==================== 方块判定 ====================

    private boolean allowed(BlockPos pos) {
        if (options.vaults() != null && options.vaults().contains(pos.asLong())) {
            return false;
        }
        BlockState state = mc.world.getBlockState(pos);
        String id = Registries.BLOCK.getId(state.getBlock()).toString();
        return !VaultGuardLogic.isForbiddenBlock(id);
    }

    /** 转弯外侧的补地板格正好是真实 VaultBlock：保留宝库本体当地板支撑。 */
    private boolean isCornerFloorSupport(ClientWorld w, BlockPos pos) {
        return face != null
            && CorridorGeometry.isCornerFloorCell(face, pos.getX(), pos.getY(), pos.getZ())
            && w.getBlockState(pos).getBlock() instanceof net.minecraft.block.VaultBlock;
    }

    /** 只有当前面右列脚格上的目标不祥宝库允许保留；其他宝库/容器/刷怪笼等挡路都算未完成。 */
    private boolean isTargetVault(BlockPos pos) {
        CorridorNetwork.Node target = options.target();
        if (face == null || target == null) {
            return false;
        }
        if (pos.getX() != target.x() || pos.getY() != target.y() || pos.getZ() != target.z()) {
            return false;
        }
        return face.hasVaultOnRight(target.x(), target.z()) && target.y() == face.footY();
    }

    private boolean breakable(BlockState state, BlockPos pos) {
        return !state.isAir() && state.getHardness(mc.world, pos) >= 0;
    }

    private boolean isFloorBlock(BlockState state) {
        return Registries.BLOCK.getId(state.getBlock()).toString().equals(options.floorBlockId());
    }

    /** 这个格子现在能不能放地板：空气/可替换，或无碰撞的液体。 */
    private boolean isFloorCandidate(ClientWorld w, BlockPos pos) {
        if (pos == null) return false;
        BlockState state = w.getBlockState(pos);
        if (isFloorBlock(state)) return false;
        boolean openLiquid = !state.getFluidState().isEmpty()
            && state.getCollisionShape(w, pos).isEmpty();
        return state.isAir() || state.isReplaceable() || openLiquid;
    }

    private double breakRange() {
        return Math.min(options.reach(), MAX_REACH);
    }

    private double placeRange() {
        return Math.min(options.reach(), MAX_REACH);
    }

    private boolean reachable(ClientPlayerEntity p, BlockPos pos, double range) {
        return distanceToBlock(p.getEyePos(), pos) <= range;
    }

    private static double distanceToBlock(Vec3d eye, BlockPos pos) {
        double x = MathHelper.clamp(eye.x, pos.getX(), pos.getX() + 1);
        double y = MathHelper.clamp(eye.y, pos.getY(), pos.getY() + 1);
        double z = MathHelper.clamp(eye.z, pos.getZ(), pos.getZ() + 1);
        return eye.distanceTo(new Vec3d(x, y, z));
    }

    private static int coord(Axis axis, BlockPos pos) {
        return axis == Axis.X ? pos.getX() : pos.getZ();
    }

    // ==================== 挖掘 ====================

    private void mineBlock(ClientPlayerEntity p, ClientWorld w, BlockPos pos) {
        BlockState state = w.getBlockState(pos);
        if (state.isAir()) {
            afterProgress();
            return;
        }
        if (state.getBlock() instanceof net.minecraft.block.VaultBlock) {
            return;
        }
        if (!state.getFluidState().isEmpty()
            && state.getCollisionShape(w, pos).isEmpty()) {
            return;
        }

        if (!pos.equals(breaking)) {
            if (mc.interactionManager != null) {
                mc.interactionManager.cancelBlockBreaking();
            }
            breaking = pos;
            breakingSide = facingSide(p.getEyePos(), pos);
            breakTicks = 0;
            breakLimit = MAX_BREAK_TICKS;
            swingTicks = 0;
            lookTicks = 0;
            toolSlot = -1;
            attackTries = 0;
        }

        if (toolSlot < 0 || toolSlot >= 36) {
            int tool = bestTool(p, state);
            if (tool == ONLY_WORN_TOOLS) {
                pause("镐快坏了（耐久低于 " + options.pickPercent() + "%），请换镐后点「继续」");
                return;
            }
            if (tool >= 0) {
                if (!select(p, tool)) {
                    pause("快捷栏没有空位，换不了镐，请手动整理背包后点「继续」");
                    return;
                }
                toolSlot = p.getInventory().getSelectedSlot();
            } else {
                toolSlot = p.getInventory().getSelectedSlot();
            }
        }

        handleLook(p, pos);
        if (breakTicks == 0) {
            breakLimit = breakLimit(p, w, state, pos);
            if (!mc.interactionManager.attackBlock(pos, breakingSide)) {
                attackTries++;
                if (attackTries <= 2) {
                    // 首包偶尔会被服务端按旧视角拒绝；先重看目标再重试，别第一次就暂停。
                    mc.interactionManager.cancelBlockBreaking();
                    look(p, Vec3d.ofCenter(pos));
                    status = "重试开挖 " + pos.toShortString() + "（" + attackTries + "/3）";
                    return;
                }
                pause("服务端连续拒绝开挖 " + pos.toShortString() + "，请手动处理");
                return;
            }
        } else {
            mc.interactionManager.updateBlockBreakingProgress(pos, breakingSide);
            if (swingTicks % SWING_INTERVAL == 0) {
                p.swingHand(Hand.MAIN_HAND);
            }
        }

        breakTicks++;
        swingTicks++;

        if (w.getBlockState(pos).isAir()) {
            breaking = null;
            breakTicks = 0;
            breakLimit = MIN_BREAK_TICKS;
            toolSlot = -1;
            attackTries = 0;
            idleTicks = 0;
            afterProgress();
            return;
        }

        if (breakTicks > breakLimit) {
            pause("挖不动 " + pos.toShortString() + "（超时 " + breakLimit + " tick），"
                + "请手动挖掉或换个站位后点「继续」");
            return;
        }
    }

    private void handleLook(ClientPlayerEntity p, BlockPos pos) {
        if (lookTicks % 10 != 0) {
            lookTicks++;
            return;
        }
        lookTicks++;
        look(p, Vec3d.ofCenter(pos));
    }

    private int breakLimit(ClientPlayerEntity p, ClientWorld w, BlockState state, BlockPos pos) {
        float hardness = state.getHardness(w, pos);
        if (hardness < 0) {
            return MIN_BREAK_TICKS;
        }
        ItemStack stack = p.getMainHandStack();
        float speed = Math.max(1.0f, stack.getMiningSpeedMultiplier(state));
        boolean canHarvest = !state.isToolRequired() || stack.isSuitableFor(state);
        double factor = canHarvest ? 1.5 : 5.0;
        double ticks = hardness * factor * 20.0 / speed;
        return (int) MathHelper.clamp(Math.ceil(ticks * 2.5) + 20, MIN_BREAK_TICKS, MAX_BREAK_TICKS);
    }

    // ==================== 工具 ====================

    private static final int NOT_FOUND = -1;
    private static final int ONLY_WORN_TOOLS = -2;

    private int bestTool(ClientPlayerEntity p, BlockState state) {
        int best = NOT_FOUND;
        float bestSpeed = 1f;
        boolean rejected = false;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = p.getInventory().getStack(i);
            if (stack.isEmpty()) {
                continue;
            }
            float speed = stack.getMiningSpeedMultiplier(state);
            if (speed <= 1f) {
                continue;
            }
            if (isWorn(stack)) {
                rejected = true;
                continue;
            }
            if (speed > bestSpeed || (speed == bestSpeed && i < 9 && best >= 9)) {
                bestSpeed = speed;
                best = i;
            }
        }
        if (best == NOT_FOUND && rejected) {
            return ONLY_WORN_TOOLS;
        }
        return best;
    }

    private boolean isWorn(ItemStack stack) {
        if (!stack.isDamageable()) {
            return false;
        }
        int max = stack.getMaxDamage();
        if (max <= 0) {
            return false;
        }
        int left = max - stack.getDamage();
        return left * 100L < (long) max * options.pickPercent();
    }

    private boolean select(ClientPlayerEntity p, int index) {
        if (index < 0) {
            return true;
        }
        if (index >= 9) {
            if (p.currentScreenHandler != p.playerScreenHandler) {
                return false;
            }
            int hotbar = freeHotbarSlot(p);
            if (hotbar < 0) {
                return false;
            }
            mc.interactionManager.clickSlot(p.playerScreenHandler.syncId, index, hotbar,
                net.minecraft.screen.slot.SlotActionType.SWAP, p);
            index = hotbar;
        }
        p.getInventory().setSelectedSlot(index);
        if (p.networkHandler != null) {
            p.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket(index));
        }
        return true;
    }

    private int freeHotbarSlot(ClientPlayerEntity p) {
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getStack(i).isEmpty()) {
                return i;
            }
        }
        for (int i = 8; i >= 0; i--) {
            ItemStack stack = p.getInventory().getStack(i);
            if (stack.isIn(ItemTags.PICKAXES) || stack.contains(DataComponentTypes.FOOD)
                || Registries.ITEM.getId(stack.getItem()).toString().equals(options.floorBlockId())
                || stack.isOf(Items.ENDER_CHEST) || stack.isOf(Items.TOTEM_OF_UNDYING)) {
                continue;
            }
            return i;
        }
        return -1;
    }

    // ==================== 视角 ====================

    private void setYaw(ClientPlayerEntity p) {
        float yaw = switch (face.axis()) {
            case X -> face.dir() > 0 ? -90f : 90f;
            case Z -> face.dir() > 0 ? 0f : 180f;
        };
        p.setYaw(yaw);
    }

    private void look(ClientPlayerEntity p, Vec3d target) {
        Vec3d eye = p.getEyePos();
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        yaw = MathHelper.wrapDegrees(yaw);
        pitch = MathHelper.clamp(pitch, -90f, 90f);
        p.setYaw(yaw);
        p.setPitch(pitch);
        if (p.networkHandler != null) {
            p.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
                yaw, pitch, p.isOnGround(), p.horizontalCollision));
        }
    }

    private static Direction facingSide(Vec3d eye, BlockPos pos) {
        Vec3d center = Vec3d.ofCenter(pos);
        double dx = eye.x - center.x;
        double dy = eye.y - center.y;
        double dz = eye.z - center.z;
        double ax = Math.abs(dx);
        double ay = Math.abs(dy);
        double az = Math.abs(dz);
        if (ay >= ax && ay >= az) {
            return dy > 0 ? Direction.UP : Direction.DOWN;
        }
        if (ax >= az) {
            return dx > 0 ? Direction.EAST : Direction.WEST;
        }
        return dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }
}
