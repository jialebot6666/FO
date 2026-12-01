package com.door.hunt.modules;

import com.door.hunt.AddonTemplate;
import com.door.hunt.pathing.PathManagers;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.util.Hand;

/**
 * PullUp — 低于设定 Y 值时无条件强制拉升 (抬头 + 烟花加速)，升到安全高度自动停止。
 */
public class PullUp extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> dangerY = sgGeneral.add(new IntSetting.Builder()
        .name("danger-y")
        .description("危险高度：低于此 Y 时无条件强制拉升 (采集器降落/降落恢复期间除外).")
        .defaultValue(40)
        .range(30, 300)
        .sliderRange(30, 260)
        .build()
    );

    private final Setting<Integer> targetY = sgGeneral.add(new IntSetting.Builder()
        .name("target-y")
        .description("拉升目标高度：达到此 Y 后停止拉升.")
        .defaultValue(70)
        .range(30, 320)
        .sliderRange(50, 300)
        .build()
    );

    private final Setting<Double> pullPitch = sgGeneral.add(new DoubleSetting.Builder()
        .name("pull-up-pitch")
        .description("拉升时抬头的俯仰角 (负值=抬头；默认彗星 pitch40 角度 37.72°).")
        .defaultValue(-37.72)
        .min(-90)
        .max(-10)
        .sliderMin(-80)
        .sliderMax(-20)
        .build()
    );

    private final Setting<Double> fireworkInterval = sgGeneral.add(new DoubleSetting.Builder()
        .name("firework-interval")
        .description("拉升期间每隔这么多秒使用一个烟花加速 (秒).")
        .defaultValue(2.0)
        .min(0.5)
        .sliderRange(0.5, 10)
        .build()
    );

    private boolean active = false;
    private int tick = 0;
    private int lastFireworkTick = 0;

    public PullUp() {
        super(AddonTemplate.CATEGORY, "pull-up",
            "低于设定 Y 值时无条件强制拉升 (抬头 + 烟花)，升到安全高度自动停止.");
    }

    @Override
    public void onActivate() {
        active = false;
        tick = 0;
        lastFireworkTick = 0;
    }

    @Override
    public void onDeactivate() {
        active = false;
        mc.options.forwardKey.setPressed(false);
        ElytraCollectorModule collector = Modules.get().get(ElytraCollectorModule.class);
        if (collector != null) collector.setPullUpSuppressed(false);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        tick++;

        ElytraCollectorModule collector = Modules.get().get(ElytraCollectorModule.class);

        // 采集器降落/降落恢复期间由其自身接管，不重复干预
        if (collector != null && collector.isActive() && collector.isLandingOrRecovering()) {
            if (active) {
                active = false;
                collector.setPullUpSuppressed(false);
            }
            return;
        }

        if (active) {
            if (mc.player.getY() >= targetY.get()) {
                active = false;
                if (collector != null) collector.setPullUpSuppressed(false);
                info("已升到目标高度，停止拉升.");
            }
        } else if (mc.player.getY() < dangerY.get()) {
            active = true;
            // 负数初值保证进入拉升瞬间立即用第一个烟花
            lastFireworkTick = -(int) Math.max(1, Math.round(fireworkInterval.get() * 20));
            info("危险高度: 低于 " + dangerY.get() + "，强制拉升.");
            if (collector != null) {
                collector.abortStorageForPullUp();
                collector.setPullUpSuppressed(true);
            }
            PathManagers.get().stop();
        }
        if (!active) return;

        pullUp();
    }

    private void pullUp() {
        mc.player.setPitch(pullPitch.get().floatValue());
        mc.options.forwardKey.setPressed(true);

        if (!mc.player.isFallFlying()) {
            if (!mc.player.isOnGround()) {
                mc.player.networkHandler.sendPacket(new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
            }
            return;
        }

        if (tick - lastFireworkTick >= Math.max(1, Math.round(fireworkInterval.get() * 20))) {
            useFirework();
            lastFireworkTick = tick;
        }
    }

    private void useFirework() {
        FindItemResult fw = InvUtils.findInHotbar(Items.FIREWORK_ROCKET);
        if (!fw.found()) {
            // 物品栏没有烟花：从背包拿一个放到第 2 个槽位 (下次使用)
            FindItemResult inv = InvUtils.find(Items.FIREWORK_ROCKET);
            if (inv.found()) {
                InvUtils.move().from(inv.slot()).toHotbar(1);
                info("物品栏没有烟花，从背包调取放到第 2 个槽位.");
            }
            return;
        }
        if (fw.isOffhand()) {
            mc.interactionManager.interactItem(mc.player, Hand.OFF_HAND);
        } else {
            InvUtils.swap(fw.slot(), true);
            mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            InvUtils.swapBack();
        }
    }
}
