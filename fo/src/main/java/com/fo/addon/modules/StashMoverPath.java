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

public abstract class StashMoverPath extends StashMoverUtil {
    protected StashMoverPath(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** 开箱的有效距离（眼睛到方块中心，单位格）。超过就先寻路靠近，绝不隔空点。 */

/**
 * 统一的“走过去”入口（V6.7p5）。
 *
 * <p>旧实现在自动搜索 / 单箱 / 存储箱等分支里<b>每 tick 裸调 moveTo</b>，Baritone 会每 tick
 * 重新计算路径（等于永远走不完），表现就是“人站着不动、箱子离远一点就永远点不开”。
 * 这里加守卫：同一目标正在走就不重复下发；走太久没到才重设，最多 2 次。
 */
/**
 * 精确走到某个点（V6.7p8）。
 *
 * <p>和 {@link #pathTo} 的区别：这里用 {@code moveToPrecise}（站位要准，比如柱子旁的岸边格），
 * 并且**目标一变就先停掉旧路径**——否则「刚走完珍珠箱、又要走去柱子」时会继续沿着上一条路跑。
 * 同一目标不重复下发，Baritone 自己停下来时隔 20 tick 再试。
 */
void walkToPrecise(BlockPos pos) {
    if (pos == null || pos.equals(BlockPos.ORIGIN)) return;
    if (!pos.equals(pathTarget)) {
        pathTarget = pos;
        // 这条路径不走 pathTo，目标类型标记清零：之后同坐标若要改用 pathTo 的两种目标，
        // 必须能重新下发一次（否则会被「同目标不重复下发」挡住）。
        pathGoal = null;
        pathStartTick = tick;
        pathToSince = tick;
        pathRetries = 0;
        if (PathManagers.get().isPathing()) PathManagers.get().stop();
        PathManagers.get().moveToPrecise(pos);
        return;
    }
    // 同一个目标走太久还没到 → 别再无限重试，直接报出来
    if (tick - pathToSince > 400) {
        enterStuck("走位超时（20 秒没到），请检查路是否被堵");
        return;
    }
    if (!PathManagers.get().isPathing() && tick - pathStartTick > 20) {
        pathStartTick = tick;
        PathManagers.get().moveToPrecise(pos);
    }
}

/** 清掉「当前寻路目标」（连同它的目标类型一起清，避免下一次同坐标沿用旧类型）。 */
void clearPathTarget() {
    pathTarget = null;
    pathGoal = null;
    resetApproachTimer();
}

void applyGoal(BlockPos pos, PathGoal goal) {
    if (goal == PathGoal.PRECISE) {
        PathManagers.get().moveToPrecise(pos);
    } else {
        PathManagers.get().moveToNear(pos, 1);
    }
}

void pathTo(BlockPos pos, PathGoal goal) {
    if (pos == null || pos.equals(BlockPos.ORIGIN)) return;
    // 目标坐标或「目标类型」任一变化都要重新下发：否则同坐标换目标类型时，
    // 会被下面这条「同目标不重复下发」的守卫直接吞掉。
    if (!pos.equals(pathTarget) || pathGoal != goal) {
        pathTarget = pos;
        pathGoal = goal;
        pathStartTick = tick;
        pathRetries = 0;
        if (PathManagers.get().isPathing()) PathManagers.get().stop();
        applyGoal(pos, goal);
        return;
    }
    if (PathManagers.get().isPathing()) {
        // 走太久还没到（可能被卡住/目标不可达）→ 重设目标
        if (tick - pathStartTick > 240 && pathRetries < 2) {
            pathRetries++;
            pathStartTick = tick;
            PathManagers.get().stop();
            applyGoal(pos, goal);
            debugMsg("寻路超时，重设目标（第 " + pathRetries + " 次）");
        }
        return;
    }
    // Baritone 自己停下了 → 隔 20 tick 再试一次，避免每 tick 重算
    if (tick - pathStartTick > 20) {
        pathStartTick = tick;
        applyGoal(pos, goal);
    }
}

/**
 * 眼睛到方块**包围盒**的距离（V6.7p28，与服务端同一口径）。
 *
 * <p>服务端 {@code PlayerEntity.canInteractWithBlockAt} 用的是
 * {@code new Box(blockPos).squaredMagnitude(eyePos)}，不是「到方块中心」——
 * 角落/斜向时两者能差 1 格以上，按中心算会误判成「够得着」。
 */
double eyeBoxDistance(BlockPos pos) {
    if (mc.player == null || pos == null) return Double.MAX_VALUE;
    return Math.sqrt(new Box(pos).squaredMagnitude(mc.player.getEyePos()));
}

/** 站在某个落脚点上时，眼睛到箱子包围盒的距离（选落脚点时预筛用）。 */
double eyeBoxDistanceAt(BlockPos feet, BlockPos chest) {
    Vec3d eye = new Vec3d(feet.getX() + 0.5, feet.getY() + 1.62, feet.getZ() + 0.5);
    return Math.sqrt(new Box(chest).squaredMagnitude(eye));
}

/** 现在这一格够不够得着（眼睛到包围盒 ≤ 「开箱距离」设置）。 */
boolean canOpenFromHere(BlockPos pos) {
    return eyeBoxDistance(pos) <= openReach.get();
}
}
