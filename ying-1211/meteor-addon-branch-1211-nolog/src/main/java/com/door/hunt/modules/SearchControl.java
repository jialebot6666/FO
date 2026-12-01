package com.door.hunt.modules;

import com.door.hunt.AddonTemplate;
import com.door.hunt.utils.EntityUtils;
import com.door.hunt.utils.PlayerInputUtils;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.math.Vec3d;

/**
 * SearchControl — 搜索视角控制 (从 SlimefunHelper-1.21.1 SearchControl 移植，ying Meteor 风格)。
 * 以设定中心点为中心，按矩形 / 圆形 / 螺旋三种轨迹自动转头巡逻。
 */
public class SearchControl extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("巡逻模式：矩形 / 圆形 / 螺旋.")
        .defaultValue(Mode.SPIRAL)
        .build());

    private final Setting<Integer> centerX = sgGeneral.add(new IntSetting.Builder()
        .name("center-x")
        .description("巡逻中心 X 坐标 (方块).")
        .defaultValue(0)
        .build());

    private final Setting<Integer> centerZ = sgGeneral.add(new IntSetting.Builder()
        .name("center-z")
        .description("巡逻中心 Z 坐标 (方块).")
        .defaultValue(0)
        .build());

    private final Setting<Double> rangeRect = sgGeneral.add(new DoubleSetting.Builder()
        .name("range-rect")
        .description("矩形巡逻边长 (方块).")
        .defaultValue(192)
        .min(0)
        .build());

    private final Setting<Double> rangeCircle = sgGeneral.add(new DoubleSetting.Builder()
        .name("range-circle")
        .description("圆形巡逻半径 (方块).")
        .defaultValue(192)
        .min(0)
        .build());

    private final Setting<Double> rangeSpiral = sgGeneral.add(new DoubleSetting.Builder()
        .name("range-spiral")
        .description("螺旋巡逻螺距 (方块).")
        .defaultValue(32)
        .min(0)
        .build());

    private final Setting<Boolean> abortWASD = sgGeneral.add(new BoolSetting.Builder()
        .name("abort-wasd")
        .description("玩家有 WASD 输入时暂停巡逻.")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> flyOnly = sgGeneral.add(new BoolSetting.Builder()
        .name("fly-only")
        .description("仅鞘翅滑翔时生效，非滑翔状态不转头.")
        .defaultValue(false)
        .build());

    private final Setting<Double> maxDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-distance")
        .description("离中心超过此距离时停止巡逻 (方块).")
        .defaultValue(300000.0)
        .min(0)
        .build());

    public SearchControl() {
        super(AddonTemplate.CATEGORY, "search-control",
            "搜索视角控制：以中心点为中心按矩形/圆形/螺旋轨迹自动转头巡逻.");
    }

    @Override
    public void onActivate() {
        // TickEvent 由 @EventHandler 自动订阅，无需额外操作
    }

    @Override
    public void onDeactivate() {
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        // 有 WASD 输入时暂停
        if (abortWASD.get() && PlayerInputUtils.of(mc.options).hasMovementControl()) {
            return;
        }
        // 仅鞘翅滑翔时生效
        if (flyOnly.get() && !mc.player.isFallFlying()) {
            return;
        }

        // 中心点取方块中心
        Vec3d center = new Vec3d(centerX.get() + 0.5, mc.player.getY(), centerZ.get() + 0.5);
        // 离中心超过 max-distance 时停止
        if (mc.player.getPos().squaredDistanceTo(center) > maxDistance.get() * maxDistance.get()) {
            return;
        }

        switch (mode.get()) {
            case RECT -> tickLookRect(center);
            case CIRCLE -> tickLookCircle(center);
            case SPIRAL -> tickLookSpiral(center);
        }
    }

    /** 矩形巡逻：按相对中心的方向象限决定朝向 */
    private void tickLookRect(Vec3d center) {
        Vec3d current = mc.player.getPos();
        Vec3d relativeCoord = current.subtract(center);
        double xzdp = relativeCoord.z - relativeCoord.x;
        double xzdn = relativeCoord.x + relativeCoord.z;
        float targetYaw;
        if (xzdn <= 0) {
            if (xzdp <= 0) {
                // x + z < 0 , z - x < 0 → 增大 x (东)
                targetYaw = -90.0F;
            } else {
                // x + z < 0 , z - x > 0 → 减小 z (北)
                targetYaw = 180.0F;
            }
        } else {
            if (xzdp <= rangeRect.get()) {
                // x + z > 0 , z - x < range → 增大 z (南)
                targetYaw = 0.0F;
            } else {
                // x + z > 0 , z - x > range → 减小 x (西)
                targetYaw = 90.0F;
            }
        }
        mc.player.setYaw(targetYaw);
    }

    /** 圆形巡逻：绕中心画圆 */
    private void tickLookCircle(Vec3d center) {
        Vec3d current = mc.player.getPos();
        Vec3d relativeCoord = current.subtract(center);
        double range = rangeCircle.get();
        Vec3d center1 = new Vec3d(0, 0, range / 2);
        Vec3d center2 = new Vec3d(0, 0, -range / 2);
        Vec3d selectedCenter;
        if (relativeCoord.x > 0) {
            selectedCenter = center1;
        } else {
            selectedCenter = center2;
        }
        Vec3d deltaR = relativeCoord.subtract(selectedCenter);
        float yaw = EntityUtils.rotationToYaw(deltaR.normalize());
        float cos = (float) ((mc.player.getVelocity().horizontalLength()) / (2 * deltaR.horizontalLength()));
        float yawControl = yaw + 90F - cos;
        EntityUtils.setEntityYawSafe(mc.player, yawControl);
    }

    /** 螺旋巡逻：按阿基米德螺旋轨迹向外巡逻 */
    private void tickLookSpiral(Vec3d center) {
        Vec3d current = mc.player.getPos();
        Vec3d relativeCoord = current.subtract(center);
        double P = rangeSpiral.get();
        double b = P / (2 * Math.PI);
        double r = relativeCoord.horizontalLength();

        float yawRadial = EntityUtils.rotationToYaw(relativeCoord.normalize());

        double phiRad = Math.atan2(r, b);
        float phiDeg = (float) Math.toDegrees(phiRad);

        float cos = (float) ((mc.player.getVelocity().horizontalLength()) / (2 * relativeCoord.horizontalLength()));
        float yawControl = yawRadial + phiDeg - cos;

        EntityUtils.setEntityYawSafe(mc.player, yawControl);
    }

    public enum Mode {
        RECT,
        CIRCLE,
        SPIRAL
    }
}
