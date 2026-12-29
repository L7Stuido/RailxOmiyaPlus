package com.omiyaplus.railx.performance;

import com.omiyaplus.railx.switches.SlipCurve;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class CurveIntersectionTest {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 X = new Vec3(1, 0, 0);
    private int serial;

    private TrackNode node(Vec3 p) {
        return new TrackNode(new TrackNodeLocation(p).in(Level.OVERWORLD), ++serial, UP);
    }

    private static Vec3 point(double x, double z) {
        return new Vec3(x, 80, z);
    }

    private TrackEdge curve(Vec3 a, Vec3 b) {
        var c = new BezierConnection(Couple.create(BlockPos.containing(a), BlockPos.containing(b)),
                Couple.create(a, b), Couple.create(X, X.scale(-1)), Couple.create(UP, UP), true, false, null);
        return new TrackEdge(node(a), node(b), c, null);
    }

    private TrackEdge reverse(TrackEdge edge) {
        return new TrackEdge(edge.node2, edge.node1, edge.getTurn().secondary(), null);
    }

    private static int compare(TrackEdge a, TrackEdge b) {
        var expected = a.getIntersection(a.node1, a.node2, b, b.node1, b.node2);
        var actual = CurveIntersectionSolver.intersect(a, b, null);
        assertNotNull(actual);
        assertEquals(expected.size(), actual.size());
        var it = actual.iterator();
        for (double[] hit : expected) assertArrayEquals(hit, it.next());
        return actual.size();
    }

    @Test void distancesAndOrderMatchCreateInBothDirections() {
        var random = new Random(20261228);
        for (int i = 0; i < 100; i++) {
            double x = i % 2 == 0 ? 19180 : -18480;
            double length = random.nextDouble(3, 90);
            var a = curve(point(x, 0), point(x + length, random.nextDouble(-10, 10)));
            var b = curve(point(x, random.nextDouble(-10, 10)), point(x + length, random.nextDouble(-10, 10)));
            compare(a, b);
            compare(reverse(b), reverse(a));
        }
        var flat = curve(point(-8, 0), point(8, 0));
        compare(flat, curve(point(8, 0), point(12, 4)));
        compare(flat, curve(point(-8, 0), point(8, 0).add(0, 1, 0)));
        assertNull(CurveIntersectionSolver.intersect(flat, new TrackEdge(flat.node1, flat.node2, null, null), null));
    }

    @Test void slipHasMultipleHitsAndAnExtraPartialSegment() {
        List<Vec3> points = new ArrayList<>();
        for (int i = 0; i <= 90; i++) points.add(point(i, 2 * Math.sin(i * Math.PI / 10)));
        var slip = new SlipCurve(points, Collections.nCopies(points.size(), X), UP, 25, 1, 2);
        var a = points.getFirst();
        var b = points.getLast();
        var c = new BezierConnection(Couple.create(BlockPos.containing(a), BlockPos.containing(b)),
                Couple.create(a, b), Couple.create(X, X.scale(-1)), Couple.create(UP, UP), true, false, null) {
            @Override public double getLength() { return slip.length; }
            @Override public int getSegmentCount() { return slip.segments(); }
            @Override public AABB getBounds() { return slip.bounds; }
            @Override public Vec3 getPosition(double t) { return slip.position(t); }
        };
        var route = new TrackEdge(node(a), node(b), c, null);
        var other = curve(point(0, 1), point(90, 1));
        assertTrue(compare(route, other) > 2);
        compare(other, route);
    }

    @Test void longCurvesUseFewExactTestsAndRetainHitsAcrossPages() {
        var a = curve(point(-128, 0), point(128, 32));
        var b = curve(point(-128, 32), point(128, 0));
        try (var rebuild = new RailRebuild(Level.OVERWORLD, BlockPos.ZERO)) {
            var hits = CurveIntersectionSolver.intersect(a, b, rebuild);
            assertEquals(1, hits.size());
            assertTrue(rebuild.exactTests > 0 && rebuild.exactTests < 32);
        }
        assertNull(RailRebuild.current());
        var longCurve = curve(point(-32768, 0), point(32, 0));
        assertTrue(longCurve.getTurn().getSegmentCount() > 65536);
        assertTrue(compare(curve(point(-4, -2), point(4, 2)), longCurve) > 0);
    }

    @Test void indexFindsDistantOriginsAndObservesEditsWithinARebuild() {
        var graph = new TrackGraph();
        var nodes = new ArrayList<TrackNode>();
        for (int i = 0; i < 150; i++) nodes.add(node(point(4000 + i, 0)));
        var crossing = reverse(curve(point(-128, 32), point(128, -32)));
        nodes.add(crossing.node1);
        nodes.add(crossing.node2);
        nodes.forEach(graph::addNode);
        graph.putConnection(crossing.node1, crossing.node2, crossing);
        var query = curve(point(-8, -4), point(8, 4));
        try (var rebuild = new RailRebuild(Level.OVERWORLD, BlockPos.ZERO)) {
            for (int i = 0; i < 3; i++) rebuild.connecting();
            assertEquals(List.of(crossing.node1), List.copyOf(rebuild.candidates(graph, nodes, query)));
            var changed = nodes.getFirst();
            graph.putConnection(changed, crossing.node2, new TrackEdge(changed, crossing.node2, null, null));
            rebuild.changed(graph, changed);
            assertTrue(rebuild.candidates(graph, nodes, query).contains(changed));
            try (var nested = new RailRebuild(Level.OVERWORLD, BlockPos.ZERO)) {
                assertSame(nested, RailRebuild.current());
                graph.disconnectNodes(crossing.node1, crossing.node2);
            }
            assertSame(rebuild, RailRebuild.current());
            assertFalse(rebuild.candidates(graph, nodes, query).contains(crossing.node1));
        }
        assertNull(RailRebuild.current());
    }
}
