package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.WindBurstMergeLogic;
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

public abstract class FOWindBurstInput extends FOWindBurstScan {
    protected FOWindBurstInput(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 输入箱：拿书 ====================

void tickInputGo() {
    if (!isContainerBlock(inputPos)) {
        state = State.SCAN;
        return;
    }
    if (!requireReach(inputPos, "输入箱")) return;
    openBlock(inputPos);
    state = State.INPUT_OPEN;
    waitTicks = 0;
    openRetries = 0;
}

void tickInputOpen() {
    if (isStorageOpen()) {
        snapshotInput();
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

/** 打开输入箱后：箱里所有纯风爆书（I / II / III）全拿进背包，把潜影盒清空（空盒后喷盒机会喷出装满风爆 I 的新潜影盒）。 */
void snapshotInput() {
    ScreenHandler handler = handler();
    if (handler == null) {
        state = State.PLAN;
        return;
    }
    int containerSlots = Math.max(0, handler.slots.size() - 36);
    int[] levels = new int[containerSlots];
    for (int i = 0; i < containerSlots; i++) {
        levels[i] = pureWindBurstLevel(handler.getSlot(i).getStack());
    }
    int[] box = WindBurstMergeLogic.countLevels(levels);
    int total = box[1] + box[2] + box[3];
    pullSlots.clear();
    pullIndex = 0;
    pendingSlot = -1;
    pendingTicks = 0;

    if (total == 0) {
        // 盒子已经空了：先等一小会儿，看喷盒机有没有喷出装满风爆 I 的新潜影盒
        closeScreen();
        inputCheckedEmpty = true;
        if (!emptyRetried) {
            emptyRetried = true;
            waitTicks = EMPTY_RETRY_TICKS;
            state = State.WAIT;
        } else {
            state = State.PLAN;
        }
        return;
    }
    int room = freeSlots();
    if (room <= 0) {
        closeScreen();
        fail("背包没有空位，清空不了输入箱");
        return;
    }
    pullSlots.addAll(WindBurstMergeLogic.pickAllBooks(levels, room));
    if (pullSlots.isEmpty()) {
        inputCheckedEmpty = true;
        closeScreen();
        state = State.PLAN;
        return;
    }
    inputCheckedEmpty = false;
    emptyRetried = false;
    state = State.INPUT_TAKE;
}

void tickInputTake() {
    ScreenHandler handler = handler();
    if (!isStorageOpen() || handler == null) {
        state = State.PLAN;
        return;
    }
    if (pendingSlot >= 0) {
        ItemStack still = handler.getSlot(pendingSlot).getStack();
        if (!still.isEmpty()) {
            if (++pendingTicks > SYNC_TIMEOUT) {
                closeScreen();
                fail("背包没空位，输入箱里的书取不出来");
                return;
            }
            return;
        }
        pendingSlot = -1;
    }
    if (pullIndex >= pullSlots.size()) {
        closeScreen();
        state = State.PLAN;
        return;
    }
    int slot = pullSlots.get(pullIndex++);
    if (slot < 0 || slot >= handler.slots.size()) return;
    if (pureWindBurstLevel(handler.getSlot(slot).getStack()) <= 0) return;
    quickMove(slot);
    pendingSlot = slot;
    pendingTicks = 0;
    actionWait = 2;
}

// ==================== 铁砧：合成 ====================

void tickAnvilGo() {
    if (anvilPos == null) {
        state = State.SCAN;
        return;
    }
    BlockState st = mc.world.getBlockState(anvilPos);
    if (!isAnvil(st)) {
        if (st.isAir()) {
            if (!autoReplaceAnvil.get()) {
                fail("铁砧被打坏了（自动补放已关闭）");
                return;
            }
            placeAttempts = 0;
            placeClicked = false;
            state = State.ANVIL_PLACE;
            return;
        }
        fail("铁砧原来的位置被别的方块占了");
        return;
    }

    int[] inv = countInventoryBooks();
    int level = WindBurstMergeLogic.pairToMerge(inv);
    if (level == 0) {
        state = State.PLAN;
        return;
    }
    mergeLevel = level;
    int[] slots = findInventoryBookSlots(level);
    if (slots == null) {
        state = State.PLAN;
        return;
    }
    if (!requireReach(anvilPos, "铁砧")) return;

    // 预检：先在影子铁砧界面里算这次要花几级，不够就先去补经验（不把书放进真铁砧）
    int cost = previewCost(mc.player.getInventory().getStack(slots[0]),
        mc.player.getInventory().getStack(slots[1]));
    if (cost > mc.player.experienceLevel) {
        neededCost = cost;
        beginXpReplenish();
        return;
    }

    bookInvA = slots[0];
    bookInvB = slots[1];
    openBlock(anvilPos);
    state = State.ANVIL_OPEN;
    waitTicks = 0;
    openRetries = 0;
}

/** 用影子铁砧界面（syncId -1，不发给服务端）预算两本书合成的经验等级花费。 */
int previewCost(ItemStack a, ItemStack b) {
    if (mc.player == null || a == null || b == null) return 0;
    AnvilScreenHandler dummy = new AnvilScreenHandler(-1, mc.player.getInventory());
    dummy.getSlot(AnvilScreenHandler.INPUT_1_ID).setStack(a.copy());
    dummy.getSlot(AnvilScreenHandler.INPUT_2_ID).setStack(b.copy());
    dummy.updateResult();
    return dummy.getLevelCost();
}
}
