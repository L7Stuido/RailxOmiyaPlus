package com.omiyaplus.railx.switches;

import java.util.*;

/** Common-side mailbox keeps network registration free of client-only classes. */
public final class TurnoutStateInbox {
    public record Snapshot(String dimension, long revision, Map<String, TurnoutState> states) {}
    private static volatile Snapshot snapshot = new Snapshot("", -1, Map.of());
    private static long pendingRevision = -1;
    private static String pendingDimension = "";
    private static int expectedPages;
    private static final BitSet pages = new BitSet();
    private static final Map<String, TurnoutState> pending = new HashMap<>();
    private TurnoutStateInbox() {}
    public static Snapshot get() { return snapshot; }
    public static synchronized void clear() {
        snapshot = new Snapshot("", -1, Map.of()); pendingRevision = -1; pending.clear(); pages.clear();
    }
    public static synchronized void receive(String dimension, long revision, int page, int count, Map<String, TurnoutState> states) {
        if (count < 1 || count > 256 || page < 0 || page >= count || states.size() > 64) throw new IllegalArgumentException("Invalid turnout snapshot page");
        if (revision < snapshot.revision || revision < pendingRevision) return;
        if (revision != pendingRevision || !dimension.equals(pendingDimension)) {
            pendingRevision = revision; pendingDimension = dimension; expectedPages = count; pending.clear(); pages.clear();
        }
        if (count != expectedPages) throw new IllegalArgumentException("Inconsistent turnout snapshot");
        if (!pages.get(page)) { pending.putAll(states); pages.set(page); }
        if (pages.cardinality() == count) snapshot = new Snapshot(dimension, revision, Map.copyOf(pending));
    }
}
