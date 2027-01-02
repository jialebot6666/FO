package com.fo.addon.printer;

import com.fo.addon.printer.PrinterOptions.PointMode;
import com.fo.addon.printer.PrinterOptions.SneakMode;
import com.fo.addon.printer.PrinterOptions.SwingMode;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.HangingSignBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.SignBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.WallSignBlock;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.thrown.ExperienceBottleEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInputC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.PlayerInput;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * 放置底座：从 GGBOY PlacementUtils + RotationPacketSender 中抽出打印机真正用到的部分。
 *
 * <p>包含：几何可见面、支撑面查找、最近点击点、静默转头（直接发 Full 移动包，不动本地视角）、
 * 放置挥手、潜行交互、发包放置、强制满点击点、可放置性检查（常规模式）。
 */
public final class PrinterPlacement {
    private static final List<Block> INTERACTABLE_BLOCKS = Arrays.asList(
        Blocks.ENDER_CHEST, Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.CRAFTING_TABLE,
        Blocks.BIRCH_TRAPDOOR, Blocks.BAMBOO_TRAPDOOR, Blocks.DARK_OAK_TRAPDOOR, Blocks.CHERRY_TRAPDOOR,
        Blocks.OAK_TRAPDOOR, Blocks.ANVIL, Blocks.BREWING_STAND, Blocks.HOPPER, Blocks.DROPPER, Blocks.DISPENSER,
        Blocks.ACACIA_TRAPDOOR, Blocks.ENCHANTING_TABLE,
        Blocks.WHITE_SHULKER_BOX, Blocks.ORANGE_SHULKER_BOX, Blocks.MAGENTA_SHULKER_BOX, Blocks.LIGHT_BLUE_SHULKER_BOX,
        Blocks.YELLOW_SHULKER_BOX, Blocks.LIME_SHULKER_BOX, Blocks.PINK_SHULKER_BOX, Blocks.GRAY_SHULKER_BOX,
        Blocks.CYAN_SHULKER_BOX, Blocks.PURPLE_SHULKER_BOX, Blocks.BLUE_SHULKER_BOX, Blocks.BROWN_SHULKER_BOX,
        Blocks.GREEN_SHULKER_BOX, Blocks.RED_SHULKER_BOX, Blocks.BLACK_SHULKER_BOX, Blocks.SHULKER_BOX,
        Blocks.LIGHT_GRAY_SHULKER_BOX, Blocks.SCAFFOLDING, Blocks.REPEATER, Blocks.COMPARATOR,
        Blocks.REDSTONE_WIRE, Blocks.JUNGLE_TRAPDOOR, Blocks.SPRUCE_TRAPDOOR, Blocks.FURNACE, Blocks.DECORATED_POT
    );

    private static final List<Class<?>> INTERACTABLE_BLOCK_CLASSES = Arrays.asList(
        SignBlock.class, HangingSignBlock.class, WallSignBlock.class, FenceGateBlock.class,
        DoorBlock.class, TrapdoorBlock.class, ShulkerBoxBlock.class, BarrelBlock.class
    );

    private static final List<Block> CONTAINER_BLOCKS = Arrays.asList(
        Blocks.ENDER_CHEST, Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.CRAFTING_TABLE, Blocks.FURNACE,
        Blocks.BIRCH_TRAPDOOR, Blocks.BAMBOO_TRAPDOOR, Blocks.DARK_OAK_TRAPDOOR, Blocks.CHERRY_TRAPDOOR,
        Blocks.ANVIL, Blocks.BREWING_STAND, Blocks.HOPPER, Blocks.DROPPER, Blocks.DISPENSER,
        Blocks.ACACIA_TRAPDOOR, Blocks.ENCHANTING_TABLE,
        Blocks.WHITE_SHULKER_BOX, Blocks.ORANGE_SHULKER_BOX, Blocks.MAGENTA_SHULKER_BOX, Blocks.LIGHT_BLUE_SHULKER_BOX,
        Blocks.YELLOW_SHULKER_BOX, Blocks.LIME_SHULKER_BOX, Blocks.PINK_SHULKER_BOX, Blocks.GRAY_SHULKER_BOX,
        Blocks.CYAN_SHULKER_BOX, Blocks.PURPLE_SHULKER_BOX, Blocks.BLUE_SHULKER_BOX, Blocks.BROWN_SHULKER_BOX,
        Blocks.GREEN_SHULKER_BOX, Blocks.RED_SHULKER_BOX, Blocks.BLACK_SHULKER_BOX, Blocks.SHULKER_BOX
    );

    private final MinecraftClient mc = MinecraftClient.getInstance();

    // 由模块每 tick 从设置同步过来
    private PointMode placePoint = PointMode.CENTER;
    private double upPoint = 0.5;
    private SwingMode placeSwing = SwingMode.NONE;
    private boolean packetPlace = false;
    private boolean forceFullEnabled = false;
    private int forceTime = 0;
    private boolean grimV3 = false;
    private SneakMode sneakMode = SneakMode.PACKET;
    private int sneakTick = 1;

    private int activeRotationPriority = Integer.MIN_VALUE;
    private long lastPlaceTimeMs = -1L;

    private long tickCounter;
    private boolean sneakPacketActive;
    private boolean sneakReleased;
    private int sneakHoldTicks;
    private int sneakStartTick = -999;
    private int forceFullTicks;

    public void configure(PointMode placePoint, double upPoint, SwingMode placeSwing,
                          boolean packetPlace, boolean forceFullEnabled, int forceTime,
                          boolean grimV3, SneakMode sneakMode, int sneakTick) {
        this.placePoint = placePoint;
        this.upPoint = upPoint;
        this.placeSwing = placeSwing;
        this.packetPlace = packetPlace;
        this.forceFullEnabled = forceFullEnabled;
        this.forceTime = forceTime;
        this.grimV3 = grimV3;
        this.sneakMode = sneakMode;
        this.sneakTick = sneakTick;
    }

    public long getLastPlaceTimeMs() {
        return lastPlaceTimeMs;
    }

    public void reset() {
        if (sneakPacketActive) {
            releaseSneakPacket();
        }
        sneakPacketActive = false;
        sneakReleased = false;
        sneakHoldTicks = 0;
        sneakStartTick = -999;
        forceFullTicks = 0;
        activeRotationPriority = Integer.MIN_VALUE;
        lastPlaceTimeMs = -1L;
    }

    /** 每个 client tick 调用一次（放完方块之后）：维护潜行保持与强制满点击点。 */
    public void tick(long tick) {
        tickCounter = tick;
        if (forceFullTicks > 0 && mc.player != null) {
            forceFullTicks--;
            sendFullPacket(mc.player.getYaw(), mc.player.getPitch());
        }
        if (sneakPacketActive) {
            if (sneakHoldTicks <= sneakTick) {
                sneakHoldTicks++;
                return;
            }
            if (!sneakReleased) {
                sneakReleased = true;
                return;
            }
            releaseSneakPacket();
            sneakPacketActive = false;
            sneakReleased = false;
            sneakHoldTicks = 0;
            sneakStartTick = -999;
        }
    }

    // ===================== 静默转头（照 GGBOY RotationPacketSender） =====================

    private void sendFullPacket(float yaw, float pitch) {
        if (mc.player == null || mc.player.networkHandler == null) return;
        mc.player.networkHandler.sendPacket(new PlayerMoveC2SPacket.Full(
            mc.player.getX(), mc.player.getY(), mc.player.getZ(),
            yaw, pitch, mc.player.isOnGround(), mc.player.horizontalCollision));
    }

    private boolean sendRotation(float yaw, float pitch, int priority) {
        if (mc.player == null || mc.player.networkHandler == null) return false;
        if (activeRotationPriority != Integer.MIN_VALUE && activeRotationPriority > priority) {
            return false;
        }
        activeRotationPriority = priority;
        sendFullPacket(yaw, pitch);
        return true;
    }

    private boolean sendRotationTo(Vec3d point, int priority) {
        if (mc.player == null) return false;
        float[] angles = PrinterLogic.yawPitch(mc.player.getEyePos(), point);
        return sendRotation(angles[0], angles[1], priority);
    }

    private boolean sendFacingRotation(Direction facing, int priority) {
        return sendRotation(PrinterLogic.yawForDirection(facing), PrinterLogic.pitchForDirection(facing), priority);
    }

    public void syncRotation() {
        if (mc.player == null || mc.player.networkHandler == null) return;
        sendFullPacket(mc.player.getYaw(), mc.player.getPitch());
        activeRotationPriority = Integer.MIN_VALUE;
    }

    // ===================== 几何 / 支撑面 =====================

    public Direction getPlaceDirection(BlockPos pos, boolean visibleOnly) {
        Set<Direction> visible = PrinterLogic.visibleSides(mc.player.getEyePos(), pos.toCenterPos());
        for (Direction direction : Direction.values()) {
            BlockState state = mc.world.getBlockState(pos.offset(direction));
            if (!state.isAir() && state.getFluidState().isEmpty()
                && (!visibleOnly || visible.contains(direction.getOpposite()))) {
                return direction.getOpposite();
            }
        }
        return null;
    }

    private Direction findSupportSideExcept(BlockPos pos, boolean visibleOnly, Direction except) {
        Set<Direction> visible = PrinterLogic.visibleSides(mc.player.getEyePos(), pos.toCenterPos());
        for (Direction direction : Direction.values()) {
            BlockState state = mc.world.getBlockState(pos.offset(direction));
            if (!state.isAir() && state.getFluidState().isEmpty()
                && (!visibleOnly || visible.contains(direction.getOpposite()))
                && direction == except) {
                return direction.getOpposite();
            }
        }
        return null;
    }

    private Direction findSupportSideAvoiding(BlockPos pos, boolean visibleOnly, Direction avoid) {
        Set<Direction> visible = PrinterLogic.visibleSides(mc.player.getEyePos(), pos.toCenterPos());
        for (Direction direction : Direction.values()) {
            if ((direction != Direction.DOWN || avoid != Direction.UP)
                && (direction != Direction.UP || avoid != Direction.DOWN)) {
                BlockState state = mc.world.getBlockState(pos.offset(direction));
                if (!state.isAir() && state.getFluidState().isEmpty()
                    && (!visibleOnly || visible.contains(direction.getOpposite()))) {
                    return direction.getOpposite();
                }
            }
        }
        return null;
    }

    // ===================== 可放置性（GGBOY 严格/常规模式） =====================

    public boolean hasPlaceDirection(BlockPos pos, boolean visibleOnly) {
        return getPlaceDirection(pos, visibleOnly) != null;
    }

    /** 照 GGBOY MiningUtils.canPlaceBlockHere（常规模式：要射线可达 + 不被实体挡）。 */
    public boolean canPlaceBlockHere(BlockPos pos, double range, boolean ignoreCrystal) {
        if (pos.getY() >= 320) return false;
        if (findPlacementSide(pos, range) == null) return false;
        if (!mc.world.getBlockState(pos).isReplaceable()) return false;
        return !isBlockedByEntity(pos, ignoreCrystal);
    }

    private boolean isSolidPlacementSupport(BlockPos pos) {
        BlockState state = mc.world.getBlockState(pos);
        return state.isSolid()
            && ((!CONTAINER_BLOCKS.contains(state.getBlock()) && !(state.getBlock() instanceof BedBlock))
                || mc.player.isSneaking());
    }

    private Direction findPlacementSide(BlockPos pos, double range) {
        Vec3d eye = mc.player.getEyePos();
        Direction result = null;
        Direction[] values = Direction.values();
        int length = values.length;
        for (int i = 0; i < length; i++) {
            Direction direction2 = values[i];
            if (isSolidPlacementSupport(pos.offset(direction2))
                && !isReplaceable(pos.offset(direction2))
                && hasLineOfSight(pos.offset(direction2), direction2.getOpposite())) {
                double distSq = eye.squaredDistanceTo(pos.toCenterPos().add(
                    direction2.getVector().getX() * 0.5, direction2.getVector().getY() * 0.5, direction2.getVector().getZ() * 0.5));
                if (!(MathHelper.sqrt((float) distSq) > range)) {
                    search:
                    while (true) {
                        result = direction2;
                        double best = distSq;
                        while (++i < length) {
                            direction2 = values[i];
                            if (isSolidPlacementSupport(pos.offset(direction2))
                                && !isReplaceable(pos.offset(direction2))
                                && hasLineOfSight(pos.offset(direction2), direction2.getOpposite())) {
                                distSq = eye.squaredDistanceTo(pos.toCenterPos().add(
                                    direction2.getVector().getX() * 0.5, direction2.getVector().getY() * 0.5, direction2.getVector().getZ() * 0.5));
                                if (!(MathHelper.sqrt((float) distSq) > range)
                                    && (result == null || distSq < best)) {
                                    continue search;
                                }
                            }
                        }
                        return result;
                    }
                }
            }
        }
        return result;
    }

    private boolean isReplaceable(BlockPos pos) {
        return pos.getY() < 320 && mc.world.getBlockState(pos).isReplaceable();
    }

    private boolean isBlockedByEntity(BlockPos pos, boolean ignoreCrystal) {
        Box box = new Box(pos);
        for (Entity entity : mc.world.getEntities()) {
            if (entity != null && entity.getBoundingBox().intersects(box)
                && entity.isAlive()
                && !(entity instanceof ItemEntity)
                && !(entity instanceof ExperienceOrbEntity)
                && !(entity instanceof ExperienceBottleEntity)
                && !(entity instanceof ArrowEntity)
                && (!ignoreCrystal || !(entity instanceof EndCrystalEntity))) {
                if (entity instanceof ArmorStandEntity) {
                    // GGBOY 这里保留了一个空分支，行为一致：盔甲架照样阻挡
                }
                return true;
            }
        }
        return false;
    }

    public boolean hasLineOfSight(BlockPos pos, Direction direction) {
        if (direction == null) return false;
        Vec3d face = pos.toCenterPos().add(
            direction.getVector().getX() * 0.5, direction.getVector().getY() * 0.5, direction.getVector().getZ() * 0.5);
        HitResult hit = mc.world.raycast(new RaycastContext(
            mc.player.getEyePos(), face, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, mc.player));
        return hit == null || hit.getType() == HitResult.Type.MISS;
    }

    // ===================== 点击点 =====================

    private Vec3d faceCenter(BlockPos pos, Direction direction) {
        return new Vec3d(
            pos.getX() + 0.5 + direction.getVector().getX() * 0.5,
            pos.getY() + 0.5 + direction.getVector().getY() * 0.5,
            pos.getZ() + 0.5 + direction.getVector().getZ() * 0.5
        );
    }

    private Vec3d applyPlacePoint(Vec3d center, BlockPos pos, Direction direction) {
        if (placePoint == PointMode.NEARBY) {
            return PrinterLogic.nearestPointOnFace(pos, direction, mc.player.getEyePos());
        }
        return center;
    }

    /** 上半格/朝上放置的高位点击点（照 GGBOY interactFaceUpper / interactFaceWithHalf 的 TOP 分支）。 */
    private Vec3d upperPoint(BlockPos pos, Direction direction) {
        return switch (direction) {
            case NORTH -> new Box(
                pos.getX(), pos.getY() + upPoint, pos.getZ(),
                pos.getX() + 1, pos.getY() + 1, pos.getZ() + 0.1).getCenter();
            case SOUTH -> new Box(
                pos.getX(), pos.getY() + upPoint, pos.getZ() + 0.9,
                pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1).getCenter();
            case WEST -> new Box(
                pos.getX(), pos.getY() + upPoint, pos.getZ(),
                pos.getX() + 0.1, pos.getY() + 1, pos.getZ() + 1).getCenter();
            case EAST -> new Box(
                pos.getX() + 0.9, pos.getY() + upPoint, pos.getZ(),
                pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1).getCenter();
            default -> pos.toCenterPos().add(0.0, 0.3, 0.0);
        };
    }

    // ===================== 放置入口（照 GGBOY PlacementUtils 对应方法） =====================

    public boolean placeWithFacing(BlockPos pos, boolean visibleOnly, boolean rotate, Direction facing) {
        Direction support = getPlaceDirection(pos, visibleOnly);
        if (support == null) return false;
        BlockPos neighbor = pos.offset(support.getOpposite());
        return interactFaceWithFacing(neighbor, support, rotate, facing);
    }

    public boolean canPlaceFacing(BlockPos pos, boolean visibleOnly, boolean rotate, Direction facing) {
        Direction support = findSupportSideExcept(pos, visibleOnly, facing);
        if (support == null) return false;
        BlockPos neighbor = pos.offset(support.getOpposite());
        return canInteractWith(neighbor, support, rotate);
    }

    public boolean placeAvoidingSideWithFacing(BlockPos pos, boolean visibleOnly, boolean rotate,
                                               Direction facing, Direction targetFacing) {
        Direction support = findSupportSideExcept(pos, visibleOnly, facing);
        if (support == null) return false;
        BlockPos neighbor = pos.offset(support.getOpposite());
        return interactFaceWithFacing(neighbor, support, rotate, targetFacing);
    }

    public boolean placeDirectionalHalf(BlockPos pos, boolean visibleOnly, boolean rotate,
                                        Direction facing, net.minecraft.block.enums.BlockHalf half) {
        Direction support;
        if (half == net.minecraft.block.enums.BlockHalf.TOP) {
            support = findSupportSideExcept(pos, visibleOnly, facing);
        } else {
            support = getPlaceDirection(pos, visibleOnly);
            if (support != Direction.UP) {
                support = findSupportSideExcept(pos, visibleOnly, facing);
            }
        }
        if (support == null) return false;
        BlockPos neighbor = pos.offset(support.getOpposite());
        return interactFaceWithHalf(neighbor, support, rotate, facing, half);
    }

    public boolean placeWithDualFacing(BlockPos pos, boolean visibleOnly, boolean rotate,
                                       Direction facing, Direction rotation) {
        Direction support = getPlaceDirection(pos, visibleOnly);
        if (support == null) return false;
        BlockPos neighbor = pos.offset(support.getOpposite());
        return interactFaceWithDualFacing(neighbor, support, rotate, facing, rotation);
    }

    public boolean placeExcludingUp(BlockPos pos, boolean visibleOnly, boolean rotate) {
        Direction direction = findSupportSideAvoiding(pos, visibleOnly, Direction.UP);
        if (direction == null) return false;
        BlockPos neighbor = pos.offset(direction.getOpposite());
        return interactFaceUpper(neighbor, direction, rotate);
    }

    public boolean placeExcludingDown(BlockPos pos, boolean visibleOnly, boolean rotate) {
        Direction direction = findSupportSideAvoiding(pos, visibleOnly, Direction.DOWN);
        if (direction == null) return false;
        if (!hasLineOfSight(pos, direction)) return false;
        BlockPos neighbor = pos.offset(direction.getOpposite());
        return interactFaceLower(neighbor, direction, rotate);
    }

    public boolean canPlaceAt(BlockPos pos, boolean visibleOnly, boolean rotate) {
        Direction direction = getPlaceDirection(pos, visibleOnly);
        if (direction == null) return false;
        BlockPos neighbor = pos.offset(direction.getOpposite());
        return canInteractWith(neighbor, direction, rotate);
    }

    // ===================== 各点击姿势 =====================

    private boolean canInteractWith(BlockPos pos, Direction direction, boolean rotate) {
        Vec3d vec = applyPlacePoint(faceCenter(pos, direction), pos, direction);
        if (rotate && !sendRotationTo(vec, 10)) return false;
        boolean ok = performBlockInteract(new BlockHitResult(vec, direction, pos, false));
        syncRotation();
        return ok;
    }

    private boolean interactFaceWithFacing(BlockPos pos, Direction direction, boolean rotate, Direction facing) {
        Vec3d vec = applyPlacePoint(faceCenter(pos, direction), pos, direction);
        if (rotate) {
            if (!sendRotationTo(vec, 15)) return false;
            if (!sendFacingRotation(facing, 15)) return false;
        }
        boolean ok = performBlockInteract(new BlockHitResult(vec, direction, pos, false));
        syncRotation();
        return ok;
    }

    private boolean interactFaceWithDualFacing(BlockPos pos, Direction direction, boolean rotate,
                                               Direction facing, Direction rotation) {
        Vec3d vec = applyPlacePoint(faceCenter(pos, direction), pos, direction);
        if (rotate) {
            if (!sendRotationTo(vec, 15)) return false;
            float yaw;
            float pitch;
            if (facing != Direction.UP && facing != Direction.DOWN) {
                yaw = PrinterLogic.yawForDirection(facing);
                pitch = PrinterLogic.pitchForDirection(facing);
            } else {
                yaw = PrinterLogic.yawForDirection(rotation);
                pitch = PrinterLogic.pitchForDirection(facing);
            }
            if (!sendRotation(yaw, pitch, 15)) return false;
        }
        boolean ok = performBlockInteract(new BlockHitResult(vec, direction, pos, false));
        syncRotation();
        return ok;
    }

    private boolean interactFaceWithHalf(BlockPos pos, Direction direction, boolean rotate,
                                         Direction facing, net.minecraft.block.enums.BlockHalf half) {
        Vec3d vec;
        if (half == net.minecraft.block.enums.BlockHalf.TOP) {
            vec = upperPoint(pos, direction);
        } else {
            vec = pos.toCenterPos().add(0.0, -0.2, 0.0);
        }
        if (rotate) {
            if (!sendRotationTo(vec, 15)) return false;
            if (!sendFacingRotation(facing, 15)) return false;
        }
        boolean ok = performBlockInteract(new BlockHitResult(vec, direction, pos, false));
        syncRotation();
        return ok;
    }

    private boolean interactFaceUpper(BlockPos pos, Direction direction, boolean rotate) {
        Vec3d vec = upperPoint(pos, direction);
        if (rotate && !sendRotationTo(vec, 10)) return false;
        boolean ok = performBlockInteract(new BlockHitResult(vec, direction, pos, false));
        syncRotation();
        return ok;
    }

    private boolean interactFaceLower(BlockPos pos, Direction direction, boolean rotate) {
        Vec3d vec = pos.toCenterPos().add(0.0, -0.2, 0.0);
        if (rotate && !sendRotationTo(vec, 10)) return false;
        boolean ok = performBlockInteract(new BlockHitResult(vec, direction, pos, false));
        syncRotation();
        return ok;
    }

    /** 照 GGBOY PlacementUtils.interactBlock（用于活板门/OPEN 方块放完再点一下）。 */
    public void interactBlock(BlockPos pos, Direction direction, boolean rotate, Hand hand) {
        Vec3d vec = faceCenter(pos, direction);
        swingHand(hand, SwingMode.ALL);
        BlockHitResult hit = new BlockHitResult(vec, direction, pos, false);
        if (rotate && !sendRotationTo(vec, 10)) return;
        sendSequencedInteract(hit);
        syncRotation();
    }

    // ===================== 交互包 / 潜行 / 挥手 =====================

    private boolean performBlockInteract(BlockHitResult hitResult) {
        BlockState state = mc.world.getBlockState(hitResult.getBlockPos());
        Block block = state.getBlock();
        boolean interactable = INTERACTABLE_BLOCKS.contains(block) || isInteractableBlockClass(block);

        if (!interactable) {
            boolean ok = sendInteractBlock(hitResult);
            if (ok) swingHand(Hand.MAIN_HAND, placeSwing);
            return ok;
        }

        if (grimV3) {
            if (mc.player.isSneaking()) {
                if (!sneakPacketActive) sneakPacketActive = true;
                sneakHoldTicks = 0;
            } else {
                if (!sneakPacketActive) {
                    setSneakPacketState(true);
                    return false;
                }
                if (sneakStartTick == (int) tickCounter) {
                    sneakHoldTicks = 0;
                    return false;
                }
                sneakHoldTicks = 0;
            }
            boolean ok = sendInteractBlock(hitResult);
            if (ok) swingHand(Hand.MAIN_HAND, placeSwing);
            return ok;
        }

        if (!mc.player.isSneaking()) {
            sendSneakInput(true);
            boolean ok = sendInteractBlock(hitResult);
            if (ok) swingHand(Hand.MAIN_HAND, placeSwing);
            sendSneakInput(false);
            return ok;
        }

        boolean ok = sendInteractBlock(hitResult);
        if (ok) swingHand(Hand.MAIN_HAND, placeSwing);
        return ok;
    }

    private boolean isInteractableBlockClass(Block block) {
        for (Class<?> clazz : INTERACTABLE_BLOCK_CLASSES) {
            if (clazz.isInstance(block)) return true;
        }
        return false;
    }

    private boolean sendInteractBlock(BlockHitResult hitResult) {
        if (forceFullEnabled) {
            forceFullTicks = forceTime * 20;
        }
        lastPlaceTimeMs = System.currentTimeMillis();
        if (packetPlace) {
            sendSequencedInteract(hitResult);
            return true;
        }
        if (mc.interactionManager == null) return false;
        ActionResult result = mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hitResult);
        return result != null && result.isAccepted();
    }

    private void sendSequencedInteract(BlockHitResult hitResult) {
        if (mc.world == null || mc.getNetworkHandler() == null) return;
        int sequence;
        var pending = mc.world.getPendingUpdateManager().incrementSequence();
        sequence = pending.sequence;
        pending.close();
        mc.getNetworkHandler().sendPacket(new PlayerInteractBlockC2SPacket(Hand.MAIN_HAND, hitResult, sequence));
    }

    private void swingHand(Hand hand, SwingMode mode) {
        if (mc.player == null) return;
        switch (mode) {
            case ALL -> mc.player.swingHand(hand);
            case CLIENT -> mc.player.swingHand(hand, false);
            case SERVER -> {
                if (mc.getNetworkHandler() != null) {
                    mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(hand));
                }
            }
            case NONE -> {
            }
        }
    }

    /** 1.21.11 的潜行是 PlayerInputC2SPacket：复制当前按键状态，只改 sneak 位。 */
    private void sendSneakInput(boolean sneak) {
        ClientPlayerEntity player = mc.player;
        if (player == null || player.networkHandler == null) return;
        PlayerInput in = player.input != null ? player.input.playerInput : null;
        PlayerInput out = in != null
            ? new PlayerInput(in.forward(), in.backward(), in.left(), in.right(), in.jump(), sneak, in.sprint())
            : new PlayerInput(false, false, false, false, false, sneak, false);
        player.networkHandler.sendPacket(new PlayerInputC2SPacket(out));
    }

    /** 照 GGBOY PlayerTracker.setSneakPacketState(true)。 */
    private void setSneakPacketState(boolean press) {
        if (!press) return;
        sneakStartTick = (int) tickCounter;
        if (sneakMode == SneakMode.PACKET) {
            sendSneakInput(true);
        } else if (sneakMode == SneakMode.TRUTH) {
            mc.options.sneakKey.setPressed(true);
        }
        if (sneakMode != SneakMode.NONE) {
            sneakPacketActive = true;
            sneakReleased = false;
            sneakHoldTicks = 0;
        }
    }

    private void releaseSneakPacket() {
        if (sneakMode == SneakMode.PACKET) {
            sendSneakInput(false);
        } else if (sneakMode == SneakMode.TRUTH) {
            mc.options.sneakKey.setPressed(false);
        }
    }
}
