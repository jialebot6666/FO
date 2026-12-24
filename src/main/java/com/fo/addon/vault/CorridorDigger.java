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
public class CorridorDigger extends CorridorDiggerBase {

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

void fail(String reason) {
    failReason = reason;
    active = false;
    paused = false;
    pausedByScreen = false;
    releaseAll();
    status = "停止：" + reason;
}

void pause(String reason) {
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

Result tickDig(ClientPlayerEntity p, ClientWorld w) {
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

Result handleFluid(ClientPlayerEntity p, ClientWorld w, BlockPos pos) {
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
BlockPos findSource(ClientWorld w, BlockPos pos) {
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

Result tickFloor(ClientPlayerEntity p, ClientWorld w) {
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

Result tickShell(ClientPlayerEntity p, ClientWorld w) {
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

boolean isTargetBlock(BlockState state, String blockId) {
    return state != null && blockId != null
        && Registries.BLOCK.getId(state.getBlock()).toString().equals(blockId.trim());
}

/** 选快捷栏里的指定方块（背包里有就换到空快捷栏），不找支撑、不碰视角以外的客户端预测。 */
boolean selectBlockItem(ClientPlayerEntity p, String blockId) {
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
boolean placeBlockAt(ClientPlayerEntity p, BlockPos target, String blockId, String label) {
    if (target == null || !selectBlockItem(p, blockId)) return false;
    look(p, Vec3d.ofCenter(target));
    BlockClicker.airPlace(target, Hand.MAIN_HAND);
    return true;
}

// ==================== 前进 ====================

Result tickAdvance(ClientPlayerEntity p) {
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

boolean verifyFace(ClientPlayerEntity p) {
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

void afterProgress() {
    delayTicks = options.stepMode() ? STEP_DELAY_TICKS : 0;
}

void holdMovement() {
    if (mc.options == null) {
        return;
    }
    mc.options.forwardKey.setPressed(false);
    mc.options.jumpKey.setPressed(false);
}

void releaseAll() {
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
}
