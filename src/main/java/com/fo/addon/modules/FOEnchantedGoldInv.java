package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.ancient.core.AncientChestStore;
import com.fo.addon.ancient.core.ChestTimeBudgetLogic;
import com.fo.addon.ancient.core.EnchantedGoldCityLogic;
import com.fo.addon.ancient.core.EnchantedGoldStore;
import com.fo.addon.ancient.core.FatFilterLogic;
import com.fo.addon.ancient.core.FireworkPolicyLogic;
import com.fo.addon.ancient.core.FlightHysteresisLogic;
import com.fo.addon.ancient.core.LandingPitchLogic;
import com.fo.addon.ancient.core.LandingAttemptLogic;
import com.fo.addon.ancient.core.LandingSpotLogic;
import com.fo.addon.ancient.core.LootBackpackPolicy;
import com.fo.addon.ancient.core.PackGateLogic;
import com.fo.addon.ancient.core.TakeoffClearanceLogic;
import com.fo.addon.ancient.core.FatChestLogic;
import com.fo.addon.ancient.core.FluidColumnLogic;
import com.fo.addon.ancient.core.GearRepairLogic;
import com.fo.addon.ancient.core.GearSupplyLogic;
import com.fo.addon.ancient.core.RepairSessionLogic;
import com.fo.addon.ancient.core.ResupplyGateLogic;
import com.fo.addon.ancient.core.ShaftColumnLogic;
import com.fo.addon.ancient.core.ShaftFluidLogic;
import com.fo.addon.ancient.core.ShaftPrecheckLogic;
import com.fo.addon.ancient.core.SurfaceStopLogic;
import com.fo.addon.ancient.modules.FOAncientCitySearch;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.StashChestSpotLogic;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.AmethystClusterBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public abstract class FOEnchantedGoldInv extends FOEnchantedGoldBase {
    protected FOEnchantedGoldInv(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

int containerRows(ScreenHandler sh) {
    if (sh instanceof GenericContainerScreenHandler g) return g.getRows();
    if (sh instanceof ShulkerBoxScreenHandler) return 3;
    return -1;
}

boolean isContainerOpen() {
    return mc.player != null
        && mc.player.currentScreenHandler != null
        && !(mc.player.currentScreenHandler instanceof net.minecraft.screen.PlayerScreenHandler);
}

int invSlotToScreen(int rows, int invSlot) {
    if (invSlot < 9) return rows * 9 + 27 + invSlot;
    return rows * 9 + invSlot - 9;
}

// ==================== 计数与物品 ====================

int countItem(Item item) {
    int n = 0;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (s.getItem() == item) n += s.getCount();
    }
    ItemStack off = mc.player.getOffHandStack();
    if (off.getItem() == item) n += off.getCount();
    return n;
}

int countApples() {
    return countItem(Items.ENCHANTED_GOLDEN_APPLE);
}

int countBottles() {
    return countItem(Items.EXPERIENCE_BOTTLE);
}

int countFireworks() {
    return countItem(Items.FIREWORK_ROCKET);
}

int countTotems() {
    int n = 0;
    for (int i = 0; i < 36; i++) {
        if (mc.player.getInventory().getStack(i).getItem() == Items.TOTEM_OF_UNDYING) n++;
    }
    if (mc.player.getOffHandStack().getItem() == Items.TOTEM_OF_UNDYING) n++;
    return n;
}

boolean isFood(ItemStack stack) {
    return !stack.isEmpty() && stack.get(DataComponentTypes.FOOD) != null;
}

int countFood() {
    int n = 0;
    for (int i = 0; i < 36; i++) {
        if (isFood(mc.player.getInventory().getStack(i))) n++;
    }
    return n;
}

boolean hasEnoughFood() {
    return countFood() >= 8;
}

boolean isInventoryFull() {
    // 快捷栏 0-8 也算：旧版只扫 9-35，快捷栏满了仍判「没满」，会把苹果塞到副手/丢地上
    for (int i = 0; i < 36; i++) {
        if (mc.player.getInventory().getStack(i).isEmpty()) return false;
    }
    return true;
}

int findItemSlot(Item item) {
    for (int i = 0; i < 36; i++) {
        if (mc.player.getInventory().getStack(i).getItem() == item) return i;
    }
    return -1;
}

int findEmptyInventorySlot() {
    for (int i = 9; i < 36; i++) {
        if (mc.player.getInventory().getStack(i).isEmpty()) return i;
    }
    for (int i = 0; i < 9; i++) {
        if (mc.player.getInventory().getStack(i).isEmpty()) return i;
    }
    return -1;
}

// ==================== 鞘翅 / 镐子 ====================

ItemStack elytraStack() {
    return mc.player.getEquippedStack(EquipmentSlot.CHEST);
}

boolean hasElytraEquipped() {
    return elytraStack().getItem() == Items.ELYTRA;
}

int findElytraSlot() {
    int best = -1;
    int bestRemain = -1;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (s.getItem() != Items.ELYTRA) continue;
        int remain = GearRepairLogic.remaining(s.getMaxDamage(), s.getDamage());
        if (remain > bestRemain) {
            bestRemain = remain;
            best = i;
        }
    }
    return best;
}

void equipElytra() {
    if (hasElytraEquipped()) return;
    int slot = findElytraSlot();
    if (slot == -1) return;
    ItemStack chestArmor = mc.player.getEquippedStack(EquipmentSlot.CHEST);
    // 护甲栏有别的胸甲时 toArmor(2) 会直接失败，先把胸甲挪到背包再穿
    if (!chestArmor.isEmpty()) {
        int empty = findEmptyInventorySlot();
        if (empty != -1) {
            InvUtils.move().fromArmor(2).to(empty);
        } else {
            // 没空格就互换：鞘翅进护甲栏，胸甲回到鞘翅原来那格
            InvUtils.move().from(slot).toArmor(2);
            return;
        }
    }
    InvUtils.move().from(slot).toArmor(2);
}

/** 副手拿着唯一的镐时，先把它换回背包，避免「找不到镐」中止挖井。 */
void ensurePickaxeInInventory() {
    ItemStack off = mc.player.getEquippedStack(EquipmentSlot.OFFHAND);
    if (!isPickaxe(off.getItem())) return;
    if (findPickaxeSlot() != -1) return;
    int empty = findEmptyInventorySlot();
    if (empty == -1) return;
    setOffhand(empty);
}

boolean isPickaxe(Item item) {
    // 1.21.5 起 PickaxeItem 类已并入通用 Item，只能按物品判断
    return item == Items.WOODEN_PICKAXE || item == Items.STONE_PICKAXE
        || item == Items.IRON_PICKAXE || item == Items.GOLDEN_PICKAXE
        || item == Items.DIAMOND_PICKAXE || item == Items.NETHERITE_PICKAXE
        || item == Items.COPPER_PICKAXE;
}

ItemStack pickaxeStack() {
    ItemStack selected = mc.player.getInventory().getStack(mc.player.getInventory().getSelectedSlot());
    if (isPickaxe(selected.getItem())) return selected;
    ItemStack off = mc.player.getOffHandStack();
    if (isPickaxe(off.getItem())) return off;
    int slot = findPickaxeSlot();
    return slot == -1 ? ItemStack.EMPTY : mc.player.getInventory().getStack(slot);
}

int findPickaxeSlot() {
    int best = -1;
    int bestRemain = -1;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (!isPickaxe(s.getItem())) continue;
        int remain = GearRepairLogic.remaining(s.getMaxDamage(), s.getDamage());
        if (remain > bestRemain) {
            bestRemain = remain;
            best = i;
        }
    }
    return best;
}

int findRepairPickaxeSlot() {
    int best = -1;
    int bestRemain = -1;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (!isPickaxe(s.getItem())) continue;
        if (!hasEnchantment(s, Enchantments.MENDING)) continue;
        int remain = GearRepairLogic.remaining(s.getMaxDamage(), s.getDamage());
        if (remain > bestRemain) {
            bestRemain = remain;
            best = i;
        }
    }
    return best != -1 ? best : findPickaxeSlot();
}

int findSilkTouchPickaxeSlot() {
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (isPickaxe(s.getItem()) && hasEnchantment(s, Enchantments.SILK_TOUCH)) return i;
    }
    return -1;
}

int enchantLevel(ItemStack stack, net.minecraft.registry.RegistryKey<net.minecraft.enchantment.Enchantment> key) {
    if (mc.world == null || stack.isEmpty()) return 0;
    var reg = mc.world.getRegistryManager().getOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT);
    var entry = reg.getEntry(reg.get(key));
    return EnchantmentHelper.getLevel(entry, stack);
}

boolean hasEnchantment(ItemStack stack,
                               net.minecraft.registry.RegistryKey<net.minecraft.enchantment.Enchantment> key) {
    return enchantLevel(stack, key) > 0;
}

boolean elytraNeedsRepair() {
    ItemStack e = elytraStack();
    return e.getItem() == Items.ELYTRA
        && GearRepairLogic.needsRepair(e.getMaxDamage(), e.getDamage(), elytraThresholdSetting.get());
}

boolean pickaxeNeedsRepair() {
    int slot = findRepairPickaxeSlot();
    if (slot == -1) return false;
    ItemStack p = mc.player.getInventory().getStack(slot);
    return GearRepairLogic.needsRepair(p.getMaxDamage(), p.getDamage(), pickaxeThresholdSetting.get());
}

boolean elytraNeedsRepairOrPickaxe() {
    return elytraNeedsRepair() || pickaxeNeedsRepair();
}

// ==================== 飞行/挖掘工具 ====================

void useFirework() {
    var fw = InvUtils.findInHotbar(Items.FIREWORK_ROCKET);
    if (!fw.found()) {
        var inv = InvUtils.find(Items.FIREWORK_ROCKET);
        if (inv.found()) {
            InvUtils.move().from(inv.slot()).toHotbar(mc.player.getInventory().getSelectedSlot());
        }
        return;
    }
    if (fw.isOffhand()) {
        mc.interactionManager.interactItem(mc.player, Hand.OFF_HAND);
    } else {
        InvUtils.swap(fw.slot(), true);
        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
        InvUtils.swapBack();
    }
}

int fireworkTicks() {
    return Math.max(1, (int) Math.round(fireworkIntervalSetting.get() * 20.0));
}

void rotateTo(float yaw, float pitch) {
    float p = pitch;
    if (pitchSmoothSetting.get()) {
        float step = pitch < smoothedPitch
            ? pitchRotateUpSetting.get().floatValue()
            : pitchRotateDownSetting.get().floatValue();
        smoothedPitch = stepAngle(smoothedPitch, pitch, step);
        p = smoothedPitch;
    } else {
        smoothedPitch = pitch;
    }
    mc.player.setYaw(stepAngle(mc.player.getYaw(), yaw, 6.0f));
    mc.player.setPitch(p);
}

float yawTo(double x, double z) {
    double dx = x - mc.player.getX();
    double dz = z - mc.player.getZ();
    return (float) Math.toDegrees(Math.atan2(-dx, dz));
}

double horizontalDistanceSq(double x, double z) {
    double dx = x - mc.player.getX();
    double dz = z - mc.player.getZ();
    return dx * dx + dz * dz;
}

static float stepAngle(float current, float target, float speed) {
    float diff = ((target - current + 540.0f) % 360.0f) - 180.0f;
    if (Math.abs(diff) <= speed) return target;
    return current + Math.signum(diff) * speed;
}

boolean mineBlock(BlockPos pos, int slot) {
    if (mc.world.getBlockState(pos).isAir()) return true;
    if (mc.player.squaredDistanceTo(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 25.0) {
        PathManagers.get().moveTo(pos, false);
        return false;
    }
    if (mc.player.getInventory().getSelectedSlot() != slot) {
        selectItem(slot);
    }
    Direction face = Direction.values()[com.fo.addon.utils.FacingLogic.bestFaceIndex(
        mc.player.getEyePos().x, mc.player.getEyePos().y, mc.player.getEyePos().z,
        pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)];
    mc.player.swingHand(Hand.MAIN_HAND);
    mc.interactionManager.updateBlockBreakingProgress(pos, face);
    return mc.world.getBlockState(pos).isAir();
}

void selectItem(int slot) {
    if (slot < 0 || slot > 35) return;
    if (slot > 8) {
        InvUtils.move().from(slot).toHotbar(mc.player.getInventory().getSelectedSlot());
    } else {
        InvUtils.swap(slot, false);
        mc.player.networkHandler.sendPacket(
            new net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket(slot));
    }
}

int findPlaceableBlockSlot() {
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (s.isEmpty()) continue;
        if (s.getItem() == Items.COBBLESTONE || s.getItem() == Items.COBBLED_DEEPSLATE
            || s.getItem() == Items.DEEPSLATE || s.getItem() == Items.STONE
            || s.getItem() == Items.DIRT || s.getItem() == Items.ANDESITE
            || s.getItem() == Items.TUFF || s.getItem() == Items.NETHERRACK) {
            return i;
        }
    }
    return -1;
}

BlockPos findPlaceSpot(BlockPos exclude) {
    List<BlockPos> spots = findPlaceSpots(exclude, 8);
    return spots.isEmpty() ? null : spots.get(0);
}

/** 一次性列出附近所有可放置点，按距离排序。 */
List<BlockPos> findPlaceSpots(BlockPos exclude, int limit) {
    BlockPos center = mc.player.getBlockPos();
    List<BlockPos> spots = new ArrayList<>();
    for (int dx = -3; dx <= 3; dx++) {
        for (int dz = -3; dz <= 3; dz++) {
            for (int dy = -1; dy <= 2; dy++) {
                BlockPos p = center.add(dx, dy, dz);
                if (exclude != null && p.isWithinDistance(exclude, 1.5)) continue;
                if (p.equals(center) || p.equals(center.up())) continue;
                BlockState st = mc.world.getBlockState(p);
                if (!st.isReplaceable()) continue;
                if (!mc.world.getBlockState(p.down()).isSolidBlock(mc.world, p.down())) continue;
                spots.add(p);
            }
        }
    }
    spots.sort(Comparator.comparingDouble(p ->
        mc.player.squaredDistanceTo(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)));
    if (spots.size() > limit) {
        return new ArrayList<>(spots.subList(0, limit));
    }
    return spots;
}

boolean isStandingOnBlock(BlockPos pos) {
    if (pos == null) return false;
    BlockPos feet = mc.player.getBlockPos();
    return feet.getX() == pos.getX() && feet.getY() == pos.getY() + 1 && feet.getZ() == pos.getZ();
}

BlockPos findStandOffSpot(BlockPos pos) {
    if (pos == null) return null;
    BlockPos.Mutable m = new BlockPos.Mutable();
    for (int dx = -2; dx <= 2; dx++) {
        for (int dz = -2; dz <= 2; dz++) {
            if (dx == 0 && dz == 0) continue;
            m.set(pos.getX() + dx, pos.getY() + 1, pos.getZ() + dz);
            if (!mc.world.getBlockState(m).isReplaceable()) continue;
            if (mc.world.getBlockState(m.down()).isReplaceable()) continue;
            return m.toImmutable();
        }
    }
    return null;
}

BlockPos findNearbyEnderChest(int radius) {
    BlockPos p = mc.player.getBlockPos();
    for (int dx = -radius; dx <= radius; dx++) {
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dy = -2; dy <= 2; dy++) {
                BlockPos q = p.add(dx, dy, dz);
                if (mc.world.getBlockState(q).getBlock() == Blocks.ENDER_CHEST) return q;
            }
        }
    }
    return null;
}

// ==================== 潜影盒 ====================

boolean isShulkerBox(ItemStack stack) {
    return stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock;
}

boolean isEmptyShulker(ItemStack stack) {
    if (!isShulkerBox(stack)) return false;
    ContainerComponent c = stack.get(DataComponentTypes.CONTAINER);
    return c == null || c.streamNonEmpty().findAny().isEmpty();
}

int countEmptyBoxes() {
    int n = 0;
    for (int i = 0; i < 36; i++) {
        if (isEmptyShulker(mc.player.getInventory().getStack(i))) n++;
    }
    return n;
}

int countEmptyBoxesInContainer(ScreenHandler sh, int rows) {
    int n = 0;
    for (int i = 0; i < rows * 9; i++) {
        if (isEmptyShulker(sh.getSlot(i).getStack())) n++;
    }
    return n;
}

int findEmptyShulkerSlot() {
    for (int i = 0; i < 36; i++) {
        if (isEmptyShulker(mc.player.getInventory().getStack(i))) return i;
    }
    return -1;
}

int findShulkerWithApples() {
    for (int i = 0; i < 36; i++) {
        ItemStack stack = mc.player.getInventory().getStack(i);
        if (!isShulkerBox(stack)) continue;
        ContainerComponent c = stack.get(DataComponentTypes.CONTAINER);
        if (c == null) continue;
        for (ItemStack inside : c.streamNonEmpty().toList()) {
            if (inside.getItem() == Items.ENCHANTED_GOLDEN_APPLE) return i;
        }
    }
    return -1;
}

int findShulkerSlot() {
    for (int i = 0; i < 36; i++) {
        if (isShulkerBox(mc.player.getInventory().getStack(i))) return i;
    }
    return -1;
}

int findEmptyShulkerInContainer(ScreenHandler sh, int rows) {
    for (int i = 0; i < rows * 9; i++) {
        if (isEmptyShulker(sh.getSlot(i).getStack())) return i;
    }
    return -1;
}

// ==================== 副手 ====================

void setOffhand(int invSlot) {
    if (invSlot < 0 || invSlot > 35) return;
    int screen = invSlot < 9 ? invSlot + 36 : invSlot;
    mc.interactionManager.clickSlot(mc.player.playerScreenHandler.syncId, screen, 40,
        SlotActionType.SWAP, mc.player);
}

void restoreOffhand() {
    if (stationOriginalOffhand.isEmpty()) {
        int empty = findEmptyInventorySlot();
        if (empty != -1) setOffhand(empty);
    } else {
        ItemStack want = stationOriginalOffhand;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            // 按「同一个物品 + 同样数量」找，避免组数错位后拿回另一组
            if (s.getItem() == want.getItem() && s.getCount() == want.getCount()) {
                setOffhand(i);
                break;
            }
        }
    }
    stationOriginalOffhand = ItemStack.EMPTY;
}
}
