package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.MinecartAimLogic;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.AbstractMinecartEntity;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Optional;

/**
 * FO 自动上矿车 —— 矿车靠近自动上车，掉车自动重上。
 *
 * <p>和 fuyi / Miku 那两版最大的差别在交互包：它们发 {@code interactEntity}（没有命中点），
 * 服务端/反作弊看到的就是「玩家在空口喊我要上车」，3c3u 这类服直接丢掉。
 * 本模块按手动右键的链路走：静默瞬转（只发服务端视角包，画面不动）→ 算碰撞箱命中点
 * → {@code interactEntityAtLocation}（带命中点），失败再回退普通交互。
 *
 * <p>距离按眼睛到矿车碰撞箱最近点算（反作弊的 reach 标准），不是脚底到中心。
 */
public class FOAutoMinecart extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgDebug = settings.createGroup("调试");

    // ==================== 常规 ====================

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("检测范围（格）")
        .description("眼睛到矿车碰撞箱的距离，超过就不上。")
        .defaultValue(2.5)
        .min(1.0)
        .sliderRange(1.0, 4.0)
        .build()
    );

    private final Setting<Boolean> silentAim = sgGeneral.add(new BoolSetting.Builder()
        .name("静默转头")
        .description("只发服务端视角包，客户端画面不动。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> aimDelayTicks = sgGeneral.add(new IntSetting.Builder()
        .name("交互前等待（tick）")
        .description("转完头等几 tick 再发交互，0 最快、1 最稳。")
        .defaultValue(0)
        .min(0)
        .sliderRange(0, 5)
        .build()
    );

    private final Setting<Boolean> requireStand = sgGeneral.add(new BoolSetting.Builder()
        .name("要求站定")
        .description("站着不动且在地上才上车，移动中交互最容易被反作弊拒。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> reboardOnDismount = sgGeneral.add(new BoolSetting.Builder()
        .name("下车立即重上")
        .description("从矿车掉下来后自动重新上，含自己潜行下车。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> reboardDelay = sgGeneral.add(new IntSetting.Builder()
        .name("重上延迟（tick）")
        .description("掉车后等几 tick 再重上，给服务端处理下车的时间。")
        .defaultValue(5)
        .min(0)
        .sliderRange(0, 40)
        .build()
    );

    private final Setting<Integer> retryCooldown = sgGeneral.add(new IntSetting.Builder()
        .name("尝试冷却（tick）")
        .description("两次上车尝试之间至少隔几 tick。")
        .defaultValue(10)
        .min(2)
        .sliderRange(2, 60)
        .build()
    );

    private final Setting<Boolean> notify = sgGeneral.add(new BoolSetting.Builder()
        .name("提示")
        .description("每次尝试上车在聊天栏说一句。")
        .defaultValue(false)
        .build()
    );

    // ==================== 调试 ====================

    private final Setting<Boolean> debug = sgDebug.add(new BoolSetting.Builder()
        .name("调试信息")
        .description("打印距离、命中点、用的哪种包、成没成。")
        .defaultValue(false)
        .build()
    );

    // ==================== 运行时状态 ====================

    private enum Phase {
        IDLE,
        WAIT_INTERACT,
        WAIT_VERIFY
    }

    private Phase phase = Phase.IDLE;
    private AbstractMinecartEntity target;
    private int phaseAtTick;
    private boolean fallbackTried;

    private AbstractMinecartEntity lastRidingCart;
    private long tickCounter;
    private long nextTryTick;

    public FOAutoMinecart() {
        super(AddonTemplate.CATEGORY, "FO 自动上矿车",
            "矿车靠近自动上车；带命中点的交互包过反作弊；掉车自动重上。");
    }

    @Override
    public void onActivate() {
        phase = Phase.IDLE;
        target = null;
        fallbackTried = false;
        lastRidingCart = null;
        tickCounter = 0;
        nextTryTick = 0;
    }

    @Override
    public void onDeactivate() {
        phase = Phase.IDLE;
        target = null;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;
        tickCounter++;

        // 1. 已经在矿车上：记下来，什么都不做
        Entity vehicle = mc.player.getVehicle();
        if (vehicle instanceof AbstractMinecartEntity cart) {
            lastRidingCart = cart;
            if (phase != Phase.IDLE) reset();
            return;
        }

        // 2. 刚掉车：安排重上
        if (lastRidingCart != null) {
            lastRidingCart = null;
            if (reboardOnDismount.get()) {
                nextTryTick = Math.max(nextTryTick, tickCounter + reboardDelay.get());
            }
        }

        switch (phase) {
            case WAIT_INTERACT -> {
                if (tickCounter >= phaseAtTick) doInteract();
            }
            case WAIT_VERIFY -> {
                if (tickCounter >= phaseAtTick) verify();
            }
            case IDLE -> tryStart();
        }
    }

    // ==================== 开始一次尝试 ====================

    private void tryStart() {
        if (tickCounter < nextTryTick) return;

        boolean standingOk = isStandingStill();
        if (requireStand.get() && !standingOk) return;

        AbstractMinecartEntity cart = findTarget();
        if (cart == null) return;

        Vec3d eye = mc.player.getEyePos();
        Box box = cart.getBoundingBox();
        double dist = MinecartAimLogic.distanceToBox(
            eye.x, eye.y, eye.z,
            box.minX, box.minY, box.minZ,
            box.maxX, box.maxY, box.maxZ
        );

        if (!MinecartAimLogic.canAttempt(false, true, dist <= range.get(),
            standingOk, requireStand.get(), true)) {
            return;
        }

        target = cart;
        fallbackTried = false;

        // 静默瞬转：服务端看到我们转头看车，客户端画面不动
        if (silentAim.get()) {
            Vec3d center = box.getCenter();
            float yaw = MinecartAimLogic.yawTo(eye.x, eye.z, center.x, center.z);
            float pitch = MinecartAimLogic.pitchTo(eye.x, eye.y, eye.z, center.x, center.y, center.z);
            sendLook(yaw, pitch);
        }

        if (debug.get()) {
            info("找到矿车：眼距 %.2f 格，命中点用%s。", dist, hitPoint(cart) != null ? "射线交点" : "碰撞箱中心");
        }

        int delay = Math.max(0, aimDelayTicks.get());
        if (delay == 0) {
            doInteract();
        } else {
            phase = Phase.WAIT_INTERACT;
            phaseAtTick = (int) (tickCounter + delay);
        }
    }

    // ==================== 发交互 ====================

    private void doInteract() {
        if (target == null || target.isRemoved() || !target.isAlive()) {
            reset();
            nextTryTick = tickCounter + retryCooldown.get();
            return;
        }

        Vec3d hit = hitPoint(target);
        if (hit == null) {
            // 射线没打到（被挡），用碰撞箱中心兜底——中心一定在箱内
            hit = target.getBoundingBox().getCenter();
        }

        EntityHitResult hitResult = new EntityHitResult(target, hit);
        mc.interactionManager.interactEntityAtLocation(
            (PlayerEntity) mc.player, target, hitResult, Hand.MAIN_HAND);

        if (notify.get()) {
            double dist = mc.player.distanceTo(target);
            info("已发上车交互（带命中点，距离 %.1f 格）。", dist);
        }

        phase = Phase.WAIT_VERIFY;
        phaseAtTick = (int) (tickCounter + 2);
    }

    // ==================== 确认结果 ====================

    private void verify() {
        if (target != null && mc.player.getVehicle() == target) {
            if (debug.get()) info("上车成功。");
            reset();
            nextTryTick = tickCounter + retryCooldown.get();
            return;
        }

        if (!fallbackTried && target != null && !target.isRemoved() && target.isAlive()) {
            // 回退：普通交互包再试一次
            fallbackTried = true;
            mc.interactionManager.interactEntity((PlayerEntity) mc.player, target, Hand.MAIN_HAND);
            if (debug.get()) info("带命中点没上去，回退普通交互再试。");
            phase = Phase.WAIT_VERIFY;
            phaseAtTick = (int) (tickCounter + 2);
            return;
        }

        if (notify.get()) info("尝试上车失败，%d tick 后重试。", retryCooldown.get());
        reset();
        nextTryTick = tickCounter + retryCooldown.get();
    }

    // ==================== 找车 ====================

    private AbstractMinecartEntity findTarget() {
        Vec3d eye = mc.player.getEyePos();
        double maxDist = range.get();

        AbstractMinecartEntity best = null;
        double bestDist = Double.MAX_VALUE;

        // 优先刚才坐的那辆
        if (lastRidingCart != null && isValidTarget(lastRidingCart, eye, maxDist)) {
            best = lastRidingCart;
            bestDist = distanceTo(lastRidingCart, eye);
        }

        for (Entity entity : mc.world.getEntities()) {
            if (!(entity instanceof AbstractMinecartEntity cart)) continue;
            if (cart == best || !isValidTarget(cart, eye, maxDist)) continue;
            double dist = distanceTo(cart, eye);
            if (dist >= bestDist) continue;
            best = cart;
            bestDist = dist;
        }
        return best;
    }

    private boolean isValidTarget(AbstractMinecartEntity cart, Vec3d eye, double maxDist) {
        if (cart.isRemoved() || !cart.isAlive()) return false;
        if (cart.getType() == EntityType.TNT_MINECART) return false;
        if (cart.hasPassengers()) return false;
        return distanceTo(cart, eye) <= maxDist;
    }

    private double distanceTo(AbstractMinecartEntity cart, Vec3d eye) {
        Box box = cart.getBoundingBox();
        return MinecartAimLogic.distanceToBox(
            eye.x, eye.y, eye.z,
            box.minX, box.minY, box.minZ,
            box.maxX, box.maxY, box.maxZ
        );
    }

    /** 按「看向矿车中心」的朝向与碰撞箱求交，拿真实命中点；打不到返回 null。 */
    private Vec3d hitPoint(AbstractMinecartEntity cart) {
        Vec3d eye = mc.player.getEyePos();
        Box box = cart.getBoundingBox();
        Vec3d center = box.getCenter();
        float yaw = MinecartAimLogic.yawTo(eye.x, eye.z, center.x, center.z);
        float pitch = MinecartAimLogic.pitchTo(eye.x, eye.y, eye.z, center.x, center.y, center.z);
        double[] dir = MinecartAimLogic.direction(yaw, pitch);
        double len = range.get() + 1.0;
        Vec3d end = eye.add(dir[0] * len, dir[1] * len, dir[2] * len);
        Optional<Vec3d> hit = box.raycast(eye, end);
        return hit.orElse(null);
    }

    // ==================== 工具 ====================

    /** 静默转头：只发服务端视角包，客户端 yaw/pitch 不动。 */
    private void sendLook(float yaw, float pitch) {
        if (mc.getNetworkHandler() == null) return;
        mc.getNetworkHandler().sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
            yaw, pitch, mc.player.isOnGround(), mc.player.horizontalCollision));
    }

    private boolean isStandingStill() {
        Vec3d velocity = mc.player.getVelocity();
        double horizontal = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
        return mc.player.isOnGround() && horizontal < 0.08;
    }

    private void reset() {
        phase = Phase.IDLE;
        target = null;
        fallbackTried = false;
    }
}
