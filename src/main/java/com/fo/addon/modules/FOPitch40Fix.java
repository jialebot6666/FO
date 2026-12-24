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
 * FO Pitch40 修复版（7.6p3 重写判定；7.6p4 去掉上下界钳制 + 补烟花收窄到陡抬头段并限制每轮发数）。
 *
 * <p>把 jefff 的 {@code Pitch40Util} 搬过来：强制 Meteor 鞘翅飞行切 Pitch40、滑翔中自动接管、
 * 掉线/排队后自动续飞、到顶自动抬边界、掉速自动补烟花。
 *
 * <p>7.6p2 的错在于把新版 Meteor 的 Pitch40 当成老版来判：
 * 1.21.11 的 Pitch40 是锯齿循环——到 &lt;= 下界后以 5.45°/刻 抬头，到 -54.77° 立刻翻回 0.90°/刻
 * 慢扫回 +37.72°，之后不再抬头直到再跌到下界；上界只在刚抬头那十几刻里有效。
 * 所以“y 越过上界才结束爬升”的写法会让到顶判定永不触发，兜底分支还会把边界越带越低；
 * 补烟花如果不看实际俯仰角，在抬头过渡期（脸还朝下 37°）放火箭会把人越推越低。详见 {@link Pitch40FlightLogic}。
 */
public class FOPitch40Fix extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> autoBounds = sgGeneral.add(new BoolSetting.Builder()
        .name("自动调整边界")
        .description("飞到顶点就把上下界重设到当前高度附近，让高度带一轮一轮往上抬。")
        .defaultValue(true)
        .build());

    private final Setting<Double> boundGap = sgGeneral.add(new DoubleSetting.Builder()
        .name("边界间距")
        .description("上下界差多少格，也就是每轮俯冲多深。跟 jefff 一样默认 60；新版 Meteor 的抬头周期有限，填太大每轮可能爬不回来。")
        .defaultValue(60)
        .min(41).max(1000)
        .sliderMin(41).sliderMax(100)
        .visible(autoBounds::get)
        .build());

    private final Setting<Boolean> autoFirework = sgGeneral.add(new BoolSetting.Builder()
        .name("自动补烟花")
        .description("爬升阶段、真正抬头、速度掉下去时自动放一发火箭把高度顶上去。")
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

    private final Setting<Integer> maxFireworksPerClimb = sgGeneral.add(new IntSetting.Builder()
        .name("每轮最多补几发")
        .description("一次爬升里最多放几发烟花。新版 Meteor 抬头段很长，照 jefff 原判据会一轮连放 5~6 发；默认 1 发，嫌升得慢可调到 2~3。")
        .defaultValue(1)
        .min(1).max(10)
        .sliderMin(1).sliderMax(5)
        .visible(autoFirework::get)
        .build());

    private final Setting<Boolean> resumeOnReconnect = sgGeneral.add(new BoolSetting.Builder()
        .name("重连自动续飞")
        .description("掉线或退世界后重新进来、并且已经离开排队时，重设边界并恢复鞘翅飞行。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> searchInventory = sgGeneral.add(new BoolSetting.Builder()
        .name("背包里找烟花")
        .description("快捷栏和副手都没有时，从背包挪一组到快捷栏再放。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> autoStartFly = sgGeneral.add(new BoolSetting.Builder()
        .name("滑翔时自动接管鞘翅飞行")
        .description("检测到你在滑翔（已经展开鞘翅）时，自动打开鞘翅飞行并切到 Pitch40。站在地面不动不会碰你的视角。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> debug = sgGeneral.add(new BoolSetting.Builder()
        .name("调试信息")
        .description("在聊天栏打印边界重设、阶段切换与补烟花。")
        .defaultValue(false)
        .build());

    // ---- 运行时状态 ----

    private ElytraFly elytraFly;
    private ElytraFlightModes oldMode;
    private double oldUpperBounds;
    private double oldLowerBounds;

    /** 鞘翅飞行是不是咱们替用户打开的（退出时只关咱们自己开的）。 */
    private boolean weEnabledElytra;
    /** 是否已做过进入世界后的初始化（模块可能在主菜单就被点开）。 */
    private boolean initialized;
    private boolean boundsReady;
    private boolean modeWarned;
    /** 掉线/退世界后待续飞。 */
    private boolean pendingResume;
    /** 本次滑翔是否已经自动接管过（用户手动关掉鞘翅飞行后不再立刻强行打开）。 */
    private boolean engagedThisFlight;

    private int fireworkCooldown;
    private int noticeCooldown;
    /** 本轮爬升已经补了几发烟花（一轮最多「每轮最多补几发」）。 */
    private int climbFireworks;

    private final Pitch40FlightLogic.ClimbTracker climb = new Pitch40FlightLogic.ClimbTracker();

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

        weEnabledElytra = false;
        initialized = false;
        boundsReady = false;
        modeWarned = false;
        pendingResume = false;
        engagedThisFlight = false;
        fireworkCooldown = 0;
        noticeCooldown = 0;
        climbFireworks = 0;
        climb.reset();

        if (mc.player != null && mc.world != null) {
            initInWorld();
        }
    }

    @Override
    public void onDeactivate() {
        climb.reset();
        pendingResume = false;
        engagedThisFlight = false;
        initialized = false;
        boundsReady = false;
        modeWarned = false;

        if (elytraFly == null) return;

        try {
            // 先还原模式，再还边界，最后才关咱们自己开的鞘翅飞行。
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

    /** 模块在主菜单被点开时不会有 onActivate 的世界环境，等真正进了世界再初始化。 */
    private void initInWorld() {
        initialized = true;
        boundsReady = false;
        climbFireworks = 0;
        climb.reset();
        if (autoStartFly.get() && mc.player.isGliding()) {
            engage("【P40】检测到正在滑翔，自动接管鞘翅飞行");
        } else {
            info("【P40】已开启：戴上鞘翅起跳滑翔后自动接管（现在没在滑翔，不会动你的视角）。");
        }
    }

    /** 接管：按当前高度摆好边界 → 切 Pitch40 → 需要时打开鞘翅飞行。 */
    private void engage(String why) {
        boolean wasActive = elytraFly.isActive();
        resetBounds(mc.player.getY());
        boundsReady = true;
        climbFireworks = 0;
        climb.reset();
        if (elytraFly.flightMode.get() != ElytraFlightModes.Pitch40) {
            elytraFly.flightMode.set(ElytraFlightModes.Pitch40);
        }
        if (!wasActive) {
            elytraFly.enable();
            weEnabledElytra = true;
        }
        engagedThisFlight = true;
        info("%s：Pitch40 模式，上界 %.0f / 下界 %.0f。", why,
            elytraFly.pitch40upperBounds.get(), elytraFly.pitch40lowerBounds.get());
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (fireworkCooldown > 0) fireworkCooldown--;
        if (noticeCooldown > 0) noticeCooldown--;

        if (mc.player == null || mc.world == null) {
            // 掉线/退世界：记下待续飞，回世界后再处理
            if (initialized && elytraFly != null && (elytraFly.isActive() || weEnabledElytra)) {
                pendingResume = resumeOnReconnect.get();
            }
            climb.reset();
            return;
        }
        if (elytraFly == null) return;
        if (!initialized) initInWorld();

        if (pendingResume && !tryResume()) return;

        if (!elytraFly.isActive()) {
            climb.reset();
            if (!mc.player.isGliding()) {
                engagedThisFlight = false;
                return;
            }
            if (autoStartFly.get() && !engagedThisFlight) {
                engage("【P40】检测到正在滑翔，自动接管鞘翅飞行");
            }
            return;
        }

        if (mc.player.isGliding()) engagedThisFlight = true;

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
            climb.reset();
            return;
        }
        modeWarned = false;

        double y = mc.player.getY();
        double upper = elytraFly.pitch40upperBounds.get();
        double lower = elytraFly.pitch40lowerBounds.get();

        // 1) 爬升阶段推进 + 到顶判定
        boolean wasClimbing = climb.isClimbing();
        boolean apex = climb.tick(y, lower);
        if (!wasClimbing && climb.isClimbing()) climbFireworks = 0; // 新一轮爬升开始，补烟花计数清零
        if (apex) {
            if (autoBounds.get()) {
                resetBounds(y);
                if (debug.get()) info("【P40】到顶，边界抬到 Y=%.0f 附近。", y);
            }
            climb.finishClimb();
            climbFireworks = 0;
            return;
        }

        // 2) 兜底：爬升阶段还跌破下界 30 格（没烟花/被卡住）→ 就地重设一轮，别让高度带往下滑
        if (autoBounds.get() && climb.isClimbing() && Pitch40FlightLogic.shouldResetFallback(y, lower)) {
            resetBounds(y);
            climb.beginClimb(y);
            climbFireworks = 0;
            if (debug.get()) info("【P40】跌破下界太多，边界就地重设到 Y=%.0f。", y);
        }

        // 3) 补烟花：爬升阶段 + 仰角够陡 + 掉速 + 冷却到点 + 本轮没补满
        if (autoFirework.get()
            && Pitch40FlightLogic.shouldBoost(climb.isClimbing(), mc.player.isGliding(), y, upper,
                mc.player.getVelocity().y, mc.player.getPitch(), velocityThreshold.get(), fireworkCooldown,
                climbFireworks, maxFireworksPerClimb.get())) {
            if (tryUseFirework()) {
                fireworkCooldown = fireworkCooldownTicks.get();
                climbFireworks++;
                if (debug.get()) {
                    info("【P40】补烟花（本轮第 %d 发）：Y=%.0f vy=%.2f pitch=%.0f",
                        climbFireworks, y, mc.player.getVelocity().y, mc.player.getPitch());
                }
            } else {
                fireworkCooldown = 20;
            }
        }
    }

    /**
     * 掉线重进 / 排队结束后的恢复。返回 false 表示还没到时候（还在排队、创造、死亡等），继续等。
     */
    private boolean tryResume() {
        if (!pendingResume) return true;
        if (!Pitch40FlightLogic.resumeGate(mc.player.isAlive(), mc.player.isCreative(),
            mc.player.isSpectator(), mc.player.getAbilities().allowFlying)) {
            return false;
        }
        pendingResume = false;

        boolean hasElytra = mc.player.getEquippedStack(EquipmentSlot.CHEST).getItem() == Items.ELYTRA;
        if (!hasElytra) {
            // 没穿鞘翅：放弃这次续飞；鞘翅飞行如果是咱们替用户开的，顺手关掉
            if (weEnabledElytra && elytraFly.isActive()) elytraFly.disable();
            return true;
        }

        if (elytraFly.isActive()) {
            resetBounds(mc.player.getY());
            boundsReady = true;
            climbFireworks = 0;
            climb.reset();
            info("【P40】重连后已重设边界：上界 %.0f / 下界 %.0f。",
                elytraFly.pitch40upperBounds.get(), elytraFly.pitch40lowerBounds.get());
        } else {
            engage("【P40】重连后自动续飞");
        }
        return true;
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
            mc.player.swingHand(Hand.OFF_HAND);
        } else {
            InvUtils.swap(fw.slot(), true);
            mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            mc.player.swingHand(Hand.MAIN_HAND);
            InvUtils.swapBack();
        }
        return true;
    }
}