package com.door.hunt.elytra;

import com.door.hunt.AddonTemplate;
import com.door.hunt.pathing.PathManagers;
import com.door.hunt.utils.EntityUtils;
import com.door.hunt.utils.PlayerInputUtils;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * 鞘翅跳跃 (从 SlimefunHelper-1.1.6 ElytraJump 移植)：
 * 模块开启即生效 (无 enable 设置)：脚下 ground-height 格内有地面时自动起跳并展开鞘翅。
 * 驱动方式：模块自身 TickEvent.Pre 计算工作状态+抬头，TickEvent.Post 恢复视角，
 * InputMixin (Input.tick RETURN) 通过 onPostInputTickHook 注入跳跃/疾跑输入 — 不依赖自定义移动管线。
 *
 * 防卡住 (anti-stuck)：每 x tick 记录位置，第1/2次检测水平距离 <1 (忽略 y) 判定卡住；
 * 用第0→第1次差值判断运动方向 (|差值|<4 的轴忽略，无方向时用上一次方向)，
 * P = 第2次坐标 + 方向符号×偏移，P.y = 第0次的 y；触发后暂停鞘翅跳跃并用 Baritone 寻路到 P，
 * 玩家到达寻路坐标后等待 10 tick 恢复跳跳虎 (超时兜底恢复)。
 */
public class ElytraJump extends Module {
    public static ElytraJump INSTANCE;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> conditionalSprint = sgGeneral.add(new BoolSetting.Builder()
        .name("conditional-sprint").description("条件疾跑 (预留)。").defaultValue(false).build());

    private final Setting<Double> pitch = sgGeneral.add(new DoubleSetting.Builder()
        .name("pitch").description("起飞抬头俯仰角。").defaultValue(75.0).min(0).max(90).build());

    private final Setting<Boolean> sneak = sgGeneral.add(new BoolSetting.Builder()
        .name("sneak").description("起飞时潜行。").defaultValue(false).build());

    private final Setting<Double> groundHeight = sgGeneral.add(new DoubleSetting.Builder()
        .name("ground-height").description("脚下多少格内有地面时才工作 (避免高空误触发)。")
        .defaultValue(3.0).min(1).sliderMax(20).build());

    // ===== 防卡住 =====
    private final Setting<Boolean> antiStuck = sgGeneral.add(new BoolSetting.Builder()
        .name("anti-stuck").description("防止卡住：检测到连续两次检测在同一位置时用 Baritone 寻路绕开。")
        .defaultValue(false).build());

    private final Setting<Integer> antiStuckInterval = sgGeneral.add(new IntSetting.Builder()
        .name("anti-stuck-interval").description("防卡住检测间隔 (tick)。").defaultValue(20).range(2, 200).build());

    private final Setting<Double> antiStuckOffset = sgGeneral.add(new DoubleSetting.Builder()
        .name("anti-stuck-offset").description("防卡住目标点偏移 (沿运动方向，方块)。").defaultValue(4.0).min(1).sliderMax(30).build());

    private final Setting<Integer> antiStuckResumeTicks = sgGeneral.add(new IntSetting.Builder()
        .name("anti-stuck-resume-tick").description("触发后等待多少 tick 恢复鞘翅跳跃 (baritone 寻路期间保持暂停，寻路通常在此时间内完成)。")
        .defaultValue(80).range(10, 600).build());

    private boolean workThisTick = false;
    private boolean lastFallFly = false;
    private float savedPitch = 0f;
    private boolean pitchModified = false;

    // ===== 防卡住状态 =====
    private final List<Vec3d> checkHistory = new ArrayList<>();
    private int lastDirX = 0;
    private int lastDirZ = 0;
    private boolean baritonePaused = false;
    private int stuckTimeoutTick = 0;
    private BlockPos lastTarget = null;
    private int arrivedWaitTick = -1;
    private int intervalCounter = 0;

    public ElytraJump() {
        super(AddonTemplate.CATEGORY, "elytra-jump", "鞘翅跳跃：模块开启即自动起跳并展开鞘翅 (附防卡住寻路)。");
        INSTANCE = this;
    }

    @Override
    public void onActivate() {
        workThisTick = false;
        lastFallFly = false;
        pitchModified = false;
        baritonePaused = false;
        checkHistory.clear();
        intervalCounter = 0;
        info("鞘翅跳跃已启用。");
    }

    @Override
    public void onDeactivate() {
        if (baritonePaused) {
            baritonePaused = false;
            PathManagers.get().stop();
        }
        if (pitchModified && mc.player != null) {
            mc.player.setPitch(savedPitch);
            pitchModified = false;
        }
        checkHistory.clear();
    }

    private boolean hasGroundWithin(double height) {
        Box box = mc.player.getBoundingBox().stretch(0, -height, 0);
        int minX = MathHelper.floor(box.minX);
        int maxX = MathHelper.ceil(box.maxX) - 1;
        int minY = MathHelper.floor(box.minY);
        int maxY = MathHelper.ceil(box.maxY) - 1;
        int minZ = MathHelper.floor(box.minZ);
        int maxZ = MathHelper.ceil(box.maxZ) - 1;
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (!mc.world.getBlockState(new BlockPos(x, y, z)).isAir()) return true;
                }
            }
        }
        return false;
    }

    // ===== 每 tick 主驱动 (模块自身事件) =====

    @EventHandler
    private void onTickPre(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        antiStuckTick();
        workThisTick = !baritonePaused && hasGroundWithin(groundHeight.get());
        if (workThisTick) {
            // 直接起跳/展开鞘翅 (不依赖输入注入，保证触发)
            if (mc.player.isOnGround()) {
                mc.player.jump();
                mc.player.setSprinting(true);
            } else if (!mc.player.isFallFlying() && mc.player.checkFallFlying()) {
                mc.getNetworkHandler().sendPacket(
                        new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
            }
        }
        // 抬头：滑翔或上一 tick 在滑翔时
        if (workThisTick && (mc.player.isFallFlying() || lastFallFly)) {
            savedPitch = mc.player.getPitch();
            mc.player.setPitch((float) pitch.get().doubleValue());
            pitchModified = true;
        } else {
            pitchModified = false;
        }
        lastFallFly = mc.player.isFallFlying();
    }

    @EventHandler
    private void onTickPost(TickEvent.Post event) {
        // 恢复视角 (等价于原版 markForResetRot 的 tick 末恢复)
        if (pitchModified && mc.player != null) {
            mc.player.setPitch(savedPitch);
            pitchModified = false;
        }
    }

    /** InputMixin (Input.tick RETURN) 调用：注入跳跃/疾跑输入 */
    public static void onPostInputTickHook() {
        if (INSTANCE != null) {
            INSTANCE.applyInputInjection();
        }
    }

    private void applyInputInjection() {
        if (mc.player == null || !isActive()) return;
        if (baritonePaused) {
            // 防卡住寻路期间：只压制跳跃输入 (防止玩家手动跳跃/继续起飞)，前进交给 baritone
            var re = PlayerInputUtils.of(mc.player);
            re.jump(false).applyInput(mc.player);
            lastFallFly = mc.player.isFallFlying();
            return;
        }
        if (!workThisTick) {
            lastFallFly = mc.player.isFallFlying();
            return;
        }
        // 仅注入前进/疾跑/潜行 (起跳由 onTickPre 的 jump() 直接处理)
        var re = PlayerInputUtils.of(mc.player);
        re.sprint(true).forward(true).sneak(sneak.get()).applyInput(mc.player);
        if (mc.player.isOnGround()) mc.player.setSprinting(true);
        lastFallFly = mc.player.isFallFlying();
    }

    // ===== 防卡住 =====

    private void antiStuckTick() {
        if (!antiStuck.get()) return;

        if (baritonePaused) {
            // 寻路结束检测：玩家到达寻路坐标 (水平距离 <2) 后等待 10 tick 恢复跳跳虎；超时兜底
            stuckTimeoutTick--;
            if (arrivedWaitTick >= 0) {
                arrivedWaitTick++;
                if (arrivedWaitTick >= 10) {
                    baritonePaused = false;
                    lastTarget = null;
                    arrivedWaitTick = -1;
                    checkHistory.clear();
                    intervalCounter = 0;
                    info("防卡住: 已到达寻路坐标，恢复鞘翅跳跃。");
                }
            } else if (lastTarget != null) {
                double dx = mc.player.getX() - (lastTarget.getX() + 0.5);
                double dz = mc.player.getZ() - (lastTarget.getZ() + 0.5);
                if (Math.hypot(dx, dz) < 2.0) {
                    arrivedWaitTick = 0;
                    info("防卡住: 已到达寻路坐标，10 tick 后恢复鞘翅跳跃。");
                }
            }
            if (stuckTimeoutTick <= 0) {
                baritonePaused = false;
                lastTarget = null;
                arrivedWaitTick = -1;
                checkHistory.clear();
                intervalCounter = 0;
                info("防卡住: 寻路超时，恢复鞘翅跳跃。");
            }
            return;
        }

        intervalCounter++;
        if (intervalCounter < antiStuckInterval.get()) return;
        intervalCounter = 0;

        Vec3d pos = mc.player.getPos();
        checkHistory.add(pos);
        while (checkHistory.size() > 3) checkHistory.remove(0);
        if (checkHistory.size() < 3) return;

        Vec3d c0 = checkHistory.get(0); // 第0次检测 (第一次检测的前一次)
        Vec3d c1 = checkHistory.get(1); // 第1次检测
        Vec3d c2 = checkHistory.get(2); // 第2次检测

        // 卡住判定：第1次与第2次水平距离 < 1 (忽略 y)
        double hDist = Math.hypot(c2.x - c1.x, c2.z - c1.z);
        if (hDist >= 1.0) return;

        // 运动方向：第0→第1次差值，|差值|<4 的轴忽略
        double dx = c1.x - c0.x;
        double dz = c1.z - c0.z;
        int sx = Math.abs(dx) >= 4 ? (dx > 0 ? 1 : -1) : 0;
        int sz = Math.abs(dz) >= 4 ? (dz > 0 ? 1 : -1) : 0;
        if (sx == 0 && sz == 0) {
            // 判断不出方向 → 用上一次方向；再没有则用玩家当前朝向兜底 (保证卡住时必定触发)
            sx = lastDirX;
            sz = lastDirZ;
            if (sx == 0 && sz == 0) {
                Direction d = EntityUtils.yawToHorizontalDirection(mc.player.getYaw());
                sx = d.getOffsetX();
                sz = d.getOffsetZ();
            }
        } else {
            lastDirX = sx;
            lastDirZ = sz;
        }

        // P 点：第2次坐标 + 方向符号 × 偏移；y = 第0次的 y
        double ox = sx * antiStuckOffset.get();
        double oz = sz * antiStuckOffset.get();
        BlockPos p = new BlockPos(
                MathHelper.floor(c2.x + ox), MathHelper.floor(c0.y), MathHelper.floor(c2.z + oz));

        // 先暂停鞘翅跳跃 + 强制停止滑翔落地 (避免 baritone 在空中寻路触发反作弊)，再让 baritone 寻路
        baritonePaused = true;
        stuckTimeoutTick = antiStuckResumeTicks.get();
        lastTarget = p;
        arrivedWaitTick = -1;
        if (mc.player.isFallFlying()) {
            mc.player.stopFallFlying();
        }
        info("防卡住: 检测到卡住，暂停鞘翅跳跃并落地，Baritone 寻路到 " + p);
        PathManagers.get().moveTo(p, false);
    }
}
