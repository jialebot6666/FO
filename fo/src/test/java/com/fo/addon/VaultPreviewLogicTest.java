package com.fo.addon;

import com.fo.addon.utils.VaultPreviewLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class VaultPreviewLogicTest {

    @Test
    void placedFloorIsHidden() {
        assertTrue(VaultPreviewLogic.hidePlacedFloor("minecraft:sea_lantern", "minecraft:sea_lantern"));
        assertFalse(VaultPreviewLogic.hidePlacedFloor("minecraft:sea_lantern", "minecraft:stone"));
        assertFalse(VaultPreviewLogic.hidePlacedFloor(null, "minecraft:sea_lantern"));
    }

    @Test
    void finishedTunnelColumnIsHidden() {
        assertTrue(VaultPreviewLogic.hideFinishedColumn(true, true));
        assertFalse(VaultPreviewLogic.hideFinishedColumn(true, false));
        assertFalse(VaultPreviewLogic.hideFinishedColumn(false, true));
        assertFalse(VaultPreviewLogic.hideFinishedColumn(false, false));
    }
}
