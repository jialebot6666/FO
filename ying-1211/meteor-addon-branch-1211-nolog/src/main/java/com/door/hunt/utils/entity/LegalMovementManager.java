package com.door.hunt.utils.entity;

import com.mojang.datafixers.util.Pair;
import com.door.hunt.utils.PlayerInputUtils;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/**
 * 合法移动/旋转管理管线 (从 SlimefunHelper-1.21.1 LegalMovementManager 精简移植，Meteor 事件驱动)：
 * 模块以 MovementModifier 注册，管线在 tick 各阶段回调；支持"重要旋转"占位、tick 末快照恢复、输入修正。
 * 驱动点：TickEvent.Pre(snapshot+preTick+applyPreTickModify) / InputMixin(Input.tick RETURN → postInputTick)
 *        / SendMovementPacketsEvent.Pre(applyBeforeMovementPacketModify) / TickEvent.Post(postModify+restore)。
 */
public class LegalMovementManager {
    public static final int PRIORITY_LOW = -100000;
    public static final int PRIORITY_COMMON = 0;
    public static final int PRIORITY_HIGH = 100000;
    public static final int PRIORITY_HIGHEST = 10000000;
    public static final int PRIORITY_MONITOR = Integer.MAX_VALUE - 1;

    public interface MovementModifier {
        default int priority() {
            return 0;
        }

        default void preTick() {}

        default void applyPreTickModify() {}

        default void applyAfterInputTick() {}

        default void applyBeforeTravelTick() {}

        default void applyAfterTravelTick() {}

        default void applyBeforeInputPacketModify() {}

        default void applyBeforeMovementPacketModify() {}

        /** 返回 false 表示从管线移除 */
        default boolean postModify(boolean enabledThisTick) {
            return true;
        }
    }

    private static final LegalMovementManager INSTANCE = new LegalMovementManager();
    private static final MinecraftClient mc = MinecraftClient.getInstance();

    public static LegalMovementManager get() {
        return INSTANCE;
    }

    private final List<MovementModifier> modifiers = new ArrayList<>();
    private final List<MovementModifier> currentTick = new ArrayList<>();
    private final Deque<Pair<Float, Float>> importantRotation = new ArrayDeque<>();

    public EntityMovementStatus<ClientPlayerEntity> playerStatus;
    private boolean moveFix = false;
    private boolean resetPos = false;
    private boolean resetRot = false;

    public void addMovementModifier(MovementModifier m) {
        int p = m.priority();
        int index = 0;
        while (index < modifiers.size() && modifiers.get(index).priority() <= p) {
            index++;
        }
        modifiers.add(index, m);
    }

    public void removeMovementModifier(MovementModifier m) {
        modifiers.remove(m);
    }

    // ===== 阶段钩子 =====

    public void onTickPre() {
        ClientPlayerEntity player = mc.player;
        if (player == null) return;
        playerStatus = new EntityMovementStatus<>(player);
        currentTick.clear();
        importantRotation.clear();
        moveFix = false;
        resetPos = false;
        resetRot = false;
        for (MovementModifier m : modifiers) {
            currentTick.add(m);
            m.preTick();
            m.applyPreTickModify();
        }
    }

    /** Input.tick RETURN：输入修正 + applyAfterInputTick */
    public void onPostInputTick() {
        ClientPlayerEntity player = mc.player;
        if (player == null) return;
        if (moveFix) {
            PlayerInputUtils.Input input = PlayerInputUtils.of(player);
            input = PlayerInputUtils.tryCorrectMovementInput(input, playerStatus.yaw, player.getYaw());
            input.applyInput(player);
        }
        for (MovementModifier m : currentTick) {
            m.applyAfterInputTick();
        }
    }

    public void onSendMovementPre() {
        for (MovementModifier m : currentTick) {
            m.applyBeforeMovementPacketModify();
        }
    }

    public void onTickPost() {
        Iterator<MovementModifier> iter = currentTick.iterator();
        while (iter.hasNext()) {
            MovementModifier m = iter.next();
            if (!m.postModify(true)) {
                modifiers.remove(m);
            }
        }
        if (resetPos && playerStatus != null) playerStatus.restorePos();
        if (resetRot && playerStatus != null) playerStatus.restoreRotation();
        currentTick.clear();
    }

    // ===== 旋转占位/恢复 =====

    public void pushImportantRotation(boolean hasPitch, boolean hasYaw) {
        if (!hasPitch && !hasYaw) return;
        importantRotation.addLast(Pair.of(
                hasPitch ? mc.player.getPitch() : null, hasYaw ? mc.player.getYaw() : null));
    }

    public boolean hasImportantRotation() {
        return !importantRotation.isEmpty();
    }

    public boolean hasImportantPitch() {
        for (Pair<Float, Float> pair : importantRotation) {
            if (pair.getFirst() != null) return true;
        }
        return false;
    }

    public boolean hasImportantYaw() {
        for (Pair<Float, Float> pair : importantRotation) {
            if (pair.getSecond() != null) return true;
        }
        return false;
    }

    public void markForMoveFix() {
        moveFix = true;
    }

    public void markForResetPos() {
        resetPos = true;
    }

    public void markForResetRot() {
        resetRot = true;
    }
}
