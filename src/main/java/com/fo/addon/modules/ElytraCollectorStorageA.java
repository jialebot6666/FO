
package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.elytra.pure.EndLocator;
import com.fo.addon.pathing.PathManagers;
import com.seedfinding.mcbiome.source.BiomeSource;
import com.seedfinding.mcbiome.source.EndBiomeSource;
import com.seedfinding.mccore.rand.ChunkRand;
import com.seedfinding.mccore.util.block.BlockRotation;
import com.seedfinding.mccore.util.data.Pair;
import com.seedfinding.mccore.util.pos.BPos;
import com.seedfinding.mccore.util.pos.CPos;
import com.seedfinding.mccore.version.MCVersion;
import com.seedfinding.mcfeature.structure.EndCity;
import com.seedfinding.mcfeature.structure.generator.Generator;
import com.seedfinding.mcfeature.structure.generator.structure.EndCityGenerator;
import com.seedfinding.mcnoise.simplex.SimplexNoiseSampler;
import com.seedfinding.mcseed.lcg.LCG;
import com.seedfinding.mcseed.rand.JRand;
import com.seedfinding.mcterrain.TerrainGenerator;
import com.seedfinding.mcterrain.terrain.EndTerrainGenerator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringListSetting;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.world.BlockView;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.registry.Registry;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3i;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.network.packet.Packet;
import net.minecraft.block.BlockState;
import net.minecraft.state.property.Properties;
import net.minecraft.state.property.Property;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.world.Heightmap;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.util.math.noise.InterpolatedNoiseSampler;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.DataComponentTypes;

public abstract class ElytraCollectorStorageA extends ElytraCollectorSearch {
    protected ElytraCollectorStorageA(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void onStorageTick() {
    try {
        ++this.storageTick;
        if (this.storageTick > 1200) {
            this.stopTask("存储会话超时 (阶段=" + String.valueOf(this.storagePhase) + ")，停止任务.");
            return;
        }
        this.releaseForward();
        this.execMoves();
        switch (this.storagePhase.ordinal()) {
            case 1: {
                this.onPlaceEc();
                break;
            }
            case 2: {
                this.onOpenEc();
                break;
            }
            case 3: {
                this.onPickBox();
                break;
            }
            case 4: {
                this.onCloseScreen();
                break;
            }
            case 5: {
                this.onPlaceBox();
                break;
            }
            case 6: {
                this.onOpenBox();
                break;
            }
            case 7: {
                this.onFillBox();
                break;
            }
            case 8: {
                if (this.freeSlots() <= this.freeSlotDump.get() && this.countElytraMain() > 0) {
                    this.supplyPauseDump = true;
                    this.resupplyRescan = true;
                    this.dumpNeeded = true;
                    this.info("补给暂停: 背包剩余 " + this.freeSlots() + " 槽，先回收补给盒、存鞘翅腾背包.", new Object[0]);
                    this.storagePhase = StoragePhase.MINE_BOX;
                    this.storageTick = 0;
                    break;
                }
                this.onTakeSupplies();
                break;
            }
            case 9: {
                this.onMineBox();
                break;
            }
            case 10: {
                this.onMineEc();
                break;
            }
        }
    }
    catch (Throwable t) {
        this.error("存储会话异常: " + String.valueOf(t), new Object[0]);
        t.printStackTrace();
        this.stopTask("存储会话异常，停止任务.");
    }
}

void onPlaceEc() {
    if (this.storageTick == 1) {
        net.minecraft.util.math.BlockPos existing;
        if (this.ecOpenFailCount == 0 && (existing = this.findNearbyEnderChest(5)) != null) {
            this.ecPos = existing;
            this.info("存储: 发现周围已有末影箱，直接打开.", new Object[0]);
            this.storagePhase = StoragePhase.OPEN_EC;
            this.storageTick = 0;
            this.openRetry = 0;
            return;
        }
        int ecSlot = this.findItemSlot(net.minecraft.item.Items.ENDER_CHEST);
        if (ecSlot == -1) {
            this.stopTask("背包里没有末影箱，停止任务.");
            return;
        }
        this.ecBaseline = this.countItem(net.minecraft.item.Items.ENDER_CHEST);
        this.ensureItemSelected(ecSlot);
        this.placeCandidates = this.findPlaceSpots(null);
        if (this.placeCandidates.isEmpty() && this.waypoints != null && this.waypoints.p2() != null) {
            this.info("附近无空位，改用检测潜影贝的位置附近放置.", new Object[0]);
            this.placeCandidates = this.findPlaceSpotsAt(this.waypoints.p2(), null);
        }
        if (this.placeCandidates.isEmpty()) {
            this.stopTask("找不到放置末影箱的位置，停止任务.");
            return;
        }
        this.placeIndex = 0;
        this.lastPlaceClick = -100;
        this.placeClickAttempts = 0;
    }
    if (this.storageTick >= 4 && this.storageTick - this.lastPlaceClick >= 8) {
        if (this.placeIndex >= this.placeCandidates.size()) {
            this.stopTask("末影箱放置失败 (已尝试所有候选位置)，停止任务.");
            return;
        }
        net.minecraft.util.math.BlockPos spot = this.placeCandidates.get(this.placeIndex);
        if (this.mc.player.squaredDistanceTo((double)spot.getX() + 0.5, (double)spot.getY() + 0.5, (double)spot.getZ() + 0.5) > 16.0) {
            if (!PathManagers.get().isPathing()) {
                PathManagers.get().moveTo(spot, false);
            }
            return;
        }
        this.lastPlaceClick = this.storageTick;
        ++this.placeClickAttempts;
        this.ecPos = spot;
        this.faceBlockForPlace(spot.down(), net.minecraft.util.math.Direction.UP);
        this.interactAt(spot.down());
        if (this.placeClickAttempts >= 2) {
            ++this.placeIndex;
            this.placeClickAttempts = 0;
        }
    }
    if (this.ecPos != null && this.isEnderChestBlock(this.mc.world.getBlockState(this.ecPos))) {
        PathManagers.get().stop();
        this.storagePhase = StoragePhase.OPEN_EC;
        this.storageTick = 0;
        this.openRetry = 0;
        return;
    }
    if (this.storageTick > 80) {
        this.stopTask("末影箱放置失败 (超时)，停止任务.");
    }
}

net.minecraft.util.math.BlockPos findNearbyEnderChest(int radius) {
    net.minecraft.util.math.BlockPos.Mutable m = new net.minecraft.util.math.BlockPos.Mutable();
    net.minecraft.util.math.BlockPos p = this.mc.player.getBlockPos();
    for (int dx = -radius; dx <= radius; ++dx) {
        for (int dz = -radius; dz <= radius; ++dz) {
            for (int dy = -2; dy <= 2; ++dy) {
                m.set(p.getX() + dx, p.getY() + dy, p.getZ() + dz);
                if (!this.isEnderChestBlock(this.mc.world.getBlockState((net.minecraft.util.math.BlockPos)m))) continue;
                return m.toImmutable();
            }
        }
    }
    return null;
}

void onOpenEc() {
    if (this.storageTick == 1) {
        if (this.ecPos == null || !this.isEnderChestBlock(this.mc.world.getBlockState(this.ecPos))) {
            this.info("末影箱不在原位，重新放置.", new Object[0]);
            this.storagePhase = StoragePhase.PLACE_EC;
            this.storageTick = 0;
            return;
        }
        this.standingMovedOff = false;
    }
    if (!this.standingMovedOff && this.isStandingOnBlock(this.ecPos)) {
        net.minecraft.util.math.BlockPos off = this.findStandOffSpot(this.ecPos);
        if (off != null && !PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(off, false);
            this.info("存储: 玩家站在末影箱上，先走下来再打开.", new Object[0]);
        }
        if (this.isStandingOnBlock(this.ecPos)) {
            return;
        }
        this.standingMovedOff = true;
    }
    if (this.openRetry < 5 && this.storageTick == 1 + this.openRetry * 20) {
        this.faceBlockForPlace(this.ecPos, net.minecraft.util.math.Direction.UP);
        this.interactAt(this.ecPos);
        ++this.openRetry;
    }
    if (this.isContainerOpen()) {
        if (this.storageTick < 3) {
            return;
        }
        this.ecOpenFailCount = 0;
        this.storagePhase = StoragePhase.PICK_BOX;
        this.storageTick = 0;
    } else if (this.storageTick > 93) {
        if (this.isStandingOnBlock(this.ecPos)) {
            this.standingMovedOff = false;
            this.storageTick = 0;
            this.info("打开末影箱失败且玩家站在末影箱上，先走下来再重试.", new Object[0]);
            return;
        }
        this.warning("打开末影箱失败 (已尝试 5 次)，放置新的末影箱再试.", new Object[0]);
        ++this.ecOpenFailCount;
        this.storagePhase = StoragePhase.PLACE_EC;
        this.storageTick = 0;
        this.ecPos = null;
        this.openRetry = 0;
    }
}

void onPickBox() {
    net.minecraft.screen.ScreenHandler sh = this.mc.player.currentScreenHandler;
    int rows = this.currentRows();
    if (sh == null || rows <= 0) {
        this.stopTask("末影箱界面异常，停止任务.");
        return;
    }
    if (this.storageTick < 3) {
        return;
    }
    if (this.pickStep == 1) {
        if (!this.moveIdle()) {
            return;
        }
        int emptyScreen = this.firstEmptyPlayerScreenSlot(sh, rows);
        if (emptyScreen != -1) {
            this.pickInvSlot = emptyScreen - rows * 9 + 9;
            this.moveQueue.add(new MoveOp(-1, emptyScreen));
            this.pickStep = 2;
        } else {
            this.moveQueue.add(new MoveOp(-1, this.pickEcSlot));
            this.pickStep = 3;
        }
        return;
    }
    if (this.pickStep == 2) {
        if (!this.moveIdle()) {
            return;
        }
        this.boxInventorySlot = this.pickInvSlot;
        this.boxFromInventory = false;
        this.pickStep = 0;
        this.afterClose = StoragePhase.PLACE_BOX;
        this.storagePhase = StoragePhase.CLOSE_SCREEN;
        this.storageTick = 0;
        return;
    }
    if (this.pickStep == 3) {
        if (!this.moveIdle()) {
            return;
        }
        this.pickStep = 0;
        if (this.boxPurposeSupply) {
            this.stopTask("背包无空位放潜影盒，无法补货，停止任务.");
            return;
        }
        this.stopTask("背包无空位放潜影盒，无法存鞘翅，停止任务.");
        return;
    }
    if (!this.moveIdle()) {
        return;
    }
    if (this.boxInventorySlot != -1) {
        int screenSlot = this.invSlotToScreen(rows, this.boxInventorySlot);
        if (this.firstEmptyContainerSlot(sh, rows) == -1) {
            this.stopTask("末影箱已满，无法归还潜影盒，停止任务.");
            return;
        }
        this.click(net.minecraft.screen.slot.SlotActionType.QUICK_MOVE, screenSlot);
        this.boxInventorySlot = -1;
        return;
    }
    int nonEmpty = 0;
    StringBuilder items = new StringBuilder();
    for (int i = 0; i <= this.containerLast(rows); ++i) {
        net.minecraft.item.ItemStack st = sh.getSlot(i).getStack();
        if (st.isEmpty()) continue;
        ++nonEmpty;
        if (items.length() >= 80) continue;
        items.append(st.getItem().getName().getString()).append("(").append(st.getCount()).append(") ");
    }
    this.info("存储: 末影箱行数=" + rows + " 非空槽=" + nonEmpty + " [" + String.valueOf(items) + "]", new Object[0]);
    if (this.dumpNeeded) {
        boolean bl = this.dumpNeeded = this.countElytraMain() > 0;
    }
    if (!this.dumpNeeded && !this.resupplyNeeded) {
        this.storagePhase = StoragePhase.MINE_EC;
        this.storageTick = 0;
        return;
    }
    if (this.dumpNeeded) {
        int bpBox = this.findBackpackBoxWithSpace();
        if (bpBox != -1) {
            this.boxInventorySlot = bpBox;
            this.boxFromInventory = true;
            this.pickInvSlot = bpBox;
            this.boxPurposeSupply = false;
            this.afterClose = StoragePhase.PLACE_BOX;
            this.storagePhase = StoragePhase.CLOSE_SCREEN;
            this.storageTick = 0;
            return;
        }
        int ecBox = this.findEcBoxWithSpace(sh, rows);
        if (ecBox != -1) {
            this.pickEcSlot = ecBox;
            this.boxPurposeSupply = false;
            this.pickStep = 1;
            this.moveQueue.add(new MoveOp(ecBox, -1));
            return;
        }
        if (this.freeSlots() == 0) {
            this.completeTask("背包与末影箱全部放满，任务完成.");
            return;
        }
        this.info("没有空位潜影盒，鞘翅留在背包.", new Object[0]);
        this.dumpNeeded = false;
    }
    if (this.resupplyNeeded) {
        if (this.resupplyRescan) {
            this.resupplyRescan = false;
            this.supplyScanStart = 0;
            this.info("存储: 存鞘翅腾出空间，从末影箱开头重新扫描补给.", new Object[0]);
        }
        if (this.supplyScanStart > this.containerLast(rows)) {
            if (this.anyDeficit()) {
                this.stopTask("物资不足 (末影箱内已遍历完所有潜影盒)，停止任务.");
                return;
            }
            this.info("存储: 补货遍历完成.", new Object[0]);
            this.resupplyNeeded = false;
            this.storagePhase = StoragePhase.MINE_EC;
            this.storageTick = 0;
            return;
        }
        List<SupplyRule> rules = this.parseSupplies();
        for (int i = this.supplyScanStart; i <= this.containerLast(rows); ++i) {
            net.minecraft.item.ItemStack st = sh.getSlot(i).getStack();
            if (!st.isEmpty()) {
                if (!this.isShulkerBox(st)) {
                    if (!this.takeFailedItems.contains(st.getItem()) && this.needsItem(st.getItem())) {
                        this.supplyScanStart = i + 1;
                        this.click(net.minecraft.screen.slot.SlotActionType.QUICK_MOVE, i);
                        this.info("存储: 从末影箱直接拿取散放物资 " + st.getItem().getName().getString() + ".", new Object[0]);
                    } else {
                        this.supplyScanStart = i + 1;
                    }
                    return;
                }
                boolean hasSupply = false;
                for (SupplyRule r : rules) {
                    if (this.takeFailedItems.contains(r.item()) || !this.needsItem(r.item()) || !this.shulkerItems(st).contains(r.item())) continue;
                    hasSupply = true;
                    break;
                }
                if (hasSupply) {
                    this.supplyScanStart = i + 1;
                    this.pickEcSlot = i;
                    this.boxPurposeSupply = true;
                    this.pickStep = 1;
                    this.moveQueue.add(new MoveOp(i, -1));
                    return;
                }
                this.supplyScanStart = i + 1;
                return;
            }
            this.supplyScanStart = i + 1;
        }
        this.supplyScanStart = this.containerLast(rows) + 1;
        return;
    }
    this.storagePhase = StoragePhase.MINE_EC;
    this.storageTick = 0;
}

void onCloseScreen() {
    if (this.isContainerOpen()) {
        if (this.storageTick == 1) {
            this.mc.player.closeHandledScreen();
        }
        if (this.storageTick > 40) {
            this.stopTask("关闭容器界面超时，停止任务.");
            return;
        }
        return;
    }
    if (this.storageTick < 4) {
        return;
    }
    this.storagePhase = this.afterClose;
    this.afterClose = StoragePhase.NONE;
    this.storageTick = 0;
}

void onPlaceBox() {
    if (this.storageTick == 1) {
        if (this.boxInventorySlot == -1) {
            this.stopTask("潜影盒槽位丢失，停止任务.");
            return;
        }
        this.boxInventorySlot = this.ensureItemSelected(this.boxInventorySlot);
        this.placeCandidates = this.findBoxPlaceSpots(this.ecPos);
        this.boxPlaceFloorFallback = false;
        if (this.placeCandidates.isEmpty()) {
            this.info("附近没有挂放位置 (空气+上方实心)，改用地板放置.", new Object[0]);
            this.placeCandidates = this.findBoxFloorSpots(this.ecPos);
            this.boxPlaceFloorFallback = true;
        }
        if (this.placeCandidates.isEmpty()) {
            this.stopTask("找不到放置潜影盒的位置 (需要空气格且上方有方块)，停止任务.");
            return;
        }
        this.placeIndex = 0;
        this.lastPlaceClick = -100;
        this.placeClickAttempts = 0;
    }
    if (this.storageTick >= 4 && this.storageTick - this.lastPlaceClick >= 8) {
        net.minecraft.util.math.BlockPos spot;
        if (this.placeIndex >= this.placeCandidates.size()) {
            if (!this.boxPlaceFloorFallback) {
                this.info("挂放位置全部放置失败，改用地板放置.", new Object[0]);
                this.placeCandidates = this.findBoxFloorSpots(this.ecPos);
                this.boxPlaceFloorFallback = true;
                this.placeIndex = 0;
                this.placeClickAttempts = 0;
                if (this.placeCandidates.isEmpty()) {
                    this.stopTask("潜影盒放置失败 (找不到地板放置位置)，停止任务.");
                    return;
                }
            } else {
                this.stopTask("潜影盒放置失败 (已尝试所有候选位置)，停止任务.");
                return;
            }
        }
        if (this.mc.player.squaredDistanceTo((double)(spot = this.placeCandidates.get(this.placeIndex)).getX() + 0.5, (double)spot.getY() + 0.5, (double)spot.getZ() + 0.5) > 16.0) {
            if (!PathManagers.get().isPathing()) {
                PathManagers.get().moveTo(spot, false);
            }
            return;
        }
        this.lastPlaceClick = this.storageTick;
        ++this.placeClickAttempts;
        this.boxPos = spot;
        this.boxBaseline = this.countBoxes();
        if (this.boxPlaceFloorFallback) {
            this.faceBlockForPlace(spot.down(), net.minecraft.util.math.Direction.UP);
            this.interactAt(spot.down(), net.minecraft.util.math.Direction.UP);
        } else {
            this.faceBlockForPlace(spot.up(), net.minecraft.util.math.Direction.DOWN);
            this.interactAt(spot.up(), net.minecraft.util.math.Direction.DOWN);
        }
        if (this.placeClickAttempts >= 2) {
            ++this.placeIndex;
            this.placeClickAttempts = 0;
        }
    }
    if (this.boxPos != null && this.isShulkerBlock(this.mc.world.getBlockState(this.boxPos))) {
        PathManagers.get().stop();
        this.storagePhase = StoragePhase.OPEN_BOX;
        this.storageTick = 0;
        return;
    }
    if (this.storageTick > 160) {
        this.stopTask("潜影盒放置失败 (超时)，停止任务.");
    }
}
    abstract void afterStorageSession();
    abstract void onOpenBox();
    abstract void onFillBox();
    abstract void onTakeSupplies();
    abstract void onMineBox();
    abstract void onMineEc();
}
