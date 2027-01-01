package com.fo.addon;

import com.fo.addon.utils.AutoPaintLayout;
import com.fo.addon.utils.AutoPaintLayout.Facing;
import com.fo.addon.utils.AutoPaintLayout.Order;
import com.fo.addon.utils.AutoPaintLayout.Pos;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AutoPaintLayout 纯逻辑测试：两角 → 矩形坐标序列（墙面四面 + 地面 + 天花板）与地图画名字排序。
 */
public class AutoPaintLayoutTest {

    private static List<Pos> list(Pos... pos) {
        return new ArrayList<>(Arrays.asList(pos));
    }

    // ==================== 墙面 ====================

    @Test
    void southFacingVerticalFirst() {
        // 朝南的框（人站南边看北）：列 西→东（X 升序），行 上→下（Y 降序）
        List<Pos> r = AutoPaintLayout.build(Facing.SOUTH, Order.VERTICAL_FIRST,
            new Pos(1, 5, 3), new Pos(3, 3, 3));
        assertEquals(list(
            new Pos(1, 5, 3), new Pos(1, 4, 3), new Pos(1, 3, 3),
            new Pos(2, 5, 3), new Pos(2, 4, 3), new Pos(2, 3, 3),
            new Pos(3, 5, 3), new Pos(3, 4, 3), new Pos(3, 3, 3)
        ), r);
    }

    @Test
    void southFacingHorizontalFirstAndReversedCorners() {
        // 两角反着点也要得到同样结果
        List<Pos> r = AutoPaintLayout.build(Facing.SOUTH, Order.HORIZONTAL_FIRST,
            new Pos(3, 3, 3), new Pos(1, 5, 3));
        assertEquals(list(
            new Pos(1, 5, 3), new Pos(2, 5, 3), new Pos(3, 5, 3),
            new Pos(1, 4, 3), new Pos(2, 4, 3), new Pos(3, 4, 3),
            new Pos(1, 3, 3), new Pos(2, 3, 3), new Pos(3, 3, 3)
        ), r);
    }

    @Test
    void northFacingColumnsGoRightToLeft() {
        // 朝北的框（人站北边看南）：人左侧=东=大 X，所以列从大 X 到小 X
        List<Pos> r = AutoPaintLayout.build(Facing.NORTH, Order.VERTICAL_FIRST,
            new Pos(1, 3, 0), new Pos(0, 2, 0));
        assertEquals(list(
            new Pos(1, 3, 0), new Pos(1, 2, 0),
            new Pos(0, 3, 0), new Pos(0, 2, 0)
        ), r);
    }

    @Test
    void eastAndWestFacing() {
        // 朝东的框：人站东边看西，左侧=南=大 Z → 列 Z 降序
        List<Pos> east = AutoPaintLayout.build(Facing.EAST, Order.VERTICAL_FIRST,
            new Pos(5, 1, 1), new Pos(5, 2, 2));
        assertEquals(list(
            new Pos(5, 2, 2), new Pos(5, 1, 2),
            new Pos(5, 2, 1), new Pos(5, 1, 1)
        ), east);

        // 朝西的框：人站西边看东，左侧=北=小 Z → 列 Z 升序
        List<Pos> west = AutoPaintLayout.build(Facing.WEST, Order.VERTICAL_FIRST,
            new Pos(5, 1, 1), new Pos(5, 2, 2));
        assertEquals(list(
            new Pos(5, 2, 1), new Pos(5, 1, 1),
            new Pos(5, 2, 2), new Pos(5, 1, 2)
        ), west);
    }

    @Test
    void wallPlaneValidation() {
        // 朝南/朝北的框要求 Z 相同
        assertNull(AutoPaintLayout.build(Facing.SOUTH, Order.VERTICAL_FIRST,
            new Pos(1, 5, 3), new Pos(3, 3, 4)));
        assertNull(AutoPaintLayout.build(Facing.NORTH, Order.VERTICAL_FIRST,
            new Pos(1, 5, 3), new Pos(3, 3, 2)));
        // 朝东/朝西的框要求 X 相同
        assertNull(AutoPaintLayout.build(Facing.EAST, Order.VERTICAL_FIRST,
            new Pos(1, 5, 3), new Pos(2, 3, 3)));
        assertNull(AutoPaintLayout.build(Facing.WEST, Order.VERTICAL_FIRST,
            new Pos(1, 5, 3), new Pos(2, 3, 3)));
    }

    // ==================== 地面 / 天花板 ====================

    @Test
    void floorVerticalFirst() {
        // 地面（UP）：上北下南，行 Z 升序（北→南），列 X 升序（西→东）
        List<Pos> r = AutoPaintLayout.build(Facing.UP, Order.VERTICAL_FIRST,
            new Pos(2, 10, 5), new Pos(1, 10, 3));
        assertEquals(list(
            new Pos(1, 10, 3), new Pos(1, 10, 4), new Pos(1, 10, 5),
            new Pos(2, 10, 3), new Pos(2, 10, 4), new Pos(2, 10, 5)
        ), r);
    }

    @Test
    void floorHorizontalFirst() {
        List<Pos> r = AutoPaintLayout.build(Facing.UP, Order.HORIZONTAL_FIRST,
            new Pos(0, 10, 0), new Pos(1, 10, 1));
        assertEquals(list(
            new Pos(0, 10, 0), new Pos(1, 10, 0),
            new Pos(0, 10, 1), new Pos(1, 10, 1)
        ), r);
    }

    @Test
    void ceilingOrderIsRotated180() {
        // 天花板（DOWN）：行 南→北（Z 降序），列 西→东（X 升序）
        List<Pos> r = AutoPaintLayout.build(Facing.DOWN, Order.VERTICAL_FIRST,
            new Pos(0, 10, 0), new Pos(1, 10, 1));
        assertEquals(list(
            new Pos(0, 10, 1), new Pos(0, 10, 0),
            new Pos(1, 10, 1), new Pos(1, 10, 0)
        ), r);
    }

    @Test
    void floorAndCeilingPlaneValidation() {
        // 地面/天花板要求 Y 相同
        assertNull(AutoPaintLayout.build(Facing.UP, Order.VERTICAL_FIRST,
            new Pos(0, 10, 0), new Pos(1, 11, 1)));
        assertNull(AutoPaintLayout.build(Facing.DOWN, Order.VERTICAL_FIRST,
            new Pos(0, 10, 0), new Pos(1, 9, 1)));
    }

    @Test
    void floorSingleColumnAndSingleRow() {
        // 1×N（单列）与 N×1（单行）也要正确
        assertEquals(list(new Pos(0, 10, 0), new Pos(0, 10, 1), new Pos(0, 10, 2)),
            AutoPaintLayout.build(Facing.UP, Order.VERTICAL_FIRST, new Pos(0, 10, 2), new Pos(0, 10, 0)));
        assertEquals(list(new Pos(0, 10, 0), new Pos(1, 10, 0), new Pos(2, 10, 0)),
            AutoPaintLayout.build(Facing.UP, Order.VERTICAL_FIRST, new Pos(2, 10, 0), new Pos(0, 10, 0)));
    }

    // ==================== 地图画名字排序 ====================

    @Test
    void nameOrderNumeric() {
        List<String> names = new ArrayList<>(Arrays.asList("画_1_10", "画_2_1", "画_1_2", "画_1_1", "画_10_1"));
        names.sort(AutoPaintLayout.NAME_ORDER);
        assertEquals(Arrays.asList("画_1_1", "画_1_2", "画_1_10", "画_2_1", "画_10_1"), names);
    }

    // ==================== 模块源码守卫 ====================

    @Test
    void moduleSourceUsesNewDisplayNameAndIsRegistered() throws Exception {
        String module = Files.readString(Path.of("src/main/java/com/fo/addon/modules/FOAutoPlaceMap.java"), StandardCharsets.UTF_8);
        String template = Files.readString(Path.of("src/main/java/com/fo/addon/AddonTemplate.java"), StandardCharsets.UTF_8);
        assertTrue(module.contains("super(AddonTemplate.CATEGORY, \"FO 地面贴画\","), "模块显示名应为 FO 地面贴画");
        assertFalse(module.contains("FO 自动贴画"), "不应残留旧显示名");
        assertTrue(template.contains("new com.fo.addon.modules.FOAutoPlaceMap()"), "模块要在 AddonTemplate 注册");
        assertTrue(module.contains("getHorizontalFacing"), "要按展示框朝向判断墙面/地面/天花板");
    }

    @Test
    void moduleSettingsAreAllChinese() throws Exception {
        String module = Files.readString(Path.of("src/main/java/com/fo/addon/modules/FOAutoPlaceMap.java"), StandardCharsets.UTF_8);
        for (String name : new String[]{"放置顺序", "从收纳袋取画", "完成后自动关闭", "渲染预览"}) {
            assertTrue(module.contains(".name(\"" + name + "\")"), "缺少中文设置名：" + name);
        }
    }

    @Test
    void nameOrderPrefixAndPlain() {
        List<String> names = new ArrayList<>(Arrays.asList("b_1_1", "a_2_1", "a_1_2", "a1", "a2"));
        names.sort(AutoPaintLayout.NAME_ORDER);
        assertEquals(Arrays.asList("a_1_2", "a_2_1", "a1", "a2", "b_1_1"), names);
    }
}
