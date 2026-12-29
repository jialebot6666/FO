package com.fo.addon.pathing;

import com.fo.addon.vault.CorridorGeometry;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.function.Predicate;

public interface IPathManager {
    /** 当前有没有可用的寻路后端（没有 Baritone 时为 false）。 */
    default boolean isAvailable() {
        return true;
    }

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

    /** 临时开关 Baritone 的「允许放置」。默认空实现。 */
    default void setAllowPlace(boolean allow) {
    }

    /** 设置 Baritone 可用来垫脚的方块列表。默认空实现。 */
    default void setThrowawayItems(List<Item> items) {
    }

    /**
     * 进入「去起点/去当前面」模式：允许挖、允许放、允许水里放，垫脚方块保留默认并加海晶灯，
     * 同时把 vault 加进不许挖名单。退出时必须调用 {@link #endTunnelTravel()} 恢复原设置。
     */
    default void beginTunnelTravel() {
    }

    /** 退出「去起点/去当前面」模式，恢复进入前的 Baritone 设置。 */
    default void endTunnelTravel() {
    }

    /**
     * 图内走位模式：只沿已经挖通的通道走，关掉挖掘和放置。
     *
     * <p>面与面之间、回走到分支点用。默认空实现（没有寻路后端时由调用方暂停）。
     */
    default void beginWalkOnly() {
    }

    /** 退出图内走位模式，恢复 allowBreak / allowPlace。 */
    default void endWalkOnly() {
    }

    /** 临时把 vault 加进/移出 Baritone 的不许挖名单。默认空实现。 */
    default void setTunnelSafety(boolean protect) {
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

    /** 一面施工的结果：区分「真没做成」和「这面本来就通了」，后者不能退回自写挖掘器。 */
    enum BuildOutcome {
        /** 已交给男中音开工。 */
        STARTED,
        /** 过滤后没有需要改动的格（整面都是空气），这一面直接算完成。 */
        NOTHING_TO_DO,
        /** 后端不支持或启动失败。 */
        FAILED
    }

    /**
     * 用男中音的 BuilderProcess 施工一面：3×2 通道挖空、脚下和脚底后方铺地板。
     */
    default BuildOutcome buildFace(CorridorGeometry.Face face, String floorBlockId) {
        return BuildOutcome.FAILED;
    }

    /**
     * 清理宝库周围 26 邻格里能挖的方块（蜡烛、花盆、灯笼、铜格栅等）。
     * 宝库本体、容器、刷怪笼、基岩、屏障、以及走廊自己铺的地板（floorBlockId）仍然不挖。
     * 返回 true 表示已提交施工。
     */
    default boolean buildCleanupAround(int vaultX, int vaultY, int vaultZ, String floorBlockId) {
        return false;
    }

    /** 男中音施工进程是否还在工作。 */
    default boolean isBuilding() {
        return false;
    }

    /** 男中音施工进程是否自己暂停了（通常是材料不够或无法放置）。 */
    default boolean isBuildPaused() {
        return false;
    }

    /** 停掉男中音施工进程（暂停，不丢当前 schematic）。 */
    default void stopBuilding() {
    }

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
     * Baritone 不自己换工具，实际换工具交给彗星 AutoTool。
     * 不备份、关闭模块不恢复（用户要求保持 true）。
     */
    void setAssumeExternalAutoTool(boolean enabled);

    /**
     * 设置 Baritone mineScanDroppedItems：地上的掉落物也当挖掘目标，供存盒后回头捡钻石。
     * 7.4p1 起自动挖矿开启时无条件写 true；不备份、关闭模块不恢复（用户要求保持 true）。
     */
    void setMineScanDroppedItems(boolean enabled);

    /**
     * 设置 Baritone mine 挖掘 Y 范围（V4.60）：minYLevelWhileMining / maxYLevelWhileMining。
     * 残骸模式限制 8~22（残骸生成区间）；不限制时 minY=6（防挖穿基岩）、maxY=256。
     * 恢复随 resetMiningAvoidance 一起处理。
     */
    void setMiningYRange(int minY, int maxY);

    /**
     * 7.5 下界岩采集：临时备份并设置 mineScanDroppedItems，关闭模块时恢复。
     */
    default void restoreMineScanDroppedItems() {
    }

    /**
     * 7.5 下界岩采集：普通模式写入 Baritone 的液体避让三件套：
     * strictLiquidCheck=true、blocksToAvoid 追加岩浆、avoidance=true；传 false 时恢复原值。
     */
    default void setLavaAvoidance(boolean enabled) {
    }

    /**
     * 7.5p8：普通模式/修镐时禁止 Baritone 挖脚底正下方方块，关闭时恢复原值。
     */
    default void setFootProtection(boolean protect) {
    }
}
