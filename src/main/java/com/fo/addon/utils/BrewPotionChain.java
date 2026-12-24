package com.fo.addon.utils;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.potion.Potion;
import net.minecraft.potion.Potions;
import net.minecraft.registry.entry.RegistryEntry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 自动炼药的「纯数据」层：支持 <b>神龟（Turtle Master）</b>、<b>力量（Strength）</b> 与
 * <b>抗火（Fire Resistance）</b> 三个家族。
 *
 * <p>变体：普通（I）、强化（II，萤石粉）、延长（红石）；可选再酿成<b>喷溅型</b>（多一道火药）。
 * 抗火没有强化档（原版无抗火 II），只有普通 / 延长。
 * 配方（原版）：
 * <ul>
 *   <li>水瓶 →（地狱疣）→ 粗制药水；</li>
 *   <li>粗制 →（烈焰粉）→ 力量；粗制 →（海龟壳）→ 神龟；粗制 →（岩浆膏）→ 抗火；</li>
 *   <li>力量/神龟 →（萤石粉）→ 强化版；→（红石）→ 延长版（抗火只有红石延长档）；</li>
 *   <li>任意药水 →（火药）→ 喷溅版。</li>
 * </ul>
 *
 * <p>本类只做「家族/变体/步骤/材料/药水判定」，不碰任何界面与网络；方便单独核对逻辑。
 */
public final class BrewPotionChain {
    private BrewPotionChain() {
    }

    /** 每批固定酿 3 瓶（酿造台的药水槽是 3 个）。 */
    public static final int BOTTLES_PER_BATCH = 3;

    /** 支持的药水家族。 */
    public enum Family {
        TURTLE_MASTER("神龟"),
        STRENGTH("力量"),
        FIRE_RESISTANCE("抗火");

        private final String cn;

        Family(String cn) {
            this.cn = cn;
        }

        public String cn() {
            return cn;
        }

        @Override
        public String toString() {
            return cn;
        }
    }

    /** 药水变体。 */
    public enum Variant {
        BASE("普通"),
        STRONG("强化"),
        LONG("延长");

        private final String cn;

        Variant(String cn) {
            this.cn = cn;
        }

        public String cn() {
            return cn;
        }

        @Override
        public String toString() {
            return cn;
        }
    }

    /** 一批 = 「某个家族的某个变体」；splash = 是否再酿成喷溅型。产出 3 瓶。 */
    public record Batch(Family family, Variant variant) {
        public String cn() {
            return family.cn() + "·" + variant.cn();
        }

        @Override
        public String toString() {
            return cn();
        }
    }

    /** 按「家族顺序 × 变体顺序」展开批次。 */
    public static List<Batch> buildBatches(List<Family> families, List<Variant> variants) {
        List<Batch> batches = new ArrayList<>();
        for (Family family : families) {
            for (Variant variant : variants) {
                batches.add(new Batch(family, variant));
            }
        }
        return batches;
    }

    /** 粗制 → 家族主材料。 */
    public static Item baseIngredient(Family family) {
        return switch (family) {
            case TURTLE_MASTER -> Items.TURTLE_HELMET;
            case STRENGTH -> Items.BLAZE_POWDER;
            case FIRE_RESISTANCE -> Items.MAGMA_CREAM;
        };
    }

    /** 变体材料：普通没有，强化=萤石粉，延长=红石。 */
    public static Item variantIngredient(Variant variant) {
        return switch (variant) {
            case BASE -> null;
            case STRONG -> Items.GLOWSTONE_DUST;
            case LONG -> Items.REDSTONE;
        };
    }

    /**
     * 变体材料（按家族区分）：抗火没有强化档，只有延长（红石）。
     * 防御口径与 {@link #potion(Family, Variant)} 一致：万一收到强化档也归并成延长档。
     */
    public static Item variantIngredient(Family family, Variant variant) {
        if (family == Family.FIRE_RESISTANCE) {
            return variant == Variant.BASE ? null : Items.REDSTONE;
        }
        return variantIngredient(variant);
    }

    /** 变体材料（按批次家族区分）。 */
    public static Item variantIngredient(Batch batch) {
        return variantIngredient(batch.family(), batch.variant());
    }

    /**
     * 酿一批需要的全部步骤材料（按顺序）：
     * 地狱疣 → 主材料 →（变体材料，普通没有）→（火药，喷溅款才有）。
     */
    public static List<Item> steps(Batch batch, boolean splash) {
        List<Item> list = new ArrayList<>(4);
        list.add(Items.NETHER_WART);
        list.add(baseIngredient(batch.family()));
        Item variant = variantIngredient(batch);
        if (variant != null) list.add(variant);
        if (splash) list.add(Items.GUNPOWDER);
        return list;
    }

    /** 最后一步的索引（= steps.size() - 1）。 */
    public static int lastStep(Batch batch, boolean splash) {
        return steps(batch, splash).size() - 1;
    }

    /** 家族+变体对应的药水（注册表项）。 */
    public static RegistryEntry<Potion> potion(Family family, Variant variant) {
        return switch (family) {
            case TURTLE_MASTER -> switch (variant) {
                case BASE -> Potions.TURTLE_MASTER;
                case STRONG -> Potions.STRONG_TURTLE_MASTER;
                case LONG -> Potions.LONG_TURTLE_MASTER;
            };
            case STRENGTH -> switch (variant) {
                case BASE -> Potions.STRENGTH;
                case STRONG -> Potions.STRONG_STRENGTH;
                case LONG -> Potions.LONG_STRENGTH;
            };
            case FIRE_RESISTANCE -> switch (variant) {
                case BASE -> Potions.FIRE_RESISTANCE;
                // 抗火没有强化档；STRONG 归并成延长档（与 variantIngredient 防御口径一致）
                case STRONG, LONG -> Potions.LONG_FIRE_RESISTANCE;
            };
        };
    }

    /** 普通药水物品（水瓶/粗制/未喷溅的药水）。 */
    public static boolean isPotion(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.isOf(Items.POTION);
    }

    private static PotionContentsComponent contents(ItemStack stack) {
        return stack.get(DataComponentTypes.POTION_CONTENTS);
    }

    /** 是否水瓶（普通水瓶，不含喷溅/滞留）。 */
    public static boolean isWaterBottle(ItemStack stack) {
        if (!isPotion(stack)) return false;
        PotionContentsComponent c = contents(stack);
        return c != null && c.matches(Potions.WATER);
    }

    /** 是否粗制药水（地狱疣酿完的中间产物）。 */
    public static boolean isAwkward(ItemStack stack) {
        if (!isPotion(stack)) return false;
        PotionContentsComponent c = contents(stack);
        return c != null && c.matches(Potions.AWKWARD);
    }

    /** 是否「普通瓶装」的某一批目标药水（还没变成喷溅）。 */
    public static boolean isNormalPotionOf(ItemStack stack, Family family, Variant variant) {
        if (!isPotion(stack)) return false;
        PotionContentsComponent c = contents(stack);
        return c != null && c.matches(potion(family, variant));
    }

    /** 是否「喷溅瓶装」的某一批目标药水。 */
    public static boolean isSplashPotionOf(ItemStack stack, Family family, Variant variant) {
        if (stack == null || stack.isEmpty() || !stack.isOf(Items.SPLASH_POTION)) return false;
        PotionContentsComponent c = contents(stack);
        return c != null && c.matches(potion(family, variant));
    }

    /** 是否某一批的最终目标药水（按喷溅/普通区分）。 */
    public static boolean isTargetPotion(ItemStack stack, Family family, Variant variant, boolean splash) {
        return splash
            ? isSplashPotionOf(stack, family, variant)
            : isNormalPotionOf(stack, family, variant);
    }

    /** 兼容旧签名（= 普通款）。 */
    public static boolean isTargetPotion(ItemStack stack, Family family, Variant variant) {
        return isTargetPotion(stack, family, variant, false);
    }

    /** 是否该家族的任意变体、且物品类型与当前款一致（成品判定/存箱用）。 */
    public static boolean isFamilyPotion(ItemStack stack, Family family, boolean splash) {
        if (stack == null || stack.isEmpty()) return false;
        if (splash ? !stack.isOf(Items.SPLASH_POTION) : !stack.isOf(Items.POTION)) return false;
        PotionContentsComponent c = contents(stack);
        if (c == null) return false;
        for (Variant v : Variant.values()) {
            if (c.matches(potion(family, v))) return true;
        }
        return false;
    }

    /** 兼容旧签名（= 普通款）。 */
    public static boolean isFamilyPotion(ItemStack stack, Family family) {
        return isFamilyPotion(stack, family, false);
    }

    /** 是否该家族的普通版（粗制 + 主材料的产物；强化/延长还要再加变体材料）。 */
    public static boolean isBasePotion(ItemStack stack, Family family) {
        return isNormalPotionOf(stack, family, Variant.BASE);
    }

    /** 兼容旧签名（= 普通款）。 */
    public static int lastPhase(Batch batch) {
        return lastStep(batch, false);
    }

    /**
     * 一批需要的材料（不含水瓶，水瓶单独按 {@link #BOTTLES_PER_BATCH} 算）。
     *
     * <p>⚠️ 燃料（烈焰粉）由漏斗自动送进酿造台，<b>不由本模块管理</b>；
     * 所以烈焰粉在这里只作为「力量」的主材料各需要 1 个，神龟批不需要烈焰粉；
     * 抗火的主材料是岩浆膏。
     */
    public static Map<Item, Integer> requirements(Batch batch, boolean splash) {
        Map<Item, Integer> map = new LinkedHashMap<>();
        map.put(Items.NETHER_WART, 1);

        if (batch.family() == Family.STRENGTH) {
            map.put(Items.BLAZE_POWDER, 1);
        }
        if (batch.family() == Family.TURTLE_MASTER) {
            map.put(Items.TURTLE_HELMET, 1);
        }
        if (batch.family() == Family.FIRE_RESISTANCE) {
            map.put(Items.MAGMA_CREAM, 1);
        }

        Item variantItem = variantIngredient(batch);
        if (variantItem != null) map.put(variantItem, 1);
        if (splash) map.put(Items.GUNPOWDER, 1);

        return map;
    }

    /** 兼容旧签名（= 普通款）。 */
    public static Map<Item, Integer> requirements(Batch batch) {
        return requirements(batch, false);
    }

    /** 展示框里可能出现的「材料标记」。 */
    public static final List<Item> MATERIAL_MARKERS = List.of(
        Items.NETHER_WART,
        Items.BLAZE_POWDER,
        Items.GLOWSTONE_DUST,
        Items.REDSTONE,
        Items.TURTLE_HELMET,
        Items.GUNPOWDER,
        Items.MAGMA_CREAM
    );

    /** 物品中文名（提示语用）。 */
    public static String name(Item item) {
        if (item == Items.NETHER_WART) return "地狱疣";
        if (item == Items.BLAZE_POWDER) return "烈焰粉";
        if (item == Items.GLOWSTONE_DUST) return "萤石粉";
        if (item == Items.REDSTONE) return "红石";
        if (item == Items.TURTLE_HELMET) return "海龟壳";
        if (item == Items.TURTLE_SCUTE) return "海龟鳞甲";
        if (item == Items.GUNPOWDER) return "火药";
        if (item == Items.MAGMA_CREAM) return "岩浆膏";
        if (item == Items.POTION) return "药水";
        if (item == Items.SPLASH_POTION) return "喷溅药水";
        if (item == Items.GLASS_BOTTLE) return "玻璃瓶";
        return item.toString();
    }
}
