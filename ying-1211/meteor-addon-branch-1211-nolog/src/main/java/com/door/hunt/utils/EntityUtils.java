package com.door.hunt.utils;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.FishingRodItem;
import net.minecraft.item.Item;
import net.minecraft.item.RangedWeaponItem;
import net.minecraft.item.ThrowablePotionItem;
import net.minecraft.item.TridentItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.text.Text;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec2f;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 实体旋转/移动/滑翔数学工具 (从 SlimefunHelper-1.21.1 移植)。
 * 流体速度模拟不再依赖 PlayerStateManager，输入由调用方传入。
 */
public class EntityUtils {
    private static final MinecraftClient mc = MinecraftClient.getInstance();

    /**
     * 解析实体白名单正则 (从 SlimefunHelper-1.21.1 移植)：
     * 匹配实体 id 路径、生成组 (animal/monster/...)、living_entity，支持 !排除。
     */
    public static void parseEntityWhiteList(String value, Set<EntityType<?>> collection) {
        collection.clear();
        try {
            for (EntityType<?> entityType : Registries.ENTITY_TYPE) {
                if (Pattern.matches(value, Registries.ENTITY_TYPE.getId(entityType).getPath())) {
                    collection.add(entityType);
                }
            }
            if (Pattern.matches(value, "animal")) {
                for (EntityType<?> entityType : Registries.ENTITY_TYPE) {
                    if (entityType.getSpawnGroup() == SpawnGroup.CREATURE) {
                        collection.add(entityType);
                    }
                }
            }
            if (Pattern.matches(value, "monster")) {
                for (EntityType<?> entityType : Registries.ENTITY_TYPE) {
                    if (entityType.getSpawnGroup() == SpawnGroup.MONSTER) {
                        if (!(entityType == EntityType.ZOMBIFIED_PIGLIN) && !(entityType == EntityType.ENDERMAN)) {
                            collection.add(entityType);
                        }
                    }
                }
            }
            for (SpawnGroup group : SpawnGroup.values()) {
                if (group != SpawnGroup.MONSTER && Pattern.matches(value, group.getName())) {
                    for (EntityType<?> entityType : Registries.ENTITY_TYPE) {
                        if (entityType.getSpawnGroup() == group) {
                            collection.add(entityType);
                        }
                    }
                }
            }
            if (Pattern.matches(value, "living_entity")) {
                for (EntityType<?> entityType : Registries.ENTITY_TYPE) {
                    if (entityType.getSpawnGroup() != SpawnGroup.MISC) {
                        collection.add(entityType);
                    }
                }
            }
            var iter = collection.iterator();
            while (iter.hasNext()) {
                EntityType<?> entityType = iter.next();
                if (!Pattern.matches(value, Registries.ENTITY_TYPE.getId(entityType).getPath())
                        && Pattern.matches(value, "!" + Registries.ENTITY_TYPE.getId(entityType).getPath())) {
                    iter.remove();
                }
            }
        } catch (Throwable valuePatternError) {
            collection.clear();
        }
    }

    public static Vec3d getEntityLookXZ(Entity entity) {
        float yaw = entity.getYaw();
        float pitch = entity.getPitch();
        float f = MathHelper.cos(-yaw * 0.017453292F - 3.1415927F);
        float g = MathHelper.sin(-yaw * 0.017453292F - 3.1415927F);
        float h = -MathHelper.cos(-pitch * 0.017453292F);
        return new Vec3d(g * h, 0.0, f * h);
    }

    public static void setEntityRotation(Entity entity, Vec3d vec) {
        vec = vec.normalize();
        entity.setPitch((float) Math.toDegrees(Math.asin(-vec.y)));
        entity.setYaw((float) Math.toDegrees(Math.atan2(-vec.x, vec.z)));
    }

    public static void setEntityYawSafe(Entity entity, Vec2f vec2f) {
        setEntityYawSafe(entity, (float) Math.toDegrees(Math.atan2(-vec2f.x, vec2f.y)));
    }

    public static void setEntityRotationSafe(Entity entity, Vec3d vec) {
        vec = vec.normalize();
        setEntityPitchSafe(entity, (float) Math.toDegrees(Math.asin(-vec.y)));
        float newYaw = (float) Math.toDegrees(Math.atan2(-vec.x, vec.z));
        setEntityYawSafe(entity, newYaw);
    }

    public static float getSafeYaw(Entity entity, float newYaw) {
        return getSafeYaw(entity.getYaw(), newYaw);
    }

    public static float getSafeYaw(float oldYaw, float newYaw) {
        return oldYaw + getSafeYawDiff(oldYaw, newYaw);
    }

    public static float getSafeYawDiff(float oldYaw, float newYaw) {
        float diff = newYaw - oldYaw;
        return (diff % 360.0F + 720.0F + 180.0F) % 360.0F - 180.0F;
    }

    public static float getSafePitch(float newPitch) {
        return normalizePitch(newPitch);
    }

    public static float normalizeYaw(float yaw) {
        if (yaw > -1E-5 && yaw < 360 + 1E-5) {
            return yaw;
        }
        return ((yaw % 360.0F + 720.0F + 180.0F) % 360.0F) - 180.0F;
    }

    public static float normalizePitch(float newPitch) {
        if (newPitch < 90.0F + 1E-5 && newPitch > -90.0F - 1E-5) return newPitch;
        return (newPitch % 180.0F + 720.0F + 90.0F) % 180.0F - 90.0F;
    }

    public static void setEntityYawSafe(Entity entity, float newYaw) {
        entity.setYaw(getSafeYaw(entity, newYaw));
    }

    public static void setEntityPitchSafe(Entity entity, float newPitch) {
        entity.setPitch(getSafePitch(newPitch));
    }

    public static Vec3d pitchYawToRotation(float pitch, float yaw) {
        float f = pitch * 0.017453292F;
        float g = -yaw * 0.017453292F;
        float h = MathHelper.cos(g);
        float i = MathHelper.sin(g);
        float j = MathHelper.cos(f);
        float k = MathHelper.sin(f);
        return new Vec3d((double) (i * j), (double) (-k), (double) (h * j));
    }

    public static Vec2f rotationToPitchYaw(Vec3d vec) {
        return new Vec2f(rotationToPitch(vec), rotationToYaw(vec));
    }

    public static Vec2f directionToPitchYaw(Direction direction) {
        return switch (direction) {
            case DOWN -> new Vec2f(89.9F, 0);
            case UP -> new Vec2f(-89.9F, 0);
            case NORTH -> new Vec2f(0, 180);
            case SOUTH -> new Vec2f(0, 0);
            case WEST -> new Vec2f(0, 90);
            case EAST -> new Vec2f(0, -90);
            default -> throw new IllegalArgumentException("Unknown direction: " + direction);
        };
    }

    public static float rotationToYaw(Vec3d vec) {
        return (float) Math.toDegrees(Math.atan2(-vec.x, vec.z));
    }

    public static float rotationToYaw(Direction direction) {
        return switch (direction) {
            case SOUTH -> 0.0F;
            case WEST -> 90.0F;
            case NORTH -> 180.0F;
            case EAST -> -90.0F;
            default -> 0.0F;
        };
    }

    public static float rotationToPitch(Vec3d vec) {
        return (float) Math.toDegrees(Math.asin(-vec.y));
    }

    public static Direction pitchYawToDirection(Vec2f pitchYaw) {
        float pitch = pitchYaw.x;
        float yaw = pitchYaw.y;

        double radPitch = Math.toRadians(pitch);
        double radYaw = Math.toRadians(yaw);

        double cosPitch = Math.cos(radPitch);
        double sinPitch = Math.sin(radPitch);
        double cosYaw = Math.cos(radYaw);
        double sinYaw = Math.sin(radYaw);

        double x = -cosPitch * sinYaw;
        double y = -sinPitch;
        double z = cosPitch * cosYaw;

        double x2 = x * x;
        double y2 = y * y;
        double z2 = z * z;

        if (x2 > y2 && x2 > z2) {
            return x > 0 ? Direction.EAST : Direction.WEST;
        } else if (y2 > x2 && y2 > z2) {
            return y > 0 ? Direction.UP : Direction.DOWN;
        } else {
            return z > 0 ? Direction.SOUTH : Direction.NORTH;
        }
    }

    public static Direction yawToHorizontalDirection(float yaw) {
        float shifted = yaw + 45;
        float norm = shifted % 360;
        if (norm < 0) norm += 360;
        int quarter = (int) (norm / 90);
        return switch (quarter) {
            case 0 -> Direction.SOUTH;
            case 1 -> Direction.WEST;
            case 2 -> Direction.NORTH;
            default -> Direction.EAST;
        };
    }

    public static int yawToXSgn(float yaw) {
        float norm = yaw % 360;
        if (norm < 0) norm += 360;
        final float THRESH = 1e-3f;
        if (norm < THRESH || Math.abs(norm - 180) < THRESH || Math.abs(norm - 360) < THRESH) {
            return 0;
        }
        return (norm > 0 && norm < 180) ? -1 : 1;
    }

    public static int yawToZSgn(float yaw) {
        float norm = yaw % 360;
        if (norm < 0) norm += 360;
        final float THRESH = 1e-3f;
        if (Math.abs(norm - 90) < THRESH || Math.abs(norm - 270) < THRESH) {
            return 0;
        }
        return (norm > 90 && norm < 270) ? -1 : 1;
    }

    public static boolean isRotationDifferent(float lastPitch, float pitch, float lastYaw, float yaw) {
        return Math.abs(pitch - lastPitch) > 1e-2 || Math.abs(getSafeYawDiff(lastYaw, yaw)) > 1e-2;
    }

    public static double getProjectileGravity(Item item) {
        if (item instanceof RangedWeaponItem) return 0.05;
        if (item instanceof ThrowablePotionItem) return 0.4;
        if (item instanceof FishingRodItem) return 0.15;
        if (item instanceof TridentItem) return 0.015;
        return 0.03;
    }

    public static RaycastContext.FluidHandling getFluidHandling(Item item) {
        if (item instanceof FishingRodItem) return RaycastContext.FluidHandling.ANY;
        return RaycastContext.FluidHandling.NONE;
    }

    public static Vec3d rotateVec(Vec3d vec, float pitch, float yaw) {
        Vec3d facing = vec.normalize();
        double len = vec.length();
        Vec2f py = rotationToPitchYaw(facing);
        Vec3d rotated = pitchYawToRotation(py.x + pitch, py.y + yaw);
        return rotated.normalize().multiply(len);
    }

    public static Vec3d lookCoordToAbsolutePos(Entity source, double x, double y, double z) {
        Vec2f vec2f = source.getRotationClient();
        Vec3d vec3d = source.getPos();

        float f = MathHelper.cos((vec2f.y + 90.0F) * 0.017453292F);
        float g = MathHelper.sin((vec2f.y + 90.0F) * 0.017453292F);
        float h = MathHelper.cos(-vec2f.x * 0.017453292F);
        float i = MathHelper.sin(-vec2f.x * 0.017453292F);
        float j = MathHelper.cos((-vec2f.x + 90.0F) * 0.017453292F);
        float k = MathHelper.sin((-vec2f.x + 90.0F) * 0.017453292F);
        Vec3d vec3d2 = new Vec3d((double) (f * h), (double) i, (double) (g * h));
        Vec3d vec3d3 = new Vec3d((double) (f * j), (double) k, (double) (g * j));
        Vec3d vec3d4 = vec3d2.crossProduct(vec3d3).multiply(-1.0);
        double d = vec3d2.x * z + vec3d3.x * y + vec3d4.x * x;
        double e = vec3d2.y * z + vec3d3.y * y + vec3d4.y * x;
        double l = vec3d2.z * z + vec3d3.z * y + vec3d4.z * x;
        return new Vec3d(vec3d.x + d, vec3d.y + e, vec3d.z + l);
    }

    public static Vec3d lookCoordToPos(float pitch, float yaw, double x, double y, double z) {
        Vec2f vec2f = new Vec2f(pitch, yaw);

        float f = MathHelper.cos((vec2f.y + 90.0F) * 0.017453292F);
        float g = MathHelper.sin((vec2f.y + 90.0F) * 0.017453292F);
        float h = MathHelper.cos(-vec2f.x * 0.017453292F);
        float i = MathHelper.sin(-vec2f.x * 0.017453292F);
        float j = MathHelper.cos((-vec2f.x + 90.0F) * 0.017453292F);
        float k = MathHelper.sin((-vec2f.x + 90.0F) * 0.017453292F);
        Vec3d vec3d2 = new Vec3d((double) (f * h), (double) i, (double) (g * h));
        Vec3d vec3d3 = new Vec3d((double) (f * j), (double) k, (double) (g * j));
        Vec3d vec3d4 = vec3d2.crossProduct(vec3d3).multiply(-1.0);
        double d = vec3d2.x * z + vec3d3.x * y + vec3d4.x * x;
        double e = vec3d2.y * z + vec3d3.y * y + vec3d4.y * x;
        double l = vec3d2.z * z + vec3d3.z * y + vec3d4.z * x;
        return new Vec3d(d, e, l);
    }

    public static PlayerEntity getPlayerByName(String name) {
        return MinecraftClient.getInstance().world.getPlayers().stream()
                .filter(m -> m.getNameForScoreboard().equals(name))
                .findFirst()
                .orElse(null);
    }

    public static Stream<String> getWorldPlayerNames(boolean containSelf) {
        return mc.world.getPlayers().stream()
                .filter(i -> containSelf || i != mc.player)
                .map(PlayerEntity::getNameForScoreboard);
    }

    public static Vec3d movementInputToVelocity(Vec3d movementInput, float speed, float yaw) {
        double d = movementInput.lengthSquared();
        if (d < 1.0E-7) {
            return Vec3d.ZERO;
        } else {
            Vec3d vec3d = (d > 1.0 ? movementInput.normalize() : movementInput).multiply((double) speed);
            float f = MathHelper.sin(yaw * 0.017453292F);
            float g = MathHelper.cos(yaw * 0.017453292F);
            return new Vec3d(
                    vec3d.x * (double) g - vec3d.z * (double) f, vec3d.y, vec3d.z * (double) g + vec3d.x * (double) f);
        }
    }

    public static Text getEntityDisplayable(Entity target) {
        return target instanceof PlayerEntity player
                ? Text.literal(player.getNameForScoreboard())
                : target.getDisplayName();
    }

    public static double sqrtSpeed(Vec3d vec) {
        return Math.sqrt(vec.x * vec.x + vec.z * vec.z);
    }

    public static final double SQRT_SPEED = Math.sqrt(0.0825);

    public static Vec3d withStrafe(Vec3d self, double speed) {
        return withStrafe(self, speed, 1.0D);
    }

    public static Vec3d withStrafe(Vec3d self, double speed, double strength) {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        PlayerInputUtils.Input input = PlayerInputUtils.of(player);
        float yaw = getMovementDirectionOfInput(player.getYaw(), input);
        return withStrafe(self, speed, strength, input, yaw);
    }

    public static Vec3d withStrafe(Vec3d self, double speed, double strength, PlayerInputUtils.Input input, float yaw) {
        if (input != null && !input.hasWASDMovement()) {
            return new Vec3d(0.0, self.y, 0.0);
        }
        double prevX = self.x * (1.0 - strength);
        double prevZ = self.z * (1.0 - strength);
        double useSpeed = speed * strength;

        double angle = Math.toRadians(yaw);
        double x = -Math.sin(angle) * useSpeed + prevX;
        double z = Math.cos(angle) * useSpeed + prevZ;

        return new Vec3d(x, self.y, z);
    }

    public static float getMovementDirectionOfInput(float facingYaw, PlayerInputUtils.Input input) {
        boolean forwards = input.forward() && !input.backward();
        boolean backwards = input.backward() && !input.forward();
        boolean left = input.left() && !input.right();
        boolean right = input.right() && !input.left();

        float actualYaw = facingYaw;
        float forward = 1.0f;

        if (backwards) {
            actualYaw += 180f;
            forward = -0.5f;
        } else if (forwards) {
            forward = 0.5f;
        }

        if (left) {
            actualYaw -= 90f * forward;
        }
        if (right) {
            actualYaw += 90f * forward;
        }

        return MathHelper.wrapDegrees(actualYaw);
    }

    public static double getEffectiveGravity(ClientPlayerEntity player) {
        boolean bl = player.getVelocity().y <= 0.0;
        return bl && player.hasStatusEffect(StatusEffects.SLOW_FALLING)
                ? Math.min(player.getFinalGravity(), 0.01)
                : player.getFinalGravity();
    }

    public static Vec3d calculateGlidingVelocity(
            ClientPlayerEntity player, Vec3d oldVelocity, Vec3d rotationVector, boolean hasGravity) {
        Vec3d look = rotationVector;
        float pitch = rotationToPitch(rotationVector);
        float pitchRad = pitch * 0.017453292F;
        double lookHorizLen = Math.sqrt(look.x * look.x + look.z * look.z);
        double initialHorizSpeed = oldVelocity.horizontalLength();
        double gravity = hasGravity ? getEffectiveGravity(player) : 0;
        double cosPitchSq = MathHelper.square(Math.cos(pitchRad));

        double newY = oldVelocity.y + gravity * (cosPitchSq * 0.75 - 1.0);
        Vec3d vel = new Vec3d(oldVelocity.x, newY, oldVelocity.z);

        if (newY < 0.0 && lookHorizLen > 0.0) {
            double lift = newY * -0.1 * cosPitchSq;
            vel = vel.add(look.x * lift / lookHorizLen, lift, look.z * lift / lookHorizLen);
        }

        if (pitchRad < 0.0F && lookHorizLen > 0.0) {
            double dive = initialHorizSpeed * (-MathHelper.sin(pitchRad)) * 0.04;
            vel = vel.add(-look.x * dive / lookHorizLen, dive * 3.2, -look.z * dive / lookHorizLen);
        }

        if (lookHorizLen > 0.0) {
            double targetScale = initialHorizSpeed / lookHorizLen;
            vel = vel.add((look.x * targetScale - vel.x) * 0.1, 0.0, (look.z * targetScale - vel.z) * 0.1);
        }

        return vel.multiply(0.99, 0.98, 0.99);
    }

    public static Vec3d simulateTravelInFluidVelocity(
            Vec3d velocity, PlayerInputUtils.Input input, boolean lastInWater, boolean lastInLava, boolean hasGravity) {
        if (lastInWater) {
            return simulateTravelInWaterVelocity(velocity, input, hasGravity);
        }
        if (lastInLava) {
            return simulateTravelInLavaVelocity(velocity, input, hasGravity);
        }
        return velocity;
    }

    private static Vec3d simulateTravelInWaterVelocity(Vec3d velocity, PlayerInputUtils.Input input, boolean hasGravity) {
        Vec3d movementInput = new Vec3d(input.sidewaysSpeed(), input.upwardSpeed(), input.forwardSpeed());
        boolean falling = velocity.y <= 0.0;
        double y = mc.player.getY();
        double gravity = getEffectiveGravity(mc.player);
        float drag = mc.player.isSprinting() ? 0.9F : 0.8F;
        float acceleration = 0.02F;
        float efficiency = (float) mc.player.getAttributeValue(EntityAttributes.GENERIC_WATER_MOVEMENT_EFFICIENCY);
        if (!mc.player.isOnGround()) {
            efficiency *= 0.5F;
        }
        if (efficiency > 0.0F) {
            drag += (0.54600006F - drag) * efficiency;
            acceleration += (mc.player.getMovementSpeed() - acceleration) * efficiency;
        }
        if (mc.player.hasStatusEffect(StatusEffects.DOLPHINS_GRACE)) {
            drag = 0.96F;
        }
        Vec3d nextVelocity =
                velocity.add(movementInputToVelocity(movementInput, acceleration, mc.player.getYaw()));
        if (mc.player.horizontalCollision && mc.player.isClimbing()) {
            nextVelocity = new Vec3d(nextVelocity.x, 0.2, nextVelocity.z);
        }
        nextVelocity = nextVelocity.multiply((double) drag, 0.800000011920929, (double) drag);
        nextVelocity = simulateApplyFluidMovingSpeed(gravity, falling, nextVelocity, hasGravity, mc.player.isSprinting());
        return simulateResetVerticalVelocityInFluid(nextVelocity, y);
    }

    private static Vec3d simulateTravelInLavaVelocity(Vec3d velocity, PlayerInputUtils.Input input, boolean hasGravity) {
        Vec3d movementInput = new Vec3d(input.sidewaysSpeed(), input.upwardSpeed(), input.forwardSpeed());
        boolean falling = velocity.y <= 0.0;
        double y = mc.player.getY();
        double gravity = getEffectiveGravity(mc.player);
        Vec3d nextVelocity = velocity.add(movementInputToVelocity(movementInput, 0.02F, mc.player.getYaw()));
        if (mc.player.getFluidHeight(FluidTags.LAVA) <= mc.player.getSwimHeight()) {
            nextVelocity = nextVelocity.multiply(0.5, 0.800000011920929, 0.5);
            nextVelocity = simulateApplyFluidMovingSpeed(gravity, falling, nextVelocity, hasGravity, mc.player.isSprinting());
        } else {
            nextVelocity = nextVelocity.multiply(0.5);
        }
        if (gravity != 0.0) {
            nextVelocity = nextVelocity.add(0.0, -gravity / 4.0, 0.0);
        }
        return simulateResetVerticalVelocityInFluid(nextVelocity, y);
    }

    private static Vec3d simulateApplyFluidMovingSpeed(
            double gravity, boolean falling, Vec3d velocity, boolean hasGravity, boolean isSprinting) {
        if (gravity != 0.0 && hasGravity && !isSprinting) {
            double nextY;
            if (falling && Math.abs(velocity.y - 0.005) >= 0.003 && Math.abs(velocity.y - gravity / 16.0) < 0.003) {
                nextY = -0.003;
            } else {
                nextY = velocity.y - gravity / 16.0;
            }
            return new Vec3d(velocity.x, nextY, velocity.z);
        }
        return velocity;
    }

    private static Vec3d simulateResetVerticalVelocityInFluid(Vec3d velocity, double y) {
        if (mc.player.horizontalCollision
                && mc.player.doesNotCollide(
                        velocity.x, velocity.y + 0.6000000238418579 - mc.player.getY() + y, velocity.z)) {
            return new Vec3d(velocity.x, 0.30000001192092896, velocity.z);
        }
        return velocity;
    }
}
