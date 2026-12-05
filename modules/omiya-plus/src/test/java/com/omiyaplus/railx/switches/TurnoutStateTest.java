package com.omiyaplus.railx.switches;

import org.junit.jupiter.api.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutStateTest {
    @AfterEach void clear() { TurnoutStateInbox.clear(); }
    @Test void webOnlyAndSnrOnlySelectTheSamePhysicalExit() {
        assertEquals(1, new TurnoutState(TurnoutIds.route("approach", "right"), List.of(), List.of(), "").select("left", "right"));
        assertEquals(1, new TurnoutState("", List.of("right"), List.of("left"), "").select("left", "right"));
    }
    @Test void contradictoryLocksAreReportedAndDoNotPretendToSelectARoute() {
        var conflict = new TurnoutState("approach|left", List.of("right"), List.of("left"), "");
        assertTrue(conflict.conflict()); assertEquals(-1, conflict.select("left", "right"));
        assertFalse(new TurnoutState("approach|right", List.of("right"), List.of("left"), "").conflict());
    }
    @Test void autoUsesCommittedRouteAndEmptyAutoHasNoInventedDirection() {
        assertEquals(0, new TurnoutState("", List.of(), List.of(), "approach|left").select("left", "right"));
        assertEquals(-1, new TurnoutState("", List.of(), List.of(), "").select("left", "right"));
        assertEquals(-1, new TurnoutState("x|y", List.of(), List.of(), "approach|left").select("left", "right"));
    }
    @Test void snapshotsPublishAtomicallyAndReleaseRemovedLocks() {
        var state = new TurnoutState("a|b", List.of(), List.of(), "");
        TurnoutStateInbox.receive("minecraft:overworld", 1, 1, 2, Map.of("far", state));
        assertTrue(TurnoutStateInbox.get().states().isEmpty());
        TurnoutStateInbox.receive("minecraft:overworld", 1, 0, 2, Map.of("near", state));
        assertEquals(2, TurnoutStateInbox.get().states().size());
        TurnoutStateInbox.receive("minecraft:overworld", 2, 0, 1, Map.of());
        assertTrue(TurnoutStateInbox.get().states().isEmpty());
        TurnoutStateInbox.receive("minecraft:overworld", 1, 0, 1, Map.of("stale", state));
        assertTrue(TurnoutStateInbox.get().states().isEmpty());
    }
    @Test void routeNamesMatchWholeEdgesNotSubstrings() {
        assertFalse(TurnoutIds.containsEdge("a~bb|bb~c", "a~b"));
        assertTrue(TurnoutIds.containsEdge("a~bb|bb~c", "a~bb"));
    }
}
