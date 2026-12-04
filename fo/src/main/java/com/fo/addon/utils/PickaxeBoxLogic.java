package com.fo.addon.utils;

import java.util.List;

/**
 * FO 下界岩采集的镐盒选择、镐选择与 4% 判定（纯逻辑，可单测）。
 *
 * <p>镐盒 = 背包里内含时运镐的潜影盒。模块负责读 CONTAINER 组件，
 * 这里只按「数量最多 → 总剩余耐久最高 → 槽位靠前」选盒，按「剩余耐久最高」选镐。
 */
public final class PickaxeBoxLogic {

    /** 背包 36 格里的一个镐盒候选 */
    public record BoxCandidate(int inventorySlot, int fortunePickCount, int totalRemainingDurability) {
    }

    /** 盒内一个时运镐候选；boxSlot 是潜影盒界面 0~26 的槽位 */
    public record PickCandidate(int boxSlot, int maxDurability, int damage) {
        public int remainingDurability() {
            return NetherrackTargetLogic.remainingDurability(maxDurability, damage);
        }
    }

    private PickaxeBoxLogic() {
    }

    /** 选镐盒：时运镐数量最多；同数量比总剩余耐久；再同取槽位靠前。没有返回 -1。 */
    public static int selectBestBox(List<BoxCandidate> boxes) {
        if (boxes == null || boxes.isEmpty()) return -1;
        BoxCandidate best = null;
        for (BoxCandidate c : boxes) {
            if (c == null || c.fortunePickCount() <= 0) continue;
            if (best == null
                || c.fortunePickCount() > best.fortunePickCount()
                || (c.fortunePickCount() == best.fortunePickCount()
                    && c.totalRemainingDurability() > best.totalRemainingDurability())
                || (c.fortunePickCount() == best.fortunePickCount()
                    && c.totalRemainingDurability() == best.totalRemainingDurability()
                    && c.inventorySlot() < best.inventorySlot())) {
                best = c;
            }
        }
        return best == null ? -1 : best.inventorySlot();
    }

    /** 盒内选剩余耐久最高的时运镐；同耐久取槽位靠前。没有返回 -1。 */
    public static int selectBestPickSlot(List<PickCandidate> picks) {
        if (picks == null || picks.isEmpty()) return -1;
        PickCandidate best = null;
        for (PickCandidate p : picks) {
            if (p == null) continue;
            if (best == null
                || p.remainingDurability() > best.remainingDurability()
                || (p.remainingDurability() == best.remainingDurability()
                    && p.boxSlot() < best.boxSlot())) {
                best = p;
            }
        }
        return best == null ? -1 : best.boxSlot();
    }

    /** 盒内每一把时运镐都低于 4% 才进修复；空盒不算。 */
    public static boolean shouldRepair(List<PickCandidate> picks) {
        if (picks == null || picks.isEmpty()) return false;
        for (PickCandidate p : picks) {
            if (!NetherrackTargetLogic.isLowDurability(p.maxDurability(), p.damage())) {
                return false;
            }
        }
        return true;
    }

    /** 盒内选一把待修时运镐：优先剩余耐久最低；已满耐久的跳过。 */
    public static int selectRepairSlot(List<PickCandidate> picks) {
        if (picks == null || picks.isEmpty()) return -1;
        int best = -1;
        int lowestRemaining = Integer.MAX_VALUE;
        for (PickCandidate p : picks) {
            if (p == null || p.damage() <= 0) continue;
            if (p.remainingDurability() < lowestRemaining) {
                lowestRemaining = p.remainingDurability();
                best = p.boxSlot();
            }
        }
        return best;
    }

    /** 盒内是否还有未修满的时运镐 */
    public static boolean hasDamagedPick(List<PickCandidate> picks) {
        if (picks == null) return false;
        for (PickCandidate p : picks) {
            if (p.damage() > 0) return true;
        }
        return false;
    }
}
