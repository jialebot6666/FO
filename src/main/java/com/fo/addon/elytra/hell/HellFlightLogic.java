package com.fo.addon.elytra.hell;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class HellFlightLogic {
    public static final int DEFAULT_FIREWORK_STACKS = 27;
    public static final int DEFAULT_XP_STACKS = 2;
    public static final int DEFAULT_FOOD_STACKS = 1;
    public static final int DEFAULT_TOTEMS = 2;
    public static final int BACKPACK_SLOTS = 27;
    public static final int ELYTRA_COUNT = 3;
    public static final int SPARE_ELYTRA_COUNT = 2;
    public static final int DEFAULT_ELYTRA_THRESHOLD = 20;
    public static final int MIN_ELYTRA_THRESHOLD = 2;
    public static final int MAX_ELYTRA_THRESHOLD = 100;
    public static final int ELYTRA_REPAIRED_DAMAGE = 2;
    public static final int REPAIR_MAX_THROWS = 256;
    public static final int SUPPLY_SLOT = 8;
    /** 末影箱在 1.21.11 客户端是通用 9×3 容器界面（27 格箱子 + 36 格玩家背包，共 63 槽），不是 6 行大箱。 */
    public static final int ENDER_CHEST_ROWS = 3;
    public static final int PLAYER_INVENTORY_SLOT_COUNT = 36;
    public static final Food DEFAULT_FOOD = Food.GOLDEN_APPLE;
    public static final int LAND_FIREWORKS = 192;
    public static final int LAND_XP = 32;
    public static final int LAND_FOOD = 16;
    public static final double ARRIVAL_DISTANCE = 3801.0;
    public static final double DEFAULT_FIREWORK_SPEED = 1.5;

    private HellFlightLogic() {
    }

    public enum Food {
        GOLDEN_CARROT("minecraft:golden_carrot", "金胡萝卜"),
        GOLDEN_APPLE("minecraft:golden_apple", "金苹果"),
        ENCHANTED_GOLDEN_APPLE("minecraft:enchanted_golden_apple", "附魔金苹果"),
        COOKED_BEEF("minecraft:cooked_beef", "牛排"),
        COOKED_PORKCHOP("minecraft:cooked_porkchop", "熟猪排"),
        COOKED_CHICKEN("minecraft:cooked_chicken", "熟鸡肉");

        private final String itemId;
        private final String label;

        Food(String itemId, String label) {
            this.itemId = itemId;
            this.label = label;
        }

        public String itemId() {
            return itemId;
        }

        public String label() {
            return label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public record Vec(double x, double y, double z) {
    }

    public record Needs(int fireworks, int xp, int food, int totems) {
        public boolean any() {
            return fireworks > 0 || xp > 0 || food > 0 || totems > 0;
        }
    }

    public record BoxCounts(int fireworks, int xp, int food, int totems) {
    }

    public enum TransferEndpoint {
        SOURCE,
        DESTINATION
    }

    public record TransferClick(TransferEndpoint endpoint, int button) {
    }

    public static Needs needs(
        int fireworks,
        int xp,
        int food,
        int totems,
        int fireworkStacks,
        int xpStacks,
        int foodStacks,
        int totemTarget
    ) {
        return new Needs(
            Math.max(0, fireworkStacks * 64 - fireworks),
            Math.max(0, xpStacks * 64 - xp),
            Math.max(0, foodStacks * 64 - food),
            Math.max(0, totemTarget - totems)
        );
    }

    /** 配置的目标烟花组数受背包格数限制：27 格背包扣掉 2 把备用鞘翅，最多按 25 组烟花计算。 */
    public static int effectiveFireworkStacks(int configuredStacks, int spareElytras) {
        int maxStacks = Math.max(0, BACKPACK_SLOTS - Math.max(0, spareElytras));
        return Math.max(0, Math.min(configuredStacks, maxStacks));
    }

    /** 当前鞘翅剩余耐久低于阈值，且备用鞘翅更高时切换；空中有更高耐久鞘翅就不会落地。 */
    public static boolean shouldRotateElytra(int currentRemaining, int spareRemaining, int threshold) {
        return currentRemaining < threshold && spareRemaining > currentRemaining;
    }

    /** 单把鞘翅剩余耐久是否已低于阈值。 */
    public static boolean elytraNeedsRepair(int damage, int maxDamage, int threshold) {
        if (maxDamage <= 0 || damage < 0 || damage >= maxDamage) return false;
        return maxDamage - damage < threshold;
    }

    /** 只有全部鞘翅剩余耐久都低于阈值时，才触发落地整套三把修复。 */
    public static boolean allElytrasNeedRepair(int[] remaining, int threshold) {
        if (remaining == null || remaining.length == 0) return false;
        for (int value : remaining) {
            if (value >= threshold) return false;
        }
        return true;
    }

    public static boolean elytraRepairDone(int damage) {
        return damage <= ELYTRA_REPAIRED_DAMAGE;
    }

    /** 扣除已有半组同物品能补的容量后，还需要多少个空背包格才能装下缺口。 */
    public static int additionalSlotsNeeded(int need, int existingCapacity, int maxStack) {
        if (need <= 0) return 0;
        int remaining = Math.max(0, need - Math.max(0, existingCapacity));
        if (remaining <= 0) return 0;
        int perSlot = Math.max(1, maxStack);
        return (remaining + perSlot - 1) / perSlot;
    }

    /**
     * 精确拆分转移：只从源格拿 need 个到目标格，不超目标库存。
     * 左键 button=0，右键 button=1；右键用于逐個拆分，整组转移只走左键，避免 1 tick 一格拆太慢。
     */
    public static List<TransferClick> planExactTransfer(int sourceCount, int need, int destinationCount, int maxStack) {
        List<TransferClick> clicks = new ArrayList<>();
        if (sourceCount <= 0 || need <= 0 || maxStack <= 0 || destinationCount < 0 || destinationCount >= maxStack) {
            return clicks;
        }
        int capacity = maxStack - destinationCount;
        int move = Math.min(sourceCount, Math.min(need, capacity));
        if (move <= 0) return clicks;
        if (destinationCount > 0) {
            clicks.add(new TransferClick(TransferEndpoint.SOURCE, 0));
            if (sourceCount <= move) {
                clicks.add(new TransferClick(TransferEndpoint.DESTINATION, 0));
            } else if (move == capacity) {
                clicks.add(new TransferClick(TransferEndpoint.DESTINATION, 0));
                clicks.add(new TransferClick(TransferEndpoint.SOURCE, 0));
            } else {
                for (int i = 0; i < move; i++) {
                    clicks.add(new TransferClick(TransferEndpoint.DESTINATION, 1));
                }
                clicks.add(new TransferClick(TransferEndpoint.SOURCE, 0));
            }
            return clicks;
        }
        if (move == sourceCount) {
            clicks.add(new TransferClick(TransferEndpoint.SOURCE, 0));
            clicks.add(new TransferClick(TransferEndpoint.DESTINATION, 0));
            return clicks;
        }
        int leave = sourceCount - move;
        if (move <= leave) {
            clicks.add(new TransferClick(TransferEndpoint.SOURCE, 0));
            for (int i = 0; i < move; i++) {
                clicks.add(new TransferClick(TransferEndpoint.DESTINATION, 1));
            }
            clicks.add(new TransferClick(TransferEndpoint.SOURCE, 0));
        } else {
            clicks.add(new TransferClick(TransferEndpoint.SOURCE, 0));
            clicks.add(new TransferClick(TransferEndpoint.DESTINATION, 0));
            clicks.add(new TransferClick(TransferEndpoint.DESTINATION, 0));
            for (int i = 0; i < leave; i++) {
                clicks.add(new TransferClick(TransferEndpoint.SOURCE, 1));
            }
            clicks.add(new TransferClick(TransferEndpoint.DESTINATION, 0));
        }
        return clicks;
    }

    public static boolean shouldLandForSupply(int fireworks, int xp, int food, int totems, boolean elytraNearlyBroken) {
        return fireworks < LAND_FIREWORKS || xp < LAND_XP || food < LAND_FOOD || totems < 1 || elytraNearlyBroken;
    }

    public static boolean arrived(double distanceToTarget) {
        return distanceToTarget < ARRIVAL_DISTANCE;
    }

    public static boolean lowHealthExit(double health, int totems) {
        return health < 3.5 && totems <= 1;
    }

    public static boolean shouldUseFirework(
        double speedSquared,
        double threshold,
        boolean boosted,
        boolean cooldownReady,
        boolean descendingNearTarget,
        boolean farFromTarget
    ) {
        if (!cooldownReady || boosted) return false;
        double thresholdSquared = threshold * threshold;
        return descendingNearTarget && farFromTarget && speedSquared < thresholdSquared;
    }

    /** 通用容器界面形态：必须是目标行数，总槽数 = 容器格数 + 玩家背包 36 格。 */
    public static boolean isContainerScreen(boolean genericHandler, int rows, int totalSlots, int expectedRows) {
        return genericHandler && expectedRows > 0 && rows == expectedRows
            && totalSlots == expectedRows * 9 + PLAYER_INVENTORY_SLOT_COUNT;
    }

    /** 末影箱固定 9×3 通用容器（63 槽）；旧版误判成 6 行导致界面打开后永远判定失败。 */
    public static boolean isEnderChestScreen(boolean genericHandler, int rows, int totalSlots) {
        return isContainerScreen(genericHandler, rows, totalSlots, ENDER_CHEST_ROWS);
    }

    public static int hotbarScreenSlot(int containerRows, int hotbarIndex) {
        return containerRows * 9 + 27 + hotbarIndex;
    }

    public static int inventoryScreenSlot(int containerRows, int inventoryIndex) {
        if (inventoryIndex >= 0 && inventoryIndex < 9) return hotbarScreenSlot(containerRows, inventoryIndex);
        return containerRows * 9 + inventoryIndex - 9;
    }

    public static List<Integer> chooseSupplyBoxes(Needs need, List<BoxCounts> candidates) {
        List<Integer> selected = new ArrayList<>();
        int remainingFireworks = need.fireworks();
        int remainingXp = need.xp();
        int remainingFood = need.food();
        int remainingTotems = need.totems();
        while (remainingFireworks > 0 || remainingXp > 0 || remainingFood > 0 || remainingTotems > 0) {
            int bestIndex = -1;
            int bestScore = 0;
            for (int index = 0; index < candidates.size(); index++) {
                if (selected.contains(index) || candidates.get(index) == null) continue;
                BoxCounts counts = candidates.get(index);
                int score = Math.min(counts.fireworks(), remainingFireworks)
                    + Math.min(counts.xp(), remainingXp)
                    + Math.min(counts.food(), remainingFood)
                    + Math.min(counts.totems(), remainingTotems);
                if (score > bestScore) {
                    bestScore = score;
                    bestIndex = index;
                }
            }
            if (bestIndex < 0) break;
            selected.add(bestIndex);
            BoxCounts counts = candidates.get(bestIndex);
            remainingFireworks = Math.max(0, remainingFireworks - counts.fireworks());
            remainingXp = Math.max(0, remainingXp - counts.xp());
            remainingFood = Math.max(0, remainingFood - counts.food());
            remainingTotems = Math.max(0, remainingTotems - counts.totems());
        }
        return selected;
    }

    public static float yawTo(Vec from, Vec to) {
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    public static float pitchTo(Vec from, Vec to) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        return (float) -Math.toDegrees(Math.atan2(dy, horizontal));
    }

    public static boolean landingColumnSafe(
        boolean groundSolid,
        boolean groundNotLava,
        boolean fifteenAir,
        boolean nineByNineAir,
        boolean noHostileMob,
        boolean notBlacklisted
    ) {
        return groundSolid && groundNotLava && fifteenAir && nineByNineAir && noHostileMob && notBlacklisted;
    }

    public static String formatDistance(double distance) {
        if (distance >= 1000) return String.format(Locale.CHINA, "%.1f 千格", distance / 1000.0);
        return String.format(Locale.CHINA, "%.0f 格", distance);
    }

    public static String formatDuration(int ticks) {
        int seconds = Math.max(0, ticks) / 20;
        if (seconds >= 3600) return String.format(Locale.CHINA, "%d 小时 %d 分", seconds / 3600, seconds % 3600 / 60);
        if (seconds >= 60) return String.format(Locale.CHINA, "%d 分 %d 秒", seconds / 60, seconds % 60);
        return seconds + " 秒";
    }
}
