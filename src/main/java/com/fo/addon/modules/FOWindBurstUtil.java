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

public abstract class FOWindBurstUtil extends FOWindBurstConfig {
    protected FOWindBurstUtil(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

boolean enableKillAura() {
    KillAura ka = Modules.get().get(KillAura.class);
    if (ka == null) return false;
    if (!ka.isActive()) {
        // 同 Lotus：开杀戮光环前把「自动切换」打开、「切换回来」关掉（主手没拿武器也能自动切到武器）
        Setting<Boolean> autoSwitch = ka.settings.get("auto-switch", Boolean.class);
        if (autoSwitch != null) autoSwitch.set(true);
        Setting<Boolean> swapBack = ka.settings.get("swap-back", Boolean.class);
        if (swapBack != null) swapBack.set(false);
        ka.toggle();
        killAuraOwned = true;
    } else {
        killAuraOwned = false;
    }
    return true;
}

void releaseKillAura() {
    if (!killAuraOwned) return;
    killAuraOwned = false;
    KillAura ka = Modules.get().get(KillAura.class);
    if (ka != null && ka.isActive()) ka.toggle();
}

void selectSlot(int slot) {
    if (mc.player.getInventory().getSelectedSlot() == slot) return;
    mc.player.getInventory().setSelectedSlot(slot);
    mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
}

// ==================== 背包 / 附魔书判定 ====================

/** 纯风爆附魔书的等级；不是附魔书、带别的附魔、等级不在 1~3 一律返回 0。 */
static int pureWindBurstLevel(ItemStack stack) {
    if (stack == null || stack.isEmpty() || !stack.isOf(Items.ENCHANTED_BOOK)) return 0;
    ItemEnchantmentsComponent ench = EnchantmentHelper.getEnchantments(stack);
    int level = 0;
    for (Object2IntMap.Entry<RegistryEntry<Enchantment>> entry : ench.getEnchantmentEntries()) {
        if (!entry.getKey().matchesKey(Enchantments.WIND_BURST)) return 0;
        level = entry.getIntValue();
    }
    return level >= 1 && level <= WindBurstMergeLogic.MAX_LEVEL ? level : 0;
}

static String levelName(int level) {
    return switch (level) {
        case 1 -> "I";
        case 2 -> "II";
        case 3 -> "III";
        default -> String.valueOf(level);
    };
}

int[] countInventoryBooks() {
    int[] counts = new int[WindBurstMergeLogic.MAX_LEVEL + 1];
    for (int i = 0; i < 36; i++) {
        int level = pureWindBurstLevel(mc.player.getInventory().getStack(i));
        if (level > 0) counts[level]++;
    }
    return counts;
}

int findInventoryBook(int level) {
    for (int i = 0; i < 36; i++) {
        if (pureWindBurstLevel(mc.player.getInventory().getStack(i)) == level) return i;
    }
    return -1;
}

/** 背包里指定等级的两本书所在格（够两本返回 {a, b}，否则 null）。 */
int[] findInventoryBookSlots(int level) {
    int a = -1;
    for (int i = 0; i < 36; i++) {
        if (pureWindBurstLevel(mc.player.getInventory().getStack(i)) != level) continue;
        if (a < 0) {
            a = i;
        } else {
            return new int[]{a, i};
        }
    }
    return null;
}

int findInventoryLeftoverBook() {
    for (int i = 0; i < 36; i++) {
        int level = pureWindBurstLevel(mc.player.getInventory().getStack(i));
        if (level == 1 || level == 2) return i;
    }
    return -1;
}

int freeSlots() {
    int empty = 0;
    for (int i = 0; i < 36; i++) {
        if (mc.player.getInventory().getStack(i).isEmpty()) empty++;
    }
    return empty;
}

int findEmptyHotbarSlot() {
    for (int i = 0; i < 9; i++) {
        if (mc.player.getInventory().getStack(i).isEmpty()) return i;
    }
    return -1;
}

// ==================== 手长判定 ====================

boolean requireReach(BlockPos pos, String what) {
    if (reachable(pos)) {
        reachWarned = false;
        reachWarnTicks = 0;
        return true;
    }
    if (!reachWarned) {
        reachWarned = true;
        warning("%s不在手长范围内，请站近一点", what);
    }
    if (++reachWarnTicks > 20 * 15) {
        fail("%s够不着，已停止", what);
    }
    return false;
}

boolean reachable(BlockPos pos) {
    if (mc.player == null || pos == null) return false;
    // 眼睛到方块包围盒最近点的距离；阈值取 min(模块 4.5, 服务端同步来的实际交互距离) 再留 0.05 格余量
    double range = Math.min(REACH, BlockClicker.interactionRange());
    double r = Math.max(1.0, range - 0.05);
    Vec3d eye = mc.player.getEyePos();
    double dx = Math.max(Math.max(pos.getX() - eye.x, 0.0), eye.x - (pos.getX() + 1.0));
    double dy = Math.max(Math.max(pos.getY() - eye.y, 0.0), eye.y - (pos.getY() + 1.0));
    double dz = Math.max(Math.max(pos.getZ() - eye.z, 0.0), eye.z - (pos.getZ() + 1.0));
    return dx * dx + dy * dy + dz * dz <= r * r;
}

// ==================== 界面与点击 ====================

void fail(String message, Object... args) {
    error(message, args);
    state = State.DONE;
    toggle();
}

void openBlock(BlockPos pos) {
    if (mc.player == null || pos == null) return;
    BlockClicker.clickBlockForContainer(pos, openRetries, Hand.MAIN_HAND);
}

ScreenHandler handler() {
    return mc.player == null ? null : mc.player.currentScreenHandler;
}

AnvilScreenHandler anvilHandler() {
    return handler() instanceof AnvilScreenHandler anvil ? anvil : null;
}

boolean isContainerOpen() {
    if (mc.player == null || mc.currentScreen == null) return false;
    if (!(mc.currentScreen instanceof HandledScreen<?>)) return false;
    ScreenHandler handler = handler();
    return handler != null && handler != mc.player.playerScreenHandler;
}

boolean isStorageOpen() {
    // 本模块只开箱子/潜影盒，容器界面就是存储界面
    return isContainerOpen();
}

boolean stateExpectsGui() {
    return switch (state) {
        case INPUT_OPEN, INPUT_TAKE, OUTPUT_OPEN, OUTPUT_PUT, RETURN_OPEN, RETURN_PUT,
             ANVIL_OPEN, ANVIL_PUT, ANVIL_CHECK, ANVIL_TAKEN, ANVIL_RECALL -> true;
        default -> false;
    };
}

void closeScreen() {
    if (mc.player != null && mc.currentScreen != null) {
        mc.player.closeHandledScreen();
        closeWait = 3;
    }
}

void click(int slotId, int button, SlotActionType type) {
    ScreenHandler handler = handler();
    if (handler == null || mc.interactionManager == null || mc.player == null) return;
    mc.interactionManager.clickSlot(handler.syncId, slotId, button, type, mc.player);
}

void quickMove(int slotId) {
    click(slotId, 0, SlotActionType.QUICK_MOVE);
}

int playerSlotId(ScreenHandler handler, int playerIndex) {
    if (handler == null) return -1;
    int start = handler.slots.size() - 36;
    if (start < 0) return -1;
    return playerIndex < 9 ? start + 27 + playerIndex : start + playerIndex - 9;
}
    abstract void beginXpReplenish();
}
