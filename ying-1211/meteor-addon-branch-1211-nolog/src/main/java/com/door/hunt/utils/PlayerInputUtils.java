package com.door.hunt.utils;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInputC2SPacket;

/**
 * 玩家输入封装 (从 SlimefunHelper-1.21.1 移植；1.21.1 的 Input 类无公开 sprint 字段，
 * 用 options.sprintKey 替代其 PlayerInputAccess accessor)。
 */
public class PlayerInputUtils {
    private static final MinecraftClient mc = MinecraftClient.getInstance();

    public static Input of(ClientPlayerEntity player) {
        return of(player.input);
    }

    public static Input of(net.minecraft.client.input.Input input) {
        return new Input(
                input.pressingForward,
                input.pressingBack,
                input.pressingLeft,
                input.pressingRight,
                input.jumping,
                input.sneaking,
                mc.options.sprintKey.isPressed());
    }

    public static Input of(GameOptions options) {
        return new Input(
                options.forwardKey.isPressed(),
                options.backKey.isPressed(),
                options.leftKey.isPressed(),
                options.rightKey.isPressed(),
                options.jumpKey.isPressed(),
                options.sneakKey.isPressed(),
                options.sprintKey.isPressed());
    }

    /** 按 yaw 差把 WASD 输入换算到新坐标系，保证“转头后移动方向与朝向一致” */
    public static Input tryCorrectMovementInput(Input input, float originalYaw, float currentYaw) {
        float diff = EntityUtils.getSafeYawDiff(originalYaw, currentYaw);
        int forwardSpeed;
        int sidewaySpeed;
        int movementForward = input.forwardSpeed();
        int movementSideways = input.sidewaysSpeed();
        if (diff < 22.5 && diff >= -22.5) {
            return input;
        } else if (diff < 67.5 && diff >= 22.5) {
            forwardSpeed = (movementForward - movementSideways);
            sidewaySpeed = (movementForward + movementSideways);
        } else if (diff >= 67.5 && diff < 90.0F + 22.5F) {
            forwardSpeed = -movementSideways;
            sidewaySpeed = movementForward;
        } else if (diff >= 90.0F + 22.5F && diff < 90.0F + 67.5F) {
            forwardSpeed = (-movementForward - movementSideways);
            sidewaySpeed = (movementForward - movementSideways);
        } else if (diff >= 90.0F + 67.5F || diff < -90.0F - 67.5F) {
            forwardSpeed = -movementForward;
            sidewaySpeed = -movementSideways;
        } else if (diff >= -90.0F - 67.5F && diff < -90.0F - 22.5F) {
            forwardSpeed = (-movementForward + movementSideways);
            sidewaySpeed = (-movementForward - movementSideways);
        } else if (diff >= -90.0F - 22.5F && diff < -90.0F + 22.5F) {
            forwardSpeed = movementSideways;
            sidewaySpeed = -movementForward;
        } else if (diff >= -90.0F + 22.5F && diff < -22.5F) {
            forwardSpeed = (movementForward + movementSideways);
            sidewaySpeed = (-movementForward + movementSideways);
        } else {
            return input;
        }
        return new Input(
                forwardSpeed > 0,
                forwardSpeed < 0,
                sidewaySpeed > 0,
                sidewaySpeed < 0,
                input.jump(),
                input.sneak(),
                input.sprint());
    }

    public static final Input EMPTY = new Input(false, false, false, false, false, false, false);

    public static class Input {
        boolean forward;
        boolean backward;
        boolean left;
        boolean right;
        boolean jump;
        boolean sneak;
        boolean sprint;

        public Input(boolean forward, boolean backward, boolean left, boolean right, boolean jump, boolean sneak, boolean sprint) {
            this.forward = forward;
            this.backward = backward;
            this.left = left;
            this.right = right;
            this.jump = jump;
            this.sneak = sneak;
            this.sprint = sprint;
        }

        public Input(boolean forward, boolean backward, boolean left, boolean right) {
            this(forward, backward, left, right, false, false, false);
        }

        // ===== fluent with* 方法 (Lombok @With + @Accessors(fluent) 的手写等价) =====
        public Input forward(boolean v) { return new Input(v, backward, left, right, jump, sneak, sprint); }
        public Input backward(boolean v) { return new Input(forward, v, left, right, jump, sneak, sprint); }
        public Input left(boolean v) { return new Input(forward, backward, v, right, jump, sneak, sprint); }
        public Input right(boolean v) { return new Input(forward, backward, left, v, jump, sneak, sprint); }
        public Input jump(boolean v) { return new Input(forward, backward, left, right, v, sneak, sprint); }
        public Input sneak(boolean v) { return new Input(forward, backward, left, right, jump, v, sprint); }
        public Input sprint(boolean v) { return new Input(forward, backward, left, right, jump, sneak, v); }

        public boolean forward() { return forward; }
        public boolean backward() { return backward; }
        public boolean left() { return left; }
        public boolean right() { return right; }
        public boolean jump() { return jump; }
        public boolean sneak() { return sneak; }
        public boolean sprint() { return sprint; }

        public Input sendPlayerInputAsRiding() {
            mc.getNetworkHandler()
                    .sendPacket(new PlayerInputC2SPacket(
                            this.sidewaysSpeed() * 0.98F, this.forwardSpeed() * 0.98F, this.jump(), this.sneak()));
            return this;
        }

        public Input sendPlayerSneakUpdatePacket() {
            if (sneak) {
                mc.getNetworkHandler()
                        .sendPacket(new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY));
            } else {
                mc.getNetworkHandler()
                        .sendPacket(new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.RELEASE_SHIFT_KEY));
            }
            return this;
        }

        public int forwardSpeed() {
            return this.forward == this.backward ? 0 : (this.forward ? 1 : -1);
        }

        public int sidewaysSpeed() {
            return this.left == this.right ? 0 : (this.left ? 1 : -1);
        }

        public int upwardSpeed() {
            return this.jump == this.sneak ? 0 : (this.jump ? 1 : -1);
        }

        public Input applyInput(ClientPlayerEntity player) {
            net.minecraft.client.input.Input input = player.input;
            input.pressingForward = this.forward;
            input.pressingBack = this.backward;
            input.pressingLeft = this.left;
            input.pressingRight = this.right;
            input.jumping = this.jump;
            input.sneaking = this.sneak;
            player.setSprinting(this.sprint);
            return this;
        }

        public Input applyInput(GameOptions options) {
            options.forwardKey.setPressed(forward);
            options.backKey.setPressed(backward);
            options.leftKey.setPressed(left);
            options.rightKey.setPressed(right);
            options.jumpKey.setPressed(jump);
            options.sneakKey.setPressed(sneak);
            options.sprintKey.setPressed(sprint);
            return this;
        }

        public boolean hasMovement() {
            return forward || backward || left || right || jump;
        }

        public boolean hasWASDMovement() {
            return (forward != backward) || (left != right);
        }

        public boolean hasMovementControl() {
            return forward || backward || left || right || jump || sneak;
        }

        @Override
        public Input clone() {
            return new Input(forward, backward, left, right, jump, sneak, sprint);
        }

        @Override
        public String toString() {
            return "Input{forward=" + forward + ", backward=" + backward + ", left=" + left + ", right=" + right
                    + ", jump=" + jump + ", sneak=" + sneak + ", sprint=" + sprint + '}';
        }
    }
}
