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

public abstract class FOWindBurstAnvil extends FOWindBurstInput {
    protected FOWindBurstAnvil(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void tickAnvilOpen() {
    if (anvilHandler() != null) {
        state = State.ANVIL_PUT;
        actionWait = 1;
        return;
    }
    if (++waitTicks > OPEN_TIMEOUT) {
        if (++openRetries > OPEN_RETRIES) {
            fail("打不开铁砧（可能被挡住了）");
            return;
        }
        if (anvilPos != null && isAnvil(mc.world.getBlockState(anvilPos))) {
            openBlock(anvilPos);
            waitTicks = 0;
        } else {
            state = State.ANVIL_GO;
        }
    }
}

void tickAnvilPut() {
    AnvilScreenHandler anvil = anvilHandler();
    if (anvil == null) {
        state = State.ANVIL_GO;
        return;
    }
    ItemStack left = anvil.getSlot(AnvilScreenHandler.INPUT_1_ID).getStack();
    if (left.isEmpty()) {
        int idx = findInventoryBook(mergeLevel);
        if (idx < 0) {
            closeScreen();
            state = State.PLAN;
            return;
        }
        bookInvA = idx;
        quickMove(playerSlotId(anvil, idx));
        actionWait = 2;
        return;
    }
    ItemStack right = anvil.getSlot(AnvilScreenHandler.INPUT_2_ID).getStack();
    if (right.isEmpty()) {
        int idx = findInventoryBook(mergeLevel);
        if (idx < 0) {
            closeScreen();
            state = State.PLAN;
            return;
        }
        bookInvB = idx;
        quickMove(playerSlotId(anvil, idx));
        actionWait = 2;
        return;
    }
    if (pureWindBurstLevel(left) != mergeLevel || pureWindBurstLevel(right) != mergeLevel) {
        beginRecall("铁砧里的书不对，已停止（可能被别的操作动过）");
        return;
    }
    state = State.ANVIL_CHECK;
}

void tickAnvilCheck() {
    AnvilScreenHandler anvil = anvilHandler();
    if (anvil == null) {
        state = State.ANVIL_GO;
        return;
    }
    ItemStack left = anvil.getSlot(AnvilScreenHandler.INPUT_1_ID).getStack();
    ItemStack right = anvil.getSlot(AnvilScreenHandler.INPUT_2_ID).getStack();
    if (left.isEmpty() || right.isEmpty()) {
        if (stateTicks > SYNC_TIMEOUT) state = State.ANVIL_PUT;
        return;
    }

    int expect = WindBurstMergeLogic.mergeResult(mergeLevel, mergeLevel);
    if (expect == 0) {
        beginRecall("风爆书等级不对，无法继续合成");
        return;
    }
    ItemStack result = anvil.getSlot(AnvilScreenHandler.OUTPUT_ID).getStack();
    if (result.isEmpty() || pureWindBurstLevel(result) != expect) {
        if (stateTicks < SYNC_TIMEOUT) return;
        beginRecall("铁砧没能合出风爆 " + levelName(expect) + "（可能过于昂贵）");
        return;
    }

    int cost = anvil.getLevelCost();
    if (cost > mc.player.experienceLevel) {
        // 预检没拦住（极少见）：先把书安全拿回背包，再补经验
        neededCost = cost;
        beginRecall(null);
        return;
    }

    quickMove(AnvilScreenHandler.OUTPUT_ID);
    actionWait = 2;
    state = State.ANVIL_TAKEN;
}

void tickAnvilTaken() {
    AnvilScreenHandler anvil = anvilHandler();
    if (anvil == null) {
        state = State.PLAN;
        return;
    }
    boolean inputsEmpty = anvil.getSlot(AnvilScreenHandler.INPUT_1_ID).getStack().isEmpty()
        && anvil.getSlot(AnvilScreenHandler.INPUT_2_ID).getStack().isEmpty();
    if (!inputsEmpty) {
        if (stateTicks > SYNC_TIMEOUT) {
            closeScreen();
            state = State.PLAN;
        }
        return;
    }
    // 同屏还有能合的一对就接着合，不来回开关界面
    int[] inv = countInventoryBooks();
    int level = WindBurstMergeLogic.pairToMerge(inv);
    if (level > 0) {
        mergeLevel = level;
        bookInvA = -1;
        bookInvB = -1;
        state = State.ANVIL_PUT;
        return;
    }
    closeScreen();
    state = State.PLAN;
}

/** 进 ANVIL_RECALL 前记下原因：null = 取完书去补经验；非 null = 取完书报这句错并停止。 */
void beginRecall(String failMessage) {
    recallFailMessage = failMessage;
    recallStep = 0;
    state = State.ANVIL_RECALL;
}

/** 用 PICKUP 点击把铁砧里两本书拿回原来那两个背包格（关界面前必须清空，否则书会掉地上）。 */
void tickAnvilRecall() {
    AnvilScreenHandler anvil = anvilHandler();
    if (anvil == null) {
        finishRecall();
        return;
    }
    ItemStack left = anvil.getSlot(AnvilScreenHandler.INPUT_1_ID).getStack();
    ItemStack right = anvil.getSlot(AnvilScreenHandler.INPUT_2_ID).getStack();
    if (recallStep == 0 && !left.isEmpty()) {
        int dest = recallDestination(bookInvA);
        if (dest < 0) {
            closeScreen();
            fail("背包没有空位，铁砧里的书拿不回来");
            return;
        }
        click(AnvilScreenHandler.INPUT_1_ID, 0, SlotActionType.PICKUP);
        click(playerSlotId(anvil, dest), 0, SlotActionType.PICKUP);
        recallStep = 1;
        actionWait = 3;
        return;
    }
    if (recallStep <= 1 && !right.isEmpty()) {
        int dest = recallDestination(bookInvB);
        if (dest < 0) {
            closeScreen();
            fail("背包没有空位，铁砧里的书拿不回来");
            return;
        }
        click(AnvilScreenHandler.INPUT_2_ID, 0, SlotActionType.PICKUP);
        click(playerSlotId(anvil, dest), 0, SlotActionType.PICKUP);
        recallStep = 2;
        actionWait = 3;
        return;
    }
    if (left.isEmpty() && right.isEmpty()) {
        closeScreen();
        finishRecall();
        return;
    }
    if (stateTicks > 60) {
        closeScreen();
        fail("把书从铁砧里拿出来失败，已停止");
    }
}

void finishRecall() {
    String message = recallFailMessage;
    recallFailMessage = null;
    if (message != null) {
        fail(message);
        return;
    }
    beginXpReplenish();
}

int recallDestination(int preferred) {
    PlayerInventory inv = mc.player.getInventory();
    if (preferred >= 0 && preferred < 36 && inv.getStack(preferred).isEmpty()) return preferred;
    for (int i = 0; i < 36; i++) {
        if (inv.getStack(i).isEmpty()) return i;
    }
    return -1;
}

/** 铁砧位置是空气时：从背包拿铁砧，往「原位置下方那格」的顶面放（同紫颂果打印机放方块的做法）。 */
void tickAnvilPlace() {
    if (anvilPos == null) {
        state = State.SCAN;
        return;
    }
    BlockState cur = mc.world.getBlockState(anvilPos);
    if (isAnvil(cur)) {
        state = State.ANVIL_GO;
        return;
    }
    if (!cur.isAir()) {
        fail("铁砧位置被别的方块占了");
        return;
    }
    if (!autoReplaceAnvil.get()) {
        fail("铁砧被打坏了（自动补放已关闭）");
        return;
    }

    if (!mc.player.getMainHandStack().isOf(Items.ANVIL)) {
        FindItemResult hot = InvUtils.findInHotbar(Items.ANVIL);
        if (hot.found()) {
            selectSlot(hot.slot());
            actionWait = 2;
            return;
        }
        FindItemResult bag = InvUtils.find(Items.ANVIL);
        if (!bag.found()) {
            fail("背包里没有铁砧，补不了");
            return;
        }
        int empty = findEmptyHotbarSlot();
        int target = empty >= 0 ? empty : mc.player.getInventory().getSelectedSlot();
        InvUtils.move().from(bag.slot()).toHotbar(target);
        actionWait = 2;
        return;
    }

    if (!requireReach(anvilPos, "铁砧位置")) return;
    if (!placeClicked) {
        placeClicked = true;
        placeAttempts++;
        BlockClicker.clickBlock(anvilPos.down(), Direction.UP, true, Hand.MAIN_HAND);
        actionWait = 8;
        return;
    }
    if (placeAttempts >= 3) {
        fail("铁砧补放失败（原位置下方那格要能放方块）");
        return;
    }
    placeClicked = false;
}
}
