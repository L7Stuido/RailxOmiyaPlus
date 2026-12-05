package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.BladeAnimation;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Client frame clock and playback state, independent of server time and geometry rebuilds. */
final class TurnoutPlayback {
    private static final long NANOS_PER_TICK = 50_000_000L;
    private final Map<String, BladeAnimation> animations = new HashMap<>();
    private long lastFrame;
    private boolean clockStarted;
    private double time;

    double frame(long nanos, boolean paused) {
        if (clockStarted && !paused) {
            // A render/GC stall must not consume the entire throw between two displayed frames.
            long elapsed = Math.clamp(nanos - lastFrame, 0, NANOS_PER_TICK);
            time += elapsed / (double) NANOS_PER_TICK;
        }
        lastFrame = nanos;
        clockStarted = true;
        return time;
    }

    BladeAnimation attach(String id, BladeAnimation initial) {
        return animations.computeIfAbsent(id, ignored -> initial);
    }

    void retain(Set<String> ids) { animations.keySet().retainAll(ids); }

    void clear() {
        animations.clear(); clockStarted = false; lastFrame = 0; time = 0;
    }
}
