package com.door.hunt.modules;

import com.door.hunt.AddonTemplate;
import com.door.hunt.pathing.BaritonePathManager;
import com.door.hunt.pathing.PathManagers;

import meteordevelopment.meteorclient.events.game.SendMessageEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.KeybindSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;

/**
 * BaritoneFix — Baritone 防卡住修复 (从 SlimefunHelper-1.21.1 移植为 Meteor 0.5.4 模块)。
 *
 * <p>原版重点：Baritone 命令保护(#前缀)、自动起跳(autoJumpFix)、紧急降落重起飞防卡住、
 * 计算失败冻结、条件暂停寻路等。移植版去掉 SlimefunHelper 专属框架 (MovTasks/FloatingUtils/
 * MainTasks/BaritoneHooks 的 landing future 等)，Baritone 检测/调用一律走 com.door.hunt.pathing
 * 的纯反射链 (BaritonePathManager/PathManagers)。</p>
 *
 * <p>因目标项目没有 Baritone landing 事件 (反射链不暴露 onComplete future)：
 * - 紧急降落/自动起跳改为在 TickEvent.Pre 中以启发式 (未滑翔 + 高度/寻路状态) 重新起飞；
 * - 原「紧急降落→转 ElytraFlight/冻结」「计算失败冻结」依赖不存在的外部模块 (ElytraFlight/FloatingUtils)，
 *   移植版不实现，仅保留「重新起跳滑翔」这一防卡住接管动作。</p>
 */
public class BaritoneFix extends Module {
    public static BaritoneFix INSTANCE;

    private boolean pauseToggle = false;        // 由暂停热键切换的接管状态
    private boolean dimensionFixLogged = false;  // dimension-fix 只在开启时提示一次

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // ===== 命令保护 =====
    private final Setting<Boolean> enableBaritoneCommandProtect = sgGeneral.add(new BoolSetting.Builder()
        .name("enable-baritone-command-protect")
        .description("Baritone 命令 `#` 前缀保护：检测到消息以 # 开头但 Baritone 不可用时拦截发送。")
        .defaultValue(false)
        .build());

    // ===== 自动起跳 =====
    private final Setting<Boolean> enableAutoJumpFix = sgGeneral.add(new BoolSetting.Builder()
        .name("enable-auto-jump-fix")
        .description("Baritone 鞘翅寻路停滞且玩家未滑翔时自动起跳 (jump + START_FALL_FLYING 包)。")
        .defaultValue(false)
        .build());

    // ===== 紧急降落防卡住 =====
    private final Setting<Boolean> enableEmergencyLandingFix = sgGeneral.add(new BoolSetting.Builder()
        .name("enable-emergency-landing-fix")
        .description("Baritone mine/寻路结束后未滑翔且低于指定高度时自动重新起跳滑翔 (防卡住)。")
        .defaultValue(false)
        .build());

    private final Setting<Double> emergencyLandingHeight = sgGeneral.add(new DoubleSetting.Builder()
        .name("emergency-landing-height")
        .description("低于该 Y 且未滑翔时视为紧急降落。")
        .defaultValue(-20.0)
        .min(-320)
        .max(320)
        .sliderMin(-100)
        .sliderMax(100)
        .build());

    // ===== 条件暂停 =====
    private final Setting<Boolean> baritoneConditionalPause = sgGeneral.add(new BoolSetting.Builder()
        .name("baritone-conditional-pause")
        .description("Baritone 条件暂停：玩家正在手动控制 (WASD/跳跃有输入) 或按暂停热键时，每 tick 取消寻路。")
        .defaultValue(false)
        .build());

    private final Setting<Keybind> pauseKey = sgGeneral.add(new KeybindSetting.Builder()
        .name("baritone-pause-hotkey")
        .description("条件暂停热键：按下后手动接管 (切换接管状态)，配合条件暂停取消 Baritone 寻路。")
        .action(() -> pauseToggle = !pauseToggle)
        .build());

    // ===== 维度修复 (提示性) =====
    private final Setting<Boolean> enableDimensionFix = sgGeneral.add(new BoolSetting.Builder()
        .name("enable-dimension-fix")
        .description("维度修复提示：真实维度替换需依赖 Baritone 内部控制，移植版仅记录提示，不可用。")
        .defaultValue(false)
        .build());

    public BaritoneFix() {
        super(AddonTemplate.CATEGORY, "baritone-fix",
            "Baritone 防卡住修复：Baritone 寻路/鞘翅飞行异常时自动接管处理。");
        INSTANCE = this;
    }

    @Override
    public void onActivate() {
        pauseToggle = false;
        dimensionFixLogged = false;
    }

    @Override
    public void onDeactivate() {
        pauseToggle = false;
        dimensionFixLogged = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        ClientPlayerEntity p = mc.player;
        if (p == null) return;

        boolean pathing = PathManagers.get().isPathing();

        // ===== 自动起跳：Baritone 鞘翅寻路进行中但玩家未滑翔 → 重新起跳滑翔 =====
        if (enableAutoJumpFix.get() && pathing && !p.isFallFlying() && !p.isOnGround()) {
            doAutoTakeoff(p);
        }

        // ===== 紧急降落防卡住：未滑翔且低于指定高度 → 重新起跳滑翔 =====
        if (enableEmergencyLandingFix.get()
            && !p.isFallFlying()
            && !p.isOnGround()
            && !p.isTouchingWater()
            && p.getY() < emergencyLandingHeight.get()) {
            doAutoTakeoff(p);
        }

        // ===== 条件暂停：玩家手动控制时每 tick 取消寻路 =====
        if (baritoneConditionalPause.get() && (pauseToggle || hasWASDInput()) && pathing) {
            PathManagers.get().stop();
        }

        // ===== 维度修复 (提示性，无实际功能) =====
        if (enableDimensionFix.get() && !dimensionFixLogged) {
            dimensionFixLogged = true;
            info("Baritone Fix: dimension-fix 需依赖 Baritone 内部控制，反射移植版不可用，已忽略该功能。");
        }
    }

    /** Baritone 命令 `#` 前缀保护：以 # 开头但 Baritone 不可用时拦截聊天发送。 */
    @EventHandler
    private void onSendMessage(SendMessageEvent event) {
        if (!enableBaritoneCommandProtect.get()) return;
        String msg = event.message;
        if (msg != null && msg.startsWith("#") && !BaritonePathManager.isAvailable()) {
            event.setCancelled(true);
            info("Baritone Fix: 检测到 Baritone 命令 (#...) 但 Baritone 不可用，已取消该消息发送。");
        }
    }

    /** 起跳 + 空中展开鞘翅 (jump + START_FALL_FLYING clientCommand)。 */
    private void doAutoTakeoff(ClientPlayerEntity p) {
        p.jump();
        if (!p.isOnGround() && p.checkFallFlying() && p.networkHandler != null) {
            p.networkHandler.sendPacket(
                new ClientCommandC2SPacket(p, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
        }
    }

    /** 玩家是否正在手动控制 (WASD/跳跃有输入)。 */
    private boolean hasWASDInput() {
        GameOptions o = mc.options;
        return o.forwardKey.isPressed()
            || o.backKey.isPressed()
            || o.leftKey.isPressed()
            || o.rightKey.isPressed()
            || o.jumpKey.isPressed();
    }
}