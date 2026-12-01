package com.door.hunt.mixin;

import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * PlayerMoveC2SPacket 旋转字段改写 accessor (yarn 1.21.1 字段为 final，需 @Mutable)。
 * 参考 SlimefunHelper 的 PlayerMoveC2SPacketAccess：
 * 在包发出前 (PacketEvent.Send) 原地改写 yaw/pitch，实现静默转头，
 * 不需要额外发送旋转包 / 恢复包。
 */
@Mixin(PlayerMoveC2SPacket.class)
public interface PlayerMoveC2SPacketMixin {
    @Mutable
    @Accessor("yaw")
    void setYaw(float yaw);

    @Mutable
    @Accessor("pitch")
    void setPitch(float pitch);
}
