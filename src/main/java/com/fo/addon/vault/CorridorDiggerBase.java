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

public abstract class CorridorDiggerBase {

/** 原版交互距离上限。 */
public static final double MAX_REACH = 4.5;
/** 同一个方块最多连续挖这么多 tick（按硬度/工具速度算，见 {@link #breakLimit}）。 */
static final int MIN_BREAK_TICKS = 20;
static final int MAX_BREAK_TICKS = 600;
/** 前进一格最多等这么多 tick。 */
static final int ADVANCE_TIMEOUT_TICKS = 100;
/** 同一个位置填液体最多尝试这么多次。 */
static final int LIQUID_RETRIES = 2;
/** 同一个地板格最多尝试放这么多次。 */
static final int PLACE_RETRIES = 3;
/** 单步模式每次动作后的停顿。 */
static final int STEP_DELAY_TICKS = 8;
/** 挥手间隔。 */
static final int SWING_INTERVAL = 4;

public record Options(double reach, int pickPercent, int stuckTicks, boolean autoWalk, boolean stepMode,
                      String floorBlockId, int minFloorBlocks, Set<Long> vaults, CorridorNetwork.Node target,
                      String shellBlockId, boolean replaceSolid) {
}

public enum Result {
    IDLE, RUNNING, FACE_DONE, FAILED, PAUSED, NEED_BACK
}

enum Phase {
    DIG, FLOOR, SHELL, ADVANCE
}

final MinecraftClient mc = MinecraftClient.getInstance();
final Map<Long, Integer> liquidTries = new HashMap<>();
final LegalPlacer placer = new LegalPlacer();

boolean active;
boolean paused;
Face face;
Options options;
Phase phase = Phase.DIG;
BlockPos breaking;
Direction breakingSide = Direction.UP;
int breakTicks;
int breakLimit = MIN_BREAK_TICKS;
int swingTicks;
int lookTicks;
int toolSlot = -1;
int idleTicks;
int advanceTicks;
int delayTicks;
int placeWaitTicks;
int placeTries;
int supportTries;
int attackTries;
BlockPos placeTarget;
List<CorridorShellPlanner.Target> shellTargets = List.of();
boolean pausedByScreen;
String failReason = "";
String pauseReason = "";
String status = "待机";

public boolean isActive() {
    return active;
}

// ==================== 方块判定 ====================

boolean allowed(BlockPos pos) {
    if (options.vaults() != null && options.vaults().contains(pos.asLong())) {
        return false;
    }
    BlockState state = mc.world.getBlockState(pos);
    String id = Registries.BLOCK.getId(state.getBlock()).toString();
    return !VaultGuardLogic.isForbiddenBlock(id);
}

/** 转弯外侧的补地板格正好是真实 VaultBlock：保留宝库本体当地板支撑。 */
boolean isCornerFloorSupport(ClientWorld w, BlockPos pos) {
    return face != null
        && CorridorGeometry.isCornerFloorCell(face, pos.getX(), pos.getY(), pos.getZ())
        && w.getBlockState(pos).getBlock() instanceof net.minecraft.block.VaultBlock;
}

/** 只有当前面右列脚格上的目标不祥宝库允许保留；其他宝库/容器/刷怪笼等挡路都算未完成。 */
boolean isTargetVault(BlockPos pos) {
    CorridorNetwork.Node target = options.target();
    if (face == null || target == null) {
        return false;
    }
    if (pos.getX() != target.x() || pos.getY() != target.y() || pos.getZ() != target.z()) {
        return false;
    }
    return face.hasVaultOnRight(target.x(), target.z()) && target.y() == face.footY();
}

boolean breakable(BlockState state, BlockPos pos) {
    return !state.isAir() && state.getHardness(mc.world, pos) >= 0;
}

boolean isFloorBlock(BlockState state) {
    return Registries.BLOCK.getId(state.getBlock()).toString().equals(options.floorBlockId());
}

/** 这个格子现在能不能放地板：空气/可替换，或无碰撞的液体。 */
boolean isFloorCandidate(ClientWorld w, BlockPos pos) {
    if (pos == null) return false;
    BlockState state = w.getBlockState(pos);
    if (isFloorBlock(state)) return false;
    boolean openLiquid = !state.getFluidState().isEmpty()
        && state.getCollisionShape(w, pos).isEmpty();
    return state.isAir() || state.isReplaceable() || openLiquid;
}

double breakRange() {
    return Math.min(options.reach(), MAX_REACH);
}

double placeRange() {
    return Math.min(options.reach(), MAX_REACH);
}

boolean reachable(ClientPlayerEntity p, BlockPos pos, double range) {
    return distanceToBlock(p.getEyePos(), pos) <= range;
}

static double distanceToBlock(Vec3d eye, BlockPos pos) {
    double x = MathHelper.clamp(eye.x, pos.getX(), pos.getX() + 1);
    double y = MathHelper.clamp(eye.y, pos.getY(), pos.getY() + 1);
    double z = MathHelper.clamp(eye.z, pos.getZ(), pos.getZ() + 1);
    return eye.distanceTo(new Vec3d(x, y, z));
}

static int coord(Axis axis, BlockPos pos) {
    return axis == Axis.X ? pos.getX() : pos.getZ();
}

// ==================== 挖掘 ====================

void mineBlock(ClientPlayerEntity p, ClientWorld w, BlockPos pos) {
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

void handleLook(ClientPlayerEntity p, BlockPos pos) {
    if (lookTicks % 10 != 0) {
        lookTicks++;
        return;
    }
    lookTicks++;
    look(p, Vec3d.ofCenter(pos));
}

int breakLimit(ClientPlayerEntity p, ClientWorld w, BlockState state, BlockPos pos) {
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

static final int NOT_FOUND = -1;
static final int ONLY_WORN_TOOLS = -2;

int bestTool(ClientPlayerEntity p, BlockState state) {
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

boolean isWorn(ItemStack stack) {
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

boolean select(ClientPlayerEntity p, int index) {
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

int freeHotbarSlot(ClientPlayerEntity p) {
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

void setYaw(ClientPlayerEntity p) {
    float yaw = switch (face.axis()) {
        case X -> face.dir() > 0 ? -90f : 90f;
        case Z -> face.dir() > 0 ? 0f : 180f;
    };
    p.setYaw(yaw);
}

void look(ClientPlayerEntity p, Vec3d target) {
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

static Direction facingSide(Vec3d eye, BlockPos pos) {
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
    abstract void afterProgress();
    abstract void pause(String reason);
}
