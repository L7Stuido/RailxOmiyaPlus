package com.omiyaplus.railx.switches;

import com.simibubi.create.content.trains.graph.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Geometry discovery deliberately ignores controller locks: a locked turnout still exists. */
public final class TurnoutTopology {
    private TurnoutTopology() {}
    public record Fork(String id, TrackGraph graph, TrackNode node, TrackEdge first, TrackEdge second) {}
    public static List<Fork> forks(TrackGraph graph, TrackNode node) {
        var edges = new ArrayList<>(graph.getConnectionsFrom(node).values());
        if (edges.size() < 3) return List.of();
        edges.removeIf(e -> e.isInterDimensional() || e.getLength() < 0.01
            || (e.getTrackMaterial()!=null&&e.getTrackMaterial().id.toString().equals("railxomiyaplus:platform")));
        edges.sort(Comparator.comparing(TurnoutIds::edge));
        List<Fork> result = new ArrayList<>();
        for (int i = 0; i < edges.size(); i++) for (int j = i + 1; j < edges.size(); j++) {
            TrackEdge a = edges.get(i), b = edges.get(j);
            Vec3 da = tangent(a, 0), db = tangent(b, 0);
            if (da.dot(db) < 0.53) continue;
            boolean hasApproach = edges.stream().anyMatch(e -> e != a && e != b
                && tangent(e, 0).dot(da) < -0.875 && tangent(e, 0).dot(db) < -0.875);
            if (!hasApproach) continue;
            result.add(new Fork(TurnoutIds.node(node.getLocation()) + "#" + TurnoutIds.route(TurnoutIds.edge(a), TurnoutIds.edge(b)), graph, node, a, b));
        }
        return result;
    }
    public static Vec3 tangent(TrackEdge edge, double t) {
        double step = Math.min(0.01, 0.1 / Math.max(0.1, edge.getLength()));
        return edge.getPosition(null, Math.min(1, t + step)).subtract(edge.getPosition(null, Math.max(0, t - step))).normalize();
    }
}
