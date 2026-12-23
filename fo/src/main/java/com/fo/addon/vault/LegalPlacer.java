package com.fo.addon.vault;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.PlayerInputC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.util.PlayerInput;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 合法放置器（8.0p2）。
 *
 * <p>按男中音 sel 替换模式的思路：不硬塞方块，先蹲下，再从六个方向找一块<b>看得见、够得着</b>
 * 的支撑面，把命中点放在面中心或面边缘；服务端看到的射线必须真的先打到这块支撑方块。
 * 放完不立刻算成功，由调用方下一 tick 回读目标格。
 *
 * <p>刻意不做“凭空点空气”：找不到支撑、射线被挡、命中点在玩家碰撞箱里，都直接返回失败原因，
 * 由盾构机转手动暂停，避免一段放不上就自动换下一个宝库。
 */
public final class LegalPlacer {

    public enum Result {
        PLACED,
        NO_ITEM,
        NO_HOTBAR,
        NO_SUPPORT,
        NO_VIEW,
        OUT_OF_RANGE,
        /** 没有直接支撑面，但先放好了一块邻近支撑方块；下一 tick 重试目标格。 */
        SUPPORT_PLACED,
        REJECTED
    }

    private static final double MAX_REACH = 4.5;
    private static final double[] CENTER_FIRST = {0.5, 0.25, 0.75, 0.1, 0.9};

    private final MinecraftClient mc = MinecraftClient.getInstance();
    private String error = "";
    private boolean sneaking;

    public String error() {
        return error;
    }

    /** 真正下蹲：客户端按键 + 服务端 shift 状态都按下去。 */
    public void sneak() {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.options == null) {
            return;
        }
        if (!sneaking) {
            sneaking = true;
            mc.options.sneakKey.setPressed(true);
            p.setSneaking(true);
            if (p.networkHandler != null) {
                p.networkHandler.sendPacket(new PlayerInputC2SPacket(
                    new PlayerInput(false, false, false, false, false, true, false)));
            }
        }
    }

    public void releaseSneak() {
        ClientPlayerEntity p = mc.player;
        if (mc.options != null) {
            mc.options.sneakKey.setPressed(false);
        }
        if (p != null && sneaking) {
            p.setSneaking(false);
            if (p.networkHandler != null) {
                p.networkHandler.sendPacket(new PlayerInputC2SPacket(
                    new PlayerInput(false, false, false, false, false, false, false)));
            }
        }
        sneaking = false;
    }

    /**
     * 尝试把 {@code target} 换成 {@code blockId}。一次调用最多发一次交互；成败由调用方回读。
     */
    public Result place(BlockPos target, String blockId, double reachSetting) {
        error = "";
        ClientPlayerEntity p = mc.player;
        ClientWorld w = mc.world;
        if (p == null || w == null || mc.interactionManager == null) {
            error = "世界或玩家不可用";
            return Result.REJECTED;
        }
        if (mc.currentScreen != null) {
            error = "界面打开";
            return Result.REJECTED;
        }

        BlockState targetState = w.getBlockState(target);
        if (!targetState.isAir() && !targetState.isReplaceable()
            && targetState.getFluidState().isEmpty()) {
            error = "目标格不是空气/液体";
            return Result.REJECTED;
        }

        Result selected = selectFloorBlock(p, blockId);
        if (selected != Result.PLACED) {
            return selected;
        }

        double reach = Math.min(Math.min(reachSetting, MAX_REACH), Math.max(0.0, p.getBlockInteractionRange()));
        if (reach <= 0) {
            reach = MAX_REACH;
        }

        sneak();

        List<Support> supports = supports(p, w, target);
        if (supports.isEmpty()) {
            error = "六个方向都没有可用的支撑面";
            return Result.NO_SUPPORT;
        }

        boolean sawOutOfRange = false;
        for (Support support : supports) {
            HitPoint hit = findVisibleHit(p, w, target, support, reach);
            if (hit == null) {
                sawOutOfRange |= support.outOfRange;
                continue;
            }
            look(p, hit.point);
            p.swingHand(Hand.MAIN_HAND);
            BlockHitResult result = new BlockHitResult(hit.point, support.side, support.pos, false);
            ActionResult action = mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, result);
            if (action.isAccepted()) {
                return Result.PLACED;
            }
            error = "服务端拒绝交互 " + support.pos.toShortString();
        }

        error = sawOutOfRange ? "地板边缘超出 4.5 格" : "支撑面被挡住，点不到";
        return sawOutOfRange ? Result.OUT_OF_RANGE : Result.NO_VIEW;
    }

    /** 目标格当前是否有看得见、够得着的直接支撑面（不选物品、不发交互）。 */
    public boolean hasVisibleSupport(BlockPos target, double reachSetting) {
        ClientPlayerEntity p = mc.player;
        ClientWorld w = mc.world;
        if (p == null || w == null) return false;
        double reach = Math.min(Math.min(reachSetting, MAX_REACH), Math.max(0.0, p.getBlockInteractionRange()));
        if (reach <= 0) reach = MAX_REACH;
        for (Support support : supports(p, w, target)) {
            if (findVisibleHit(p, w, target, support, reach) != null) return true;
        }
        return false;
    }

    /**
     * 隔墙/被挡住时的兜底：不跑客户端射线，直接拿一个真实存在的支撑面发包。
     * 服务端如果认这条射线就会放下；不认仍然返回失败，由盾构机暂停。
     * 只在目标已经有支撑方块时使用，不会凭空点空气。
     */
    public Result placeBlind(BlockPos target, String blockId, double reachSetting) {
        error = "";
        ClientPlayerEntity p = mc.player;
        ClientWorld w = mc.world;
        if (p == null || w == null || mc.interactionManager == null) {
            error = "世界或玩家不可用";
            return Result.REJECTED;
        }
        BlockState targetState = w.getBlockState(target);
        if (!targetState.isAir() && !targetState.isReplaceable()
            && targetState.getFluidState().isEmpty()) {
            error = "目标格不是空气/液体";
            return Result.REJECTED;
        }
        Result selected = selectFloorBlock(p, blockId);
        if (selected != Result.PLACED) return selected;
        double reach = Math.min(Math.min(reachSetting, MAX_REACH), Math.max(0.0, p.getBlockInteractionRange()));
        if (reach <= 0) reach = MAX_REACH;

        sneak();
        Box playerBox = p.getBoundingBox().expand(0.05);
        Vec3d targetCenter = Vec3d.ofCenter(target);
        Support bestSupport = null;
        Vec3d bestPoint = null;
        double bestDistance = Double.MAX_VALUE;
        for (Support support : supports(p, w, target)) {
            for (double u : CENTER_FIRST) {
                for (double v : CENTER_FIRST) {
                    Vec3d point = facePoint(support.box, support.side, u, v);
                    if (point == null) continue;
                    point = point.add(support.side.getOffsetX() * 0.001,
                        support.side.getOffsetY() * 0.001, support.side.getOffsetZ() * 0.001);
                    if (playerBox.contains(point)) continue;
                    double eyeDistance = p.getEyePos().distanceTo(point);
                    if (eyeDistance > reach + 1.0E-6) continue;
                    double d = point.squaredDistanceTo(targetCenter);
                    if (d < bestDistance) {
                        bestDistance = d;
                        bestSupport = support;
                        bestPoint = point;
                    }
                }
            }
        }
        if (bestSupport == null || bestPoint == null) {
            error = "六个方向都没有可用的支撑面";
            return Result.NO_SUPPORT;
        }
        look(p, bestPoint);
        p.swingHand(Hand.MAIN_HAND);
        BlockHitResult result = new BlockHitResult(bestPoint, bestSupport.side, bestSupport.pos, false);
        ActionResult action = mc.interactionManager.interactBlock(p, Hand.MAIN_HAND, result);
        if (action.isAccepted()) return Result.PLACED;
        error = "服务端拒绝隔墙放置 " + bestSupport.pos.toShortString();
        return Result.REJECTED;
    }

    /**
     * 先按正常支撑面放目标格；六邻都没有支撑时，从目标旁边挑一个能放的空格先搭一块
    /**
     * 先按正常支撑面放目标格；六邻都没有支撑时，从目标旁边挑一个能放的空格先搭一块
     * 临时支撑（优先下方，其次朝玩家/侧面），下一 tick 再放目标格。
     * 只递归两层，避免在开放空间里无限搭桥。
     */
    public Result placeWithSupport(BlockPos target, String blockId, double reachSetting) {
        return placeWithSupport(target, blockId, reachSetting, 2, new HashSet<>());
    }

    private Result placeWithSupport(BlockPos target, String blockId, double reachSetting,
                                    int depth, Set<Long> visited) {
        Result result = place(target, blockId, reachSetting);
        if (result == Result.NO_VIEW) {
            Result blind = placeBlind(target, blockId, reachSetting);
            if (blind == Result.PLACED) return Result.PLACED;
        }
        if (result != Result.NO_SUPPORT && result != Result.NO_VIEW && result != Result.OUT_OF_RANGE) {
            return result;
        }
        if (depth <= 0 || mc.player == null || mc.world == null) {
            return result;
        }
        visited.add(target.asLong());
        for (Direction dir : supportCandidateDirections(target, mc.player)) {
            BlockPos support = target.offset(dir);
            if (visited.contains(support.asLong()) || !canSupportCell(support)) continue;
            Result sub = placeWithSupport(support, blockId, reachSetting, depth - 1, visited);
            if (sub == Result.PLACED) {
                return Result.SUPPORT_PLACED;
            }
            if (sub == Result.SUPPORT_PLACED) {
                return Result.SUPPORT_PLACED;
            }
            if (sub == Result.NO_ITEM || sub == Result.NO_HOTBAR || sub == Result.REJECTED) {
                return sub;
            }
        }
        return result;
    }

    /** 能用来搭临时支撑的格子：空气/可替换/液体，且不压到玩家。 */
    private boolean canSupportCell(BlockPos pos) {
        ClientPlayerEntity p = mc.player;
        ClientWorld w = mc.world;
        if (p == null || w == null) return false;
        BlockState state = w.getBlockState(pos);
        if (!state.isAir() && !state.isReplaceable() && state.getFluidState().isEmpty()) {
            return false;
        }
        Box playerBox = p.getBoundingBox().expand(0.05);
        return !playerBox.intersects(new Box(pos));
    }

    private List<Direction> supportCandidateDirections(BlockPos target, ClientPlayerEntity p) {
        List<Direction> dirs = new ArrayList<>(6);
        dirs.add(Direction.DOWN);
        Direction toward = horizontalToward(p, target);
        if (toward != null) dirs.add(toward);
        dirs.add(Direction.UP);
        for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            if (!dirs.contains(d)) dirs.add(d);
        }
        return dirs;
    }

    // ==================== 支撑面 ====================

    private record Support(BlockPos pos, Direction side, Box box, boolean outOfRange) {
    }

    private List<Support> supports(ClientPlayerEntity p, ClientWorld w, BlockPos target) {
        List<Direction> order = new ArrayList<>(6);
        order.add(Direction.DOWN);
        Direction toward = horizontalToward(p, target);
        if (toward != null) {
            order.add(toward);
        }
        order.add(Direction.UP);
        for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            if (!order.contains(d)) {
                order.add(d);
            }
        }

        List<Support> out = new ArrayList<>();
        Vec3d eye = p.getEyePos();
        for (Direction supportDir : order) {
            BlockPos supportPos = target.offset(supportDir);
            BlockState state = w.getBlockState(supportPos);
            // 水浸的实心方块（水下的石头、台阶等）仍然能点；只有空气/可替换/无碰撞的液体才不能当支撑。
            if (state.isAir() || state.isReplaceable()) {
                continue;
            }
            if (state.getBlock() instanceof net.minecraft.block.VaultBlock) {
                continue;
            }
            String id = Registries.BLOCK.getId(state.getBlock()).toString();
            if (VaultGuardLogic.isForbiddenBlock(id)) {
                continue;
            }
            if (state.getCollisionShape(w, supportPos).isEmpty()) {
                continue;
            }
            Box box = outlineBox(w, supportPos, state);
            Direction side = supportDir.getOpposite();
            double distance = distanceToBox(eye, box);
            out.add(new Support(supportPos, side, box, distance > MAX_REACH));
        }
        // 近的支撑优先，但保留 DOWN 的第一优先级（地板通常往下放）
        out.sort((a, b) -> {
            if (a.side == Direction.UP && b.side != Direction.UP) return -1;
            if (b.side == Direction.UP && a.side != Direction.UP) return 1;
            return Double.compare(distanceToBox(eye, a.box), distanceToBox(eye, b.box));
        });
        return out;
    }

    private record HitPoint(Vec3d point) {
    }

    private HitPoint findVisibleHit(ClientPlayerEntity p, ClientWorld w, BlockPos target,
                                    Support support, double reach) {
        Vec3d eye = p.getEyePos();
        Box box = support.box;
        Direction side = support.side;
        Box playerBox = p.getBoundingBox().expand(0.05);
        Vec3d targetCenter = Vec3d.ofCenter(target);

        List<Vec3d> points = new ArrayList<>();
        for (double u : CENTER_FIRST) {
            for (double v : CENTER_FIRST) {
                Vec3d point = facePoint(box, side, u, v);
                if (point == null) {
                    continue;
                }
                // 命中点朝目标格外侧挪 0.001，避免正好落在方块边界上被服务端判无效
                point = point.add(side.getOffsetX() * 0.001, side.getOffsetY() * 0.001, side.getOffsetZ() * 0.001);
                if (playerBox.contains(point)) {
                    continue;
                }
                if (eye.distanceTo(point) > reach + 1.0E-6) {
                    continue;
                }
                points.add(point);
            }
        }
        points.sort((a, b) -> Double.compare(a.squaredDistanceTo(targetCenter), b.squaredDistanceTo(targetCenter)));

        for (Vec3d point : points) {
            if (!visible(w, p, eye, point, support, side)) {
                continue;
            }
            return new HitPoint(point);
        }
        return null;
    }

    /** 从眼睛到命中点做原版射线；第一块必须是支撑方块，且命中面必须是选中的那一面。 */
    private boolean visible(ClientWorld w, ClientPlayerEntity p, Vec3d eye, Vec3d point,
                            Support support, Direction side) {
        Vec3d inside = point.subtract(side.getOffsetX() * 0.01, side.getOffsetY() * 0.01, side.getOffsetZ() * 0.01);
        HitResult hit = w.raycast(new RaycastContext(eye, inside,
            RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, p));
        if (!(hit instanceof BlockHitResult blockHit)) {
            return false;
        }
        return blockHit.getBlockPos().equals(support.pos) && blockHit.getSide() == side;
    }

    private static Vec3d facePoint(Box box, Direction side, double u, double v) {
        double x;
        double y;
        double z;
        switch (side) {
            case UP -> {
                x = lerp(box.minX, box.maxX, u);
                y = box.maxY;
                z = lerp(box.minZ, box.maxZ, v);
            }
            case DOWN -> {
                x = lerp(box.minX, box.maxX, u);
                y = box.minY;
                z = lerp(box.minZ, box.maxZ, v);
            }
            case EAST -> {
                x = box.maxX;
                y = lerp(box.minY, box.maxY, u);
                z = lerp(box.minZ, box.maxZ, v);
            }
            case WEST -> {
                x = box.minX;
                y = lerp(box.minY, box.maxY, u);
                z = lerp(box.minZ, box.maxZ, v);
            }
            case SOUTH -> {
                x = lerp(box.minX, box.maxX, u);
                y = lerp(box.minY, box.maxY, v);
                z = box.maxZ;
            }
            case NORTH -> {
                x = lerp(box.minX, box.maxX, u);
                y = lerp(box.minY, box.maxY, v);
                z = box.minZ;
            }
            default -> {
                return null;
            }
        }
        return new Vec3d(x, y, z);
    }

    private static Box outlineBox(ClientWorld w, BlockPos pos, BlockState state) {
        try {
            Box shape = state.getOutlineShape(w, pos).getBoundingBox();
            if (shape.getLengthX() < 0.05 || shape.getLengthY() < 0.05 || shape.getLengthZ() < 0.05) {
                return new Box(pos);
            }
            return new Box(
                shape.minX + pos.getX(), shape.minY + pos.getY(), shape.minZ + pos.getZ(),
                shape.maxX + pos.getX(), shape.maxY + pos.getY(), shape.maxZ + pos.getZ());
        } catch (RuntimeException e) {
            return new Box(pos);
        }
    }

    private static double distanceToBox(Vec3d point, Box box) {
        double x = MathHelper.clamp(point.x, box.minX, box.maxX);
        double y = MathHelper.clamp(point.y, box.minY, box.maxY);
        double z = MathHelper.clamp(point.z, box.minZ, box.maxZ);
        return point.distanceTo(new Vec3d(x, y, z));
    }

    private static Direction horizontalToward(ClientPlayerEntity p, BlockPos target) {
        double dx = p.getX() - (target.getX() + 0.5);
        double dz = p.getZ() - (target.getZ() + 0.5);
        if (Math.abs(dx) < 0.01 && Math.abs(dz) < 0.01) {
            return null;
        }
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx > 0 ? Direction.EAST : Direction.WEST;
        }
        return dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    // ==================== 选物品 ====================

    private Result selectFloorBlock(ClientPlayerEntity p, String blockId) {
        for (int i = 0; i < 9; i++) {
            if (matches(p.getInventory().getStack(i), blockId)) {
                selectHotbar(p, i);
                return Result.PLACED;
            }
        }
        for (int i = 9; i < 36; i++) {
            if (!matches(p.getInventory().getStack(i), blockId)) {
                continue;
            }
            int hotbar = freeHotbarSlot(p, blockId);
            if (hotbar < 0) {
                error = "快捷栏没有空位，无法切换地板方块";
                return Result.NO_HOTBAR;
            }
            if (p.currentScreenHandler != p.playerScreenHandler) {
                error = "当前界面不是玩家背包，无法切换物品";
                return Result.NO_HOTBAR;
            }
            mc.interactionManager.clickSlot(p.playerScreenHandler.syncId, i, hotbar,
                net.minecraft.screen.slot.SlotActionType.SWAP, p);
            if (!matches(p.getInventory().getStack(hotbar), blockId)) {
                error = "切换地板方块失败";
                return Result.NO_ITEM;
            }
            selectHotbar(p, hotbar);
            return Result.PLACED;
        }
        error = "背包里没有 " + blockId;
        return Result.NO_ITEM;
    }

    private static boolean matches(ItemStack stack, String blockId) {
        return !stack.isEmpty() && Registries.ITEM.getId(stack.getItem()).toString().equals(blockId);
    }

    private static void selectHotbar(ClientPlayerEntity p, int slot) {
        p.getInventory().setSelectedSlot(slot);
        if (p.networkHandler != null) {
            p.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
        }
    }

    private int freeHotbarSlot(ClientPlayerEntity p, String blockId) {
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getStack(i).isEmpty()) {
                return i;
            }
        }
        for (int i = 0; i < 9; i++) {
            ItemStack stack = p.getInventory().getStack(i);
            if (stack.isIn(ItemTags.PICKAXES) || stack.contains(net.minecraft.component.DataComponentTypes.FOOD)
                || Registries.ITEM.getId(stack.getItem()).toString().equals(blockId)
                || stack.isOf(net.minecraft.item.Items.ENDER_CHEST)
                || stack.isOf(net.minecraft.item.Items.TOTEM_OF_UNDYING)) {
                continue;
            }
            return i;
        }
        return -1;
    }

    // ==================== 视角 ====================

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
}
