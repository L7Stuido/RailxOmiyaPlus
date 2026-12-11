package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.TurnoutTopology;
import com.simibubi.create.content.trains.graph.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Bounded walk through degree-two nodes, sampled once in measured world arc length. */
public final class RailRoute {
    public record Span(TrackEdge edge, double start, double end) {}
    public record Frame(Vec3 center, Vec3 right, Vec3 up, Vec3 forward, double distance) {}
    public final List<Span> spans;
    public final double length;
    public final boolean oppositeFork;
    public final double gaugeHalf;
    private final Vec3[] points, rights;
    private final double[] distances;
    private final SearchNode search;

    public RailRoute(TrackGraph graph, TrackEdge first, double limit) {
        this(graph, first, limit, true);
    }
    RailRoute(TrackGraph graph, TrackEdge first, double limit, boolean walk) {
        List<Vec3> p = new ArrayList<>(), r = new ArrayList<>();
        List<Double> d = new ArrayList<>();
        List<Span> segments = new ArrayList<>();
        Set<TrackNode> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        visited.add(first.node1);
        TrackEdge edge = first;
        double distance = 0;
        boolean fork = false;
        for (int count = 0; count < 128 && edge != null && distance < limit; count++) {
            if (edge.isInterDimensional() || edge.getLength() < 1e-4 || !visited.add(edge.node2)) break;
            double start = distance;
            int steps = Math.min(4096, Math.max(2, (int) Math.ceil(edge.getLength() * 4)));
            // Successive graph edges share a node. A Bezier endpoint uses its exact
            // position, while a straight edge can start at the quantized graph position.
            // Sampling both creates a tiny backward chord with an inverted track plane.
            for (int i = p.isEmpty() ? 0 : 1; i <= steps; i++) {
                double t = (double) i / steps;
                Vec3 point = edge.getPosition(graph, t);
                if (!p.isEmpty()) {
                    double delta = point.distanceTo(p.getLast());
                    if (delta < 1e-7) continue;
                    distance += delta;
                }
                p.add(point);
                r.add(TurnoutTopology.tangent(edge, t).cross(edge.getNormal(graph, t)).normalize());
                d.add(distance);
                if (distance >= limit + 1) break;
            }
            segments.add(new Span(edge, start, distance));
            var next = graph.getConnectionsFrom(edge.node2);
            fork = next.size() > 2;
            if (!walk || next.size() != 2 || distance >= limit) break;
            TrackEdge previous = edge;
            edge = next.values().stream().filter(e -> e.node2 != previous.node1 && !e.isInterDimensional()
                && e.getTrackMaterial() == previous.getTrackMaterial()
                && TurnoutTopology.tangent(previous, 1).dot(TurnoutTopology.tangent(e, 0)) > 0.94).findFirst().orElse(null);
        }
        if (p.size() < 2) throw new IllegalArgumentException("Degenerate track route");
        points = p.toArray(Vec3[]::new); rights = r.toArray(Vec3[]::new);
        distances = d.stream().mapToDouble(Double::doubleValue).toArray();
        spans = List.copyOf(segments); length = distance; oppositeFork = fork;
        gaugeHalf = TrackGauge.half(first.getTrackMaterial());
        search = new SearchNode(1, points.length);
    }

    RailRoute(Vec3[] points, Vec3[] rights) {
        this(points, rights, null, TrackGauge.STANDARD_HALF);
    }
    RailRoute(Vec3[] points, Vec3[] rights, double gaugeHalf) {
        this(points, rights, null, gaugeHalf);
    }
    private RailRoute(Vec3[] points, Vec3[] rights, TrackEdge source) {
        this(points, rights, source, source == null ? TrackGauge.STANDARD_HALF : TrackGauge.half(source.getTrackMaterial()));
    }
    private RailRoute(Vec3[] points, Vec3[] rights, TrackEdge source, double gaugeHalf) {
        this.points = points.clone(); this.rights = rights.clone();
        distances = new double[points.length];
        for (int i = 1; i < points.length; i++) distances[i] = distances[i - 1] + points[i].distanceTo(points[i - 1]);
        length = distances[distances.length - 1]; spans = source == null ? List.of() : List.of(new Span(source,0,length)); oppositeFork = false;
        this.gaugeHalf = gaugeHalf;
        search = new SearchNode(1, points.length);
    }
    static RailRoute section(TrackGraph graph, TrackEdge edge, double from, double to) {
        if(to-from<.01)throw new IllegalArgumentException("Degenerate track section");
        int steps=Math.max(2,(int)Math.ceil((to-from)*4));Vec3[] points=new Vec3[steps+1],rights=new Vec3[steps+1];
        for(int i=0;i<=steps;i++){double t=(from+(to-from)*i/steps)/edge.getLength();
            points[i]=edge.getPosition(graph,t);rights[i]=TurnoutTopology.tangent(edge,t).cross(edge.getNormal(graph,t)).normalize();}
        return new RailRoute(points,rights,edge);
    }
    public Frame at(double distance) {
        int i = Arrays.binarySearch(distances, distance);
        i = i < 0 ? -i - 1 : i;
        i = Math.clamp(i, 1, points.length - 1);
        return frame(i, (distance - distances[i - 1]) / (distances[i] - distances[i - 1]));
    }
    private Frame frame(int i, double t) {
        Vec3 forward = points[i].subtract(points[i - 1]).normalize();
        Vec3 right = rights[i - 1].lerp(rights[i], Math.clamp(t, 0, 1)).normalize();
        Vec3 up = right.cross(forward).normalize();
        // The interpolated lateral already carries the curve tangent. Using
        // the previous segment chord here made joins jump at sample stations.
        forward = up.cross(right).normalize();
        return new Frame(points[i - 1].lerp(points[i], t), right, up, forward,
            distances[i - 1] + t * (distances[i] - distances[i - 1]));
    }
    public Frame project(Vec3 world) {
        Search result = new Search(); search.nearest(world, result);
        return frame(result.index, result.t);
    }
    private static final class Search { double error = Double.POSITIVE_INFINITY, t; int index; }
    private final class SearchNode {
        final int from, to; final double minX, minY, minZ, maxX, maxY, maxZ;
        final SearchNode left, right;
        SearchNode(int from, int to) {
            this.from = from; this.to = to;
            double lx = Double.POSITIVE_INFINITY, ly = lx, lz = lx, hx = -lx, hy = -lx, hz = -lx;
            for (int i = from; i < to; i++) {
                Vec3 a = points[i - 1], b = points[i];
                Vec3 low = i == 1 ? a.lerp(b, -4) : a, high = i == points.length - 1 ? a.lerp(b, 5) : b;
                lx = Math.min(lx, Math.min(low.x, high.x)); ly = Math.min(ly, Math.min(low.y, high.y)); lz = Math.min(lz, Math.min(low.z, high.z));
                hx = Math.max(hx, Math.max(low.x, high.x)); hy = Math.max(hy, Math.max(low.y, high.y)); hz = Math.max(hz, Math.max(low.z, high.z));
            }
            minX = lx; minY = ly; minZ = lz; maxX = hx; maxY = hy; maxZ = hz;
            int mid = (from + to) / 2;
            left = to - from > 8 ? new SearchNode(from, mid) : null; right = left == null ? null : new SearchNode(mid, to);
        }
        double bound(Vec3 p) {
            double x = Math.max(0, Math.max(minX - p.x, p.x - maxX)), y = Math.max(0, Math.max(minY - p.y, p.y - maxY)), z = Math.max(0, Math.max(minZ - p.z, p.z - maxZ));
            return x * x + y * y + z * z;
        }
        void nearest(Vec3 p, Search best) {
            if (bound(p) > best.error) return;
            if (left != null) {
                if (left.bound(p) <= right.bound(p)) { left.nearest(p, best); right.nearest(p, best); }
                else { right.nearest(p, best); left.nearest(p, best); }
                return;
            }
            for (int i = from; i < to; i++) {
                Vec3 a = points[i - 1], b = points[i]; double x = b.x - a.x, y = b.y - a.y, z = b.z - a.z;
                double t = Math.clamp(((p.x - a.x) * x + (p.y - a.y) * y + (p.z - a.z) * z) / (x*x + y*y + z*z), i == 1 ? -4 : 0, i == points.length - 1 ? 5 : 1);
                double dx = a.x + t*x - p.x, dy = a.y + t*y - p.y, dz = a.z + t*z - p.z, error = dx*dx + dy*dy + dz*dz;
                if (error < best.error || error == best.error && i < best.index) { best.error = error; best.index = i; best.t = t; }
            }
        }
    }
    public Vec3 rail(double distance, int side) {
        Frame f = at(distance);
        return f.center.add(f.right.scale(side * gaugeHalf));
    }
    public boolean valid(TrackGraph graph) {
        return spans.stream().allMatch(s -> graph.getConnectionsFrom(s.edge.node1) != null
            && graph.getConnectionsFrom(s.edge.node1).get(s.edge.node2) == s.edge);
    }
    void fingerprint(java.io.DataOutput out)throws java.io.IOException{
        out.writeDouble(gaugeHalf);out.writeBoolean(oppositeFork);out.writeInt(points.length);
        for(int i=0;i<points.length;i++){GeometryCodec.vector(out,points[i]);GeometryCodec.vector(out,rights[i]);out.writeDouble(distances[i]);}
    }
}
