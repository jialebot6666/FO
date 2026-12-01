package com.door.hunt.elytra;

import com.door.hunt.AddonTemplate;
import com.door.hunt.utils.EntityUtils;
import com.door.hunt.utils.TickCounter;
import com.door.hunt.utils.entity.LegalMovementManager;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;

/**
 * 鞘翅缓降 (从 SlimefunHelper-1.21.1 ElytraSlowFall 移植)：
 * 平视 + 交替翻转 180° 抵消水平速度 → 原地缓降。
 */
public class ElytraSlowFall extends Module implements LegalMovementManager.MovementModifier {
    public static ElytraSlowFall INSTANCE;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> enable = sgGeneral.add(new BoolSetting.Builder()
        .name("enable").description("启用鞘翅缓降。").defaultValue(false).build());

    public ElytraSlowFall() {
        super(AddonTemplate.CATEGORY, "elytra-slow-fall", "鞘翅缓降：平视 + 交替翻转抵消水平速度。");
        INSTANCE = this;
    }

    @Override
    public void onActivate() {
        LegalMovementManager.get().addMovementModifier(this);
    }

    @Override
    public void onDeactivate() {
        LegalMovementManager.get().removeMovementModifier(this);
    }

    @Override
    public int priority() {
        return LegalMovementManager.PRIORITY_COMMON;
    }

    @Override
    public void applyPreTickModify() {
        if (mc.player == null) return;
        if (!enable.get() || !mc.player.isFallFlying() || mc.player.isOnGround()) return;
        boolean rotateYaw = TickCounter.tick % 2 == 0;
        LegalMovementManager.get().pushImportantRotation(true, rotateYaw);
        EntityUtils.setEntityPitchSafe(mc.player, 0);
        if (rotateYaw) {
            EntityUtils.setEntityYawSafe(mc.player, mc.player.getYaw() + 180);
        }
        LegalMovementManager.get().markForResetRot();
    }
}
