package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.Pitch40FlightLogic;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.movement.elytrafly.ElytraFlightModes;
import meteordevelopment.meteorclient.systems.modules.movement.elytrafly.ElytraFly;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;

/**
 * FO Pitch40 修复版。
 *
 * <p>把 jefff 的 {@code Pitch40Util} 全量搬过来：强制 Meteor 鞘翅飞行切到 Pitch40、排队/掉线后自动续飞、
 * 到顶自动抬边界、掉速自动补烟花。区别只有一处——判定不再看 {@code pitch == -40}
 * （2025-04 起 Meteor 改成浮点步进，这个等值永远不成立），改用高度滞回 + "连续 3 刻没创新高"。
 *
 * <p>本模块只做"巡航保姆"，不自己设俯仰角，飞行手感完全由 Meteor 的 Pitch40 模式负责。
 */
public class FOPitch40Fix extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> autoBounds = sgGeneral.add(new BoolSetting.Builder()
        .name("自动调整边界")
        .description("飞到顶点就把上下界重新设到你当前高度，让高度带一段段往上抬。")
        .defaultValue(true)
        .build());

    private final Setting<Double> boundGap = sgGeneral.add(new DoubleSetting.Builder()
        .name("边界间距")
        .description("上下界相差多少格。低于 41 会被按 41 算（Meteor 要求离下界至少 40 格）。")
        .defaultValue(60)
        .min(41).max(200)
        .sliderMin(41).sliderMax(120)
        .visible(autoBounds::get)
        .build());

    private final Setting<Boolean> autoFirework = sgGeneral.add(new BoolSetting.Builder()
        .name("自动补烟花")
        .description("抬头爬升时竖直速度掉下去就自动放一发火箭，把高度顶上去。")
        .defaultValue(true)
        .build());

    private final Setting<Double> velocityThreshold = sgGeneral.add(new DoubleSetting.Builder()
        .name("补烟花速度阈值")
        .description("竖直速度低于这个值才补。默认 -0.05，意思是一开始往下掉就补。")
        .defaultValue(-0.05)
        .min(-0.5).max(1)
        .sliderMin(-0.5).sliderMax(0.3)
        .visible(autoFirework::get)
        .build());

    private final Setting<Integer> fireworkCooldownTicks = sgGeneral.add(new IntSetting.Builder()
        .name("烟花冷却")
        .description("补完一发等多少刻再补下一发（20 刻 = 1 秒）。")
        .defaultValue(10)
        .min(0).max(100)
        .sliderMin(0).sliderMax(60)
        .visible(autoFirework::get)
        .build());

    private final Setting<Boolean> resumeOnReconnect = sgGeneral.add(new BoolSetting.Builder()
        .name("重连自动续飞")
        .description("排队或掉线回来自动把鞘翅飞行重新打开，并重设一次边界。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> searchInventory = sgGeneral.add(new BoolSetting.Builder()
        .name("背包里找烟花")
        .description("快捷栏和副手都没有时，从背包挪一组到快捷栏再放。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> autoStartFly = sgGeneral.add(new BoolSetting.Builder()
        .name("启动时自动开鞘翅飞行")
        .description("打开本模块就顺手把 Meteor 的鞘翅飞行打开。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> debug = sgGeneral.add(new BoolSetting.Builder()
        .name("调试信息")
        .description("在聊天栏打印边界重设与阶段切换。")
        .defaultValue(false)
        .build());

    // ---- 运行时状态 ----

    private ElytraFly elytraFly;
    private ElytraFlightModes oldMode;
    private double oldUpperBounds;
    private double oldLowerBounds;

    private boolean weEnabledElytra;
    private boolean boundsReady;
    private boolean prevClimbing;
    private boolean wasFlying;
    private boolean modeWarned;

    private int fireworkCooldown;
    private int noticeCooldown;

    private final Pitch40FlightLogic.ApexTracker apex = new Pitch40FlightLogic.ApexTracker();

    public FOPitch40Fix() {
        super(AddonTemplate.CATEGORY, "FO Pitch40修复版",
            "jefff Pitch40Util 的修复移植：自动切 Pitch40、到顶自动抬边界、掉速自动补烟花、重连自动续飞。");
    }

    @Override
    public void onActivate() {
        elytraFly = Modules.get().get(ElytraFly.class);
        if (elytraFly == null) {
            error("找不到 Meteor 的鞘翅飞行模块，本模块自动关闭。");
            toggle();
            return;
        }

        try {
            oldMode = elytraFly.flightMode.get();
            oldUpperBounds = elytraFly.pitch40upperBounds.get();
            oldLowerBounds = elytraFly.pitch40lowerBounds.get();
        } catch (Throwable t) {
            error("你的 Meteor 版本没有 Pitch40 设置，本模块自动关闭。");
            toggle();
            return;
        }

        apex.reset();
        prevClimbing = false;
        modeWarned = false;
        fireworkCooldown = 0;
        noticeCooldown = 0;
        boundsReady = false;
        weEnabledElytra = false;

        // 先设边界再切模式：Pitch40 的 onActivate 会校验"高于上界、离下界 40+"，顺序反了会被它自己关掉。
        if (mc.player != null) {
            resetBounds(mc.player.getY());
            boundsReady = true;
        }
        elytraFly.flightMode.set(ElytraFlightModes.Pitch40);

        if (autoStartFly.get() && !elytraFly.isActive()) {
            elytraFly.enable();
            weEnabledElytra = true;
        }

        wasFlying = elytraFly.isActive();
        info("已接管鞘翅飞行：Pitch40 模式，上界 %.0f / 下界 %.0f。",
            elytraFly.pitch40upperBounds.get(), elytraFly.pitch40lowerBounds.get());
    }

    @Override
    public void onDeactivate() {
        apex.reset();
        prevClimbing = false;
        boundsReady = false;
        modeWarned = false;

        if (elytraFly == null) return;

        try {
            // 先还原模式，再还边界，最后才关我们自己开的鞘翅飞行——顺序反了会把别人的设置写回去。
            if (oldMode != null) elytraFly.flightMode.set(oldMode);
            elytraFly.pitch40upperBounds.set(oldUpperBounds);
            elytraFly.pitch40lowerBounds.set(oldLowerBounds);
        } catch (Throwable ignored) {
            // Meteor 改版取不到设置时静默跳过，不影响关模块
        }

        if (weEnabledElytra && elytraFly.isActive()) {
            elytraFly.disable();
        }
        weEnabledElytra = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (fireworkCooldown > 0) fireworkCooldown--;
        if (noticeCooldown > 0) noticeCooldown--;

        if (mc.player == null || mc.world == null) {
            wasFlying = elytraFly != null && elytraFly.isActive();
            return;
        }
        if (elytraFly == null) return;

        if (!elytraFly.isActive()) {
            handleResume();
            return;
        }

        wasFlying = true;

        if (!boundsReady) {
            if (!mc.player.isGliding()) return;
            resetBounds(mc.player.getY());
            boundsReady = true;
        }

        if (elytraFly.flightMode.get() != ElytraFlightModes.Pitch40) {
            if (!modeWarned) {
                warning("鞘翅飞行已被切成别的模式，本模块暂停干预（切回 Pitch40 自动继续）。");
                modeWarned = true;
            }
            return;
        }
        modeWarned = false;

        double upper = elytraFly.pitch40upperBounds.get();
        double lower = elytraFly.pitch40lowerBounds.get();
        double y = mc.player.getY();
        boolean climbing = Pitch40FlightLogic.nextClimbing(y, lower, upper, prevClimbing);

        if (autoFirework.get()
            && Pitch40FlightLogic.shouldBoost(climbing, y, upper, mc.player.getVelocity().y,
                velocityThreshold.get(), fireworkCooldown)) {
            if (tryUseFirework()) {
                fireworkCooldown = fireworkCooldownTicks.get();
                if (debug.get()) {
                    info("【P40】补烟花：Y=%.0f 上界=%.0f vy=%.2f", y, upper, mc.player.getVelocity().y);
                }
            } else {
                fireworkCooldown = 20;
            }
        }

        if (autoBounds.get()) {
            if (Pitch40FlightLogic.shouldResetFallback(y, lower)) {
                resetBounds(y);
                climbing = Pitch40FlightLogic.nextClimbing(y, elytraFly.pitch40lowerBounds.get(),
                    elytraFly.pitch40upperBounds.get(), climbing);
            } else if (apex.tick(climbing, y, upper, Pitch40FlightLogic.APEX_SETTLE_TICKS)) {
                resetBounds(y);
                climbing = false;
                if (debug.get()) info("【P40】到顶，边界抬到 Y=%.0f 附近。", y);
            }
        } else {
            apex.reset();
        }

        prevClimbing = climbing;
    }

    /** 排队/掉线恢复：只在真的在飞过、且槽里有鞘翅时动手，创造和旁观一律不碰。 */
    private void handleResume() {
        if (!resumeOnReconnect.get()) return;

        boolean hasElytra = mc.player.getEquippedStack(EquipmentSlot.CHEST).getItem() == Items.ELYTRA;
        boolean allowFlying = mc.player.getAbilities().allowFlying;

        if (!Pitch40FlightLogic.mayResume(true, mc.player.isAlive(), mc.player.isCreative(),
            mc.player.isSpectator(), allowFlying, hasElytra, wasFlying)) {
            return;
        }

        // 先按当前高度把边界摆好，再开模块，同样是为了过 Pitch40 的启动校验。
        resetBounds(mc.player.getY());
        boundsReady = true;
        elytraFly.enable();
        weEnabledElytra = true;
        info("【P40】检测到已进入世界，自动续飞。");
    }

    private void resetBounds(double y) {
        double upper = Pitch40FlightLogic.upperFor(y);
        double lower = Pitch40FlightLogic.lowerFor(upper, boundGap.get());
        try {
            elytraFly.pitch40upperBounds.set(upper);
            elytraFly.pitch40lowerBounds.set(lower);
        } catch (Throwable ignored) {
            return;
        }
        apex.reset();
        if (debug.get()) info("【P40】重设边界：上界 %.0f / 下界 %.0f", upper, lower);
    }

    /** 放一发烟花：快捷栏 → 副手 →（可选）背包。成功返回 true。 */
    private boolean tryUseFirework() {
        if (!mc.player.isGliding()) return false;
        if (mc.interactionManager == null) return false;

        FindItemResult fw = InvUtils.findInHotbar(Items.FIREWORK_ROCKET);
        if (!fw.found()) {
            if (searchInventory.get()) {
                FindItemResult inv = InvUtils.find(Items.FIREWORK_ROCKET);
                if (inv.found()) {
                    InvUtils.move().from(inv.slot()).toHotbar(1);
                    return false; // 这一刻只负责挪位置，下一 tick 再放
                }
            }
            if (noticeCooldown == 0) {
                warning("【P40】快捷栏和副手都没有烟花，飞不稳就先补给。");
                noticeCooldown = 600;
            }
            return false;
        }

        if (fw.isOffhand()) {
            mc.interactionManager.interactItem(mc.player, Hand.OFF_HAND);
        } else {
            InvUtils.swap(fw.slot(), true);
            mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            mc.player.swingHand(Hand.MAIN_HAND);
            InvUtils.swapBack();
        }
        return true;
    }
}