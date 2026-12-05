package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.BladeAnimation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutGeometryV2Test {
    private static RailRoute route(double length, double offset) {
        int steps = (int) (length * 8);
        Vec3[] points = new Vec3[steps + 1], rights = new Vec3[steps + 1];
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            points[i] = new Vec3(t * length, 0, offset * t * t);
            rights[i] = new Vec3(1, 0, 2 * offset * t / length).normalize().cross(new Vec3(0, 1, 0));
        }
        return new RailRoute(points, rights);
    }
    @Test void longTurnoutBladesScaleWithFrogDistanceAndMirror() {
        var shortOne = TurnoutDimensions.solve(route(16, 0), route(16, 4), .13, .14, .62);
        var longOne = TurnoutDimensions.solve(route(64, 0), route(64, 4), .13, .14, .62);
        var mirrored = TurnoutDimensions.solve(route(64, 0), route(64, -4), .13, .14, .62);
        assertNotNull(shortOne); assertNotNull(longOne); assertNotNull(mirrored);
        assertTrue(longOne.bladeLength() > shortOne.bladeLength() * 3.5);
        assertTrue(longOne.bladeLength() > 6);
        assertEquals(longOne.bladeLength(), mirrored.bladeLength(), .01);
        assertEquals(-longOne.side(), mirrored.side());
    }
    @Test void openFlangeChannelIsContinuousUntilTheFixedHeel() {
        for (int mirror : new int[] {-1, 1}) {
            var a = route(48, 0); var b = route(48, 4 * mirror);
            var dimensions = TurnoutDimensions.solve(a, b, .13, .14, .62);
            assertNotNull(dimensions);
            for (int branch = 0; branch < 2; branch++) {
                var own = branch == 0 ? a : b; var sibling = branch == 0 ? b : a;
                var path = new BladePath(own, sibling, dimensions.bladeLength(), mirror * (branch == 0 ? 1 : -1), .13, .14, .16);
                for (double s = 0; s < path.length; s += .05) {
                    var f = own.at(s); Vec3 center = own.rail(s, path.side);
                    var motion = path.motion(center);
                    double inset = center.subtract(motion.closed()).dot(f.right()) * path.side;
                    double opening = motion.openDirection().length() * path.throwDistance;
                    double separation = Math.abs(sibling.project(f.center()).center().subtract(f.center()).dot(f.right()));
                    double taper = .06 + .94 * BladeAnimation.smooth(s / (path.length * .75));
                    assertTrue(separation + inset + opening - .13 * (1 + taper) >= .14 - 2e-3, "flange gap at " + s);
                }
                Vec3 heel = own.rail(path.length, path.side);
                assertEquals(0, path.motion(heel).closed().distanceTo(heel), .001);
                assertTrue(path.motion(heel).openDirection().length() < .001);
            }
        }
    }
    @Test void twoEndsOnOneRailPreserveMiddleAndBothReplacementIntervals() {
        var route = route(12, 0);
        var left = new BladePath(route, null, 4, 1, .13, .14, .2);
        var reversed = new RailRoute(new Vec3[] {new Vec3(12, 0, 0), Vec3.ZERO}, new Vec3[] {new Vec3(0, 0, -1), new Vec3(0, 0, -1)});
        var right = new BladePath(reversed, null, 4, -1, .13, .14, .2);
        var first = new BladeMesh(); var second = new BladeMesh();
        var polygon = rectangle(0, 12, .85, 1.08);
        var pieces = RailRule.partition(polygon, List.of(new RailRule(left, 0, 4, first, true, List.of()), new RailRule(right, 0, 4, second, true, List.of())), true, null);
        assertFalse(first.isEmpty()); assertFalse(second.isEmpty());
        assertEquals(4 * .23, pieces.stream().mapToDouble(TurnoutGeometryV2Test::area).sum(), 1e-6);
        for (var p : pieces) for (var v : p) assertTrue(v.position().x >= 4 - 1e-9 && v.position().x <= 8 + 1e-9);
    }
    @Test void flangeSubtractionLeavesExactOpenChannelAndPreservesBothSides() {
        var cut = new FlangeCut(Vec3.ZERO, new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), 2, -.1, .1);
        var result = cut.subtract(rectangle(-1, 1, -1, 1));
        assertEquals(3.6, result.stream().mapToDouble(TurnoutGeometryV2Test::area).sum(), 1e-9);
        for (var polygon : result) {
            double centroid = polygon.stream().mapToDouble(v -> v.position().z).average().orElseThrow();
            assertTrue(Math.abs(centroid) >= .1);
        }
    }
    private static List<BladeMesh.Vertex> rectangle(double a, double b, double c, double d) {
        return List.of(new Vec3(a, .3, c), new Vec3(a, .3, d), new Vec3(b, .3, d), new Vec3(b, .3, c)).stream()
            .map(v -> new BladeMesh.Vertex(v, new int[8])).toList();
    }
    private static double area(List<BladeMesh.Vertex> polygon) {
        double result = 0;
        for (int i = 1; i + 1 < polygon.size(); i++) result += polygon.get(i).position().subtract(polygon.getFirst().position())
            .cross(polygon.get(i + 1).position().subtract(polygon.getFirst().position())).length() / 2;
        return result;
    }
}
