package com.fo.addon;

import com.fo.addon.utils.XaeroWaypointLedger;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XaeroWaypointLedgerTest {

    private static final String OVERWORLD = "mc.example.com|minecraft:overworld";
    private static final String NETHER = "mc.example.com|minecraft:the_nether";

    @Test
    void recordDeduplicatesSameScopeAndPoint() {
        XaeroWaypointLedger ledger = new XaeroWaypointLedger();

        assertTrue(ledger.record(100, 200, OVERWORLD));
        assertFalse(ledger.record(100, 200, OVERWORLD));
        assertEquals(1, ledger.size());
    }

    @Test
    void recordKeepsSamePointInDifferentScopes() {
        XaeroWaypointLedger ledger = new XaeroWaypointLedger();

        assertTrue(ledger.record(100, 200, OVERWORLD));
        assertTrue(ledger.record(100, 200, NETHER));
        assertEquals(2, ledger.size());
    }

    @Test
    void clearScopeRemovesOnlyMatchingEntries() {
        XaeroWaypointLedger ledger = new XaeroWaypointLedger();
        ledger.record(100, 200, OVERWORLD);
        ledger.record(300, 400, OVERWORLD);
        ledger.record(100, 200, NETHER);

        int removed = ledger.clearScope(OVERWORLD, (x, z) -> true);

        assertEquals(2, removed);
        assertEquals(1, ledger.size());
    }

    @Test
    void clearScopeCountsOnlySuccessfulRemovals() {
        XaeroWaypointLedger ledger = new XaeroWaypointLedger();
        ledger.record(100, 200, OVERWORLD);
        ledger.record(300, 400, OVERWORLD);

        int removed = ledger.clearScope(OVERWORLD, (x, z) -> x == 100);

        assertEquals(1, removed);
        assertEquals(0, ledger.size());
    }

    @Test
    void clearScopeDropsEntriesEvenWhenRemovalFails() {
        XaeroWaypointLedger ledger = new XaeroWaypointLedger();
        ledger.record(100, 200, OVERWORLD);
        ledger.record(300, 400, OVERWORLD);

        int removed = ledger.clearScope(OVERWORLD, (x, z) -> false);

        assertEquals(0, removed);
        assertEquals(0, ledger.size());
    }

    @Test
    void clearScopeOnlyCallsRemoverForMatchingScope() {
        XaeroWaypointLedger ledger = new XaeroWaypointLedger();
        ledger.record(100, 200, OVERWORLD);
        ledger.record(100, 200, NETHER);
        ledger.record(300, 400, NETHER);
        List<String> removedPoints = new ArrayList<>();

        ledger.clearScope(NETHER, (x, z) -> {
            removedPoints.add(x + "," + z);
            return true;
        });

        assertEquals(List.of("100,200", "300,400"), removedPoints);
        assertEquals(1, ledger.size());
    }
}
