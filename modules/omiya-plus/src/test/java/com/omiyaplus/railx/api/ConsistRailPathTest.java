package com.omiyaplus.railx.api;

import com.google.gson.*;
import com.omiyaplus.railx.switches.*;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.BezierConnection;
import java.util.*;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConsistRailPathTest {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 X = new Vec3(1, 0, 0);
    private static final Vec3 Z = new Vec3(0, 0, 1);
    private final TrackGraph graph = new TrackGraph();
    private int serial;

    private TrackNode node(double x, double y, double z) {
        var location = new TrackNodeLocation(x, y, z).in(Level.OVERWORLD);
        location.yOffsetPixels = (int) Math.round((y - Math.floor(y)) * 16);
        var node = new TrackNode(location, ++serial, UP);
        graph.addNode(node);
        return node;
    }

    private TrackEdge join(TrackNode a, TrackNode b, BezierConnection turn) {
        var edge = new TrackEdge(a, b, turn, null);
        assertTrue(graph.putConnection(a, b, edge));
        assertTrue(graph.putConnection(b, a, new TrackEdge(b, a, turn == null ? null : turn.secondary(), null)));
        return edge;
    }

    private JsonObject query(Vec3 click, Vec3 heading, double... distances) {
        return query(true, click, heading, distances);
    }

    private JsonObject query(boolean client, Vec3 click, Vec3 heading, double... distances) {
        var json = new Gson().toJson(Map.of("x", click.x, "y", click.y, "z", click.z,
                "dx", heading.x, "dz", heading.z, "distances", distances));
        return JsonParser.parseString(ConsistRailPath.sample(Level.OVERWORLD, List.of(graph), client, json)).getAsJsonObject();
    }

    private static Vec3 vector(JsonElement point, String prefix) {
        var p = point.getAsJsonObject();
        return new Vec3(p.get(prefix + "x").getAsDouble(), p.get(prefix + "y").getAsDouble(), p.get(prefix + "z").getAsDouble());
    }

    private static JsonArray success(JsonObject result) {
        assertTrue(result.get("ok").getAsBoolean(), result::toString);
        var points = result.getAsJsonArray("points");
        for (var point : points) {
            var d = vector(point, "d");
            var u = vector(point, "u");
            assertEquals(1, d.length(), 1e-7);
            assertEquals(1, u.length(), 1e-7);
            assertEquals(0, d.dot(u), 1e-7);
            assertTrue(u.y > 0);
        }
        return points;
    }

    private static void fails(JsonObject result) {
        assertFalse(result.get("ok").getAsBoolean(), result::toString);
        assertFalse(result.has("points"));
        assertFalse(result.get("error").getAsString().isBlank());
    }

    @Test void eightCarBp101BothHeadingsAndUnorderedDistances() {
        TrackNode previous = node(1804.5, -34, -200);
        for (int z = -180; z <= 200; z += 20) {
            var next = node(1804.5, -34, z);
            join(previous, next, null);
            previous = next;
        }
        double[] offsets = new double[19];
        offsets[0] = 3.785125;
        offsets[1] = 0;
        offsets[2] = -16;
        for (int car = 0; car < 8; car++) {
            offsets[3 + 2 * car] = -23.57025 * car;
            offsets[4 + 2 * car] = offsets[3 + 2 * car] - 16;
        }
        for (int sign : new int[]{1, -1}) {
            var points = success(query(new Vec3(1804.84, -33.8, 0), Z.scale(sign), offsets));
            assertEquals(offsets.length, points.size());
            for (int i = 0; i < offsets.length; i++) {
                var position = vector(points.get(i), "");
                assertEquals(1804.5, position.x, 1e-8);
                assertEquals(-33.1875, position.y + 13d / 16, 1e-8);
                assertEquals(sign * offsets[i], position.z, 1e-7);
                assertEquals(sign, vector(points.get(i), "d").z, 1e-8);
            }
        }
    }

    @Test void gradeAndHeightOffsetAreProjectedInThreeDimensions() {
        var a = node(-10, 1.25, 0);
        var b = node(10, 3.25, 0);
        join(a, b, null);
        join(node(-10, 3, 0), node(10, 5, 0), null);
        var points = success(query(new Vec3(0, 2.25, .25), X, -Math.sqrt(101), 0, Math.sqrt(101)));
        assertEquals(1.25, vector(points.get(0), "").y, 1e-6);
        assertEquals(3.25, vector(points.get(2), "").y, 1e-6);
        assertEquals(1 / Math.sqrt(101), vector(points.get(1), "d").y, 1e-6);
        assertEquals(4, vector(success(query(new Vec3(0, 4, 0), X, 0)).get(0), "").y, 1e-6);
    }

    @Test void curvedArcWithCantAndBothStraightApproaches() {
        var a = node(0, 0, 0);
        var b = node(16, 0, 16);
        var turn = new BezierConnection(Couple.create(BlockPos.ZERO, new BlockPos(16, 0, 16)),
                Couple.create(Vec3.ZERO, new Vec3(16, 0, 16)), Couple.create(X, Z.scale(-1)),
                Couple.create(new Vec3(0, 1, .1).normalize(), new Vec3(-.1, 1, 0).normalize()), true, false, null);
        var edge = join(a, b, turn);
        join(node(-12, 0, 0), a, null);
        join(b, node(16, 0, 28), null);
        Vec3 click = edge.getPosition(graph, .37);
        double before = 0, after = 0;
        for (int i = 1; i <= 10000; i++) {
            double step = turn.getPosition(i / 10000d).distanceTo(turn.getPosition((i - 1) / 10000d));
            if (i <= 3700) before += step;
            else after += step;
        }
        var points = success(query(click, X, 0, -before - 3, after + 5));
        assertEquals(0, vector(points.get(0), "").distanceTo(click), .001);
        assertEquals(-3, vector(points.get(1), "").x, .001);
        assertEquals(21, vector(points.get(2), "").z, .001);
        assertTrue(vector(points.get(0), "u").y < .9999);
        var reversed = success(query(click, X.scale(-1), 0, before + 3, -after - 5));
        for (int i = 0; i < 3; i++) {
            assertEquals(0, vector(points.get(i), "").distanceTo(vector(reversed.get(i), "")), .001);
            assertEquals(-1, vector(points.get(i), "d").dot(vector(reversed.get(i), "d")), 1e-5);
            assertEquals(points.get(i).getAsJsonObject().get("edge"), reversed.get(i).getAsJsonObject().get("edge"));
        }
    }

    @Test void ambiguousSwitchRequiresLiveSelectionEvenAtTheToe() {
        var a = node(-10, 0, 0);
        var b = node(0, 0, 0);
        var approach = join(a, b, null);
        join(b, node(10, 0, 0), null);
        var branch = join(b, node(10, 0, 2), null);
        var route = TurnoutIds.route(TurnoutIds.edge(approach), TurnoutIds.edge(branch));
        String key = TurnoutIds.node(b.getLocation());
        TurnoutStateInbox.clear();
        try {
            fails(query(Vec3.ZERO, X, 2));
            fails(query(X.scale(-1), X, 0, 3));
            for (int revision = 1; revision <= 3; revision++) {
                var state = new TurnoutState(revision == 1 ? "" : route, List.of(),
                        revision == 3 ? List.of(TurnoutIds.edge(branch)) : List.of(), route);
                TurnoutStateInbox.receive("minecraft:overworld", revision, 0, 1, Map.of(key, state));
                var result = query(Vec3.ZERO, X, 4, -5);
                if (revision != 2) fails(result);
                else {
                    var points = success(result);
                    assertEquals(TurnoutIds.edge(branch), points.get(0).getAsJsonObject().get("edge").getAsString());
                    assertEquals(-5, vector(points.get(1), "").x, 1e-8);
                    assertTrue(vector(points.get(0), "").z > .7);
                }
            }
        } finally {
            TurnoutStateInbox.clear();
        }
    }

    @Test void serverRechecksCurrentExitInBothDirections() {
        var stem = node(-10, 0, 0);
        var toe = node(0, 0, 0);
        var straight = node(10, 0, 0);
        var branch = node(10, 0, 2);
        // Like Steam 'n' Rails, the switch restricts only the outgoing side.
        class SwitchEdge extends TrackEdge {
            TrackNode allowed = straight;
            SwitchEdge() { super(stem, toe, null, null); }
            @Override public boolean canTravelTo(TrackEdge edge) {
                return edge.node2 == allowed && super.canTravelTo(edge);
            }
        }
        var route = new SwitchEdge();
        assertTrue(graph.putConnection(stem, toe, route));
        assertTrue(graph.putConnection(toe, stem, new TrackEdge(toe, stem, null, null)));
        var main = join(toe, straight, null);
        var side = join(toe, branch, null);
        Vec3 start = new Vec3(-5, 0, 0);
        Vec3 end = new Vec3(5, 0, 1);
        var first = success(query(false, start, X, 9)).get(0);
        assertEquals(TurnoutIds.edge(main), first.getAsJsonObject().get("edge").getAsString());
        fails(query(false, end, X, -9));
        route.allowed = branch;
        var second = success(query(false, start, X, 9)).get(0);
        assertEquals(TurnoutIds.edge(side), second.getAsJsonObject().get("edge").getAsString());
        assertTrue(vector(success(query(false, end, X, -9)).get(0), "").x < 0);
        fails(query(false, X.scale(5), X, -9));
    }

    @Test void broadsidePickSnapsWithinFourBlocksAndReversesOnBothSides() {
        join(node(-20, 0, 14), node(20, 0, 14), null);
        for (boolean client : new boolean[]{true, false}) {
            var click = new Vec3(0, 0, 18);
            var forward = success(query(client, click, Z, 0, 5));
            var reverse = success(query(client, click, Z.scale(-1), 0, 5));
            assertEquals(14, vector(forward.get(0), "").z, 1e-7);
            assertEquals(-5, vector(forward.get(1), "").x, 1e-7);
            assertEquals(5, vector(reverse.get(1), "").x, 1e-7);
            fails(query(client, click.add(0, 0, .01), Z, 0));
        }
    }

    @Test void invalidRequestsAndParallelTracksNeverProducePartialPlacements() {
        join(node(-10, 0, 1), node(10, 0, 1), null);
        join(node(-10, 0, -1), node(10, 0, -1), null);
        fails(query(Vec3.ZERO, X, 1));
        fails(query(Z, X, 0, 11));
        fails(query(Z, X, -11));
        fails(query(Z, Vec3.ZERO, 0));
        fails(query(Z, X));
        assertEquals(1, vector(success(query(Z.scale(4), X, 0)).get(0), "").z, 1e-7);
        fails(query(Z.scale(6), X, 0));
        for (String input : List.of("null", "{", "{}", "{x:1,y:0,z:0,dx:1,dz:0,distances:[1e999]}"))
            fails(JsonParser.parseString(ConsistRailPath.sample(Level.OVERWORLD, List.of(graph), false, input)).getAsJsonObject());
    }
}
