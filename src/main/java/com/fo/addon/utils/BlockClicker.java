package com.fo.addon.utils;

import meteordevelopment.meteorclient.utils.player.Rotations;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 方块点击工具（流程移植自 meteor-miku 的 BaritoneUtil.clickBlock，用户指定用 miku 的实现）。
 *
 * <p>miku 的点击流程（逐步对齐）：
 * <ol>
 *   <li>按目标面算出命中点（方块中心 + 面方向偏移 0.5）；</li>
 *   <li>挥手：客户端 swingHand + 服务端 HandSwingC2SPacket；</li>
 *   <li>旋转到目标朝向；</li>
 *   <li>发带 sequence 的 PlayerInteractBlockC2SPacket（FO 用 accesswidener 打开的
 *       PendingUpdateManager 取序列号，与 miku 的 IClientWorld 访问器等价）；</li>
 *   <li>视角归位。</li>
 * </ol>
 *
 * <p>V6.7p5 改动（用户反馈“所有功能都不转头”）：
 * 旋转改用 Meteor 的 {@link Rotations} 系统。miku 的 {@code RotationManager} 走的是
 * {@code Rotations.setCamRotation}，而 Meteor 里它只影响第三人称的<b>身体朝向</b>
 * （AvatarRendererMixin），第一人称摄像机完全不转，看起来就是“没反应”。
 * 换成 {@code Rotations.rotate(yaw, pitch, priority, callback)} 后：
 * ① 下一个移动包会带上目标朝向（服务端先看到朝向，再收到交互包，顺序有保证）；
 * ② 客户端会临时把玩家朝向切到目标值（第一人称真的转头），回调后再归位。
 */
public final class BlockClicker {

    private static final MinecraftClient mc = MinecraftClient.getInstance();

    private BlockClicker() {
    }

    /** 右键点击方块指定面（带旋转 + 挥手 + 序列号交互包）。 */
    public static void clickBlock(BlockPos pos, Direction side, boolean rotate, Hand hand) {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) return;

        // 1. 面中心命中点，向方块内部收 0.001 格：
        //    正好 +0.5 会落在方块边界上，部分服务端会判成无效交互（V6.7p12 已踩过）。
        Vec3d hitVec = new Vec3d(
            pos.getX() + 0.5 + side.getVector().getX() * 0.499,
            pos.getY() + 0.5 + side.getVector().getY() * 0.499,
            pos.getZ() + 0.5 + side.getVector().getZ() * 0.499
        );

        // 2. 挥手（客户端 + 服务端）
        swingHand(hand);

        BlockHitResult result = new BlockHitResult(hitVec, side, pos, false);

        // 3~5. 转头 → 交互包 → 归位（由 Meteor 的 Rotations 在移动包前后完成）
        if (rotate) {
            Rotation rotation = new Rotation(hitVec);
            Rotations.rotate(rotation.getYaw(), rotation.getPitch(), 60,
                () -> sendSequencedPacket(hand, result));
        } else {
            sendSequencedPacket(hand, result);
        }
    }

    /** 自动选面后点击（开箱子/点活板门常用：哪面够得着点哪面）。 */
    public static void clickBlockFacingPlayer(BlockPos pos, boolean rotate, Hand hand) {
        if (mc.player == null || mc.world == null) return;
        clickBlock(pos, pickFace(pos), rotate, hand);
    }

    /**
     * 开容器（酿造台/木桶/箱子/潜影盒）专用：按「最合理且不会被挡住」的面依次尝试。
     *
     * <p>⚠️ 旧实现用 {@code Direction.getFacing(center - eye)} 选面：玩家站在方块旁边时
     * 竖直分量最大，会选中<b>底面</b>（命中点在方块下方、通常还在地板里），
     * 服务器/反作弊会判定「隔着方块交互」→ 界面打不开（用户实机报的 bug）。
     * 现在按顺序给候选面，重试时换下一个：
     * <ol>
     *   <li>朝向玩家的水平面；</li>
     *   <li>其余没被相邻方块挡住的面；</li>
     *   <li>顶面（上方是空气时）；</li>
     *   <li>底面永不使用。</li>
     * </ol>
     */
    public static void clickBlockForContainer(BlockPos pos, int attempt, Hand hand) {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) return;

        // 第一次尝试：按原版玩家的方式做射线检测（眼睛 → 方块中心），
        // 服务端/反作弊看到的就是「玩家真的看着这个方块」，最不容易被判无效交互。
        if (attempt <= 0) {
            BlockHitResult hit = raycastAt(pos);
            if (hit != null) {
                swingHand(hand);
                Rotation rotation = new Rotation(hit.getPos());
                Rotations.rotate(rotation.getYaw(), rotation.getPitch(), 60,
                    () -> sendSequencedPacket(hand, hit));
                return;
            }
        }

        // 射线被别的方块挡住 / 重试：按候选面依次尝试（底面永不使用）
        List<Direction> faces = containerFaces(pos);
        if (faces.isEmpty()) return;
        Direction side = faces.get(Math.floorMod(attempt, faces.size()));
        Vec3d hitVec = faceHitVec(pos, side);
        if (hitVec == null) return;
        BlockHitResult result = new BlockHitResult(hitVec, side, pos, false);
        swingHand(hand);
        Rotation rotation = new Rotation(hitVec);
        Rotations.rotate(rotation.getYaw(), rotation.getPitch(), 60,
            () -> sendSequencedPacket(hand, result));
    }

    /**
     * 按方块轮廓形状（而不是整格 1×1×1）算某面的命中点：
     * 酿造台这种不满格的方块，用整格面中心会点到模型外面，部分服务端/反作弊会判无效交互。
     */
    private static Vec3d faceHitVec(BlockPos pos, Direction side) {
        if (mc.world == null) return null;
        Box box;
        try {
            Box shape = mc.world.getBlockState(pos).getOutlineShape(mc.world, pos).getBoundingBox();
            box = shape.getLengthX() < 0.05 || shape.getLengthY() < 0.05 || shape.getLengthZ() < 0.05
                ? new Box(pos) : shape.offset(pos);
        } catch (Exception e) {
            box = new Box(pos);
        }
        double x = (box.minX + box.maxX) * 0.5;
        double y = (box.minY + box.maxY) * 0.5;
        double z = (box.minZ + box.maxZ) * 0.5;
        double eps = 0.001;
        Vec3d hit = switch (side) {
            case UP -> new Vec3d(x, box.maxY - eps, z);
            case DOWN -> new Vec3d(x, box.minY + eps, z);
            case NORTH -> new Vec3d(x, y, box.minZ + eps);
            case SOUTH -> new Vec3d(x, y, box.maxZ - eps);
            case WEST -> new Vec3d(box.minX + eps, y, z);
            case EAST -> new Vec3d(box.maxX - eps, y, z);
        };
        // 命中点必须在服务端允许的交互距离内，否则这一面点了也会被拒
        double range = interactionRange();
        if (range > 0 && hit.squaredDistanceTo(mc.player.getEyePos()) > range * range) return null;
        return hit;
    }

    /** 服务端同步到客户端的实际方块交互距离（属性值，默认 4.5；服务端改过会同步下来）。 */
    public static double interactionRange() {
        if (mc.player == null) return 4.5;
        try {
            double r = mc.player.getBlockInteractionRange();
            return r > 0 ? r : 4.5;
        } catch (Throwable ignored) {
            return 4.5;
        }
    }

    /** 从眼睛朝方块中心做原版 OUTLINE 射线；命中的是目标方块才返回，否则 null。 */
    private static BlockHitResult raycastAt(BlockPos pos) {
        if (mc.player == null || mc.world == null) return null;
        Vec3d eye = mc.player.getEyePos();
        Vec3d center = Vec3d.ofCenter(pos);
        Vec3d dir = center.subtract(eye);
        double len = dir.length();
        if (len < 0.01) return null;
        Vec3d end = eye.add(dir.multiply((len + 1.0) / len));
        HitResult hit = mc.world.raycast(new RaycastContext(
            eye, end, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, mc.player));
        if (!(hit instanceof BlockHitResult blockHit)) return null;
        return blockHit.getBlockPos().equals(pos) ? blockHit : null;
    }

    /** 容器点击候选面（不含底面；朝向玩家的面优先，被相邻方块挡住的排在最后）。 */
    public static List<Direction> containerFaces(BlockPos pos) {
        if (mc.player == null || mc.world == null) return List.of();
        Vec3d eye = mc.player.getEyePos();
        Vec3d center = Vec3d.ofCenter(pos);
        Vec3d towardEye = eye.subtract(center);
        if (towardEye.lengthSquared() < 1.0E-6) towardEye = new Vec3d(0, 1, 0);
        towardEye = towardEye.normalize();

        // 五个面（不含底面）按「面法线朝向玩家」排序：
        // 玩家在方块上方时顶面优先；在侧面时朝向玩家的那个侧面优先。
        List<Direction> ordered = new ArrayList<>(List.of(
            Direction.UP, Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH
        ));
        Vec3d finalTowardEye = towardEye;
        ordered.sort(Comparator.comparingDouble(
            d -> -new Vec3d(d.getVector().getX(), d.getVector().getY(), d.getVector().getZ())
                .dotProduct(finalTowardEye)));

        List<Direction> free = new ArrayList<>();
        List<Direction> blocked = new ArrayList<>();
        for (Direction d : ordered) {
            if (isBlocked(pos.offset(d))) blocked.add(d);
            else free.add(d);
        }
        free.addAll(blocked);
        return free;
    }

    private static boolean isBlocked(BlockPos pos) {
        if (mc.world == null) return true;
        BlockState state = mc.world.getBlockState(pos);
        return !state.getCollisionShape(mc.world, pos).isEmpty();
    }

    /**
     * 只发交互包，<b>完全不碰视角</b>（V6.7p10）。
     *
     * <p>配合调用方的「真实转头」使用：先把玩家 yaw/pitch 真的转过去，等本 tick 的移动包
     * 把朝向带给服务端之后，再调这个方法发包——顺序才是「朝向 → 交互」。
     * 这也是参考实现（RustElytraClient 的 `lookAt` + `delay(3)`）的做法。
     */
    public static void clickBlockNoRotate(BlockPos pos, Hand hand) {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) return;
        clickBlockNoRotate(pos, pickFace(pos), hand);
    }

    /** 指定面 + 不碰视角的点击（需要固定点某一面时用，比如从上方点活板门）。 */
    public static void clickBlockNoRotate(BlockPos pos, Direction side, Hand hand) {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) return;
        Vec3d hitVec = new Vec3d(
            pos.getX() + 0.5 + side.getVector().getX() * 0.499,
            pos.getY() + 0.5 + side.getVector().getY() * 0.499,
            pos.getZ() + 0.5 + side.getVector().getZ() * 0.499
        );
        swingHand(hand);
        sendSequencedPacket(hand, new BlockHitResult(hitVec, side, pos, false));
    }

    /**
     * 8.2p14 自写 1.21.11 空中放置包：目标格是空气/可替换格本身，命中点=目标格中心，
     * side 取朝向反方向（只给放置上下文用），不找支撑面、不检查视线遮挡。
     * 调用方先转头（CorridorDigger.look 发 LookAndOnGround），随后挥手并读取方块更新确认。
     */
    public static void airPlace(BlockPos target, Hand hand) {
        if (target == null || mc.player == null || mc.world == null || mc.getNetworkHandler() == null) return;
        Vec3d center = Vec3d.ofCenter(target);
        Direction side = mc.player.getMovementDirection().getOpposite();
        swingHand(hand);
        sendSequencedPacket(hand, new BlockHitResult(center, side, target, false));
    }

    /**
     * 选一个“够得着”的面：优先水平四个侧面，其次顶面，<b>绝不选底面</b>。
     *
     * <p>旧实现直接 {@code Direction.getFacing(eye - center)}：玩家站在箱子斜上方时会选顶面，
     * 而箱子顶上接了漏斗（比如刷物塔）时，顶面命中点正好落在漏斗里，服务端会拒绝这次交互，
     * 表现就是“点了没反应、靠近一点才偶尔成功”。
     */
    private static Direction pickFace(BlockPos pos) {
        Vec3d eye = mc.player.getEyePos();
        Vec3d center = Vec3d.ofCenter(pos);
        double dx = eye.x - center.x;
        double dy = eye.y - center.y;
        double dz = eye.z - center.z;
        boolean upBlocked = !mc.world.getBlockState(pos.up()).isAir();
        int face = StashMoveLogic.pickClickFace(dx, dy, dz, upBlocked);
        return switch (face) {
            case StashMoveLogic.FACE_EAST -> Direction.EAST;
            case StashMoveLogic.FACE_WEST -> Direction.WEST;
            case StashMoveLogic.FACE_SOUTH -> Direction.SOUTH;
            case StashMoveLogic.FACE_NORTH -> Direction.NORTH;
            default -> Direction.UP;
        };
    }

    private static void sendSequencedPacket(Hand hand, BlockHitResult result) {
        int sequence;
        var pending = mc.world.getPendingUpdateManager().incrementSequence();
        sequence = pending.sequence;
        pending.close();
        mc.getNetworkHandler().sendPacket(new PlayerInteractBlockC2SPacket(hand, result, sequence));
    }

    private static void swingHand(Hand hand) {
        mc.player.swingHand(hand);
        mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(hand));
    }
}
