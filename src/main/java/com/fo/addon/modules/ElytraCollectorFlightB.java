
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

public abstract class ElytraCollectorFlightB extends ElytraCollectorFlightA {
    protected ElytraCollectorFlightB(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void onCollecting() {
    switch (this.collectStep.ordinal()) {
        case 0: {
            if (!this.reached(this.waypoints.p1(), 2.5)) break;
            this.advance(CollectStep.TO_P2);
            break;
        }
        case 1: {
            if (!this.reached(this.waypoints.p2(), 2.5)) break;
            this.advance(CollectStep.WAIT_SHULKER);
            break;
        }
        case 2: {
            if (!this.hasShulkerAtGuard()) {
                this.advance(CollectStep.TO_P3);
                break;
            }
            if (this.stateTick - this.lastGotoTick < 20) break;
            PathManagers.get().moveTo(this.waypoints.p2(), false);
            this.lastGotoTick = this.stateTick;
            break;
        }
        case 3: {
            if (!this.reached(this.waypoints.p3(), 2.0)) break;
            this.advance(CollectStep.HIT_FRAME);
            break;
        }
        case 4: {
            net.minecraft.entity.decoration.ItemFrameEntity frame = this.getNearestItemFrame(this.killAuraReach.get() + 2.0);
            if (frame != null && this.stateTick == 1) {
                boolean bl = this.frameHadElytra = frame.getHeldItemStack().getItem() == net.minecraft.item.Items.ELYTRA;
                if (!this.frameHadElytra) {
                    this.info("展示框里没有鞘翅，直接离开该船.", new Object[0]);
                    this.leaveShipNow();
                    return;
                }
            }
            if ((this.stateTick <= 1 || this.stateTick % 20 == 0) && this.noElytraTicks < 3) {
                ++this.noElytraTicks;
                this.hitItemFrame();
            }
            if (this.findDroppedElytra() != null || this.countElytraMain() > this.elytraBeforeFrame) {
                this.advance(CollectStep.PICK_UP);
                break;
            }
            if (this.stateTick <= 80) break;
            this.info("攻击展示框后没有鞘翅掉落，直接离开该船.", new Object[0]);
            this.leaveShipNow();
            break;
        }
        case 5: {
            net.minecraft.entity.ItemEntity item = this.findDroppedElytra();
            if (item != null) {
                this.walkTowards(item.getX(), item.getZ());
                if (!(item.squaredDistanceTo((net.minecraft.entity.Entity)this.mc.player) < 1.2)) break;
                this.mc.options.forwardKey.setPressed(false);
                break;
            }
            if (this.countElytraMain() > this.elytraBeforeFrame) {
                this.mc.options.forwardKey.setPressed(false);
                this.advance(CollectStep.EQUIP);
                break;
            }
            if (this.stateTick <= 60) break;
            this.info("鞘翅掉落消失未拾取，直接离开该船.", new Object[0]);
            this.leaveShipNow();
            break;
        }
        case 6: {
            if (this.isWearingFullDurabilityElytra()) {
                if (!this.pickupSessionDone) {
                    this.pickupSessionDone = true;
                    this.maybeStartSession();
                    if (this.storagePhase != StoragePhase.NONE) {
                        return;
                    }
                }
                this.advance(CollectStep.EXIT_P1);
                break;
            }
            this.equipElytra();
            break;
        }
        case 7: {
            if (!this.reached(this.waypoints.p1(), 2.5)) break;
            this.advance(CollectStep.EXIT_LANDING);
            break;
        }
        case 8: {
            if (!this.reached(this.waypoints.landing(), 2.5)) break;
            this.addBlacklist(this.current.headPos());
            this.info("该船完成，加入黑名单.", new Object[0]);
            this.finishShip();
            break;
        }
        case 9: {
            net.minecraft.util.math.BlockPos takeoff = this.takeoffFromP1 ? this.waypoints.p1() : this.waypoints.landing().down(4);
            if (!this.reached(takeoff, 2.5)) {
                if (this.stateTick > 400) {
                    this.stopTask("走不到起飞点，请手动离开船.");
                }
                break;
            }
            if (!this.canTakeOffHere()) {
                if (!this.takeoffFromP1) {
                    this.takeoffFromP1 = true;
                    this.stateTick = 0;
                    PathManagers.get().moveTo(this.waypoints.p1(), false);
                    this.info("起飞点上方有遮挡，改到船外起飞点再试.", new Object[0]);
                    break;
                }
                this.stopTask("船外起飞点上方仍被遮挡，请手动离开船.");
                break;
            }
            this.releaseForward();
            this.info("已到起飞点，起飞离开.", new Object[0]);
            this.state = State.RISING;
            this.stateTick = 0;
        }
    }
}

void advance(CollectStep next) {
    this.collectStep = next;
    this.stateTick = 0;
    this.lastGotoTick = 0;
    this.noElytraTicks = 0;
    this.frameHadElytra = false;
    this.pickupSessionDone = false;
    this.beginCollectStep();
}

/** 断开服务器连接（自动退出游戏） */
void disconnect(String reason) {
    if (this.mc.player == null || this.mc.player.networkHandler == null) {
        return;
    }
    this.mc.player.networkHandler.getConnection().disconnect(net.minecraft.text.Text.literal(reason));
}

/** 自动下线保护：断开服务器 + 停任务 + 关闭模块，避免重连后残留激活 */
void emergencyExit(String reason) {
    this.disconnect(reason);
    this.stopTask(reason);
    if (this.isActive()) {
        this.toggle();
    }
}

void stopTask(String reason) {
    this.info(reason, new Object[0]);
    this.searchCancelled = true;
    ++this.searchGeneration;
    this.searchThread = null;
    this.storagePhase = StoragePhase.NONE;
    this.storageTick = 0;
    this.landingRecover = false;
    this.recoveryYaw = 0.0f;
    this.recoverStageTick = 0;
    this.recoverCount = 0;
    this.releaseForward();
    this.resetStorageClick();
    if (this.state != State.IDLE) {
        this.state = State.IDLE;
    }
    PathManagers.get().stop();
    this.btnStart.set(false);
}

void completeTask(String reason) {
    this.stopTask(reason);
}

void finishShip() {
    this.maybeStartSession();
    if (this.storagePhase == StoragePhase.NONE) {
        this.relaunchAfterShip();
    }
}

void maybeStartSession() {
    this.dumpNeeded = this.freeSlots() <= this.freeSlotDump.get();
    this.resupplyNeeded = this.anyDeficit();
    if (this.dumpNeeded || this.resupplyNeeded) {
        this.info("存储会话: 存鞘翅=" + this.dumpNeeded + ", 补货=" + this.resupplyNeeded, new Object[0]);
        this.storagePhase = StoragePhase.PLACE_EC;
        this.storageTick = 0;
        this.ecPos = null;
        this.boxPos = null;
        this.boxInventorySlot = -1;
        this.boxFromInventory = false;
        this.supplyScanStart = 0;
        this.supplyPauseDump = false;
        this.resupplyRescan = false;
        this.releaseForward();
        PathManagers.get().stop();
    }
}

void relaunchAfterShip() {
    this.ships.clear();
    this.targetIndex = 0;
    this.searchExtends = 0;
    this.takeoffFacing = this.current != null ? this.current.facing() : null;
    this.firstFireworkDone = false;
    this.landingRecover = false;
    this.state = State.RISING;
    this.stateTick = 0;
    this.launchSearch();
}

void leaveShipNow() {
    this.addBlacklist(this.current.headPos());
    this.info("该船跳过并加入黑名单，重新搜索最近未去过的船.", new Object[0]);
    this.ships.clear();
    this.targetIndex = 0;
    this.searchExtends = 0;
    this.takeoffFacing = this.current.facing();
    this.firstFireworkDone = false;
    this.landingRecover = false;
    this.releaseForward();
    this.launchSearch();
    this.takeoffFromP1 = false;
    if (this.mc.player.isOnGround() && this.waypoints != null) {
        // 一律先走到起飞点、确认头顶 4 格开阔再起飞，绝不在船舱内原地升空
        this.info("先回起飞点确认头顶开阔，再离开该船.", new Object[0]);
        this.state = State.COLLECTING;
        this.collectStep = CollectStep.LEAVE_SHIP;
        this.stateTick = 0;
        this.beginCollectStep();
    } else {
        this.state = State.RISING;
        this.stateTick = 0;
    }
}

/** 起飞点头顶 3×3×4 是否全部是空气（防止在船舱/屋檐下起跳撞墙） */
boolean canTakeOffHere() {
    net.minecraft.util.math.BlockPos p = this.mc.player.getBlockPos();
    for (int dy = 1; dy <= 4; ++dy) {
        for (int dx = -1; dx <= 1; ++dx) {
            for (int dz = -1; dz <= 1; ++dz) {
                if (!this.mc.world.getBlockState(p.add(dx, dy, dz)).isAir()) {
                    return false;
                }
            }
        }
    }
    return true;
}

/** 强制拉升：低于危险 Y 时无条件抬头 + 烟花，升到目标 Y 自动停止（内嵌自 Ying 0.7.2 PullUp） */
void updatePullUp() {
    if (!this.pullUp.get()) {
        this.pullUpActive = false;
        return;
    }
    if (this.state == State.IDLE || this.state == State.DONE) {
        this.pullUpActive = false;
        return;
    }
    // 降落/恢复期间不拉升（与 Ying PullUp 原逻辑一致，避免打断降落）
    if (this.isLandingOrRecovering()) {
        if (this.pullUpActive) {
            this.pullUpActive = false;
            this.info("进入降落/恢复，暂停强制拉升.", new Object[0]);
        }
        return;
    }
    ++this.pullUpTick;
    if (this.pullUpActive) {
        if (this.mc.player.getY() >= (double)this.pullUpTargetY.get()) {
            this.pullUpActive = false;
            this.pullUpTick = 0;
            this.info("已升到目标高度 " + String.valueOf(this.pullUpTargetY.get()) + "，结束强制拉升.", new Object[0]);
        }
        return;
    }
    if (this.mc.player.getY() < (double)this.pullUpDangerY.get()) {
        this.pullUpActive = true;
        this.pullUpTick = 0;
        this.pullUpLastFireworkTick = -(int)Math.max(1L, Math.round(this.fireworkInterval.get() * 20.0));
        this.info("危险高度: 低于 " + String.valueOf(this.pullUpDangerY.get()) + "，强制拉升.", new Object[0]);
        this.abortStorageForPullUp();
        PathManagers.get().stop();
    }
}

void applyPullUp() {
    this.mc.player.setPitch(this.pullUpPitch.get().floatValue());
    this.mc.options.forwardKey.setPressed(true);
    if (!this.mc.player.isGliding()) {
        if (!this.mc.player.isOnGround()) {
            this.mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket(this.mc.player, net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket.Mode.START_FALL_FLYING));
        }
        return;
    }
    if ((long)(this.pullUpTick - this.pullUpLastFireworkTick) >= Math.max(1L, Math.round(this.fireworkInterval.get() * 20.0))) {
        this.useFirework();
        this.pullUpLastFireworkTick = this.pullUpTick;
    }
}
}
