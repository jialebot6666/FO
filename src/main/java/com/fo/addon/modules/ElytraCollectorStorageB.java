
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

public abstract class ElytraCollectorStorageB extends ElytraCollectorStorageA {
    protected ElytraCollectorStorageB(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void onOpenBox() {
    if (this.storageTick == 1) {
        if (this.boxPos == null || !this.isShulkerBlock(this.mc.world.getBlockState(this.boxPos))) {
            this.warning("潜影盒不在原位，挖掉重来.", new Object[0]);
            this.storagePhase = StoragePhase.MINE_BOX;
            this.storageTick = 0;
            return;
        }
        this.standingMovedOff = false;
    }
    if (!this.standingMovedOff && this.isStandingOnBlock(this.boxPos)) {
        net.minecraft.util.math.BlockPos off = this.findStandOffSpot(this.boxPos);
        if (off != null && !PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(off, false);
            this.info("存储: 玩家站在潜影盒上，先走下来再打开.", new Object[0]);
        }
        if (this.isStandingOnBlock(this.boxPos)) {
            return;
        }
        this.standingMovedOff = true;
    }
    if (this.openRetry < 5 && this.storageTick == 1 + this.openRetry * 20) {
        this.lookAtBoxCenter();
        ++this.openRetry;
    }
    if (this.openRetry > 0 && this.boxOpenClickTick == -1 && this.isLookingAtBox()) {
        this.boxOpenClickTick = this.storageTick;
        Utils.rightClick();
    } else if (this.boxOpenClickTick != -1 && !this.isContainerOpen() && this.storageTick - this.boxOpenClickTick > 8) {
        this.boxOpenClickTick = -1;
    }
    if (this.isContainerOpen()) {
        if (this.storageTick < 3) {
            return;
        }
        this.storagePhase = this.boxPurposeSupply ? StoragePhase.TAKE_SUPPLIES : StoragePhase.FILL_BOX;
        this.storageTick = 0;
        this.openRetry = 0;
        this.boxOpenClickTick = -1;
    } else if (this.storageTick > 93) {
        if (this.isStandingOnBlock(this.boxPos)) {
            this.standingMovedOff = false;
            this.storageTick = 0;
            this.openRetry = 0;
            this.boxOpenClickTick = -1;
            this.info("打开潜影盒失败且玩家站在潜影盒上，先走下来再重试.", new Object[0]);
            return;
        }
        this.warning("打开潜影盒失败 (已尝试 5 次)，挖掉重来.", new Object[0]);
        this.storagePhase = StoragePhase.MINE_BOX;
        this.storageTick = 0;
        this.openRetry = 0;
        this.boxOpenClickTick = -1;
    }
}

void onFillBox() {
    net.minecraft.screen.ScreenHandler sh = this.mc.player.currentScreenHandler;
    int rows = this.currentRows();
    if (sh == null || rows <= 0) {
        this.stopTask("潜影盒界面异常，停止任务.");
        return;
    }
    if (this.storageTick < 3) {
        return;
    }
    if (!this.moveIdle()) {
        return;
    }
    if (this.fillIndex == -1) {
        this.fillIndex = this.playerFirst(rows);
        this.info("存储: 开始往潜影盒存鞘翅.", new Object[0]);
    }
    if (this.fillStuckSlot >= 0) {
        if (sh.getSlot(this.fillStuckSlot).getStack().getItem() == net.minecraft.item.Items.ELYTRA) {
            ++this.fillStuckTicks;
            if (this.fillStuckTicks > 20) {
                this.fillIndex = -1;
                this.fillStuckSlot = -1;
                this.fillStuckTicks = 0;
                this.info("存储: 潜影盒已满.", new Object[0]);
                this.afterClose = StoragePhase.MINE_BOX;
                this.storagePhase = StoragePhase.CLOSE_SCREEN;
                this.storageTick = 0;
            }
            return;
        }
        this.fillStuckSlot = -1;
        this.fillStuckTicks = 0;
    }
    int src = -1;
    for (int s = this.fillIndex; s <= this.playerLast(rows); ++s) {
        if (sh.getSlot(s).getStack().getItem() != net.minecraft.item.Items.ELYTRA) continue;
        src = s;
        break;
    }
    if (src == -1) {
        this.fillIndex = -1;
        this.info("存储: 鞘翅已全部存入潜影盒.", new Object[0]);
        this.afterClose = StoragePhase.MINE_BOX;
        this.storagePhase = StoragePhase.CLOSE_SCREEN;
        this.storageTick = 0;
        return;
    }
    this.fillIndex = src + 1;
    this.fillStuckSlot = src;
    this.fillStuckTicks = 0;
    this.click(net.minecraft.screen.slot.SlotActionType.QUICK_MOVE, src);
}

void onTakeSupplies() {
    net.minecraft.screen.ScreenHandler sh = this.mc.player.currentScreenHandler;
    int rows = this.currentRows();
    if (sh == null || rows <= 0) {
        this.stopTask("潜影盒界面异常，停止任务.");
        return;
    }
    if (this.storageTick < 3) {
        return;
    }
    if (!this.moveIdle()) {
        return;
    }
    SupplyRule target = null;
    List<SupplyRule> rules = this.parseSupplies();
    for (SupplyRule rule : rules) {
        if (this.takeFailedItems.contains(rule.item()) || rule.batch() - this.countItem(rule.item()) <= 0) continue;
        for (int c = 0; c <= this.containerLast(rows); ++c) {
            net.minecraft.item.ItemStack st = sh.getSlot(c).getStack();
            if (st.isEmpty() || st.getItem() != rule.item()) continue;
            target = rule;
            break;
        }
        if (target == null) continue;
        break;
    }
    if (target != null) {
        for (int c = 0; c <= this.containerLast(rows); ++c) {
            net.minecraft.item.ItemStack st = sh.getSlot(c).getStack();
            if (st.isEmpty() || st.getItem() != target.item()) continue;
            if (this.takeStuckSlot == c) {
                ++this.takeStuckTicks;
                if (this.takeStuckTicks > 30) {
                    this.takeStuckSlot = -1;
                    this.takeStuckTicks = 0;
                    int boxFree = this.firstEmptyContainerSlot(sh, rows);
                    if (boxFree != -1) {
                        int elytra = this.findUnwornElytraSlot(sh, rows);
                        if (elytra != -1) {
                            this.moveQueue.add(new MoveOp(elytra, boxFree));
                            this.info("存储: 背包空间不足，先把鞘翅放入盒子腾出空位.", new Object[0]);
                        } else {
                            int junk = this.findJunkSlotInPlayer(sh, rows, rules);
                            if (junk != -1) {
                                this.moveQueue.add(new MoveOp(junk, boxFree));
                                this.info("存储: 背包已满，先把杂物放入盒子腾出空位.", new Object[0]);
                            } else {
                                this.takeFailedItems.add(target.item());
                                this.info("存储: 背包无空位且无杂物可腾，补货 " + target.item().getName().getString() + " 跳过.", new Object[0]);
                            }
                        }
                    } else {
                        this.takeFailedItems.add(target.item());
                        this.info("存储: 盒子已满无法腾位，补货 " + target.item().getName().getString() + " 跳过.", new Object[0]);
                    }
                }
                return;
            }
            this.takeStuckSlot = c;
            this.takeStuckTicks = 0;
            this.click(net.minecraft.screen.slot.SlotActionType.QUICK_MOVE, c);
            return;
        }
        this.takeStuckSlot = -1;
        this.takeStuckTicks = 0;
    }
    ++this.takeEmptyTicks;
    if (this.takeEmptyTicks < 10) {
        return;
    }
    this.takeEmptyTicks = 0;
    this.takeStuckSlot = -1;
    this.takeStuckTicks = 0;
    this.info("存储: 本盒物资已拿取完毕 (所有能拿且需要的).", new Object[0]);
    this.afterClose = StoragePhase.MINE_BOX;
    this.storagePhase = StoragePhase.CLOSE_SCREEN;
    this.storageTick = 0;
}

void onMineBox() {
    net.minecraft.block.BlockState s = this.mc.world.getBlockState(this.boxPos);
    if (this.isShulkerBlock(s)) {
        if (this.storageTick == 1) {
            this.pickupWaitStart = -1;
            PathManagers.get().stop();
            if (this.findSilkTouchSlot() == -1) {
                this.stopTask("需要精准采集工具才能回收潜影盒，停止任务.");
                return;
            }
            PathManagers.get().mine(s.getBlock());
            this.info("用 寻路 (精准采集) 挖掘潜影盒.", new Object[0]);
        } else if (this.storageTick > 600) {
            this.stopTask("寻路 挖掘潜影盒超时，停止任务.");
        }
        return;
    }
    if (this.pickupWaitStart == -1) {
        this.pickupWaitStart = this.storageTick;
        PathManagers.get().stop();
    }
    if (this.countBoxes() >= this.boxBaseline) {
        this.boxInventorySlot = this.pickInvSlot >= 0 && this.pickInvSlot < 36 && this.isShulkerBox((net.minecraft.item.ItemStack)this.mc.player.getInventory().getStack(this.pickInvSlot)) ? this.pickInvSlot : this.findBackpackShulkerBox();
        this.storagePhase = this.dumpNeeded || this.resupplyNeeded ? StoragePhase.OPEN_EC : StoragePhase.MINE_EC;
        this.storageTick = 0;
        this.pickupWaitStart = -1;
        return;
    }
    if (this.storageTick > this.pickupWaitStart + 200) {
        this.warning("潜影盒掉落未拾取，继续任务.", new Object[0]);
        this.boxInventorySlot = -1;
        this.boxFromInventory = false;
        this.storagePhase = this.dumpNeeded || this.resupplyNeeded ? StoragePhase.OPEN_EC : StoragePhase.MINE_EC;
        this.storageTick = 0;
        this.pickupWaitStart = -1;
        return;
    }
    net.minecraft.entity.ItemEntity it = this.findItemEntityNear(this.boxPos, 8.0);
    if (it != null && !PathManagers.get().isPathing()) {
        PathManagers.get().moveTo(it.getBlockPos(), false);
    }
}

void onMineEc() {
    net.minecraft.block.BlockState s = this.mc.world.getBlockState(this.ecPos);
    if (this.isEnderChestBlock(s)) {
        if (this.storageTick == 1) {
            this.pickupWaitStart = -1;
            PathManagers.get().stop();
            if (this.findSilkTouchSlot() == -1) {
                this.stopTask("需要精准采集工具才能回收末影箱，停止任务.");
                return;
            }
            PathManagers.get().mine(net.minecraft.block.Blocks.ENDER_CHEST);
            this.info("用 寻路 (精准采集) 挖掘末影箱.", new Object[0]);
        } else if (this.storageTick > 600) {
            this.stopTask("寻路 挖掘末影箱超时，停止任务.");
        }
        return;
    }
    if (this.pickupWaitStart == -1) {
        this.pickupWaitStart = this.storageTick;
        PathManagers.get().stop();
    }
    if (this.countItem(net.minecraft.item.Items.ENDER_CHEST) >= this.ecBaseline) {
        this.afterStorageSession();
        return;
    }
    if (this.storageTick > this.pickupWaitStart + 400) {
        this.warning("末影箱掉落未拾取 (挖末影箱需要精准采集)，继续任务.", new Object[0]);
        this.afterStorageSession();
        return;
    }
    net.minecraft.entity.ItemEntity it = this.findItemEntityNear(this.ecPos, 8.0);
    if (it != null && !PathManagers.get().isPathing()) {
        PathManagers.get().moveTo(it.getBlockPos(), false);
    }
}

void afterStorageSession() {
    this.storagePhase = StoragePhase.NONE;
    this.storageTick = 0;
    this.pickupWaitStart = -1;
    if (this.supplyLandingResume) {
        this.supplyLandingResume = false;
        if (this.countFireworks() > 4) {
            this.supplyFailCount = 0;
        }
        this.info("燃料补给完成，继续飞向当前目标.", new Object[0]);
        this.firstFireworkDone = false;
        this.landingRecover = false;
        this.state = State.RISING;
        this.stateTick = 0;
        return;
    }
    if (this.state == State.COLLECTING && this.collectStep == CollectStep.EQUIP) {
        this.info("船旁存储会话结束，先走回降落点再起飞.", new Object[0]);
        this.advance(CollectStep.EXIT_P1);
    } else {
        this.relaunchAfterShip();
    }
}
}
