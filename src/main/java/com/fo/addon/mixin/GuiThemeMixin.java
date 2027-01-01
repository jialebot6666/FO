package com.fo.addon.mixin;

import com.fo.addon.modules.FOHellFlight;
import com.fo.addon.modules.FOVaultCorridor;
import com.fo.addon.modules.HellFlightScreen;
import com.fo.addon.modules.VaultCorridorScreen;
import com.fo.addon.utils.NativeSettingsBridge;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WidgetScreen;
import meteordevelopment.meteorclient.systems.modules.Module;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 右键地狱飞行 / 盾构机时直接打开独立控制面板，不再展示默认的长设置列表。 */
@Mixin(GuiTheme.class)
public abstract class GuiThemeMixin {
    @Inject(method = "moduleScreen", at = @At("HEAD"), cancellable = true)
    private void fo$openHellFlightPanel(Module module, CallbackInfoReturnable<WidgetScreen> cir) {
        if (module instanceof FOHellFlight hellFlight) {
            cir.setReturnValue(new HellFlightScreen((GuiTheme) (Object) this, hellFlight));
            return;
        }
        if (module instanceof FOVaultCorridor corridor && !NativeSettingsBridge.bypass) {
            cir.setReturnValue(new VaultCorridorScreen((GuiTheme) (Object) this, corridor));
        }
    }
}
