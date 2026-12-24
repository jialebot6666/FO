package com.fo.addon;

import com.fo.addon.modules.FOAutoBrewerConfig;
import com.fo.addon.utils.BrewPotionChain;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FO 炼药大管家 · 抗火药水品种（8.8p1）守护单测。
 *
 * <p>说明：BrewPotionChain 直接引用 Minecraft 的 {@code Items}/{@code Potions} 静态常量，
 * 而本仓库的单元测试环境不做 MC 注册表引导（Loom 测试运行时引导会抛 IllegalAccessError），
 * 所以行为断言改为「源码扫描守卫」，枚举文案可直接实例化断言。
 */
class BrewPotionChainTest {

    private static final Path BREW_CHAIN = Path.of("src/main/java/com/fo/addon/utils/BrewPotionChain.java");
    private static final Path BREWER_CONFIG = Path.of("src/main/java/com/fo/addon/modules/FOAutoBrewerConfig.java");
    private static final Path BREWER_DIR = Path.of("src/main/java/com/fo/addon/modules");

    private static String read(Path path) throws IOException {
        assertTrue(Files.isRegularFile(path), "找不到文件: " + path.toAbsolutePath());
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** 取某个方法/枚举声明所在的一段源码，避免跨方法误判。 */
    private static String section(String src, String startMarker, String endMarker) {
        int from = src.indexOf(startMarker);
        assertTrue(from >= 0, "源码缺少标记: " + startMarker);
        int to = src.indexOf(endMarker, from + startMarker.length());
        assertTrue(to > from, "源码缺少结束标记: " + endMarker);
        return src.substring(from, to);
    }

    @Test
    void 家族枚举包含抗火且文案全中文() {
        assertEquals(3, BrewPotionChain.Family.values().length);
        assertEquals("神龟", BrewPotionChain.Family.TURTLE_MASTER.toString());
        assertEquals("力量", BrewPotionChain.Family.STRENGTH.toString());
        assertEquals("抗火", BrewPotionChain.Family.FIRE_RESISTANCE.toString());
        assertEquals("抗火", BrewPotionChain.Family.FIRE_RESISTANCE.cn());
        assertEquals("抗火", FOAutoBrewerConfig.Target.FIRE_RESISTANCE.toString());
        assertEquals(3, FOAutoBrewerConfig.Target.values().length);
    }

    @Test
    void 抗火变体只有普通与延长两档() {
        assertEquals(2, FOAutoBrewerConfig.FireVariantMode.values().length);
        assertEquals("普通", FOAutoBrewerConfig.FireVariantMode.BASE.toString());
        assertEquals("延长", FOAutoBrewerConfig.FireVariantMode.LONG.toString());
    }

    @Test
    void 抗火主材料是岩浆膏且步骤顺序正确() throws IOException {
        String src = read(BREW_CHAIN);
        String base = section(src, "public static Item baseIngredient(Family family)", "public static Item variantIngredient(Variant variant)");
        assertTrue(base.contains("case FIRE_RESISTANCE -> Items.MAGMA_CREAM;"),
            "抗火主材料必须是岩浆膏");

        String steps = section(src, "public static List<Item> steps(Batch batch, boolean splash)", "public static int lastStep");
        int iWart = steps.indexOf("list.add(Items.NETHER_WART)");
        int iBase = steps.indexOf("baseIngredient(batch.family())");
        int iVariant = steps.indexOf("variantIngredient(batch)");
        int iGunpowder = steps.indexOf("Items.GUNPOWDER");
        assertTrue(iWart >= 0 && iBase > iWart, "步骤顺序：先地狱疣，再主材料");
        assertTrue(iVariant > iBase && iGunpowder > iVariant, "步骤顺序：主材料 → 变体材料 → 火药（喷溅）");
        assertFalse(steps.contains("variantIngredient(batch.variant())"), "步骤不能绕过按家族区分的变体材料");
    }

    @Test
    void 抗火没有强化档且防御口径一致() throws IOException {
        String src = read(BREW_CHAIN);
        String variant = section(src, "public static Item variantIngredient(Family family, Variant variant)", "public static Item variantIngredient(Batch batch)");
        assertTrue(variant.contains("if (family == Family.FIRE_RESISTANCE)"), "必须按家族区分变体材料");
        assertTrue(variant.contains("return variant == Variant.BASE ? null : Items.REDSTONE;"),
            "抗火：普通无变体材料，延长（含防御性收到的强化档）用红石");

        String potion = section(src, "public static RegistryEntry<Potion> potion(Family family, Variant variant)", "public static boolean isPotion");
        assertTrue(potion.contains("case BASE -> Potions.FIRE_RESISTANCE;"));
        assertTrue(potion.contains("case STRONG, LONG -> Potions.LONG_FIRE_RESISTANCE;"),
            "抗火没有强化档：强化档防御性映射为延长版");
    }

    @Test
    void 抗火材料需求与标记名字齐全() throws IOException {
        String src = read(BREW_CHAIN);
        String req = section(src, "public static Map<Item, Integer> requirements(Batch batch, boolean splash)", "public static Map<Item, Integer> requirements(Batch batch)");
        assertTrue(req.contains("if (batch.family() == Family.FIRE_RESISTANCE) {"));
        assertTrue(req.contains("map.put(Items.MAGMA_CREAM, 1);"));
        assertTrue(req.contains("variantIngredient(batch)"));

        assertTrue(src.contains("Items.GUNPOWDER,\n        Items.MAGMA_CREAM\n    );"), "MATERIAL_MARKERS 必须包含岩浆膏");
        assertTrue(src.contains("if (item == Items.MAGMA_CREAM) return \"岩浆膏\";"));
    }

    @Test
    void 强化与变体设置按药水品种显隐() throws IOException {
        String src = read(BREWER_CONFIG);
        // 原有「强化」设置保留原名 + 非抗火时显示；新增「变体」设置只在抗火时显示
        assertTrue(src.contains(".name(\"强化\")"));
        assertTrue(src.contains(".visible(() -> target.get() != Target.FIRE_RESISTANCE)"));
        assertTrue(src.contains(".name(\"变体\")"));
        assertTrue(src.contains(".visible(() -> target.get() == Target.FIRE_RESISTANCE)"));
    }

    @Test
    void 炼药流程与供料都按批次取变体材料() throws IOException {
        for (String name : List.of("FOAutoBrewerFlow.java", "FOAutoBrewerStand.java", "FOAutoBrewerSupply.java")) {
            String src = read(BREWER_DIR.resolve(name));
            assertFalse(src.contains("variantIngredient(batch.variant())") || src.contains("variantIngredient(batch().variant())"),
                name + " 仍在用旧的按变体取材料（抗火会取错）");
        }
        String flow = read(BREWER_DIR.resolve("FOAutoBrewerFlow.java"));
        assertTrue(flow.contains("case FIRE_RESISTANCE -> Family.FIRE_RESISTANCE;"));
        assertTrue(flow.contains("case BASE -> Variant.BASE;\n            case LONG -> Variant.LONG;"),
            "抗火批次只能用 FireVariantMode 的普通 / 延长");
    }
}