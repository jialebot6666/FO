package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.WindBurstMergeLogic;
import com.fo.addon.utils.WindBurstMergeLogic.Pull;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.AnvilScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

public abstract class FOWindBurstOutput extends FOWindBurstAnvil {
    protected FOWindBurstOutput(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 输出箱：送风爆 III ====================

void tickOutputGo() {
    if (!isContainerBlock(outputPos)) {
        state = State.SCAN;
        return;
    }
    if (!requireReach(outputPos, "输出箱")) return;
    openBlock(outputPos);
    state = State.OUTPUT_OPEN;
    waitTicks = 0;
    openRetries = 0;
    pendingSlot = -1;
    pendingTicks = 0;
}

void tickOutputOpen() {
    if (isStorageOpen()) {
        state = State.OUTPUT_PUT;
        return;
    }
    if (++waitTicks > OPEN_TIMEOUT) {
        if (++openRetries > OPEN_RETRIES) {
            fail("打不开输出箱（可能被挡住了）");
            return;
        }
        openBlock(outputPos);
        waitTicks = 0;
    }
}

void tickOutputPut() {
    ScreenHandler handler = handler();
    if (!isStorageOpen() || handler == null) {
        state = State.PLAN;
        return;
    }
    if (pendingSlot >= 0) {
        ItemStack still = mc.player.getInventory().getStack(pendingSlot);
        if (pureWindBurstLevel(still) == 3) {
            if (++pendingTicks > SYNC_TIMEOUT) {
                closeScreen();
                fail("风爆 III 书放不进输出箱（可能满了）");
                return;
            }
            return;
        }
        pendingSlot = -1;
    }
    int idx = findInventoryBook(3);
    if (idx < 0) {
        closeScreen();
        state = State.PLAN;
        return;
    }
    quickMove(playerSlotId(handler, idx));
    pendingSlot = idx;
    pendingTicks = 0;
    actionWait = 2;
}

// ==================== 输入箱：余书放回 ====================

void tickReturnGo() {
    if (!isContainerBlock(inputPos)) {
        state = State.SCAN;
        return;
    }
    if (!requireReach(inputPos, "输入箱")) return;
    openBlock(inputPos);
    state = State.RETURN_OPEN;
    waitTicks = 0;
    openRetries = 0;
    pendingSlot = -1;
    pendingTicks = 0;
}

void tickReturnOpen() {
    if (isStorageOpen()) {
        state = State.RETURN_PUT;
        return;
    }
    if (++waitTicks > OPEN_TIMEOUT) {
        if (++openRetries > OPEN_RETRIES) {
            fail("打不开输入箱（可能被挡住了）");
            return;
        }
        openBlock(inputPos);
        waitTicks = 0;
    }
}

void tickReturnPut() {
    ScreenHandler handler = handler();
    if (!isStorageOpen() || handler == null) {
        handleNoWork();
        return;
    }
    if (pendingSlot >= 0) {
        int lv = pureWindBurstLevel(mc.player.getInventory().getStack(pendingSlot));
        if (lv == 1 || lv == 2) {
            if (++pendingTicks > SYNC_TIMEOUT) {
                closeScreen();
                fail("余书放不回输入箱（可能满了）");
                return;
            }
            return;
        }
        pendingSlot = -1;
    }
    int idx = findInventoryLeftoverBook();
    if (idx < 0) {
        closeScreen();
        handleNoWork();
        return;
    }
    quickMove(playerSlotId(handler, idx));
    pendingSlot = idx;
    pendingTicks = 0;
    actionWait = 2;
}

// ==================== 补经验 ====================

void beginXpReplenish() {
    if (xpSource.get() != XpSource.KILL_AURA) return;
    if (!enableKillAura()) {
        fail("找不到杀戮光环模块，没法补经验");
        return;
    }
    info("等级不够（需要 %d 级），已开杀戮光环补经验", neededCost);
    state = State.XP_KILL;
}

void tickXpKill() {
    if (mc.player.experienceLevel >= neededCost) {
        releaseKillAura();
        state = State.ANVIL_GO;
        return;
    }
    if (killAuraOwned) {
        KillAura ka = Modules.get().get(KillAura.class);
        if (ka != null && !ka.isActive()) ka.toggle();
    }
}
}
