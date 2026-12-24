package com.fo.addon.vault;

import com.fo.addon.vault.CorridorShellPlanner.Kind;
import com.fo.addon.vault.CorridorShellPlanner.Target;

/**
 * 8.2p14 自写空中放置的纯逻辑：距离、转头角、目标格处理决策。
 *
 * <p>不依赖 Minecraft 客户端，方便单测。真正发包在 {@link com.fo.addon.utils.BlockClicker#airPlace}。
 */
public final class AirPlaceLogic {

    /** 客户端默认保守手长（眼到目标格中心），用户实机可往下调。 */
    public static final double DEFAULT_REACH = 4.5;
    /** 1.21.11 原版默认 block_interaction_range。 */
    public static final double DEFAULT_INTERACTION_RANGE = 4.5;
    /** 原版 onPlayerInteractBlock 校验 canInteractWithBlockAt(pos, 1.0) 的额外容差。 */
    public static final double SERVER_BOX_MARGIN = 1.0;

    public enum Action {
        /** 已经是外壳方块，无需动作。 */
        ALREADY_DONE,
        /** 空气/无碰撞可替换：直接无支撑空中放置。 */
        PLACE,
        /** 普通实心方块、替换开关关：默认跳过不改。 */
        SKIP_SOLID,
        /** 普通实心方块、替换开关开：自写挖掉后再放。 */
        MINE_THEN_PLACE
    }

    private AirPlaceLogic() {
    }

    /** 眼到目标方块中心的欧氏距离（保守口径）。 */
    public static double eyeToCenter(double ex, double ey, double ez, int x, int y, int z) {
        double dx = ex - (x + 0.5);
        double dy = ey - (y + 0.5);
        double dz = ez - (z + 0.5);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** 与 PlayerEntity.canInteractWithBlockAt 同口径：眼到目标格单位 AABB 最近点。 */
    public static double eyeToBox(double ex, double ey, double ez, int x, int y, int z) {
        double dx = ex < x ? x - ex : (ex > x + 1 ? ex - (x + 1) : 0);
        double dy = ey < y ? y - ey : (ey > y + 1 ? ey - (y + 1) : 0);
        double dz = ez < z ? z - ez : (ez > z + 1 ? ez - (z + 1) : 0);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** 客户端放置闸门：眼→格中心 ≤ 手长设置。 */
    public static boolean withinReach(double ex, double ey, double ez, int x, int y, int z, double reach) {
        return reach > 0 && eyeToCenter(ex, ey, ez, x, y, z) <= reach + 1.0E-9;
    }

    /**
     * 1.21.11 服务端对应校验的纯预测：眼→目标 AABB 最近点 &lt; (服务器交互距离 + 1.0)。
     * 仅用于单测/调试诊断，客户端实际闸门仍用更严格的 {@link #withinReach}。
     */
    public static boolean withinServerReach(double ex, double ey, double ez, int x, int y, int z, double interactionRange) {
        double limit = interactionRange + SERVER_BOX_MARGIN;
        return eyeToBox(ex, ey, ez, x, y, z) < limit;
    }

    /** Minecraft 1.21.11 yaw（度）：-180..180，0 朝 +Z。 */
    public static float yaw(double ex, double ey, double ez, double tx, double ty, double tz) {
        double dx = tx - ex;
        double dz = tz - ez;
        return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
    }

    /** Minecraft pitch（度）：向上为负。 */
    public static float pitch(double ex, double ey, double ez, double tx, double ty, double tz) {
        double dx = tx - ex;
        double dy = ty - ey;
        double dz = tz - ez;
        return (float) (-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
    }

    /**
     * 外壳目标格决策。
     *
     * @param alreadyShell   是否已是配置的外壳方块
     * @param replaceable    原版 state.isReplaceable()
     * @param collisionEmpty 目标格碰撞箱为空（空气/水/草等）
     * @param replaceEnabled 「替换实心方块」开关
     */
    public static Action decideShell(boolean alreadyShell, boolean replaceable, boolean collisionEmpty, boolean replaceEnabled) {
        if (alreadyShell) return Action.ALREADY_DONE;
        if (replaceable && collisionEmpty) return Action.PLACE;
        // 有碰撞的实心方块，或不可替换的其他方块：默认不动；打开开关才挖掉替换。
        return replaceEnabled ? Action.MINE_THEN_PLACE : Action.SKIP_SOLID;
    }

    /** 默认只放没有碰撞箱且可替换的格；已被占用的实心格默认跳过。 */
    public static boolean countsAsSkippedSolid(Action action) {
        return action == Action.SKIP_SOLID;
    }

    public static Kind kindForPreview(Target target) {
        return target == null ? Kind.NORMAL : target.kind();
    }
}
