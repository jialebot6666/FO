package com.fo.addon.vault;

import com.fo.addon.vault.CorridorGeometry.Axis;
import com.fo.addon.vault.CorridorGeometry.Face;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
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
 * 盾构机（v6 重写）：一面一面往前挖，挖完一面墙、铺好这一面地板，才挖下一面。
 *
 * <p>一面 = 3 宽 × 2 高 = 6 格；地板 = 下方 3 格，整层换成设定方块（默认海晶灯）。
 * 宝库格永远跳过，不挖、不放。液体先填后挖，回流两次就暂停等人。
 *
 * <p>所有可及距离硬夹 4.5 格；同一个方块 60 tick 挖不掉就判失败。
 */
public final class CorridorDigger {

    /** 原版交互距离上限。 */
    public static final double MAX_REACH = 4.5;
    /** 同一个方块连续这么多 tick 没挖掉，判挖不动。 */
    private static final int BREAK_TIMEOUT_TICKS = 60;
    /** 前进一格最多等这么多 tick。 */
    private static final int ADVANCE_TIMEOUT_TICKS = 80;
    /** 同一个位置填液体最多尝试这么多次。 */
    private static final int LIQUID_RETRIES = 2;
    /** 单步模式每次动作后的停顿。 */
    private static final int STEP_DELAY_TICKS = 8;

    public record Options(double reach, int pickPercent, int stuckTicks, boolean autoWalk, boolean stepMode,
                          String floorBlockId, int minFloorBlocks, Set<Long> vaults) {
    }

    public enum Result {
        IDLE, RUNNING, FACE_DONE, FAILED, PAUSED, NEED_BACK
    }

    private enum Phase {
        DIG, FLOOR, ADVANCE
    }

    private static final Direction[] PLACE_ORDER = {
        Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP
    };

    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final Map<Long, Integer> liquidTries = new HashMap<>();

    private boolean active;
    private Face face;
    private Options options;
    private Phase phase = Phase.DIG;
    private BlockPos breaking;
    private int breakTicks;
    private int idleTicks;
    private int advanceTicks;
    private int delayTicks;
    private boolean paused;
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
        this.face = face;
        this.options = options;
        this.active = true;
        this.paused = false;
        this.pauseReason = "";
        this.failReason = "";
        this.phase = Phase.DIG;
        this.breaking = null;
        this.breakTicks = 0;
        this.idleTicks = 0;
        this.advanceTicks = 0;
        this.delayTicks = 0;
        this.liquidTries.clear();
        this.status = "开挖";
    }

    public void stop() {
        active = false;
        face = null;
        releaseKeys();
        if (mc.interactionManager != null) {
            mc.interactionManager.cancelBlockBreaking();
        }
        breaking = null;
        breakTicks = 0;
        status = "待机";
    }

    private void fail(String reason) {
        failReason = reason;
        active = false;
        releaseKeys();
        if (mc.interactionManager != null) {
            mc.interactionManager.cancelBlockBreaking();
        }
        breaking = null;
        status = "停止：" + reason;
    }

    private void pause(String reason) {
        pauseReason = reason;
        paused = true;
        active = false;
        releaseKeys();
        if (mc.interactionManager != null) {
            mc.interactionManager.cancelBlockBreaking();
        }
        breaking = null;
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
            releaseKeys();
            status = "暂停：界面打开 / 正在吃东西";
            return Result.PAUSED;
        }
        if (delayTicks > 0) {
            delayTicks--;
            holdMovement();
            status = "单步等待";
            return Result.RUNNING;
        }

        switch (phase) {
            case DIG -> {
                return tickDig(p, w);
            }
            case FLOOR -> {
                return tickFloor(p, w);
            }
            case ADVANCE -> {
                return tickAdvance(p);
            }
            default -> {
                return Result.RUNNING;
            }
        }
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
                continue;
            }
            String blockId = Registries.BLOCK.getId(state.getBlock()).toString();
            if (VaultGuardLogic.isForbiddenBlock(blockId)) {
                fail("保护区方块 " + blockId + " " + pos.toShortString());
                return Result.FAILED;
            }
            if (!state.getFluidState().isEmpty()) {
                return handleFluid(p, w, pos);
            }
            if (!breakable(state, pos)) {
                fail("挖不动 " + blockId + " " + pos.toShortString());
                return Result.FAILED;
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
                continue;
            }
            String blockId = Registries.BLOCK.getId(state.getBlock()).toString();
            if (VaultGuardLogic.isForbiddenBlock(blockId)) {
                fail("台阶头顶保护区 " + blockId + " " + pos.toShortString());
                return Result.FAILED;
            }
            if (!state.getFluidState().isEmpty()) {
                return handleFluid(p, w, pos);
            }
            if (!breakable(state, pos)) {
                fail("台阶头顶挖不动 " + blockId + " " + pos.toShortString());
                return Result.FAILED;
            }
            if (reachable(p, pos, breakRange())) {
                targets.add(pos);
            } else if (unreachable == null) {
                unreachable = pos;
            }
        }

        if (targets.isEmpty() && unreachable != null) {
            fail("够不到 " + unreachable.toShortString() + "，站位不对或超出 4.5 格");
            return Result.FAILED;
        }

        if (targets.isEmpty()) {
            phase = Phase.FLOOR;
            breaking = null;
            breakTicks = 0;
            status = "铺地板";
            return Result.RUNNING;
        }

        targets.sort(Comparator.<BlockPos>comparingInt(pos -> -pos.getY())
            .thenComparingDouble(pos -> p.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos))));
        BlockPos target = breaking != null && targets.contains(breaking) ? breaking : targets.get(0);
        mine(p, w, target);
        if (!active) {
            return Result.FAILED;
        }

        if (w.getBlockState(target).isAir()) {
            breaking = null;
            breakTicks = 0;
            idleTicks = 0;
            afterProgress();
        } else if (target.equals(breaking)) {
            breakTicks++;
            idleTicks++;
        } else {
            breaking = target;
            breakTicks = 0;
            idleTicks++;
        }

        if (breakTicks > BREAK_TIMEOUT_TICKS) {
            fail("挖不动 " + target.toShortString() + "（保护区 / 超出距离 / 服务端拦截）");
            return Result.FAILED;
        }
        if (idleTicks > options.stuckTicks()) {
            fail("卡住 " + options.stuckTicks() + " tick，没有一块挖掉");
            return Result.FAILED;
        }
        status = "挖面（剩 " + targets.size() + " 块）";
        return Result.RUNNING;
    }

    private Result handleFluid(ClientPlayerEntity p, ClientWorld w, BlockPos pos) {
        long key = pos.asLong();
        int tries = liquidTries.getOrDefault(key, 0);
        if (tries >= LIQUID_RETRIES) {
            pause("液体回流 " + pos.toShortString() + "，请手动封堵后点「继续」");
            return Result.PAUSED;
        }
        if (tries == 0) {
            BlockPos source = findSource(w, pos);
            if (source != null && place(p, w, source)) {
                liquidTries.put(key, 1);
                idleTicks = 0;
                status = "封源 " + source.toShortString();
                afterProgress();
                return Result.RUNNING;
            }
        }
        liquidTries.put(key, tries + 1);
        if (place(p, w, pos)) {
            idleTicks = 0;
            status = "填液体 " + pos.toShortString();
            afterProgress();
            return Result.RUNNING;
        }
        fail("液体填不进去 " + pos.toShortString() + "（够不到或没有支撑面）");
        return Result.FAILED;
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
        int mineable = 0;
        int placeable = 0;
        BlockPos mineTarget = null;
        BlockPos placeTarget = null;

        for (int[] b : CorridorGeometry.floorBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (!allowed(pos)) {
                continue;
            }
            BlockState state = w.getBlockState(pos);
            if (isFloorBlock(state)) {
                continue;
            }
            if (!state.getFluidState().isEmpty()) {
                if (placeTarget == null) {
                    placeTarget = pos;
                }
                placeable++;
                continue;
            }
            if (state.isAir() || state.isReplaceable()) {
                if (placeTarget == null) {
                    placeTarget = pos;
                }
                placeable++;
            } else if (breakable(state, pos)) {
                if (mineTarget == null) {
                    mineTarget = pos;
                }
                mineable++;
            }
        }

        if (mineable == 0 && placeable == 0) {
            phase = Phase.ADVANCE;
            advanceTicks = 0;
            status = "前进";
            return Result.RUNNING;
        }

        if (mineTarget != null) {
            mine(p, w, mineTarget);
            if (!active) {
                return Result.FAILED;
            }
            if (w.getBlockState(mineTarget).isAir()) {
                afterProgress();
            } else {
                idleTicks++;
                if (idleTicks > options.stuckTicks()) {
                    fail("地板挖不动 " + mineTarget.toShortString());
                    return Result.FAILED;
                }
            }
            status = "挖地板 " + mineTarget.toShortString();
            return Result.RUNNING;
        }

        if (placeTarget != null) {
            if (!place(p, w, placeTarget)) {
                fail("地板放不下 " + placeTarget.toShortString() + "（没有" + options.floorBlockId() + "或够不到）");
                return Result.FAILED;
            }
            if (!isFloorBlock(w.getBlockState(placeTarget))) {
                idleTicks++;
                if (idleTicks > options.stuckTicks()) {
                    fail("地板放不上 " + placeTarget.toShortString());
                    return Result.FAILED;
                }
            } else {
                afterProgress();
            }
            status = "铺地板 " + placeTarget.toShortString();
            return Result.RUNNING;
        }

        return Result.RUNNING;
    }

    // ==================== 前进 ====================

    private Result tickAdvance(ClientPlayerEntity p) {
        BlockPos pos = p.getBlockPos();
        int along = coord(face.axis(), pos);
        boolean at = along == face.plane() && pos.getY() == face.footY();
        if (at) {
            releaseKeys();
            if (verifyFace(p)) {
                active = false;
                face = null;
                status = "这一面完成";
                return Result.FACE_DONE;
            }
            // 人已经站在面里了，验不过就退回上一格重挖，避免在脚下挖地板
            active = false;
            releaseKeys();
            status = "退回重挖";
            return Result.NEED_BACK;
        }

        advanceTicks++;
        setYaw(p);
        boolean needUp = face.footY() > pos.getY();
        mc.options.forwardKey.setPressed(options.autoWalk());
        mc.options.jumpKey.setPressed(needUp && p.isOnGround() && p.horizontalCollision);

        if (advanceTicks > ADVANCE_TIMEOUT_TICKS) {
            releaseKeys();
            fail("走不到 " + face.plane() + "（被挡 / 掉坑 / 服务端拉回）");
            return Result.FAILED;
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
                continue;
            }
            if (!w.getBlockState(pos).isAir()) {
                return false;
            }
        }
        for (int[] b : CorridorGeometry.stepHeadroomBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (!allowed(pos)) {
                continue;
            }
            if (!w.getBlockState(pos).isAir()) {
                return false;
            }
        }
        for (int[] b : CorridorGeometry.floorBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (!allowed(pos)) {
                continue;
            }
            BlockState state = w.getBlockState(pos);
            if (!isFloorBlock(state) && breakable(state, pos)) {
                return false;
            }
        }
        return true;
    }

    private boolean needsFloor() {
        ClientWorld w = mc.world;
        if (w == null) {
            return false;
        }
        for (int[] b : CorridorGeometry.floorBlocks(face)) {
            BlockPos pos = new BlockPos(b[0], b[1], b[2]);
            if (!allowed(pos)) {
                continue;
            }
            BlockState state = w.getBlockState(pos);
            if (!isFloorBlock(state)
                && (breakable(state, pos) || state.isAir() || state.isReplaceable()
                    || !state.getFluidState().isEmpty())) {
                return true;
            }
        }
        return false;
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

    private void releaseKeys() {
        holdMovement();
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

    private boolean breakable(BlockState state, BlockPos pos) {
        return !state.isAir() && state.getHardness(mc.world, pos) >= 0;
    }

    private boolean isFloorBlock(BlockState state) {
        return Registries.BLOCK.getId(state.getBlock()).toString().equals(options.floorBlockId());
    }

    private double breakRange() {
        return Math.min(options.reach(), MAX_REACH);
    }

    private double placeRange() {
        return Math.min(options.reach(), MAX_REACH);
    }

    private boolean reachable(ClientPlayerEntity p, BlockPos pos, double range) {
        return p.getEyePos().distanceTo(Vec3d.ofCenter(pos)) <= range;
    }

    private static int coord(Axis axis, BlockPos pos) {
        return axis == Axis.X ? pos.getX() : pos.getZ();
    }

    // ==================== 挖掘 / 放置 ====================

    private void mine(ClientPlayerEntity p, ClientWorld w, BlockPos pos) {
        BlockState state = w.getBlockState(pos);
        int tool = bestTool(p, state);
        if (tool == ONLY_WORN_TOOLS) {
            fail("镐快坏了（耐久低于 " + options.pickPercent() + "%）");
            return;
        }
        if (tool >= 0) {
            select(p, tool);
        } else if (isWorn(p.getMainHandStack())) {
            selectFirstNotDamageable(p);
        }

        setYaw(p);
        look(p, Vec3d.ofCenter(pos));
        Direction side = facingSide(p.getEyePos(), pos);
        if (mc.interactionManager.updateBlockBreakingProgress(pos, side)) {
            p.swingHand(Hand.MAIN_HAND);
        }
    }

    private boolean place(ClientPlayerEntity p, ClientWorld w, BlockPos pos) {
        if (!selectFloorBlock(p)) {
            return false;
        }
        Direction dir = findSupport(w, pos);
        if (dir == null) {
            return false;
        }
        BlockPos support = pos.offset(dir);
        Direction faceSide = dir.getOpposite();
        Vec3d hit = Vec3d.ofCenter(support)
            .add(faceSide.getOffsetX() * 0.5, faceSide.getOffsetY() * 0.5, faceSide.getOffsetZ() * 0.5);
        if (p.getEyePos().distanceTo(Vec3d.ofCenter(pos)) > placeRange()) {
            return false;
        }

        look(p, hit);
        ActionResult result = mc.interactionManager.interactBlock(p, Hand.MAIN_HAND,
            new BlockHitResult(hit, faceSide, support, false));
        if (result.isAccepted()) {
            p.swingHand(Hand.MAIN_HAND);
            return true;
        }
        return false;
    }

    private boolean selectFloorBlock(ClientPlayerEntity p) {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = p.getInventory().getStack(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (!Registries.ITEM.getId(stack.getItem()).toString().equals(options.floorBlockId())) {
                continue;
            }
            if (i >= 9) {
                if (p.currentScreenHandler != p.playerScreenHandler) {
                    return false;
                }
                int hotbar = freeHotbarSlot(p);
                if (hotbar < 0) {
                    return false;
                }
                mc.interactionManager.clickSlot(p.playerScreenHandler.syncId, i, hotbar,
                    net.minecraft.screen.slot.SlotActionType.SWAP, p);
                i = hotbar;
            }
            p.getInventory().setSelectedSlot(i);
            return true;
        }
        return false;
    }

    private Direction findSupport(ClientWorld w, BlockPos pos) {
        for (Direction d : PLACE_ORDER) {
            BlockState s = w.getBlockState(pos.offset(d));
            if (s.isReplaceable() || s.getBlock() instanceof BlockWithEntity) {
                continue;
            }
            return d;
        }
        return null;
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

    private void select(ClientPlayerEntity p, int index) {
        if (index < 0) {
            return;
        }
        if (index >= 9) {
            if (p.currentScreenHandler != p.playerScreenHandler) {
                return;
            }
            int hotbar = freeHotbarSlot(p);
            if (hotbar < 0) {
                return;
            }
            mc.interactionManager.clickSlot(p.playerScreenHandler.syncId, index, hotbar,
                net.minecraft.screen.slot.SlotActionType.SWAP, p);
            index = hotbar;
        }
        p.getInventory().setSelectedSlot(index);
    }

    private void selectFirstNotDamageable(ClientPlayerEntity p) {
        for (int i = 0; i < 9; i++) {
            if (!p.getInventory().getStack(i).isDamageable()) {
                p.getInventory().setSelectedSlot(i);
                return;
            }
        }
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
                || stack.isOf(Items.ENDER_CHEST) || stack.isOf(Items.TOTEM_OF_UNDYING)
                || stack.getItem() instanceof BlockItem) {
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
        p.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
            yaw, pitch, p.isOnGround(), p.horizontalCollision));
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
