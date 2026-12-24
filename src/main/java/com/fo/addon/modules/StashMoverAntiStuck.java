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

public abstract class StashMoverAntiStuck extends StashMoverPath {
    protected StashMoverAntiStuck(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void startAntiStuck() {
    antiStuckTicks = 0;
    antiStuckCount++;
    releaseMovementKeys();
    PathManagers.get().stop();
    clearPathTarget();
    warning("检测到频繁传送（5 秒内 " + teleportFlood.count(System.currentTimeMillis())
        + " 次相对校正，已忽略 " + ignoredTeleports + " 次整坐标传送），判定卡脚，开始脱困");
    info("卡住：请手动检查站位");
    ignoredTeleports = 0;
    if (debug.get()) {
        info("【搬运】第 " + antiStuckCount + " 次，状态=" + trioState + "，在水里="
            + (mc.player.isTouchingWater() ? "是" : "否") + "，碰撞=" + mc.player.horizontalCollision);
    }
}

/**
 * 「合法场景」判定（V6.7p38）：被珍珠拉着走、刚落地等区块、正在投掷序列里，
 * 这三段本来就会持续收到位置校正包，不该判卡脚。
 *
 * <p>真卡住时这几个状态各自的超时（投掷重走 / 等待超时 / 看门狗）会先报警，不会漏。
 * ⚠️ 刻意**不**跳过 {@code SETTLE}：p19 那次「被拉到活板门下面出不来」正是发生在 SETTLE。
 */
boolean inLegitTeleportPhase() {
    if (mode.get() == Mode.TRIO) {
        return trioState == TrioState.WAIT_TELEPORT || trioState == TrioState.ARRIVE_WAIT
            || trioState == TrioState.THROW;
    }
    if (mode.get() == Mode.MOVER) {
        return moverState == MoverState.WAIT_TELEPORT || moverState == MoverState.ARRIVE_WAIT
            || moverState == MoverState.THROW;
    }
    return false;
}

/** 防卡流程：等 20 tick 稳住 → 找最近的安全落脚点 → 寻路过去。 */
void tickAntiStuck() {
    antiStuckTicks++;
    if (antiStuckTicks < ANTI_STUCK_SETTLE_TICKS) return;

    BlockPos safe = findAntiStuckSpot();
    if (safe != null) {
        info("尝试移动到附近的安全位置");
        pathTarget = safe;
        pathStartTick = tick;
        pathToSince = tick;
        pathRetries = 0;
        PathManagers.get().stop();
        PathManagers.get().moveToPrecise(safe);
    } else {
        warning("附近 5 格内找不到能站的格子，请手动处理");
    }

    antiStuckTicks = -1;
    antiStuckCooldownUntil = System.currentTimeMillis() + ANTI_STUCK_COOLDOWN_MS;
    teleportFlood.clear();
    antiStuckPending = false;
    cooldown = PACE_STEP;
}

/**
 * 找最近的安全落脚点（脚下实心、身体两格无碰撞、不在流体里）。
 *
 * <p>先在原地上下试，再逐圈向外扩到 5 格——和 ZenithProxy 的 `findSafePosition` 一个思路。
 */
BlockPos findAntiStuckSpot() {
    BlockPos base = mc.player.getBlockPos();
    int[] dyOrder = {0, -1, 1, -2, 2, -3, 3};
    for (int r = 1; r <= 5; r++) {
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                for (int dy : dyOrder) {
                    BlockPos p = base.add(dx, dy, dz);
                    if (isStandable(p)) return p;
                }
            }
        }
    }
    return null;
}
}
