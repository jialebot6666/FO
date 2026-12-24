package com.fo.addon.modules;

import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.Debug;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoodType;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.NearestBoxLogic;
import com.fo.addon.utils.NukerMoveLogic;
import com.fo.addon.utils.NukerSphericalLogic;
import com.fo.addon.utils.OpenBoxRetryLogic;
import com.fo.addon.utils.StandSpotLogic;
import com.fo.addon.utils.StoreOpenLogic;
import com.fo.addon.utils.StoreSlotLogic;
import com.fo.addon.utils.SupplyFingerprintLogic;
import meteordevelopment.meteorclient.events.entity.player.BlockBreakingCooldownEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.pathing.BaritoneUtils;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.*;

public abstract class AutoMineSandStore extends AutoMineSandSupply {
    protected AutoMineSandStore(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void goToStore() {
    // V4.15: 改用"名字已同步的最近盒"选存沙盒（对齐 V4.14 提交意图），
    // 不再用 findOtherShulker 的扫描顺序首盒（可能横穿沙漠 / 误存补给盒）。
    BlockPos box = findNearestStoreBox();
    if (box == null) {
        info("没有可用的存沙潜影盒（都已满或打不开），模块停止");
        toggle();
        return;
    }
    storeBoxPos = box;
    openRetryCount = 0;
    info("前往存沙潜影盒");
    PathManagers.get().stop();
    state = State.GOING_STORE;
    // V4.16: 优先走到盒子旁的站立点（带 Y），Y 轴不再被忽略——
    // 旧 GoalXZ(ignoreY) 只给 xz，盒子在沙丘顶/坑里时 3D 到达判定永远不满足、开盒也够不到。
    // 找不到站立点（如盒子浮空）才退化为 GoalXZ。
    storeGoal = findStandSpot(box);
    storeGoalIgnoreY = storeGoal == null;
    PathManagers.get().moveTo(storeGoal != null ? storeGoal : box, storeGoalIgnoreY);
}

void tickGoingStore() {
    if (storeBoxPos == null) { state = State.MINING; return; }
    // V4.19: 到达判定 = 玩家中心在站立点格 1 格内（紧贴盒子旁），不再用"盒子 3 格"——
    // 3 格判定让玩家停在盒子 2-3 格处够不到开盒，陷入抬头重试循环。
    if (storeGoal == null || mc.player.getBlockPos().getSquaredDistance(storeGoal) > 6 * 6) {
        // 站立点失效（到达过/被破坏/离太远）时重新计算，保证目标始终带 Y
        storeGoal = findStandSpot(storeBoxPos);
        storeGoalIgnoreY = storeGoal == null;
    }
    boolean atStand = storeGoal != null
        ? mc.player.squaredDistanceTo(
            storeGoal.getX() + 0.5, storeGoal.getY() + 0.5, storeGoal.getZ() + 0.5) <= 1.0
        : mc.player.getBlockPos().isWithinDistance(storeBoxPos, 3); // 盒子浮空无站立点，退化3格判定
    if (atStand) {
        PathManagers.get().stop();
        state = State.OPEN_STORE;
        waitingShulkerOpen = true;
        shulkerWaitTimer = 0;
        storeTickCounter = 0;   // V4.14: 每次开盒重置同步计数（修复第二次开盒跳过同步等待）
        openRetryCount = 0;
        openShulker(storeBoxPos);
    } else if (!PathManagers.get().isPathing()) {
        // 不在站立点且没在寻路才重新指路（被攻击打断后自动续上）；V4.19: 精确寻路到站立点格内
        if (storeGoal != null) {
            PathManagers.get().moveToPrecise(storeGoal);
        } else {
            PathManagers.get().moveTo(storeBoxPos, true);
        }
    }
}

void tickOpenStore() {
    // V4.15: 对齐补给侧 tickOpenSupply——开盒超时原地重试（RETRY_OPEN）不回 MINING，
    // 修复存沙侧"超时回挖矿 → 背包仍满 → goToStore → 重新指路转头 → 再失败"的自转死循环。
    // 与补给侧区别：存沙盒可换，failLimit 用有限值（3），连续失败到顶标记该盒
    // 打不开（unopenableBoxes）→ 换下一个存沙盒，而不是无脑回挖矿。
    boolean screenOpen = mc.currentScreen instanceof ShulkerBoxScreen;
    if (screenOpen) storeTickCounter++; else shulkerWaitTimer++;
    switch (StoreOpenLogic.decide(screenOpen, storeTickCounter, 3,
            waitingShulkerOpen, shulkerWaitTimer, 40, openRetryCount, 3)) {
        case SYNC_WAIT, WAIT_OPEN -> { }
        case PROCEED -> { openRetryCount = 0; doStore(); }
        case RETRY_OPEN -> {
            openRetryCount++;
            shulkerWaitTimer = 0;
            waitingShulkerOpen = true;
            if (storeBoxPos != null) openShulker(storeBoxPos);
        }
        case GIVE_UP -> {
            // 连续开盒失败：标记该盒打不开，换下一个存沙盒
            if (storeBoxPos != null) unopenableBoxes.add(storeBoxPos.toImmutable());
            info("存沙盒打不开，换下一个");
            closeScreen();
            goToStore();
        }
    }
}

void doStore() {
    ScreenHandler sh = mc.player.currentScreenHandler;
    if (sh == null) return;
    int rows = 3; // 潜影盒固定 3 行
    int playerFirst = rows * 9;   // 27
    int playerLast = rows * 9 + 35; // 62

    // 兜底卡住检测：服务器拒绝 QUICK_MOVE 时槽位回写仍有沙（同步判满漏掉的服务端真相）
    if (storeStuckSlot >= playerFirst && storeStuckSlot <= playerLast) {
        ItemStack s = sh.getSlot(storeStuckSlot).getStack();
        if (!s.isEmpty() && isSandItem(s)) {
            storeStuckTicks++;
            if (storeStuckTicks > 20) {
                if (storeBoxPos != null) fullStoreBoxes.add(storeBoxPos.toImmutable());
                info("存沙盒已满，寻找下一个");
                storeStuckSlot = -1;
                storeStuckTicks = 0;
                closeScreen();
                goToStore();
            }
            return;
        }
        storeStuckSlot = -1;
        storeStuckTicks = 0;
    }

    // V4.14: miku 式同步判满——搬之前先读盒槽快照，装不下立即换盒，
    // 不再依赖"点击后等 20 tick 卡住"的慢机制。
    // V4.21: 一组一组存——每 tick 只搬一组沙（上限 1），QUICK_MOVE 包节流：
    // 一次批量 27 组瞬间发出容易被服务器吞包/触发反作弊丢沙；
    // 配合上方 storeStuckSlot 回写等待（服务端回写前不搬下一组），
    // 天然每组间隔 ≥1 tick，一盒打开期间持续搬，全部搬完才关盒。
    // 只搬沙（isSandItem 过滤），杜绝 miku 把其他物品也存进去的 bug。
    int moved = 0;
    for (int s = playerFirst; s <= playerLast && moved < 1; s++) {
        ItemStack stack = sh.getSlot(s).getStack();
        if (stack.isEmpty() || !isSandItem(stack)) continue;
        if (stack.getCount() < 64) continue; // V4.23: 不满一组不存——零头沙留在背包，挖沙时自动合并攒满一组再存
        if (StoreSlotLogic.findSandTargetSlot(boxCounts(sh), boxIsSand(sh), 64, stack.getCount()) == -1) {
            // 盒子对沙已满：立即换盒（旧逻辑要白等 20 tick）
            if (storeBoxPos != null) fullStoreBoxes.add(storeBoxPos.toImmutable());
            info("存沙盒已满，寻找下一个");
            storeStuckSlot = -1;
            storeStuckTicks = 0;
            closeScreen();
            goToStore();
            return;
        }
        quickMove(s);
        storeStuckSlot = s;
        moved++;
    }
    if (moved == 0) {
        // 没沙了，存完（moved>0 但到上限时不关盒，下一 tick 继续搬）
        storeStuckSlot = -1;
        storeStuckTicks = 0;
        closeScreen();
        state = State.MINING;
        info("存沙完成");
    }
}
}
