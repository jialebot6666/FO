/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.door.hunt.AddonTemplate
 *  com.door.hunt.utils.EntityUtils
 *  com.door.hunt.utils.TickCounter
 *  com.door.hunt.utils.entity.LegalMovementManager
 *  com.door.hunt.utils.entity.LegalMovementManager$MovementModifier
 *  meteordevelopment.meteorclient.settings.BoolSetting$Builder
 *  meteordevelopment.meteorclient.settings.Setting
 *  meteordevelopment.meteorclient.settings.SettingGroup
 *  meteordevelopment.meteorclient.systems.modules.Module
 *  net.minecraft.class_1297
 */
package com.door.hunt.elytra;

import com.door.hunt.AddonTemplate;
import com.door.hunt.utils.EntityUtils;
import com.door.hunt.utils.TickCounter;
import com.door.hunt.utils.entity.LegalMovementManager;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import net.minecraft.class_1297;

public class ElytraSlowFall
extends Module
implements LegalMovementManager.MovementModifier {
    public static ElytraSlowFall INSTANCE;
    private final SettingGroup sgGeneral;
    private final Setting<Boolean> enable;

    public ElytraSlowFall() {
        super(AddonTemplate.CATEGORY, "\u9798\u7fc5\u7f13\u964d", "\u9798\u7fc5\u7f13\u964d\uff1a\u5e73\u89c6 + \u4ea4\u66ff\u7ffb\u8f6c\u62b5\u6d88\u6c34\u5e73\u901f\u5ea6\u3002");
        this.sgGeneral = this.settings.getDefaultGroup();
        this.enable = this.sgGeneral.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("enable")).description("\u542f\u7528\u9798\u7fc5\u7f13\u964d\u3002")).defaultValue((Object)false)).build());
        INSTANCE = this;
    }

    public void onActivate() {
        LegalMovementManager.get().addMovementModifier((LegalMovementManager.MovementModifier)this);
    }

    public void onDeactivate() {
        LegalMovementManager.get().removeMovementModifier((LegalMovementManager.MovementModifier)this);
    }

    public int priority() {
        return 0;
    }

    public void applyPreTickModify() {
        if (this.mc.field_1724 == null) {
            return;
        }
        if (!((Boolean)this.enable.get()).booleanValue() || !this.mc.field_1724.method_6128() || this.mc.field_1724.method_24828()) {
            return;
        }
        boolean rotateYaw = TickCounter.tick % 2 == 0;
        LegalMovementManager.get().pushImportantRotation(true, rotateYaw);
        EntityUtils.setEntityPitchSafe((class_1297)this.mc.field_1724, (float)0.0f);
        if (rotateYaw) {
            EntityUtils.setEntityYawSafe((class_1297)this.mc.field_1724, (float)(this.mc.field_1724.method_36454() + 180.0f));
        }
        LegalMovementManager.get().markForResetRot();
    }
}
