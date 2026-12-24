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

public abstract class FOEnchantedGoldUtil extends FOEnchantedGoldInv {
    protected FOEnchantedGoldUtil(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 基础工具 ====================

void pause(String reason) {
    commitLootProgress();
    error(reason);
    releaseForward();
    PathManagers.get().stop();
    PathManagers.get().setAllowBreak(true);
    if (mc.player != null && mc.player.currentScreenHandler != mc.player.playerScreenHandler) {
        mc.player.closeHandledScreen();
    }
    state = State.PAUSE;
    statusText = "暂停";
}

/** 开箱中途暂停/关闭时，把已经取到手的苹果先记进总数，避免重新开箱后少算。 */
void commitLootProgress() {
    if (state != State.LOOT || lootApplesBefore < 0 || mc.player == null) return;
    int now = countApples();
    totalCollected += Math.max(0, now - lootApplesBefore);
    lootApplesBefore = now;
}

void releaseForward() {
    if (mc.options != null && mc.options.forwardKey != null) {
        mc.options.forwardKey.setPressed(false);
    }
}

void sendStartGliding() {
    if (mc.player == null || mc.player.networkHandler == null) return;
    mc.player.networkHandler.sendPacket(
        new net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket(
            mc.player, net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket.Mode.START_FALL_FLYING));
}

String scope() {
    if (mc.world == null) return null;
    String server = mc.getCurrentServerEntry() != null
        ? mc.getCurrentServerEntry().address : "单人";
    return server + "|" + mc.world.getRegistryKey().getValue();
}

static Path storePath() {
    return FabricLoader.getInstance().getGameDir().resolve(STORE_FILE_NAME);
}

void loadStore() {
    if (storeLoaded) return;
    storeLoaded = true;
    try {
        store = EnchantedGoldStore.load(storePath());
    } catch (IOException | RuntimeException e) {
        store = new EnchantedGoldStore();
        warning("读取附魔金黑名单失败，已从空记录开始：" + e.getMessage());
    }
}

void saveStore() {
    try {
        store.save(storePath());
    } catch (IOException e) {
        warning("保存附魔金黑名单失败：" + e.getMessage());
    }
}

int surfaceY(int x, int z) {
    // 未加载区块 getTopY 会给出无意义的值；用海平面 64 兜底，等飞近后区块加载再取真实高度
    if (!isChunkLoaded(x, z)) return 64;
    return mc.world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
}

boolean isChunkLoaded(int x, int z) {
    try {
        return mc.world.getChunkManager().isChunkLoaded(x >> 4, z >> 4);
    } catch (RuntimeException e) {
        return false;
    }
}

boolean isFluid(BlockPos pos) {
    if (mc.world == null) return false;
    BlockState st = mc.world.getBlockState(pos);
    if (!st.getFluidState().isEmpty()) return true;
    return st.getBlock() == Blocks.MAGMA_BLOCK || st.getBlock() == Blocks.BUBBLE_COLUMN;
}

/** 井口是否可用（地表实心、两格空气、无流体）。 */
boolean isUsableShaftColumn(int x, int z, int chestY) {
    if (!isChunkLoaded(x, z)) return false;
    int topY = surfaceY(x, z);
    if (topY <= chestY + 8) return false;
    BlockState topState = mc.world.getBlockState(new BlockPos(x, topY, z));
    boolean solid = !topState.isAir() && topState.isSolidBlock(mc.world, new BlockPos(x, topY, z));
    boolean feetAir = mc.world.getBlockState(new BlockPos(x, topY + 1, z)).isAir();
    boolean headAir = mc.world.getBlockState(new BlockPos(x, topY + 2, z)).isAir();
    boolean fluid = isFluid(new BlockPos(x, topY, z))
        || isFluid(new BlockPos(x, topY + 1, z))
        || isFluid(new BlockPos(x, topY + 2, z));
    return ShaftColumnLogic.surfaceOk(solid, feetAir, headAir, fluid);
}

boolean isShriekerNear(BlockPos pos) {
    return mc.world.getBlockState(pos).getBlock() == Blocks.SCULK_SHRIEKER
        || mc.world.getBlockState(pos.north()).getBlock() == Blocks.SCULK_SHRIEKER
        || mc.world.getBlockState(pos.south()).getBlock() == Blocks.SCULK_SHRIEKER
        || mc.world.getBlockState(pos.west()).getBlock() == Blocks.SCULK_SHRIEKER
        || mc.world.getBlockState(pos.east()).getBlock() == Blocks.SCULK_SHRIEKER;
}

boolean isUnbreakable(BlockPos pos, BlockState st) {
    if (st.getBlock() == Blocks.REINFORCED_DEEPSLATE) return true;
    return st.getHardness(mc.world, pos) < 0;
}

boolean[] sampleFluidColumn(int x, int fromY, int toY, int z) {
    if (!isChunkLoaded(x, z)) return new boolean[0];
    int lo = Math.min(fromY, toY);
    int hi = Math.max(fromY, toY);
    int len = Math.min(512, hi - lo + 1);
    boolean[] out = new boolean[len];
    for (int i = 0; i < len; i++) {
        out[i] = isFluid(new BlockPos(x, lo + i, z));
    }
    return out;
}

ShaftFluidLogic.Risk assessShaftRisk(BlockPos digPos) {
    boolean below = isFluid(digPos);
    boolean north = isFluid(digPos.north());
    boolean south = isFluid(digPos.south());
    boolean west = isFluid(digPos.west());
    boolean east = isFluid(digPos.east());
    int look = fluidLookaheadSetting.get();
    boolean[] ahead = new boolean[Math.max(0, look)];
    // 井只挖到箱子正上方一格：箱子本身和下面两格的流体永远挖不到，不能算风险
    int floorY = currentChest == null ? Integer.MIN_VALUE : currentChest.y();
    for (int i = 0; i < ahead.length; i++) {
        BlockPos p = digPos.down(i + 1);
        ahead[i] = p.getY() > floorY && isFluid(p);
    }
    BlockState st = mc.world.getBlockState(digPos);
    return ShaftFluidLogic.assess(below, north, south, west, east, ahead,
        isUnbreakable(digPos, st));
}

ShaftFluidLogic.Risk assessTunnelRisk(BlockPos pos) {
    boolean fluid = isFluid(pos) || isFluid(pos.up());
    boolean north = isFluid(pos.north()) || isFluid(pos.north().up());
    boolean south = isFluid(pos.south()) || isFluid(pos.south().up());
    boolean west = isFluid(pos.west()) || isFluid(pos.west().up());
    boolean east = isFluid(pos.east()) || isFluid(pos.east().up());
    BlockState st = mc.world.getBlockState(pos);
    return ShaftFluidLogic.assess(fluid, north, south, west, east, new boolean[0],
        isUnbreakable(pos, st));
}

boolean isWardenNear() {
    int r = wardenDistanceSetting.get();
    if (r <= 0 || mc.world == null || mc.player == null) return false;
    double r2 = (double) r * r;
    for (var entity : mc.world.getEntities()) {
        if (entity instanceof net.minecraft.entity.mob.WardenEntity
            && mc.player.squaredDistanceTo(entity) <= r2) {
            return true;
        }
    }
    return false;
}

void abortShaft(String reason, boolean fluid, String blacklistReason) {
    warning("中止竖井：" + reason);
    releaseForward();
    PathManagers.get().stop();
    // 开箱时中止：先关界面，否则升井会卡在箱子上
    if (mc.player != null
        && mc.player.currentScreenHandler != mc.player.playerScreenHandler) {
        mc.player.closeHandledScreen();
    }
    boolean blacklist = blacklistReason != null;
    if (fluid && !blacklistOnFluidSetting.get()) {
        // 用户关掉了「遇流体拉黑」：升井后暂停，不再自动重试同一箱
        blacklist = false;
        pauseAfterAscent = true;
    }
    if (blacklist) {
        blacklistCurrentChest(blacklistReason);
        currentChest = null;
    }
    state = State.ASCEND;
    stateTicks = 0;
    statusText = "升井";
}

void blacklistCurrentChest(String reason) {
    if (currentChest == null) return;
    String scope = scope();
    if (scope != null) {
        store.blacklistChest(scope, currentChest.x(), currentChest.y(), currentChest.z(), reason);
        saveStore();
    }
    failedTotal++;
    warning("拉黑当前箱子（" + reason + "），换下一个目标。");
    currentChest = null;
    boolean underground = (state == State.DIG || state == State.LOOT
        || state == State.ASCEND)
        && shaftColumn != null && shaftTopY > mc.world.getBottomY()
        && mc.player.getBlockY() < shaftTopY - 1;
    if (EnchantedGoldStore.REASON_TARGET_MISSING.equals(reason)) {
        fakeCityFailures++;
        // 在地底不能直接切城起飞；等升井后再算，避免从竖井里启动飞行
        if (fakeCityFailures >= 3 && currentCity != null) {
            if (!underground) {
                store.blacklistCity(scope, currentCity.centerX(), currentCity.centerZ(),
                    EnchantedGoldStore.REASON_FAKE_CITY);
                saveStore();
                warning("同一座城连续 3 个目标失真，判定假城，整城拉黑。");
                fakeCityFailures = 0;
                // 已经在空中或地面：直接换下一座城并起飞，不走 NEXT_TARGET 的单箱逻辑
                if (advanceCity()) beginTakeoff();
                return;
            }
            // 地底不能直接起飞：先升井，回到地表再拉黑整城
            fakeCityBlacklistPending = true;
        }
    }
    if (underground) {
        state = State.ASCEND;
        stateTicks = 0;
        statusText = "升井";
    } else if (fakeCityBlacklistPending) {
        // 空中发现假城：先落地把整城写进黑名单，再起飞
        enterLowFuelLanding();
        statusText = "落地拉黑整城";
    } else {
        state = State.NEXT_TARGET;
        stateTicks = 0;
        statusText = "换目标";
    }
}

BlockPos resolveChestPos() {
    if (currentChest == null) return null;
    BlockPos exact = new BlockPos(currentChest.x(), currentChest.y(), currentChest.z());
    if (mc.world.getBlockState(exact).getBlock() instanceof ChestBlock) return exact;
    // 优先看自己脚下这一格：井就挖在箱子正上方，人在箱子上面时它必然在脚下
    BlockPos below = mc.player.getBlockPos().down();
    if (mc.world.getBlockState(below).getBlock() instanceof ChestBlock) return below;
    // 只找 ±1 格，避免把隔壁箱子误认成目标
    for (int dy = -1; dy <= 1; dy++) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                BlockPos p = exact.add(dx, dy, dz);
                if (mc.world.getBlockState(p).getBlock() instanceof ChestBlock) return p;
            }
        }
    }
    return null;
}

/** 落点在水里时，就近找一块干燥、两格空气、脚下实心的地面。 */
BlockPos findSafeLandingSpot() {
    BlockPos center = mc.player.getBlockPos();
    List<BlockPos> spots = new ArrayList<>();
    for (int dx = -64; dx <= 64; dx += 4) {
        for (int dz = -64; dz <= 64; dz += 4) {
            int x = center.getX() + dx;
            int z = center.getZ() + dz;
            if (!isChunkLoaded(x, z)) continue;
            int y = surfaceY(x, z);
            if (y <= mc.world.getBottomY() + 2) continue;
            BlockPos feet = new BlockPos(x, y + 1, z);
            if (!mc.world.getBlockState(feet).isAir()) continue;
            if (!mc.world.getBlockState(feet.up()).isAir()) continue;
            if (!mc.world.getBlockState(feet.down()).isSolidBlock(mc.world, feet.down())) continue;
            if (isFluid(feet) || isFluid(feet.up()) || isFluid(feet.down())) continue;
            spots.add(feet);
        }
    }
    spots.sort(Comparator.comparingDouble(p ->
        mc.player.squaredDistanceTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5)));
    return spots.isEmpty() ? null : spots.get(0);
}

/** 箱子周围 1~3 格、同层或上一层的站立点，绝不站箱子正上方。 */
BlockPos findChestStandSpot(BlockPos chest) {
    List<BlockPos> spots = new ArrayList<>();
    for (int[] c : StashChestSpotLogic.candidates(chest.getX(), chest.getY(), chest.getZ())) {
        BlockPos p = new BlockPos(c[0], c[1], c[2]);
        if (!mc.world.getBlockState(p).isAir()) continue;
        if (!mc.world.getBlockState(p.up()).isAir()) continue;
        if (!mc.world.getBlockState(p.down()).isSolidBlock(mc.world, p.down())) continue;
        if (isFluid(p) || isFluid(p.up())) continue;
        if (p.equals(chest.up())) continue;
        spots.add(p);
    }
    spots.sort(Comparator.comparingDouble(p ->
        mc.player.squaredDistanceTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5)));
    return spots.isEmpty() ? null : spots.get(0);
}
    abstract boolean advanceCity();
    abstract boolean pickChestInCity();
    abstract void beginTakeoff();
    abstract void enterLowFuelLanding();
}
