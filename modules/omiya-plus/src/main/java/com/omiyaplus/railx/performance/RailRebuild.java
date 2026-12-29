package com.omiyaplus.railx.performance;

import com.mojang.logging.LogUtils;
import com.omiyaplus.railx.switches.SlipRegistry;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;

/** Server-side lifetime of one TrackPropagator.onRailAdded, including nested callbacks. */
public final class RailRebuild implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadLocal<RailRebuild> CURRENT = new ThreadLocal<>();
    private static final long SLOW_NANOS = 50_000_000L;
    private static final long LOG_INTERVAL = 5_000_000_000L;
    private static long lastSlow = System.nanoTime() - LOG_INTERVAL;
    private static long lastLarge = lastSlow;

    private final RailRebuild parent;
    private final ResourceKey<Level> dimension;
    private final BlockPos position;
    private final long start = System.nanoTime();
    private final Map<TrackGraph, IntersectionIndex> indexes = new IdentityHashMap<>();
    private Object layout;
    private int connections;
    private long skippedNodes;
    private int pairs;
    private int maxSegments;
    private long intersectionNanos;
    long exactTests;

    public RailRebuild(ResourceKey<Level> dimension, BlockPos position) {
        parent = CURRENT.get();
        this.dimension = dimension;
        this.position = position.immutable();
        CURRENT.set(this);
    }

    public static RailRebuild current() {
        return CURRENT.get();
    }

    public void connecting() {
        connections++;
    }

    public Collection<TrackNode> candidates(TrackGraph graph, Collection<TrackNode> all, TrackEdge edge) {
        // Small edits are cheaper with the native iterator.
        if (connections < 3 || all.size() < 128 || edge.isInterDimensional()
                || edge.node1.getLocation().getDimension() != dimension) return all;
        Object currentLayout = SlipRegistry.snapshot(dimension.location().toString(), false);
        if (currentLayout != layout) {
            indexes.clear();
            layout = currentLayout;
        }
        var index = indexes.computeIfAbsent(graph, ignored -> new IntersectionIndex(graph, all, dimension));
        var result = index.candidates(edge, all);
        skippedNodes += all.size() - result.size();
        return result;
    }

    public void changed(TrackGraph graph, TrackNode node) {
        var index = indexes.get(graph);
        if (index != null) index.changed(node);
    }

    public void invalidate() {
        indexes.clear();
    }

    public void recordTime(long nanos) {
        intersectionNanos += nanos;
    }

    void pair(TrackEdge a, TrackEdge b, int n, int m, double lengthA, double lengthB) {
        pairs++;
        maxSegments = Math.max(maxSegments, Math.max(n, m));
        if (Math.max(n, m) < 8192 && Double.isFinite(lengthA) && Double.isFinite(lengthB)) return;
        long now = System.nanoTime();
        if (now - lastLarge < LOG_INTERVAL) return;
        lastLarge = now;
        LOGGER.warn("[ROP] Large curve pair before sampling in {} at {}: {} -> {} (length={}, segments={}), {} -> {} (length={}, segments={})",
                dimension.location(), position, a.node1.getLocation().getLocation(), a.node2.getLocation().getLocation(),
                lengthA, n, b.node1.getLocation().getLocation(), b.node2.getLocation().getLocation(), lengthB, m);
    }

    @Override
    public void close() {
        if (parent == null) CURRENT.remove();
        else {
            parent.invalidate();
            CURRENT.set(parent);
        }
        long now = System.nanoTime();
        long elapsed = now - start;
        if (elapsed < SLOW_NANOS || now - lastSlow < LOG_INTERVAL) return;
        lastSlow = now;
        LOGGER.warn("[ROP] Slow onRailAdded in {} at {}: connections={}, skippedNodes={}, curvePairs={}, maxSegments={}, exactTests={}, curveMs={}, totalMs={}",
                dimension.location(), position, connections, skippedNodes, pairs, maxSegments, exactTests,
                intersectionNanos / 1e6, elapsed / 1e6);
    }
}
