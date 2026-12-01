package com.fo.addon.ancient.core;

/**
 * 出井后要不要落地补给（纯逻辑，可单测）。
 *
 * <p>鞘翅同构版附魔金采集的核心判断：一整程飞完，回到空中先问一句
 * 「现在需要落地吗」——要存盒、要补货、要修装备，任意一条成立就落地，
 * 三条都不成立就直接飞下一个箱子，全程不主动落地。
 */
public final class ResupplyGateLogic {

    private ResupplyGateLogic() {
    }

    /**
     * 落地需求。
     *
     * @param pack   需要存盒
     * @param supply 需要补物资（烟花/瓶子/图腾/食物任意一项不够）
     * @param repair 需要修鞘翅或镐子
     */
    public record Need(boolean pack, boolean supply, boolean repair) {
        /** 任意一条成立就得落地。 */
        public boolean shouldLand() {
            return pack || supply || repair;
        }

        /** 落地后先跑存盒/补给会话。 */
        public boolean needsStorage() {
            return pack || supply;
        }
    }

    /**
     * 算这一程落地要干什么。
     *
     * @param totemSupplyUnavailable 本轮已经试过补图腾但补不到，不再因为图腾落地
     */
    public static Need decide(boolean autoPack, int apples, int packThreshold,
                              boolean autoBottles, int bottles, int minBottles,
                              int fireworks, int minFireworks,
                              int totems, int minTotems, boolean totemSupplyUnavailable,
                              boolean hasEnoughFood,
                              boolean needRepair) {
        boolean pack = autoPack && PackGateLogic.shouldPack(apples, packThreshold);
        boolean supply = (autoBottles && bottles < minBottles)
            || fireworks < minFireworks
            || (totems < minTotems && !totemSupplyUnavailable)
            || !hasEnoughFood;
        return new Need(pack, supply, needRepair);
    }
}
