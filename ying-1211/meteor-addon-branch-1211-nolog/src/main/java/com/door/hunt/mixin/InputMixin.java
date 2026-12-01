package com.door.hunt.mixin;

import com.door.hunt.elytra.ElytraJump;
import com.door.hunt.modules.GlassButt;
import com.door.hunt.utils.entity.LegalMovementManager;
import net.minecraft.client.input.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 在 Input.tick 结束后注入输入：
 * 1) ElytraJump 的跳跃输入注入 (直接调用，不依赖自定义管线)
 * 2) GlassButt 的移动处理 (转头期间按转向角度重映射 WASD，保持实际运动方向)
 * 3) 移动管线的 onPostInputTick (输入修正 + applyAfterInputTick，供其它鞘翅模块使用)
 */
@Mixin(Input.class)
public abstract class InputMixin {
    @Inject(method = "tick", at = @At("RETURN"))
    private void onPostInputTick(boolean slowDown, float f, CallbackInfo ci) {
        ElytraJump.onPostInputTickHook();
        GlassButt.onPostInputTickHook();
        LegalMovementManager.get().onPostInputTick();
    }
}
