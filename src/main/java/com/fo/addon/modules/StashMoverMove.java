package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.PeerMessageLogic;
import com.fo.addon.utils.StashMoveLogic;
import com.fo.addon.utils.StashMoveLogic.BoxSide;
import com.fo.addon.utils.StashChestSpotLogic;
import com.fo.addon.utils.StashPearlLogic;
import com.fo.addon.utils.StashStats;
import com.fo.addon.utils.FoSectionSetting;
import com.fo.addon.utils.StashStatsSetting;
import com.fo.addon.utils.StringMapSetting;
import com.fo.addon.utils.TeleportFloodDetector;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.entity.player.SendMovementPacketsEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BlockPosSetting;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringListSetting;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.AbstractSignBlock;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.registry.Registries;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

public abstract class StashMoverMove extends StashMoverAntiStuck {
    protected StashMoverMove(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/**
 * ① 校正站位（V6.7p3，用户口径）：被拉过来后先走离气泡柱/活板门，
 * 站到最近的实心安全格，确认没踩在水柱或活板门上。
 */
void trioSettle() {
    BlockPos stand = trioTrapdoor();
    if (stand == null || stand.equals(BlockPos.ORIGIN)) {
        enterStuck("请先设置" + zoneName() + "的活板门位置");
        return;
    }
    faceColumn();
    // V6.7p8：这里只处理「人就在柱子附近」的情况，不把远处的人硬拽过来
    //（启动时可能站在珍珠箱/存储箱旁，先走去柱子毫无意义；投掷阶段才需要站位）。
    Vec3d t = Vec3d.ofCenter(stand);
    double dist = Math.hypot(t.x - mc.player.getX(), t.z - mc.player.getZ());
    if (dist > 8.0) {
        setTrioState(TrioState.RESTOCK, "离柱子 " + Math.round(dist) + " 格，先去补珍珠");
        cooldown = PACE_SETTLE_DONE;
        return;
    }
    // V6.7p10：1~8 格这段用短按键走到「柱子旁那一格中心」，不调寻路
    if (settlePosition(stand)) {
        debugMsg("[脱离] 已站到柱子旁");
        setTrioState(TrioState.RESTOCK, "已站到柱子旁，本区珍珠箱"
            + (zonePearlChest().equals(BlockPos.ORIGIN) ? "未配置" : "已配置"));
        cooldown = PACE_SETTLE_DONE;
    }
}

/**
 * 柱子旁边「该站哪一格」（V6.7p18 重写，V6.7p22 收紧为「只认正对面」）。
 *
 * <p>为什么必须正对面：门板立在自己那一格的某一侧，站对面贴到边缘也碰不到它；
 * 站侧面或门板那一侧，按住 Shift 往前贴的时候人物碰撞箱（0.6 宽）会顶到门板，
 * 走不到位 → 珍珠投不进腔室。
 *
 * <p>⚠️ V6.7p22 修掉的两个「向两旁扩展」来源：
 * <ol>
 *   <li>{@link #openLidSide} 原来按 maxX 优先判方向，南北朝向的门板会被误判成东侧 →
 *       「正对面」算成垂直侧面；</li>
 *   <li>正前方站不了时会打挑一个侧面（+100 分）甚至退回 {@link #pearlStandSpot} 的环形搜索。
 *       现在投掷阶段（{@link SettlePurpose#THROW}）**只返回正前方那一格**，站不了就返回 null，
 *       由调用方报警，不再侧站。</li>
 * </ol>
 */
BlockPos throwStandSpot(BlockPos trapdoor, SettlePurpose purpose) {
    if (mc.world == null || mc.player == null) return null;
    BlockPos water = trapdoor.down(1);
    // V6.7p24：不再只看「开启后的门板」——告示牌 / 活板门 FACING 在门关着时也能定侧。
    Direction front = throwFrontSide(trapdoor);
    if (front == null) {
        // 三个来源全读不出（不是活板门 / 形状异常 / 上方没告示牌）：
        // 脱困可以就近找一格；投掷绝不允许（宁可报警也不乱投）
        return purpose == SettlePurpose.THROW ? null : pearlStandSpot(trapdoor);
    }

    BlockPos frontSpot = frontStandSpot(trapdoor, water, front);
    if (frontSpot != null) {
        return frontSpot;
    }

    // V6.7p22：正前方站不了时**不再退回侧面**。投掷阶段直接失败；脱困阶段才允许就近站一格。
    if (purpose == SettlePurpose.THROW) return null;
    return pearlStandSpot(trapdoor);
}

/** 正前方那一格（脚与门同层或上一层）；两格都站不了返回 null。 */
BlockPos frontStandSpot(BlockPos trapdoor, BlockPos water, Direction front) {
    for (int level = 0; level <= 1; level++) {
        BlockPos p = new BlockPos(trapdoor.getX() + front.getOffsetX(),
            trapdoor.getY() + level, trapdoor.getZ() + front.getOffsetZ());
        if (p.equals(water)) continue;
        if (isStandable(p)) return p;
    }
    return null;
}

/**
 * 朝目标格中心「短按」走过去（V6.7p10，替代 1 格级的寻路）。
 *
 * <p>为什么不用 Baritone：它是按「到附近」设计的（容差大、到点会自己跳/贴边），
 * 旁边再按着前进键就是两套输入打架——用户反馈的「卡脚 → 珍珠投掷失败」就是这么来的。
 * 这里改成：面向中心 → 按 2 tick 松 2 tick → 用位移反馈判断到位/被挡，被挡就跳。
 *
 * @return 0=还在走 1=已到位 2=被挡或超时
 */
int stepToward(BlockPos target, int maxTicks) {
    return stepToward(target, maxTicks, null);
}

/**
 * 同 {@link #stepToward(BlockPos, int)}，但「到位」要同时满足 {@code arriveCheck}。
 *
 * <p>V6.7p38：投掷站位必须先过「站在门板正对面」才算到位。只按距离判会在
 * along ∈ (1.2, 1.35] 的死区里宣布成功，而贴边判定又不认，结果 2↔3 无限横跳。
 * 这里改成距离够近但判定没过时**继续朝格心顶**，顶着顶着就进 1.2 了。
 */
int stepToward(BlockPos target, int maxTicks, BooleanSupplier arriveCheck) {
    if (target == null || mc.player == null) return 2;
    Vec3d c = Vec3d.ofCenter(target);
    double dist = Math.hypot(c.x - mc.player.getX(), c.z - mc.player.getZ());
    boolean onTarget = arriveCheck == null || arriveCheck.getAsBoolean();
    if (StashMoveLogic.needsForwardNudge(dist, onTarget, STEP_ARRIVE_EPS)) {
        if (debug.get() && tick % 20 == 0) {
            info("【搬运】距离到位但还没站正，继续微调（距格心 "
                + String.format(Locale.ROOT, "%.2f", dist) + " 格）");
        }
    } else if (dist <= STEP_ARRIVE_EPS) {
        releaseStepKeys();
        return 1;
    }
    if (!target.equals(stepTarget)) {
        stepTarget = target;
        stepTicks = 0;
        stepStuckTicks = 0;
        stepPhase = 0;
        stepLastX = mc.player.getX();
        stepLastZ = mc.player.getZ();
    }

    float yaw = (float) (Math.toDegrees(Math.atan2(c.z - mc.player.getZ(), c.x - mc.player.getX())) - 90.0);
    mc.player.setYaw(yaw);                       // 决定前进方向
    turnTo(yaw, mc.player.getPitch());   // 真实转头（决定前进方向）

    boolean moved = !StashMoveLogic.isStalled(stepLastX, stepLastZ, mc.player.getX(), mc.player.getZ(), 0.02);
    stepLastX = mc.player.getX();
    stepLastZ = mc.player.getZ();
    stepStuckTicks = moved ? 0 : stepStuckTicks + 1;
    stepTicks++;

    // 被挡住：先跳（一格高的坎只能跳上去），跳几次还不行就交回去
    if (stepStuckTicks >= 8) {
        mc.options.forwardKey.setPressed(false);
        forwardHeld = false;
        mc.options.jumpKey.setPressed(true);
        if (stepStuckTicks >= 16) {
            releaseStepKeys();
            return 2;
        }
        return 0;
    }
    if (stepTicks > maxTicks) {
        releaseStepKeys();
        return 2;
    }

    boolean press;
    if (mc.player.isTouchingWater()) {
        press = true;                                 // 水里要一直按才游得动
        mc.options.jumpKey.setPressed(true);          // 气泡柱会吸人，按跳帮一把
    } else {
        stepPhase = (stepPhase + 1) % 4;
        press = stepPhase < 2;                         // 干地：按 2 tick 松 2 tick
        if (mc.options != null) mc.options.jumpKey.setPressed(false);
    }
    mc.options.forwardKey.setPressed(press);
    forwardHeld = press;
    return 0;
}

void releaseStepKeys() {
    if (mc.options != null) {
        mc.options.forwardKey.setPressed(false);
        mc.options.jumpKey.setPressed(false);
    }
    forwardHeld = false;
    stepTarget = null;
    stepTicks = 0;
    stepStuckTicks = 0;
    stepPhase = 0;
}

/**
 * 走到柱子旁并确认站位（投掷前用）。
 *
 * <p>流程：算出该站的格子 → 人还在柱子里/活板门上且门关着就先点开 → 远（>6 格）才用寻路，
 * 近处一律 {@link #stepToward} 短按过去（V6.7p10：这就是「不用 Baritone」的那一段）。
 *
 * @return true = 已站好（并记下“原位”，投完退回这里）
 */
boolean settlePosition(BlockPos trapdoorPos) {
    return settlePosition(trapdoorPos, SettlePurpose.ESCAPE);
}

boolean settlePosition(BlockPos trapdoorPos, SettlePurpose purpose) {
    if (mc.player == null) return false;
    BlockPos spot = throwStandSpot(trapdoorPos, purpose);
    if (spot == null) {
        dumpStandSpotFailure(trapdoorPos);
        if (purpose == SettlePurpose.THROW) {
            // 交给 tickThrowSequence 的「重走」计时器处理（门可能刚开、方块状态还没同步完），
            // 但无论如何都不会退到侧面投掷。
            debugMsg("【搬运】正前方站不了或读不出门板朝向，拒绝侧站投掷");
        } else {
            enterStuck("柱子周围找不到能站的实心格，请手动确认活板门坐标");
        }
        return false;
    }

    // 人还在柱子里 / 站在活板门上：门关着就先点开（否则关在 1×1 水柱里出不来）
    BlockPos feet = mc.player.getBlockPos();
    boolean onOrInColumn = feet.equals(trapdoorPos) || feet.equals(trapdoorPos.up())
        || mc.player.isTouchingWater();
    if (onOrInColumn && !trapdoorIsOpenOrAbsent(trapdoorPos)) {
        debugMsg("【搬运】人在柱子里/门边上，先打开活板门");
        realClick(trapdoorPos);
        cooldown = 10;
        return false;
    }

    Vec3d t = Vec3d.ofCenter(trapdoorPos);
    double toTrapdoor = Math.hypot(t.x - mc.player.getX(), t.z - mc.player.getZ());

    // 远距离（补完珍珠回来那种）才用寻路；1~6 格一律短按走，避免 Baritone 顶墙卡脚
    if (toTrapdoor > 6.0) {
        walkToPrecise(spot);
        if (debug.get() && tick % 40 == 0) {
            info("【搬运】距柱子 " + String.format(Locale.ROOT, "%.1f", toTrapdoor) + " 格，用寻路过去");
        }
        return false;
    }

    // V6.7p38：投掷阶段必须以「站在门板正对面」为到位条件，与贴边判定同源
    int r = stepToward(spot, 200,
        purpose == SettlePurpose.THROW ? () -> standsOnFrontSide(trapdoorPos) : null);
    if (r == 1) {
        throwSafeSpot = mc.player.getBlockPos();
        stepFailCount = 0;
        return true;
    }
    if (r == 2) {
        stepFailCount++;
        if (stepFailCount >= 5) {
            stepFailCount = 0;
            dumpStandSpotFailure(trapdoorPos);
            enterStuck("走不到柱子旁（被挡住了？）");
        } else {
            warnThrottled("走到柱子旁站位失败，重试中（第 " + stepFailCount + " 次）");
        }
    }
    return false;
}

/**
 * 人是否站在「活板门门板正对面」那一侧（XZ 投影判定，不用到格心的距离——
 * 贴边时人会朝柱心移动，距离反而变大，会在半途把人误判成走错）。
 *
 * <p>V6.7p38：站位（{@link #settlePosition}）与贴边（{@link #sneakStepToEdge}）**必须**
 * 共用本方法。p37 的两套阈值（距离 0.35 / 投影 1.2）在 along ∈ (1.2, 1.35] 留了死区，
 * 表现就是「已站到正前方」下一秒又说「不在正前方」，来回横跳且手动挪一下就好。
 */
boolean standsOnFrontSide(BlockPos trapdoor) {
    if (mc.player == null) return false;
    Direction front = throwFrontSide(trapdoor);
    if (front == null) return false;
    double dx = mc.player.getX() - (trapdoor.getX() + 0.5);
    double dz = mc.player.getZ() - (trapdoor.getZ() + 0.5);
    return StashMoveLogic.onFrontSide(dx, dz, front.getOffsetX(), front.getOffsetZ(),
        FRONT_CELL_TOLERANCE);
}

/**
 * 按住 Shift 短按前进到柱子边缘（V6.7p10，用户口径）。
 *
 * <p>只用在「已经站在柱子旁那一格中心」之后，位移最多 1 格，蹲着不会掉进柱子里；
 * 走不动就说明到边缘了，可以直接低头投。
 *
 * <p>V6.7p22：进门先确认「人就在门板正对面那一格」——不在就返回 3 让调用方重站，
 * 保证任何情况下都不会从侧面/门板侧起投。
 *
 * @return 0=还在走 1=已到边缘可投 2=踩进水里要退 3=不在活板门正对面（需重站）
 */
int sneakStepToEdge(BlockPos trapdoor, int maxTicks) {
    BlockPos water = trapdoor.down(1);
    // V6.7p38：与 settlePosition 共用 standsOnFrontSide 一个判定，
    //   两处各写一遍阈值正是 p37「子步骤 2↔3 无限横跳」的根因。
    if (!standsOnFrontSide(trapdoor)) return 3;

    sneakForThrow();
    Vec3d aim = columnAimPoint(water);
    float yaw = (float) (Math.toDegrees(Math.atan2(aim.z - mc.player.getZ(), aim.x - mc.player.getX())) - 90.0);
    mc.player.setYaw(yaw);
    turnTo(yaw, pitchTo(aim));

    if (mc.player.isTouchingWater()) {
        mc.options.forwardKey.setPressed(false);
        forwardHeld = false;
        return 2;
    }

    edgeTicks++;
    boolean moved = !StashMoveLogic.isStalled(edgeLastX, edgeLastZ, mc.player.getX(), mc.player.getZ(), 0.02);
    edgeLastX = mc.player.getX();
    edgeLastZ = mc.player.getZ();
    double hd = Math.hypot(aim.x - mc.player.getX(), aim.z - mc.player.getZ());

    // V6.7p11（照 PearlDrop 的 APPROACH）：**走不动 + 离柱心 < 1.2 格**同时满足才算「居中」，
    // 连续 6 tick 才允许投。只判「走不动」会在被箱子腿/门框挡住时误判成"到边缘了"，然后投偏。
    edgeStuckTicks = (moved ? 0 : edgeStuckTicks + 1);
    edgeCentered = StashMoveLogic.nextCenterStreak(edgeCentered, moved, hd, TRIO_CENTER_DIST);

    if (StashMoveLogic.readyToThrow(edgeCentered, TRIO_CENTER_STALL_TICKS)) {
        mc.options.forwardKey.setPressed(false);
        forwardHeld = false;
        edgeTicks = 0;
        edgeStuckTicks = 0;
        edgeCentered = 0;
        return 1;
    }
    if (edgeTicks > maxTicks) {
        mc.options.forwardKey.setPressed(false);
        forwardHeld = false;
        edgeTicks = 0;
        edgeStuckTicks = 0;
        edgeCentered = 0;
        // 超时兜底（同 PearlDrop）：够近就投，否则退回去重站
        return hd < 1.3 ? 1 : 2;
    }

    edgePhase = (edgePhase + 1) % 4;
    boolean press = edgePhase < 2;
    mc.options.forwardKey.setPressed(press);
    forwardHeld = press;
    return 0;
}
}
