package com.omiyaplus.railx.api;

import com.omiyaplus.railx.switches.TurnoutIds;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import java.util.Arrays;
import net.minecraft.world.phys.Vec3;

/** Per-request arc length table. Create's Bezier parameter is not proportional to metres. */
final class RailGeometry {
    final TrackGraph graph;
    final TrackEdge edge;
    final String id;
    final double length;
    private final Vec3 start;
    private final Vec3 end;
    private final double[] metres;
    private final int divisions;

    RailGeometry(TrackGraph graph, TrackEdge edge) {
        this.graph = graph;
        this.edge = edge;
        id = TurnoutIds.edge(edge);
        start = edge.getPosition(graph, 0);
        end = edge.getPosition(graph, 1);
        if (edge.isTurn()) {
            divisions = Math.clamp((int) Math.ceil(edge.getLength() * 8), 16, 32768);
            metres = new double[divisions + 1];
            Vec3 previous = start;
            for (int i = 1; i <= divisions; i++) {
                Vec3 p = edge.getPosition(graph, (double) i / divisions);
                metres[i] = metres[i - 1] + p.distanceTo(previous);
                previous = p;
            }
            length = metres[divisions];
        } else {
            divisions = 1;
            metres = null;
            length = start.distanceTo(end);
        }
        if (!Double.isFinite(length) || length < 1e-5) throw new IllegalArgumentException("轨道长度无效");
    }

    Vec3 position(double t) {
        return metres == null ? start.lerp(end, t) : edge.getPosition(graph, t);
    }

    Vec3 tangent(double t) {
        if (metres == null) return end.subtract(start).normalize();
        double step = Math.min(.001, .01 / length);
        return position(Math.min(1, t + step)).subtract(position(Math.max(0, t - step))).normalize();
    }

    Vec3 up(double t, Vec3 forward) {
        Vec3 normal = edge.getNormal(graph, t);
        Vec3 up = normal.subtract(forward.scale(normal.dot(forward))).normalize();
        if (!(forward.lengthSqr() > .99 && up.lengthSqr() > .99)) throw new IllegalArgumentException("轨道方向或法向无效");
        return up.y < 0 ? up.scale(-1) : up;
    }

    double project(Vec3 click) {
        if (metres == null) return Math.clamp(click.subtract(start).dot(end.subtract(start)) / (length * length), 0, 1);
        int closest = 0;
        double best = start.distanceToSqr(click);
        for (int i = 1; i <= divisions; i++) {
            double distance = position((double) i / divisions).distanceToSqr(click);
            if (distance < best) {
                best = distance;
                closest = i;
            }
        }
        double lo = (double) Math.max(0, closest - 1) / divisions;
        double hi = (double) Math.min(divisions, closest + 1) / divisions;
        for (int i = 0; i < 24; i++) {
            double a = (2 * lo + hi) / 3, b = (lo + 2 * hi) / 3;
            if (position(a).distanceToSqr(click) < position(b).distanceToSqr(click)) hi = b;
            else lo = a;
        }
        double refined = (lo + hi) * .5;
        return position(refined).distanceToSqr(click) < best ? refined : (double) closest / divisions;
    }

    double distance(double t) {
        if (metres == null) return t * length;
        double index = t * divisions;
        int i = Math.min(divisions - 1, (int) index);
        return metres[i] + (index - i) * (metres[i + 1] - metres[i]);
    }

    double parameter(double distance) {
        if (distance <= 0) return 0;
        if (distance >= length) return 1;
        if (metres == null) return distance / length;
        int index = Arrays.binarySearch(metres, distance);
        if (index >= 0) return (double) index / divisions;
        int i = -index - 2;
        double fraction = (distance - metres[i]) / (metres[i + 1] - metres[i]);
        return (i + fraction) / divisions;
    }
}
