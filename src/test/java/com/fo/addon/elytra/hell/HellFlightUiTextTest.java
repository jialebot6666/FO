package com.fo.addon.elytra.hell;

import com.fo.addon.elytra.hell.HellFlightLogic.Food;
import com.fo.addon.elytra.hell.HellFlightStateMachine.Phase;
import com.fo.addon.elytra.hell.HellFlightStateMachine.RepairStep;
import com.fo.addon.elytra.hell.HellFlightStateMachine.SupplyStep;
import com.fo.addon.modules.HellFlightScreen;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HellFlightUiTextTest {
    private static boolean hasChinese(String value) {
        return value.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN);
    }

    private static boolean hasAsciiLetter(String value) {
        return value.chars().anyMatch(cp -> cp >= 'a' && cp <= 'z' || cp >= 'A' && cp <= 'Z');
    }

    @Test
    void allVisibleEnumsAreChinese() {
        for (Phase phase : Phase.values()) {
            assertTrue(hasChinese(phase.toString()), phase.name());
            assertFalse(hasAsciiLetter(phase.toString()), phase.name());
        }
        for (SupplyStep step : SupplyStep.values()) {
            assertTrue(hasChinese(step.toString()), step.name());
            assertFalse(hasAsciiLetter(step.toString()), step.name());
        }
        for (RepairStep step : RepairStep.values()) {
            assertTrue(hasChinese(step.toString()), step.name());
            assertFalse(hasAsciiLetter(step.toString()), step.name());
        }
        for (Food food : Food.values()) {
            assertTrue(hasChinese(food.toString()), food.name());
            assertFalse(hasAsciiLetter(food.toString()), food.name());
        }
    }

    @Test
    void attachmentSpeedDefaultIsPreserved() {
        assertEquals(1.5, HellFlightLogic.DEFAULT_FIREWORK_SPEED);
        assertEquals(6, Food.values().length);
    }

    @Test
    void panelTabsAreChineseAndStable() {
        assertEquals("基础", HellFlightScreen.Tab.BASIC.toString());
        assertEquals("补给", HellFlightScreen.Tab.SUPPLY.toString());
        assertEquals("安全", HellFlightScreen.Tab.SAFETY.toString());
        assertEquals("飞行", HellFlightScreen.Tab.FLIGHT.toString());
        for (HellFlightScreen.Tab tab : HellFlightScreen.Tab.values()) {
            assertTrue(hasChinese(tab.toString()), tab.name());
            assertFalse(hasAsciiLetter(tab.toString()), tab.name());
        }
    }

    @Test
    void panelStepperAndProgressStayInRange() {
        assertEquals(20, HellFlightPanelLogic.step(19, 1, 0, 64));
        assertEquals(0, HellFlightPanelLogic.step(0, -1, 0, 64));
        assertEquals(64, HellFlightPanelLogic.step(64, 1, 0, 64));
        assertEquals(25, HellFlightPanelLogic.step(26, -1, 2, 100));
        assertEquals(0.25, HellFlightPanelLogic.progress(25, 75), 0.0001);
        assertEquals(0, HellFlightPanelLogic.progress(0, 0), 0.0001);
        assertEquals(1, HellFlightPanelLogic.progress(100, 0), 0.0001);
        assertEquals(0, HellFlightPanelLogic.progress(Double.NaN, 10), 0.0001);
        assertEquals(25, HellFlightPanelLogic.progressPercent(25, 75));
    }

    @Test
    void panelMetricsFormatReadably() {
        assertEquals("12,480 格", HellFlightPanelLogic.formatDistance(12480));
        assertEquals("500 格", HellFlightPanelLogic.formatDistance(500));
        assertEquals("0 格", HellFlightPanelLogic.formatDistance(-1));
        assertEquals("42.6 格/秒", HellFlightPanelLogic.formatSpeed(42.6));
        assertEquals("未知", HellFlightPanelLogic.formatEta(1000, 0.05));
        assertEquals("7 秒", HellFlightPanelLogic.formatEta(300, 42.6));
    }
}
