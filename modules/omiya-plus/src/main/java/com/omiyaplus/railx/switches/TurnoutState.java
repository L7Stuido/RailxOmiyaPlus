package com.omiyaplus.railx.switches;

import java.util.List;

/** Effective restrictions, not an arbitrary last-writer-wins controller state. */
public record TurnoutState(String route, List<String> selected, List<String> blocked, String lastRoute) {
    public TurnoutState { selected = List.copyOf(selected); blocked = List.copyOf(blocked); }
    public boolean conflict() {
        return (!route.isEmpty() && blocked.stream().anyMatch(e -> TurnoutIds.containsEdge(route, e)))
            || selected.stream().anyMatch(blocked::contains);
    }
    public int select(String a, String b) {
        if (conflict()) return -1;
        if (!route.isEmpty()) return choose(TurnoutIds.containsEdge(route, a), TurnoutIds.containsEdge(route, b));
        int snr = choose(selected.contains(a), selected.contains(b));
        if (snr >= 0) return snr;
        return choose(TurnoutIds.containsEdge(lastRoute, a), TurnoutIds.containsEdge(lastRoute, b));
    }
    private static int choose(boolean a, boolean b) { return a == b ? -1 : a ? 0 : 1; }
}
