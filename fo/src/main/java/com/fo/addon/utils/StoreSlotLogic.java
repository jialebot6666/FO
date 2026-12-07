package com.fo.addon.utils;

/**
 * 容器槽位同步判满（纯逻辑，可单测）。V4.14 新增。
 *
 * <p>借鉴 miku AutoMiner.findShulkerSlotForItem 的同步判满：搬东西前先读盒槽快照，
 * 当场判定“还能不能装下一整组”，满了立即换盒，不再依赖“点击后等 20 tick 卡住检测”的慢机制。
 *
 * <p>只往同类物品槽上堆叠，且必须装得下整组；非同类槽位一律视为占用。
 */
public final class StoreSlotLogic {

    private StoreSlotLogic() {
    }

    /**
     * 在盒槽快照中为“incoming 个同类物品”找目标槽。
     *
     * @param counts    每个盒槽当前数量（0 = 空槽）
     * @param isTarget  每个盒槽当前是否是同类物品（空槽填 false）
     * @param maxStack  该物品的最大堆叠数（下界岩/沙都是 64）
     * @param incoming  本次要存入的数量
     * @return 目标槽下标；-1 = 盒子对该物品已满（模块据此立即换盒）
     */
    public static int findTargetSlot(int[] counts, boolean[] isTarget, int maxStack, int incoming) {
        int firstEmpty = -1;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] == 0) {
                if (firstEmpty == -1) firstEmpty = i;
                continue;
            }
            // 只往同类物品槽上堆叠，且必须装得下整组（避免 QUICK_MOVE 部分移动造成误判）
            if (isTarget[i] && counts[i] + incoming <= maxStack) {
                return i;
            }
        }
        return firstEmpty;
    }

    /** 存沙兼容入口：语义同 {@link #findTargetSlot}。 */
    public static int findSandTargetSlot(int[] counts, boolean[] isSand, int maxStack, int incoming) {
        return findTargetSlot(counts, isSand, maxStack, incoming);
    }
}
