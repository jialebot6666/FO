package com.fo.addon.elytra.hell;

import com.fo.addon.elytra.hell.HellFlightLogic.Vec;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HellFlightLogicTest {
    @Test
    void threeElytraLayoutDefaultsAndCapacity() {
        assertEquals(27, HellFlightLogic.DEFAULT_FIREWORK_STACKS);
        assertEquals(2, HellFlightLogic.DEFAULT_XP_STACKS);
        assertEquals(HellFlightLogic.Food.GOLDEN_APPLE, HellFlightLogic.DEFAULT_FOOD);
        assertEquals(3, HellFlightLogic.ELYTRA_COUNT);
        assertEquals(8, HellFlightLogic.SUPPLY_SLOT);
        assertEquals(25, HellFlightLogic.effectiveFireworkStacks(27, 2));
        assertEquals(23, HellFlightLogic.effectiveFireworkStacks(23, 2));
        assertEquals(0, HellFlightLogic.effectiveFireworkStacks(-1, 2));
    }

    @Test
    void elytraRotationAndRepairRules() {
        assertEquals(20, HellFlightLogic.DEFAULT_ELYTRA_THRESHOLD);
        assertEquals(2, HellFlightLogic.MIN_ELYTRA_THRESHOLD);
        assertEquals(100, HellFlightLogic.MAX_ELYTRA_THRESHOLD);
        assertTrue(HellFlightLogic.shouldRotateElytra(19, 200, 20));
        assertFalse(HellFlightLogic.shouldRotateElytra(20, 200, 20));
        assertFalse(HellFlightLogic.shouldRotateElytra(19, 19, 20));
        assertTrue(HellFlightLogic.shouldRotateElytra(50, 200, 60));
        assertFalse(HellFlightLogic.shouldRotateElytra(60, 200, 60));
        assertFalse(HellFlightLogic.elytraNeedsRepair(0, 432, 20));
        assertFalse(HellFlightLogic.elytraNeedsRepair(432 - 20, 432, 20));
        assertTrue(HellFlightLogic.elytraNeedsRepair(432 - 19, 432, 20));
        assertTrue(HellFlightLogic.elytraNeedsRepair(431, 432, 20));
        assertFalse(HellFlightLogic.elytraNeedsRepair(432, 432, 20));
        assertTrue(HellFlightLogic.allElytrasNeedRepair(new int[]{19, 10, 0}, 20));
        assertFalse(HellFlightLogic.allElytrasNeedRepair(new int[]{19, 20, 0}, 20));
        assertFalse(HellFlightLogic.allElytrasNeedRepair(new int[]{20, 20, 20}, 20));
        assertFalse(HellFlightLogic.allElytrasNeedRepair(new int[]{}, 20));
        assertTrue(HellFlightLogic.allElytrasNeedRepair(new int[]{59, 1, 30}, 60));
        assertTrue(HellFlightLogic.elytraRepairDone(2));
        assertFalse(HellFlightLogic.elytraRepairDone(3));
    }

    @Test
    void additionalInventorySlotsAreCalculatedExactly() {
        assertEquals(0, HellFlightLogic.additionalSlotsNeeded(0, 0, 64));
        assertEquals(0, HellFlightLogic.additionalSlotsNeeded(10, 10, 64));
        assertEquals(1, HellFlightLogic.additionalSlotsNeeded(11, 10, 64));
        assertEquals(2, HellFlightLogic.additionalSlotsNeeded(65, 0, 64));
        assertEquals(2, HellFlightLogic.additionalSlotsNeeded(2, 0, 1));
    }

    private static int[] applyTransfer(int sourceCount, int destinationCount, int maxStack,
                                       List<HellFlightLogic.TransferClick> clicks) {
        int[] slots = {sourceCount, destinationCount};
        int cursor = 0;
        for (HellFlightLogic.TransferClick click : clicks) {
            int index = click.endpoint() == HellFlightLogic.TransferEndpoint.SOURCE ? 0 : 1;
            if (click.button() == 0) {
                if (cursor == 0) {
                    cursor = slots[index];
                    slots[index] = 0;
                } else {
                    int moved = Math.min(cursor, maxStack - slots[index]);
                    slots[index] += moved;
                    cursor -= moved;
                }
            } else {
                assertTrue(cursor > 0, "右键前光标必须有物品");
                assertTrue(slots[index] < maxStack, "右键目标必须有空间");
                slots[index]++;
                cursor--;
            }
        }
        assertEquals(0, cursor, "转移结束后光标应为空");
        return slots;
    }

    @Test
    void exactSplitTransferOnlyMovesNeededAmount() {
        int[] wholeStack = applyTransfer(64, 0, 64, HellFlightLogic.planExactTransfer(64, 64, 0, 64));
        assertEquals(0, wholeStack[0]);
        assertEquals(64, wholeStack[1]);

        int[] topUpExisting = applyTransfer(64, 60, 64, HellFlightLogic.planExactTransfer(64, 4, 60, 64));
        assertEquals(60, topUpExisting[0]);
        assertEquals(64, topUpExisting[1]);

        int[] smallMoveToEmpty = applyTransfer(64, 0, 64, HellFlightLogic.planExactTransfer(64, 4, 0, 64));
        assertEquals(60, smallMoveToEmpty[0]);
        assertEquals(4, smallMoveToEmpty[1]);

        int[] largeMoveToEmpty = applyTransfer(64, 0, 64, HellFlightLogic.planExactTransfer(64, 60, 0, 64));
        assertEquals(4, largeMoveToEmpty[0]);
        assertEquals(60, largeMoveToEmpty[1]);

        int[] partialIntoPartial = applyTransfer(30, 30, 64, HellFlightLogic.planExactTransfer(30, 14, 30, 64));
        assertEquals(16, partialIntoPartial[0]);
        assertEquals(44, partialIntoPartial[1]);

        int[] totem = applyTransfer(1, 0, 1, HellFlightLogic.planExactTransfer(1, 1, 0, 1));
        assertEquals(0, totem[0]);
        assertEquals(1, totem[1]);

        assertTrue(HellFlightLogic.planExactTransfer(64, 0, 0, 64).isEmpty());
        assertTrue(HellFlightLogic.planExactTransfer(64, 4, 64, 64).isEmpty());
    }

    @Test
    void supplyNeedsMatchXpModeTargets() {
        HellFlightLogic.Needs needs = HellFlightLogic.needs(1408, 128, 32, 1, 23, 3, 1, 2);
        assertEquals(64, needs.fireworks());
        assertEquals(64, needs.xp());
        assertEquals(32, needs.food());
        assertEquals(1, needs.totems());
        assertTrue(needs.any());
        assertFalse(HellFlightLogic.needs(1472, 192, 64, 2, 23, 3, 1, 2).any());
    }

    @Test
    void landingThresholdsAndArrivalAreStable() {
        assertTrue(HellFlightLogic.shouldLandForSupply(191, 32, 16, 1, false));
        assertTrue(HellFlightLogic.shouldLandForSupply(192, 31, 16, 1, false));
        assertTrue(HellFlightLogic.shouldLandForSupply(192, 32, 15, 1, false));
        assertTrue(HellFlightLogic.shouldLandForSupply(192, 32, 16, 0, false));
        assertTrue(HellFlightLogic.shouldLandForSupply(192, 32, 16, 1, true));
        assertFalse(HellFlightLogic.shouldLandForSupply(192, 32, 16, 1, false));
        assertTrue(HellFlightLogic.arrived(3800.9));
        assertFalse(HellFlightLogic.arrived(3801.0));
    }

    @Test
    void safetyAndFireworkRules() {
        assertTrue(HellFlightLogic.lowHealthExit(3.4, 1));
        assertFalse(HellFlightLogic.lowHealthExit(3.4, 2));
        assertFalse(HellFlightLogic.lowHealthExit(3.5, 1));
        assertTrue(HellFlightLogic.shouldUseFirework(2.24, 1.5, false, true, true, true));
        assertFalse(HellFlightLogic.shouldUseFirework(2.25, 1.5, false, true, true, true));
        assertFalse(HellFlightLogic.shouldUseFirework(1.0, 1.5, true, true, true, true));
        assertFalse(HellFlightLogic.shouldUseFirework(1.0, 1.5, false, false, true, true));
    }

    @Test
    void containerSlotMappingMatchesVanillaLayout() {
        assertEquals(81, HellFlightLogic.hotbarScreenSlot(6, 0));
        assertEquals(89, HellFlightLogic.hotbarScreenSlot(6, 8));
        assertEquals(81, HellFlightLogic.inventoryScreenSlot(6, 0));
        assertEquals(54, HellFlightLogic.inventoryScreenSlot(6, 9));
        assertEquals(80, HellFlightLogic.inventoryScreenSlot(6, 35));
        assertEquals(54, HellFlightLogic.hotbarScreenSlot(3, 0));
        assertEquals(27, HellFlightLogic.inventoryScreenSlot(3, 9));
    }

    @Test
    void supplyBoxSelectionIncludesXpAndNeverReusesBox() {
        List<HellFlightLogic.BoxCounts> boxes = Arrays.asList(
            new HellFlightLogic.BoxCounts(64, 0, 0, 0),
            null,
            new HellFlightLogic.BoxCounts(0, 64, 16, 1),
            new HellFlightLogic.BoxCounts(64, 64, 16, 1)
        );
        List<Integer> selected = HellFlightLogic.chooseSupplyBoxes(new HellFlightLogic.Needs(100, 100, 20, 1), boxes);
        assertEquals(List.of(3, 2, 0), selected);
        assertEquals(3, selected.stream().distinct().count());
    }

    @Test
    void anglesAndFormattingAreUsable() {
        assertEquals(0, HellFlightLogic.yawTo(new Vec(0, 0, 0), new Vec(0, 0, 1)), 0.001);
        assertEquals(-90, HellFlightLogic.yawTo(new Vec(0, 0, 0), new Vec(1, 0, 0)), 0.001);
        assertEquals(-35.264389, HellFlightLogic.pitchTo(new Vec(0, 0, 0), new Vec(1, 1, 1)), 0.001);
        assertEquals("1.5 千格", HellFlightLogic.formatDistance(1500));
        assertEquals("1 分 5 秒", HellFlightLogic.formatDuration(65 * 20));
    }

    @Test
    void landingSafetyRequiresEveryGuard() {
        assertTrue(HellFlightLogic.landingColumnSafe(true, true, true, true, true, true));
        assertFalse(HellFlightLogic.landingColumnSafe(true, false, true, true, true, true));
        assertFalse(HellFlightLogic.landingColumnSafe(true, true, false, true, true, true));
        assertFalse(HellFlightLogic.landingColumnSafe(true, true, true, true, false, true));
        assertFalse(HellFlightLogic.landingColumnSafe(true, true, true, true, true, false));
    }

    @Test
    void enderChestScreenShapeIsNineByThree() {
        assertTrue(HellFlightLogic.isEnderChestScreen(true, 3, 63));
        assertTrue(HellFlightLogic.isContainerScreen(true, 3, 3 * 9 + 36, HellFlightLogic.ENDER_CHEST_ROWS));
        assertFalse(HellFlightLogic.isEnderChestScreen(true, 6, 90));
        assertFalse(HellFlightLogic.isEnderChestScreen(true, 3, 62));
        assertFalse(HellFlightLogic.isEnderChestScreen(false, 3, 63));
        assertFalse(HellFlightLogic.isContainerScreen(true, 3, 63, 0));
    }

    @Test
    void hellFlightSourceGuardsOpenScreenAndMultiBoxReturn() throws Exception {
        String util = Files.readString(Path.of("src/main/java/com/fo/addon/modules/FOHellFlightUtil.java"), StandardCharsets.UTF_8);
        int enderStart = util.indexOf("boolean isEnderOpen()");
        int enderEnd = util.indexOf("boolean isBoxOpen()", enderStart);
        assertTrue(enderStart >= 0 && enderEnd > enderStart);
        String isEnderOpen = util.substring(enderStart, enderEnd);
        assertTrue(isEnderOpen.contains("HellFlightLogic.isEnderChestScreen"));
        assertFalse(isEnderOpen.contains("getRows() == 6"));

        String supply = Files.readString(Path.of("src/main/java/com/fo/addon/modules/FOHellFlightSupply.java"), StandardCharsets.UTF_8);
        int returnStart = supply.indexOf("void returnSupplyBox()");
        int returnEnd = supply.indexOf("void closeAndRepairTick()", returnStart);
        assertTrue(returnStart >= 0 && returnEnd > returnStart);
        String returnMethod = supply.substring(returnStart, returnEnd);
        int withdrawAt = returnMethod.indexOf("enterSupplyStep(SupplyStep.WITHDRAW_BOX)");
        int closeAt = returnMethod.indexOf("closeHandledScreen()");
        assertTrue(withdrawAt > 0);
        assertTrue(closeAt > withdrawAt, "归还补给盒后必须保持末影箱打开再拿下一个盒子");

        String boot = Files.readString(Path.of("src/main/java/com/fo/addon/modules/FOHellFlightBoot.java"), StandardCharsets.UTF_8);
        int failStart = boot.indexOf("void fail(String reason)");
        int failEnd = boot.indexOf("void prepareTick()", failStart);
        assertTrue(failStart >= 0 && failEnd > failStart);
        String failMethod = boot.substring(failStart, failEnd);
        int cleanupAt = failMethod.indexOf("cleanup();");
        int disconnectAt = failMethod.indexOf("disconnect(");
        assertTrue(cleanupAt > 0 && disconnectAt > cleanupAt, "失败时应先关闭残留界面再按需断开");
    }
}
