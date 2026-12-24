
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

public abstract class ElytraCollectorFlightA extends ElytraCollectorMove {
    protected ElytraCollectorFlightA(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

void beginFlyToTarget() {
    if (this.targetIndex >= this.ships.size()) {
        this.completeTask("全部末地城已处理，任务完成.");
        return;
    }
    this.current = this.ships.get(this.targetIndex);
    this.waypoints = ShipWaypoints.from(this.current.headPos(), this.current.facing());
    this.climbing = false;
    this.headFound = false;
    this.frameAirChecked = false;
    this.frameAirEmpty = false;
    this.frameAirScanTicks = 0;
    this.fireworkBoostCooldown = 0;
    this.glideFailTicks = 0;
    this.glideRecoverTicks = 0;
    this.glideRecovering = false;
    this.fuelEmpty = false;
    this.supplyLandingResume = false;
    this.supplySpot = null;
    this.supplyFailCount = 0;
    this.exactHead = null;
    this.nearTicks = 0;
    this.scanAttempts = 0;
    this.firstFireworkDone = false;
    this.landingRecover = false;
    this.recoverCount = 0;
    this.stateTick = 0;
    this.info("飞向最近未去过的船，朝向=" + String.valueOf(this.current.facing()), new Object[0]);
    this.debugLog("近似龙头=" + this.current.headPos());
    this.state = State.FLYING;
}

void onRising() {
    if (!this.landingRecover && this.stateTick > 400) {
        this.error("起飞超时 (可能没穿鞘翅或没有烟花).", new Object[0]);
        this.state = State.IDLE;
        this.btnStart.set(false);
        this.releaseForward();
        return;
    }
    // 起跳防卡（内嵌自 Ying 0.7.2 ElytraJump）：连续两次检测在同一位置就用 Baritone 绕开
    if (this.antiStuckJump.get() && !this.landingRecover && !this.mc.player.isGliding()) {
        if (this.antiStuckResume > 0) {
            --this.antiStuckResume;
            return;
        }
        if (this.stateTick > 20 && this.stateTick % this.antiStuckInterval.get() == 0) {
            if (this.lastJumpPos != null && this.mc.player.getBlockPos().equals(this.lastJumpPos)) {
                ++this.jumpStuckCount;
            } else {
                this.jumpStuckCount = 0;
            }
            this.lastJumpPos = this.mc.player.getBlockPos().toImmutable();
            if (this.jumpStuckCount >= 2) {
                int off = this.antiStuckOffset.get();
                double rad = Math.toRadians(this.mc.player.getYaw());
                int bx = this.mc.player.getBlockX() + (int)Math.round(-Math.sin(rad) * (double)off);
                int bz = this.mc.player.getBlockZ() + (int)Math.round(Math.cos(rad) * (double)off);
                PathManagers.get().moveTo(new net.minecraft.util.math.BlockPos(bx, this.mc.player.getBlockY(), bz), false);
                this.antiStuckResume = this.antiStuckResumeTicks.get();
                this.jumpStuckCount = 0;
                this.info("起跳卡住，绕行.", new Object[0]);
                this.debugLog("绕行到 (" + bx + "," + this.mc.player.getBlockY() + "," + bz + ")");
                return;
            }
        }
    }
    if (this.mc.player.isOnGround() && this.stateTick <= 2) {
        this.maybeStartSession();
        if (this.storagePhase != StoragePhase.NONE) {
            return;
        }
    }
    if (this.landingRecover) {
        ++this.recoverStageTick;
        if (this.recoverStage == 0) {
            this.rotateFastTo(this.recoveryYaw, this.mc.player.getPitch());
        } else {
            this.rotateTo(this.yawTowards(this.waypoints.landing()), 37.72f);
        }
    } else if (this.takeoffFacing != null) {
        this.faceDirection(this.takeoffFacing);
    }
    if (!this.landingRecover || this.recoverStage != 1) {
        this.mc.player.setPitch(-45.0f);
    }
    this.mc.options.forwardKey.setPressed(true);
    if (!this.mc.player.isGliding()) {
        if (this.mc.player.isOnGround()) {
            PathManagers.get().stop();
            this.mc.player.jump();
        } else if (this.stateTick % 4 == 0) {
            this.mc.player.networkHandler.sendPacket((net.minecraft.network.packet.Packet)new net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket((net.minecraft.entity.Entity)this.mc.player, net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket.Mode.START_FALL_FLYING));
        }
        return;
    }
    if (!this.firstFireworkDone) {
        this.useFirework();
        this.firstFireworkDone = true;
        this.lastFireworkTick = this.stateTick;
    } else if (!(this.landingRecover && this.recoverStage == 1 || (long)(this.stateTick - this.lastFireworkTick) < Math.max(1L, Math.round(this.fireworkInterval.get() * 20.0)))) {
        this.useFirework();
        this.lastFireworkTick = this.stateTick;
    }
    if (this.landingRecover) {
        net.minecraft.util.math.BlockPos lp = this.waypoints.landing();
        if (this.recoverStage == 0) {
            if (this.mc.player.getY() >= (double)(lp.getY() + 25) || this.recoverStageTick > 600) {
                this.recoverStage = 1;
                this.recoverStageTick = 0;
                this.info("已拉升到降落点上方 25 格，用 俯冲巡航 模式飞向降落点.", new Object[0]);
            }
        } else if (this.horizontalDistance(lp) <= 3.0 || this.recoverStageTick > 600) {
            this.releaseForward();
            this.landingRecover = false;
            this.recoverStage = 0;
            this.recoverStageTick = 0;
            this.info("已回到降落点上方，进入缓降.", new Object[0]);
            this.state = State.LANDING;
            this.stateTick = 0;
        }
    } else if (this.mc.player.getY() >= (double)(this.riseHeight.get()).intValue()) {
        if (this.ships.isEmpty()) {
            this.mc.player.setPitch(-20.0f);
            this.mc.options.forwardKey.setPressed(true);
        } else {
            this.releaseForward();
            this.firstFireworkDone = false;
            this.beginFlyToTarget();
        }
    }
}

void onFlying() {
    if (!this.mc.player.isGliding()) {
        if (this.mc.player.isOnGround()) {
            this.glideFailTicks = 0;
            this.glideRecoverTicks = 0;
            this.glideRecovering = false;
            this.firstFireworkDone = false;
            this.takeoffFacing = null;
            this.state = State.RISING;
            this.stateTick = 0;
            return;
        }
        this.handleGlideFailure();
        return;
    }
    this.glideFailTicks = 0;
    this.glideRecoverTicks = 0;
    this.glideRecovering = false;

    // 烟花燃料耗尽：中止 p40 巡航，改为缓降寻找陆地补给
    if (this.autoFireworkBoost.get() && this.countFireworks() <= 4) {
        this.enterSupplyLanding();
        return;
    }

    net.minecraft.util.math.BlockPos lp = this.waypoints.landing();

    if (!this.headFound) {
        if (this.horizontalDistance(lp) < 80.0) {
            ++this.nearTicks;
            if (this.nearTicks == 1 && this.debugSetting.get() && !this.cityTerrainHigh()) {
                this.debugLog("注意: 地形高度判断不足 (船可能在虚空上)，改由龙头扫描确认.");
            }
            if (this.nearTicks % 20 == 0) {
                boolean loaded = true;
                for (int dx = -1; dx <= 1 && loaded; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (!this.mc.world.getChunkManager().isChunkLoaded((this.current.headPos().getX() >> 4) + dx, (this.current.headPos().getZ() >> 4) + dz)) {
                            loaded = false;
                            break;
                        }
                    }
                }
                if (loaded) {
                    ++this.scanAttempts;
                    DragonHead exact = this.findDragonHead(this.current.headPos(), 10, 40);
                    if (exact != null) {
                        this.exactHead = exact.pos();
                        this.waypoints = ShipWaypoints.from(this.exactHead, this.current.facing());
                        this.headFound = true;
                        this.info("已确认龙头，朝向=" + this.current.facing());
                        if (this.debugSetting.get()) {
                            int realTop = this.mc.world.getTopY(net.minecraft.world.Heightmap.Type.WORLD_SURFACE, this.exactHead.getX(), this.exactHead.getZ());
                            this.debugLog("龙头=(" + this.exactHead.getX() + "," + this.exactHead.getY() + "," + this.exactHead.getZ() + ") 龙头下地表=" + realTop + " 种子Y=" + this.current.headPos().getY());
                        }
                    } else {
                        this.info("检测龙头第 " + this.scanAttempts + "/7 次未找到.");
                        this.debugLog("检测目标=" + this.current.headPos().getX() + "," + this.current.headPos().getZ());
                    }
                }
            }
            if (!this.headFound && this.scanAttempts >= 7) {
                DragonHead last = this.findDragonHead(this.current.headPos(), 10, 200);
                if (last == null) {
                    this.warning("检测 7 次且整列无龙头，判定为假城，加入黑名单并重新搜索.");
                    this.addBlacklist(this.current.headPos());
                    this.sessionSkip.add(this.blacklistKey(this.current.headPos()));
                    this.ships.clear();
                    this.targetIndex = 0;
                    this.searchExtends = 0;
                    this.takeoffFacing = null;
                    this.firstFireworkDone = false;
                    this.state = State.RISING;
                    this.stateTick = 0;
                    this.launchSearch();
                    return;
                }
                this.exactHead = last.pos();
                this.waypoints = ShipWaypoints.from(this.exactHead, this.current.facing());
                this.headFound = true;
                this.info("整列扫描发现龙头，朝向=" + this.current.facing());
                this.debugLog("整列扫描龙头=" + this.exactHead);
            }
        } else {
            this.nearTicks = 0;
        }

        if (this.headFound) {
            this.stateTick = 0;
        }
    }

    if (this.headFound && !this.frameAirChecked) {
        if (this.frameAirScanTicks % 10 == 0) {
            net.minecraft.entity.decoration.ItemFrameEntity airFrame = this.findFrameNear(this.waypoints.p3(), 2.0);
            if (airFrame != null) {
                this.frameAirChecked = true;
                this.frameAirEmpty = airFrame.getHeldItemStack().getItem() != net.minecraft.item.Items.ELYTRA;
                if (this.frameAirEmpty) {
                    this.info("展示框里没有鞘翅，不降落：拉升到 最高高度 以上后跳过该船.");
                    this.climbing = true;
                } else {
                    this.info("展示框里有鞘翅，按原计划降落.");
                }
            }
        }
        ++this.frameAirScanTicks;
        if (this.frameAirScanTicks > 200) {
            this.frameAirChecked = true;
            this.frameAirEmpty = true;
            this.info("空中 200 tick 未找到展示框实体，按无鞘翅处理 (跳过该船).");
        }
    }

    boolean holdForFrame = this.headFound && !this.frameAirChecked && this.horizontalDistance(lp) <= 12.0;
    float yaw = !this.headFound && this.sweepScan.get() ? this.sweepYaw() : this.yawTowards(lp);
    if (holdForFrame) {
        yaw = this.mc.player.getYaw() + 4.0f;
    }
    double y = this.mc.player.getY();
    if (this.climbing) {
        if (y >= this.maxHeight.get() && !this.antiClimbActive) this.climbing = false;
    } else if (y <= this.minHeight.get()) {
        this.climbing = true;
    }

    // 防卡区块：只在"已确认龙头、飞向船"的阶段生效，避免干扰龙头扫描
    if (this.headFound && !this.frameAirEmpty) {
        this.updateAntiChunkClimb(lp);
    } else {
        this.antiClimbActive = false;
        this.antiClimbTicks = 0;
        this.antiClearStreak = 0;
    }

    float pitch = this.climbing ? -54.77f : 37.72f;
    if (holdForFrame) {
        pitch = this.climbing ? -54.77f : 0.0f;
    }
    if (this.pitchSmooth.get()) {
        float speed = pitch < this.smoothedPitch ? this.pitchRotateUp.get().floatValue() : this.pitchRotateDown.get().floatValue();
        this.smoothedPitch = ElytraCollector.stepToward(this.smoothedPitch, pitch, speed);
        pitch = this.smoothedPitch;
    } else {
        this.smoothedPitch = pitch;
    }

    this.rotateTo(yaw, pitch);
    this.mc.options.forwardKey.setPressed(true);

    // 自动补烟花（内嵌自 Jeff Mod Pitch40Util）：抬头速度不足 / 高度过低
    if (this.fireworkBoostCooldown > 0) {
        --this.fireworkBoostCooldown;
    }
    if (this.autoFireworkBoost.get()
            && this.fireworkBoostCooldown == 0
            && !holdForFrame
            && this.horizontalDistance(lp) > 20.0
            && this.mc.player.getY() < (double)this.maxHeight.get()) {
        boolean tooSlow = this.climbing && this.mc.player.getVelocity().y < this.fireworkVelocityThreshold.get();
        boolean tooLow = this.mc.player.getY() < (double)this.minHeight.get();
        if (tooSlow || tooLow) {
            this.useFirework();
            this.fireworkBoostCooldown = Math.max(this.fireworkBoostCooldownTicks.get(), (int)Math.max(1L, Math.round(this.fireworkInterval.get() * 20.0)));
        }
    }

    // 等框扫描期间绕圈，用烟花维持高度（不降落）
    if (holdForFrame && this.frameAirScanTicks > 0 && this.frameAirScanTicks % 40 == 0) {
        this.useFirework();
        this.fireworkBoostCooldown = Math.max(this.fireworkBoostCooldownTicks.get(), (int)Math.max(1L, Math.round(this.fireworkInterval.get() * 20.0)));
    }

    if (this.frameAirEmpty) {
        if (this.mc.player.getY() < this.maxHeight.get()) {
            this.climbing = true;
            if (this.fireworkBoostCooldown == 0 && this.stateTick - this.lastFireworkTick >= Math.max(1, Math.round(this.fireworkInterval.get() * 20))) {
                this.useFirework();
                this.lastFireworkTick = this.stateTick;
                this.fireworkBoostCooldown = Math.max(this.fireworkBoostCooldownTicks.get(), (int)Math.max(1L, Math.round(this.fireworkInterval.get() * 20.0)));
            }
        } else {
            this.leaveShipNow();
        }
        return;
    }
    if (this.headFound && this.frameAirChecked && !this.frameAirEmpty && this.horizontalDistance(lp) <= 3.0) {
        this.state = State.LANDING;
        this.stateTick = 0;
    }
}


/** 滑翔意外中断（被打断/服务器拒绝/耐久耗尽）：先尝试恢复展开，200 tick 失败自动退出保护 */
void handleGlideFailure() {
    ++this.glideFailTicks;
    if (this.glideFailTicks == 1) {
        net.minecraft.item.ItemStack chest = this.mc.player.getInventory().getStack(38);
        if (chest.getItem() == net.minecraft.item.Items.ELYTRA && chest.getDamage() >= chest.getMaxDamage() - 1) {
            this.warning("鞘翅耐久耗尽，无法再展开，自动退出游戏保护.", new Object[0]);
            this.emergencyExit("FO 鞘翅采集: 鞘翅耐久耗尽，自动退出游戏保护");
            return;
        }
        this.info("滑翔意外中断，尝试恢复展开.", new Object[0]);
    }
    if (this.glideFailTicks <= 20) {
        this.mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket(this.mc.player, net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket.Mode.START_FALL_FLYING));
        return;
    }
    this.glideRecovering = true;
    ++this.glideRecoverTicks;
    this.mc.player.setPitch(-30.0f);
    this.mc.options.forwardKey.setPressed(true);
    if (this.glideRecoverTicks % 10 == 0) {
        this.mc.player.networkHandler.sendPacket(new net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket(this.mc.player, net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket.Mode.START_FALL_FLYING));
    }
    if (this.glideRecoverTicks % 40 == 0) {
        this.useFirework();
    }
    if (this.glideRecoverTicks > 200) {
        this.warning("滑翔 200 游戏刻仍无法恢复，判定服务端拒绝，自动退出游戏保护.", new Object[0]);
        this.emergencyExit("FO 鞘翅采集: 滑翔无法恢复，自动退出游戏保护");
    }
}

void abortStorageForPullUp() {
    if (this.storagePhase == StoragePhase.NONE) {
        return;
    }
    if (this.isContainerOpen()) {
        this.mc.player.closeHandledScreen();
    }
    PathManagers.get().stop();
    this.releaseForward();
    this.storagePhase = StoragePhase.NONE;
    this.storageTick = 0;
    this.resetStorageClick();
    this.info("危险高度: 中止存储会话，强制拉升.", new Object[0]);
}

boolean isLandingOrRecovering() {
    return this.state == State.LANDING || this.state == State.SUPPLY_LANDING || this.landingRecover;
}

boolean isPullUpSuppressed() {
    return this.pullUpSuppressed;
}

void setPullUpSuppressed(boolean suppressed) {
    this.pullUpSuppressed = suppressed;
    if (!suppressed) {
        this.releaseForward();
    }
}

void onLanding() {
    double ddz;
    double ddy;
    net.minecraft.util.math.BlockPos lp = this.waypoints.landing();
    double hDist = this.horizontalDistance(lp);
    if (!this.landingRecover && !this.mc.player.isOnGround() && this.mc.player.getY() < (double)(lp.getY() - 10)) {
        ++this.recoverCount;
        if (this.recoverCount > 3) {
            this.stopTask("多次偏离降落点无法降落，停止任务.");
            return;
        }
        this.landingRecover = true;
        this.recoverStage = 0;
        this.recoverStageTick = 0;
        this.recoveryYaw = this.yawTowards(lp) + 180.0f;
        this.firstFireworkDone = false;
        this.info("低于降落点 10 格，反向拉升 (目标降落点上方 25 格).", new Object[0]);
        this.state = State.RISING;
        this.stateTick = 0;
        return;
    }
    if (this.mc.player.isOnGround()) {
        if (hDist < 3.0) {
            this.releaseForward();
            this.recoverCount = 0;
            this.info("已降落在降落点.", new Object[0]);
            this.state = State.COLLECTING;
            this.collectStep = CollectStep.TO_P1;
            this.stateTick = 0;
            this.beginCollectStep();
            return;
        }
        if (this.stateTick < 6 || !PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(lp, false);
        }
        if (this.stateTick > 6 && !PathManagers.get().isPathing() && hDist < 2.5) {
            this.releaseForward();
            this.state = State.COLLECTING;
            this.collectStep = CollectStep.TO_P1;
            this.stateTick = 0;
            this.beginCollectStep();
        }
        return;
    }
    if (!this.mc.player.isGliding()) {
        this.mc.player.networkHandler.sendPacket((net.minecraft.network.packet.Packet)new net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket((net.minecraft.entity.Entity)this.mc.player, net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket.Mode.START_FALL_FLYING));
        return;
    }
    double ddx = this.mc.player.getX() - ((double)lp.getX() + 0.5);
    if (ddx * ddx + (ddy = this.mc.player.getY() - ((double)lp.getY() + 0.5)) * ddy + (ddz = this.mc.player.getZ() - ((double)lp.getZ() + 0.5)) * ddz > 400.0) {
        this.mc.player.setYaw(this.yawTowards(lp));
        this.mc.player.setPitch(55.0f);
        this.mc.options.forwardKey.setPressed(true);
        return;
    }
    if (hDist > 3.0) {
        double dy = this.mc.player.getY() - (double)(lp.getY() + 1);
        this.mc.player.setYaw(this.yawTowards(lp));
        this.mc.player.setPitch((float)Math.min(45.0, Math.max(5.0, dy * 0.8)));
        this.mc.options.forwardKey.setPressed(true);
    } else {
        this.releaseForward();
        this.mc.player.setPitch(0.0f);
        if (this.slowFallBoost.get() && this.stateTick % 2 == 0) {
            this.mc.player.setYaw(this.mc.player.getYaw() + 180.0f);
        }
    }
}

void beginCollectStep() {
    if (this.waypoints == null) {
        this.state = State.RISING;
        return;
    }
    switch (this.collectStep.ordinal()) {
        case 0: {
            PathManagers.get().moveTo(this.waypoints.p1(), false);
            break;
        }
        case 1: {
            PathManagers.get().moveTo(this.waypoints.p2(), false);
            break;
        }
        case 3: {
            PathManagers.get().moveTo(this.waypoints.p3(), false);
            break;
        }
        case 4: {
            this.elytraBeforeFrame = this.countElytraMain();
            break;
        }
        case 5: {
            this.pickUpElytra();
            break;
        }
        case 6: {
            this.equipElytra();
            break;
        }
        case 7: {
            PathManagers.get().moveTo(this.waypoints.p1(), false);
            break;
        }
        case 8: {
            PathManagers.get().moveTo(this.waypoints.landing().down(4), false);
            break;
        }
        case 9: {
            PathManagers.get().moveTo(this.takeoffFromP1 ? this.waypoints.p1() : this.waypoints.landing().down(4), false);
            break;
        }
    }
}
    abstract void emergencyExit(String reason);
    abstract void completeTask(String reason);
    abstract void maybeStartSession();
    abstract void leaveShipNow();
    abstract void launchSearch();
}
