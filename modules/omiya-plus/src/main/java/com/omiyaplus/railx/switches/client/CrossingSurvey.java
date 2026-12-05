package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.TurnoutIds;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.TrackMaterial;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.*;
import java.util.*;

/** Tick-budgeted broad/narrow phase, independent of fork nodes or shared graph membership. */
final class CrossingSurvey {
    record Edge(String id, TrackGraph graph, TrackEdge edge, double from, double to) {
        Edge(String id, TrackGraph graph, TrackEdge edge) { this(id,graph,edge,0,edge==null?0:edge.getLength()); }
    }
    record Segment(Edge source, Vec3 a, Vec3 b, double from, double to) {
        Segment(Edge source, Vec3 a, Vec3 b) { this(source,a,b,0,1); }
    }
    private final Map<String, Edge> candidates = new LinkedHashMap<>(), hits = new LinkedHashMap<>();
    private final Index index = new Index(this::found);
    private Vec3 camera;
    void offer(TrackGraph graph, TrackEdge edge, Vec3 camera) {
        this.camera = camera;
        if (edge.isInterDimensional() || edge.getLength() < .01 || !TrackGauge.supported(edge.getTrackMaterial())) return;
        AABB box = edge.isTurn() ? edge.getTurn().getBounds() : new AABB(edge.getPosition(graph, 0), edge.getPosition(graph, 1)).inflate(1.5);
        if (box.distanceToSqr(camera) > 192 * 192) return;
        String id = "crossing:" + TurnoutIds.edge(edge);
        if (TurnoutIds.node(edge.node1.getLocation()).compareTo(TurnoutIds.node(edge.node2.getLocation())) > 0) return;
        candidates.putIfAbsent(id, new Edge(id, graph, edge));
    }
    void begin() {
        var edges = candidates.values().iterator();
        index.begin(new Iterator<>() {
            Edge current; int sample, count; Vec3 previous;
            public boolean hasNext() { return sample < count || edges.hasNext(); }
            public Segment next() {
                if (sample == count) {
                    current = edges.next(); sample = 0;
                    count = Math.clamp((int)Math.ceil(current.edge.getLength()), 2, 2048);
                    previous = current.edge.getPosition(current.graph, 0);
                }
                Vec3 point = current.edge.getPosition(current.graph, (double)++sample / count);
                var result = new Segment(current, previous, point, current.edge.getLength()*(sample-1)/count, current.edge.getLength()*sample/count); previous = point; return result;
            }
        });
    }
    boolean step() { return index.step(512); }
    private void found(Segment first, Segment second) {
        var a = first.source.edge; var b = second.source.edge;
        TrackNode shared = a.node1 == b.node1 || a.node1 == b.node2 ? a.node1 : a.node2 == b.node1 || a.node2 == b.node2 ? a.node2 : null;
        // A simple corner or turnout toe is not an independent diamond.
        if (shared != null && first.source.graph.getConnectionsFrom(shared).size() < 4) return;
        double t = parameter(first.a, first.b, second.a, second.b);
        if (camera != null && first.a.lerp(first.b,t).distanceToSqr(camera) > 192*192) return;
        register(first, t); register(second, parameter(second.a,second.b,first.a,first.b));
    }
    private void register(Segment segment, double parameter) {
        double distance = segment.from + (segment.to-segment.from)*parameter;
        var edge = segment.source; var window = window(distance,edge.edge.getLength());
        String id = edge.id + ":zone:" + (int)Math.floor(distance/64);
        hits.putIfAbsent(id,new Edge(id,edge.graph,edge.edge,window[0],window[1]));
    }
    static double[] window(double distance,double length) {
        double center = Math.floor(distance/64)*64+32;
        return new double[]{Math.max(0,center-64),Math.min(length,center+64)};
    }
    private static double parameter(Vec3 a,Vec3 b,Vec3 c,Vec3 d) {
        Vec3 u=b.subtract(a),v=d.subtract(c),delta=c.subtract(a);
        return Math.clamp((delta.x*v.z-delta.z*v.x)/(u.x*v.z-u.z*v.x),0,1);
    }
    /** Resumable even inside a dense cell: each operation examines at most one pair. */
    static final class Index {
        private final Map<Long,List<Segment>> cells = new HashMap<>();
        private final java.util.function.BiConsumer<Segment,Segment> found;
        private Iterator<Segment> pending = Collections.emptyIterator();
        private Iterator<BlockPos> positions = Collections.emptyIterator();
        private final Set<Segment> checked = new HashSet<>();
        private Segment current; private List<Segment> bucket; private int compared;
        Index(java.util.function.BiConsumer<Segment,Segment> found) { this.found = found; }
        void begin(Iterator<Segment> pending) { this.pending = pending; }
        boolean step(int maxOperations) {
            long deadline = System.nanoTime() + 1_000_000;
            for (int op = 0; op < maxOperations; op++) {
                if (System.nanoTime() >= deadline) return false;
                if (bucket != null) {
                    if (compared < bucket.size()) {
                        var other = bucket.get(compared++);
                        if (other.source != current.source && checked.add(other) && crosses(current.a,current.b,other.a,other.b)) found.accept(current,other);
                    } else { bucket.add(current); bucket = null; }
                } else if (positions.hasNext()) {
                    bucket = cells.computeIfAbsent(positions.next().asLong(), k -> new ArrayList<>()); compared = 0;
                } else {
                    if (!pending.hasNext()) return true;
                    current = pending.next(); checked.clear();
                    AABB box = new AABB(current.a,current.b).inflate(.1);
                    positions = BlockPos.betweenClosed(BlockPos.containing(box.minX/4,box.minY/4,box.minZ/4),
                        BlockPos.containing(box.maxX/4,box.maxY/4,box.maxZ/4)).iterator();
                }
            }
            return false;
        }
    }
    Collection<Edge> hits() { return hits.values(); }
    static boolean crosses(Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        Vec3 u = b.subtract(a), v = d.subtract(c), delta = c.subtract(a);
        double den = u.x * v.z - u.z * v.x;
        if (Math.abs(den) < .035 * u.length() * v.length()) return false;
        double t = (delta.x * v.z - delta.z * v.x) / den, q = (delta.x * u.z - delta.z * u.x) / den;
        return t >= -1e-6 && t <= 1.000001 && q >= -1e-6 && q <= 1.000001 && a.lerp(b, t).distanceToSqr(c.lerp(d, q)) < .01;
    }
}
