package com.fo.addon.pathing;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;

import java.util.function.Predicate;

public interface IPathManager {
    boolean isPathing();

    void stop();

    void moveTo(BlockPos pos, boolean ignoreY);

    /**
     * 走到目标「附近」就算到（V6.7p20）：GoalNear(pos, range)。
     *
     * <p>为什么拉珍珠端不能用 {@link #moveTo(BlockPos, boolean)} 的 GoalXZ（ignoreY）：
     * 那个目标只认 XZ、完全不管 Y，Baritone 为了到那个 XZ 会一路挖穿挡路的方块
     * （`allowBreak` 默认开），在洞穴系统里就可能挖到基岩层；而且它的「到没到」只看 XZ，
     * 会和我们 3D 的点击判定打架。默认退化为 moveTo(pos, false)。
     */
    default void moveToNear(BlockPos pos, int range) {
        moveTo(pos, false);
    }

    /**
     * 临时开关 Baritone 的「允许挖掘」（V6.7p20）。
     *
     * <p>拉珍珠端只是走过去点个门，不需要破坏任何方块；关掉之后路被挡住会直接
     * 无路可走并超时放弃，而不是把人家基地挖穿。默认空实现（没有 Baritone 时无影响）。
     */
    default void setAllowBreak(boolean allow) {
    }

    /**
     * 精确寻路到目标格内（V4.19）：GoalGetToBlock 只走到目标格相邻格就停（玩家中心
     * 进不了目标格，站盒子旁会留 2-3 格空隙），这里改用 GoalNear(pos, 0.5)——
     * 玩家中心进入目标格 0.5 格内才算到达，真正"一格空间都不留"。
     * 默认退化为 moveTo(pos, false)，由 BaritonePathManager 覆盖为精确目标。
     */
    default void moveToPrecise(BlockPos pos) {
        moveTo(pos, false);
    }

    void mine(Block... blocks);

    /** 让 Baritone 持续走到匹配的物品掉落物旁拾取（FollowProcess.pickup） */
    void pickupItems(Predicate<ItemStack> filter);

    void protectShulkerBoxes(boolean protect);

    /** 挖掘进程是否正在工作（IMineProcess.isActive） */
    boolean isMining();

    /**
     * 应用自动挖矿需要的 Baritone 避让/挖掘设置（V4.30，移植 misaka AutoMining）：
     * 怪物避让（avoidance + 半径/系数 + 刷怪笼半径）+ 方块避让（深暗之域方块 + 刷怪笼）。
     * 实现类反射访问 BaritoneSettings；失败时静默跳过（版本差异不崩）。
     */
    void applyMiningAvoidance(boolean avoidMobs, boolean avoidBlocks);

    /** 恢复调用 applyMiningAvoidance 前备份的 Baritone 设置 */
    void resetMiningAvoidance();

    /**
     * 设置 Baritone 自动换工具（autoTool）。V4.31 方案 B：自动挖矿开启时设为 false，
     * 让 Baritone 只用当前手持工具挖掘，由 FO 自己锁定时运镐（防止 Baritone 扫热键栏
     * 选中精准采集镐挖钻石 → 掉原矿）。7.4p1 起自动挖矿改用 {@link #setAssumeExternalAutoTool(boolean)}，
     * 不再调用本方法。
     */
    void setAutoTool(boolean enabled);

    /**
     * 设置 Baritone 的「假设外部自动工具」。7.4p1 起自动挖矿开启时写 true：
     * Baritone 不自己换工具，实际换工具交给彗星 AutoTool。不备份、关闭模块不恢复。
     */
    void setAssumeExternalAutoTool(boolean enabled);

    /**
     * 设置 Baritone mineScanDroppedItems：地上的掉落物也当挖掘目标，供存盒后回头捡钻石。
     * 7.4p1 起自动挖矿开启时无条件写 true；不备份、关闭模块不恢复。
     */
    void setMineScanDroppedItems(boolean enabled);

    /**
     * 设置 Baritone mine 挖掘 Y 范围（V4.60）：minYLevelWhileMining / maxYLevelWhileMining。
     * 残骸模式限制 8~22（残骸生成区间）；不限制时 minY=6（防挖穿基岩）、maxY=256。
     * 恢复随 resetMiningAvoidance 一起处理。
     */
    void setMiningYRange(int minY, int maxY);

    /**
     * 7.5 下界岩采集：临时关闭 Baritone 的自动搭桥/放置，避免为了够到下界岩铺黑石或搭平台。
     * 默认空实现；Baritone 实现会备份并在 {@link #setAllowPlace(boolean)} 传 true 时恢复。
     */
    default void setAllowPlace(boolean allow) {
    }

    /**
     * 7.5 下界岩采集：临时设置 Baritone 禁挖方块名单（残骸、基岩、潜影盒、末影箱等），
     * 防止寻路时把保护区或存储容器挖掉。默认空实现。
     */
    default void setProtectedBlocks(java.util.List<Block> blocks) {
    }

    /** 恢复 {@link #setProtectedBlocks(java.util.List)} 之前的禁挖名单。默认空实现。 */
    default void restoreProtectedBlocks() {
    }

    /**
     * 7.5 下界岩采集：临时备份并设置 mineScanDroppedItems，关闭模块时恢复。
     * 自动挖矿的旧实现是不备份、不恢复；本模块独立，避免污染其他模块。
     */
    default void restoreMineScanDroppedItems() {
    }

    /**
     * 7.5 下界岩采集：普通模式写入 Baritone 的液体避让三件套：
     * strictLiquidCheck=true、blocksToAvoid 追加岩浆、avoidance=true。
     * 传 false 时恢复原值。默认空实现。
     */
    default void setLavaAvoidance(boolean enabled) {
    }

    /**
     * 7.5p8：普通模式/修镐时禁止 Baritone 挖脚底正下方方块。
     *
     * <p>Baritone 的 allowDownward 默认 true，含义就是“允许挖脚正下方”；只靠 Y 下限
     * 挡不住 Y=6 的站立地面。开启时备份并写 false，关闭时恢复原值。默认空实现。
     */
    default void setFootProtection(boolean protect) {
    }
}