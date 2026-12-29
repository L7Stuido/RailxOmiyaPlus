package com.omiyaplus.railx.performance;

import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** Short-lived broad phase for repeated connectNodes scans within one propagation. */
final class IntersectionIndex {
    private static final int MAX_CELLS = 256;
    private static final int CELL_WIDTH = 32;
    private final Map<Long, List<TrackNode>> cells = new HashMap<>();
    private final Set<TrackNode> always = new LinkedHashSet<>();

    IntersectionIndex(TrackGraph graph, Collection<TrackNode> nodes, ResourceKey<Level> dimension) {
        for (TrackNode node : nodes) {
            if (node.getLocation().getDimension() != dimension) continue;
            for (var entry : graph.getConnectionsFrom(node).entrySet()) {
                TrackEdge edge = entry.getValue();
                if (edge.isInterDimensional()) continue;
                if (edge.getClass() != TrackEdge.class || edge.node1 != node || edge.node2 != entry.getKey()) {
                    always.add(node);
                    continue;
                }
                // Create checks only the secondary direction of an existing turn.
                if (edge.isTurn() && edge.getTurn().isPrimary()) continue;
                AABB box = bounds(edge);
                if (oversized(box)) {
                    always.add(node);
                    continue;
                }
                for (int x = cell(box.minX); x <= cell(box.maxX); x++) {
                    for (int z = cell(box.minZ); z <= cell(box.maxZ); z++) {
                        cells.computeIfAbsent(key(x, z), ignored -> new ArrayList<>()).add(node);
                    }
                }
            }
        }
    }

    // Always scan changed origins, including in-place edge replacements. Create reads
    // their current connection maps and applies all of its normal graph/endpoint filters.
    void changed(TrackNode node) {
        always.add(node);
    }

    Collection<TrackNode> candidates(TrackEdge edge, Collection<TrackNode> all) {
        if (edge.getClass() != TrackEdge.class) return all;
        AABB box = bounds(edge);
        if (oversized(box)) return all;

        Set<TrackNode> nearby = new LinkedHashSet<>(always);
        for (int x = cell(box.minX); x <= cell(box.maxX); x++) {
            for (int z = cell(box.minZ); z <= cell(box.maxZ); z++) {
                var bucket = cells.get(key(x, z));
                if (bucket != null) nearby.addAll(bucket);
            }
        }
        return nearby;
    }

    private static AABB bounds(TrackEdge edge) {
        if (edge.isTurn()) return edge.getTurn().getBounds();
        return new AABB(edge.node1.getLocation().getLocation(), edge.node2.getLocation().getLocation());
    }

    private static boolean oversized(AABB box) {
        if (box.hasNaN() || Math.abs(box.minX) > 31e6 || Math.abs(box.maxX) > 31e6
                || Math.abs(box.minZ) > 31e6 || Math.abs(box.maxZ) > 31e6) return true;
        return (long) (cell(box.maxX) - cell(box.minX) + 1) * (cell(box.maxZ) - cell(box.minZ) + 1) > MAX_CELLS;
    }

    private static int cell(double x) {
        return (int) Math.floor(x / CELL_WIDTH);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }
}
