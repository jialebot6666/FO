package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.CraftingSlotMath;
import com.fo.addon.utils.PickupNextLogic;
import com.fo.addon.utils.PickupTimeoutLogic;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.AutoTool;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.FlowerBlock;
import net.minecraft.block.GrassBlock;
import net.minecraft.block.ShortPlantBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;

import java.util.ArrayList;
import java.util.List;

public abstract class AutoMiningInv extends AutoMiningConfig {
    protected AutoMiningInv(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ================= 背包 / 容器判定 =================

/** 背包满：主背包 9-35 全非空（纯逻辑，可单测） */
public static boolean isInventoryFull(int[] mainInventoryCounts) {
    for (int i = 9; i < 36; i++) {
        if (mainInventoryCounts[i] <= 0) return false;
    }
    return true;
}

boolean isInventoryFull() {
    int[] counts = new int[36];
    for (int i = 0; i < 36; i++) {
        counts[i] = mc.player.getInventory().getStack(i).getCount();
    }
    return isInventoryFull(counts);
}

/** 时运等级（1.21.11：Enchantments.FORTUNE 是 RegistryKey，需经注册表取 RegistryEntry） */
int getFortuneLevel(ItemStack stack) {
    if (mc.world == null) return 0;
    var reg = mc.world.getRegistryManager().getOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT);
    var entry = reg.getEntry(reg.get(Enchantments.FORTUNE));
    return EnchantmentHelper.getLevel(entry, stack);
}

/** 找时运镐（fortune > 0 的镐子）背包槽 */
int findFortunePickaxeSlot() {
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (isPickaxe(s.getItem()) && getFortuneLevel(s) > 0) {
            return i;
        }
    }
    return -1;
}

/** 找低耐久镐子（剩余耐久 < 阈值）背包槽 */
int findLowDurabilityPickaxe() {
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (isPickaxe(s.getItem()) && isPickaxeDurabilityLow(s.getMaxDamage(), s.getDamage(), pickaxeThreshold.get())) {
            return i;
        }
    }
    return -1;
}

/** 镐子是否已完全修复（V4.54 对齐 misaka x0038：修到 damage==0 满耐久才算修好） */
boolean isPickaxeRepaired() {
    if (repairPickaxeSlot == -1 || repairPickaxeSlot >= mc.player.getInventory().size()) return false;
    ItemStack s = mc.player.getInventory().getStack(repairPickaxeSlot);
    if (s.isEmpty() || !isPickaxe(s.getItem())) return false;
    return s.getDamage() == 0;
}

/** 镐子判定（纯逻辑，可单测） */
public static boolean isPickaxe(Item item) {
    return item == Items.DIAMOND_PICKAXE || item == Items.NETHERITE_PICKAXE
        || item == Items.IRON_PICKAXE || item == Items.STONE_PICKAXE
        || item == Items.WOODEN_PICKAXE || item == Items.GOLDEN_PICKAXE;
}

/** 镐子剩余耐久低于阈值（纯逻辑，可单测） */
public static boolean isPickaxeDurabilityLow(int maxDamage, int damage, int threshold) {
    return maxDamage - damage < threshold;
}

/** 背包槽 → CraftingScreenHandler 屏幕槽（主背包 10-36，热键 37-45） */
public static int invSlotToCraftingScreen(int invSlot) {
    return invSlot < 9 ? invSlot + 37 : invSlot + 1;
}

/** 背包槽 → ShulkerBox/GenericContainer 屏幕槽（主背包 27-53，热键 54-62） */
public static int invSlotToContainerScreen(int invSlot) {
    return invSlot < 9 ? invSlot + 54 : invSlot + 18;
}

/** 钻石合成条件：钻石 >= 9（纯逻辑，可单测） */
public static boolean canCraftDiamondBlock(int diamondCount) {
    return diamondCount >= 9;
}

/** 石英合成条件：石英 >= 4（纯逻辑，可单测） */
public static boolean canCraftQuartzBlock(int quartzCount) {
    return quartzCount >= 4;
}

/** 找空潜影盒背包槽（含 CONTAINER 组件且 0 物品，或组件为 null） */
int findEmptyShulkerSlot() {
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (isShulkerBoxItem(s.getItem()) && isShulkerEmpty(s)) return i;
    }
    return -1;
}

/** 选存储目标盒（V4.52 对齐 misaka x0014）：优先"盒内全为目标物 + 目标物最多"的盒子，
 *  其次第一个全空盒；都没有 → -1（调用方走末影箱流程）。
 *  修复：背包里含目标物的未满盒被无视（FO 旧逻辑只认空盒），导致不存盒/误走末影箱取盒失败。 */
int findStorageBoxSlot(Item target) {
    int size = mc.player.getInventory().size();
    int[] targetCounts = new int[size];
    boolean[] isEmpty = new boolean[size];
    boolean[] isAllTarget = new boolean[size];
    for (int i = 0; i < size; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (!isShulkerBoxItem(s.getItem())) continue;   // 非潜影盒槽不参与
        ContainerComponent c = s.get(DataComponentTypes.CONTAINER);
        if (c == null) {
            isEmpty[i] = true;
            continue;
        }
        boolean allTarget = true;
        int count = 0;
        for (ItemStack inner : c.iterateNonEmpty()) {
            if (inner.getItem() == target) {
                count += inner.getCount();
            } else {
                allTarget = false;
            }
        }
        isAllTarget[i] = allTarget;
        targetCounts[i] = count;
    }
    return pickStorageBox(targetCounts, isEmpty, isAllTarget);
}

/** 选盒纯逻辑（可单测，对齐 misaka x0014）：
 *  优先全目标盒中目标物最多者；其次第一个空盒；都没有 → -1 */
public static int pickStorageBox(int[] targetCounts, boolean[] isEmpty, boolean[] isAllTarget) {
    int bestSlot = -1;
    int bestCount = -1;
    for (int i = 0; i < targetCounts.length; i++) {
        if (isAllTarget[i] && targetCounts[i] > bestCount) {
            bestCount = targetCounts[i];
            bestSlot = i;
        }
    }
    if (bestSlot != -1) return bestSlot;
    for (int i = 0; i < targetCounts.length; i++) {
        if (isEmpty[i]) return i;
    }
    return -1;
}

/** 潜影盒是否为空（纯逻辑，可单测） */
public static boolean isShulkerEmpty(ItemStack stack) {
    ContainerComponent c = stack.get(DataComponentTypes.CONTAINER);
    if (c == null) return true;
    return !c.iterateNonEmpty().iterator().hasNext();
}

/** 找背包中指定物品槽 */
int findSlot(Item item) {
    for (int i = 0; i < 36; i++) {
        if (mc.player.getInventory().getStack(i).getItem() == item) return i;
    }
    return -1;
}

/** 找背包中指定物品槽（含快捷栏优先热键） */
int findInvSlot(Item item) {
    return findSlot(item);
}

/** 背包是否还有空槽 */
boolean hasEmptyInventorySlot() {
    for (int i = 0; i < 36; i++) {
        if (mc.player.getInventory().getStack(i).isEmpty()) return true;
    }
    return false;
}

/** 潜影盒界面是否已满（V4.53 对齐 misaka x0034：27 格全非空 **且** 每格满堆叠才算满） */
boolean isShulkerFull(ShulkerBoxScreenHandler h) {
    int[] counts = new int[27];
    int[] maxCounts = new int[27];
    for (int i = 0; i < 27; i++) {
        ItemStack s = h.getSlot(i).getStack();
        counts[i] = s.getCount();
        maxCounts[i] = s.getMaxCount();
    }
    return isShulkerFull(counts, maxCounts);
}

/** 潜影盒界面满盒判定（纯逻辑，可单测；V4.53 对齐 misaka x0034）：
 *  27 格全非空且每格都满堆叠才算满；存在空格或未满堆叠格 → 未满（继续填充最后一格）。 */
public static boolean isShulkerFull(int[] stackCounts, int[] maxCounts) {
    for (int i = 0; i < 27; i++) {
        if (stackCounts[i] <= 0) return false;
        if (stackCounts[i] < maxCounts[i]) return false;
    }
    return true;
}

/** 找背包中"含目标物且 27 格全满堆叠"的潜影盒槽（V4.54 对齐 misaka x0092：只存含目标物的满盒进末影箱） */
int findFullTargetBoxSlot(Item target) {
    boolean[] fullStack = new boolean[36];
    boolean[] containsTarget = new boolean[36];
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (!isShulkerBoxItem(s.getItem())) continue;
        ContainerComponent c = s.get(DataComponentTypes.CONTAINER);
        if (c == null) continue;
        int count = 0;
        boolean allFull = true;
        boolean hasTarget = false;
        for (ItemStack inner : c.iterateNonEmpty()) {
            count++;
            if (inner.getCount() < inner.getMaxCount()) allFull = false;
            if (inner.getItem() == target) hasTarget = true;
        }
        if (count >= 27 && allFull) fullStack[i] = true;
        containsTarget[i] = hasTarget;
    }
    return findFullTargetBoxSlotPure(fullStack, containsTarget);
}

/** 纯逻辑版：返回第一个"27 格满堆叠且含目标物"的盒槽（可单测；对齐 misaka x0092） */
public static int findFullTargetBoxSlotPure(boolean[] fullStack, boolean[] containsTarget) {
    int len = Math.min(fullStack.length, containsTarget.length);
    for (int i = 0; i < len; i++) {
        if (fullStack[i] && containsTarget[i]) return i;
    }
    return -1;
}

/** 单个潜影盒堆是否为"满盒"（27 槽全满且无空槽）——纯逻辑，可单测；对齐 misaka x0024 */
public static boolean isShulkerFullStack(ItemStack stack) {
    ContainerComponent c = stack.get(DataComponentTypes.CONTAINER);
    if (c == null) return false;
    int count = 0;
    for (ItemStack inner : c.iterateNonEmpty()) {
        count++;
        if (inner.getCount() < inner.getMaxCount()) return false;
    }
    return count >= 27;
}

/** V4.49 对齐 misaka x0024：背包里是否有"满盒"（任何 27 槽全满的潜影盒）——拾取潜影盒后立即检测 */
boolean hasFullShulkerInInventory() {
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (isShulkerBoxItem(s.getItem()) && isShulkerFullStack(s)) return true;
    }
    return false;
}

/** 找容器空槽（0-26 范围） */
int findEmptyContainerSlot(GenericContainerScreenHandler h, int from, int to) {
    for (int i = from; i <= to; i++) {
        if (h.getSlot(i).getStack().isEmpty()) return i;
    }
    return -1;
}

/** 找容器中的空潜影盒槽 */
int findEmptyShulkerInContainer(GenericContainerScreenHandler h) {
    for (int i = 0; i < 27; i++) {
        ItemStack s = h.getSlot(i).getStack();
        if (isShulkerBoxItem(s.getItem()) && isShulkerEmpty(s)) return i;
    }
    return -1;
}

/** 找末影箱中"可继续使用"的潜影盒槽（V4.53 对齐 misaka x0230）：
 *  空盒 或 盒内全为目标物且未满 27 格 都可取；含杂物盒跳过。 */
int findTakableShulkerInContainer(GenericContainerScreenHandler h, Item target) {
    boolean[] isEmpty = new boolean[27];
    boolean[] isAllTarget = new boolean[27];
    int[] filledCounts = new int[27];
    for (int i = 0; i < 27; i++) {
        ItemStack s = h.getSlot(i).getStack();
        if (!isShulkerBoxItem(s.getItem())) continue;
        ContainerComponent c = s.get(DataComponentTypes.CONTAINER);
        if (c == null) {
            isEmpty[i] = true;
            continue;
        }
        boolean allTarget = true;
        int filled = 0;
        for (ItemStack inner : c.iterateNonEmpty()) {
            filled++;
            if (inner.getItem() != target) {
                allTarget = false;
                break;
            }
        }
        isAllTarget[i] = allTarget;
        filledCounts[i] = filled;
    }
    return pickTakableShulker(isEmpty, isAllTarget, filledCounts);
}

/** 可取盒判定（纯逻辑，可单测；V4.53 对齐 misaka x0230）：
 *  按遍历顺序取第一个"空盒"或"全目标物且未满 27 格"的盒子；都没有 → -1。 */
public static int pickTakableShulker(boolean[] isEmpty, boolean[] isAllTarget, int[] filledCounts) {
    for (int i = 0; i < isEmpty.length; i++) {
        if (isEmpty[i]) return i;
        if (isAllTarget[i] && filledCounts[i] < 27) return i;
    }
    return -1;
}

/** 背包满时用目标物交换潜影盒（V4.53 对齐 misaka x0005(684)）：
 *  拿起背包目标物 → 点末影箱盒槽（目标物进盒、盒进光标，关界面后盒回背包）；无目标物可换 → false。 */
boolean takeShulkerWithTrade(GenericContainerScreenHandler h, int ecSlot, Item target) {
    boolean[] matches = new boolean[36];
    for (int i = 0; i < 36; i++) {
        matches[i] = mc.player.getInventory().getStack(i).getItem() == target;
    }
    int tradeSlot = findTradeSlot(matches);
    if (tradeSlot == -1) return false;
    int screenSlot = tradeSlot < 9 ? tradeSlot + 54 : tradeSlot + 18;
    mc.interactionManager.clickSlot(h.syncId, screenSlot, 0, SlotActionType.PICKUP, mc.player);
    mc.interactionManager.clickSlot(h.syncId, ecSlot, 0, SlotActionType.PICKUP, mc.player);
    debug("背包已满，用" + target.getName().getString() + "交换潜影盒");
    return true;
}

/** 找背包目标物槽（纯逻辑，可单测；V4.53 对齐 misaka x0005(684) 主背包+热键遍历） */
public static int findTradeSlot(boolean[] invItemMatches) {
    for (int i = 0; i < invItemMatches.length; i++) {
        if (invItemMatches[i]) return i;
    }
    return -1;
}

/** 潜影盒物品判定（纯逻辑，可单测） */
public static boolean isShulkerBoxItem(Item item) {
    return item instanceof BlockItem && ((BlockItem) item).getBlock() instanceof ShulkerBoxBlock;
}
}
