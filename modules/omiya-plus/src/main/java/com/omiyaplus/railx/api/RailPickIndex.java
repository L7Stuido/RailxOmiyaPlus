package com.omiyaplus.railx.api;

import com.omiyaplus.railx.switches.SlipRegistry;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import java.util.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Lazily built on the owning graph. No world or graph references in static caches. */
public final class RailPickIndex {
    public interface Owner {
        RailPickIndex omiya$railPickIndex();
    }

    static final int RADIUS = 4;
    private record Candidate(TrackEdge edge, AABB bounds) {}
    private final Map<Long, List<Candidate>> cells = new HashMap<>();
    private final List<Candidate> longEdges = new ArrayList<>();
    private ResourceKey<Level> dimension;
    private Object layout;

    private static int cell(double pos) {
        return (int) Math.floor(pos / 16);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    static boolean usable(TrackEdge edge, ResourceKey<Level> dimension) {
        return edge != null && !edge.isInterDimensional()
                && dimension.equals(edge.node1.getLocation().getDimension())
                && dimension.equals(edge.node2.getLocation().getDimension())
                && (edge.getTrackMaterial() == null || !edge.getTrackMaterial().id.toString().equals("railxomiyaplus:platform"))
                && edge.getLength() > 1e-5;
    }

    private void insert(TrackGraph graph, TrackEdge edge) {
        var bounds = edge.isTurn() ? edge.getTurn().getBounds()
                : new AABB(edge.getPosition(graph, 0), edge.getPosition(graph, 1));
        var box = bounds.inflate(RADIUS + 1e-5);
        var item = new Candidate(edge, box);
        int x0 = cell(box.minX), x1 = cell(box.maxX), z0 = cell(box.minZ), z1 = cell(box.maxZ);
        if ((long) (x1 - x0 + 1) * (z1 - z0 + 1) > 256) {
            longEdges.add(item);
            return;
        }
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                cells.computeIfAbsent(key(x, z), ignored -> new ArrayList<>()).add(item);
            }
        }
    }

    List<TrackEdge> nearby(TrackGraph graph, ResourceKey<Level> world, boolean client, Vec3 click) {
        Object current = SlipRegistry.snapshot(world.location().toString(), client);
        if (dimension != world || layout != current) {
            dimension = null;
            cells.clear();
            longEdges.clear();
            for (var location : graph.getNodes()) {
                if (!world.equals(location.getDimension())) continue;
                var node = graph.locateNode(location);
                if (node == null) continue;
                for (var edge : graph.getConnectionsFrom(node).values()) {
                    if (edge.node1.getNetId() >= edge.node2.getNetId() || !usable(edge, world)) continue;
                    if (graph.getConnectionsFrom(edge.node2).get(node) != null) insert(graph, edge);
                }
            }
            dimension = world;
            layout = current;
        }
        List<Candidate> bucket = cells.getOrDefault(key(cell(click.x), cell(click.z)), List.of());
        if (bucket.isEmpty() && longEdges.isEmpty()) return List.of();
        List<TrackEdge> result = new ArrayList<>();
        for (var entry : bucket) if (entry.bounds.contains(click)) result.add(entry.edge);
        for (var entry : longEdges) if (entry.bounds.contains(click)) result.add(entry.edge);
        return result;
    }
}
