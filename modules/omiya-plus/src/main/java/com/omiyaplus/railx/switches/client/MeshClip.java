package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Closed subtraction: cut surfaces are reconstructed from the model's actual section and atlas UVs. */
final class MeshClip {
    record Plane(Vec3 normal, double offset) {
        double distance(Vec3 point) { return point.dot(normal) + offset; }
    }
    private record Edge(BladeMesh.Vertex a, BladeMesh.Vertex b) {}
    static List<List<BladeMesh.Vertex>> subtract(List<List<BladeMesh.Vertex>> input, List<FlangeCut> cuts) {
        List<List<BladeMesh.Vertex>> result = input;
        for (FlangeCut cut : cuts) {
            if (result.isEmpty()) break;
            List<List<BladeMesh.Vertex>> affected = new ArrayList<>(), outside = new ArrayList<>();
            var planes = cut.planes();
            for (var polygon : result) {
                if (planes.stream().anyMatch(p -> polygon.stream().allMatch(v -> p.distance(v.position()) < -1e-7))) outside.add(polygon);
                else affected.add(polygon);
            }
            if (affected.isEmpty()) continue;
            for (var polygon : affected) outside.addAll(cut.subtract(polygon));
            // Build only the boundary of the removed volume, never internal partition faces.
            for (Plane plane : planes) for (var cap : caps(result, plane, plane.normal)) {
                var clipped = cap;
                for (Plane other : planes) if (other != plane)
                    clipped = BladeMesh.clip(clipped, v -> other.distance(v.position()), true);
                if (!clipped.isEmpty()) outside.add(clipped);
            }
            result = outside;
        }
        return result;
    }
    static List<List<BladeMesh.Vertex>> caps(List<List<BladeMesh.Vertex>> polygons, Plane plane, Vec3 normal) {
        return section(polygons, plane, normal, false);
    }

    /** At a segment seam the exposed boundary may lie exactly along existing face edges. */
    static List<List<BladeMesh.Vertex>> endCaps(List<List<BladeMesh.Vertex>> polygons, Plane plane, Vec3 outward) {
        return section(polygons, plane, outward, true);
    }

    private static List<List<BladeMesh.Vertex>> section(List<List<BladeMesh.Vertex>> polygons, Plane plane, Vec3 normal, boolean boundary) {

        List<Edge> edges = new ArrayList<>();
        for (var polygon : polygons) {
            List<BladeMesh.Vertex> points = new ArrayList<>();
            var previous = polygon.getLast(); double a = plane.distance(previous.position());
            boolean positive = a > 1e-7, negative = a < -1e-7;
            for (var current : polygon) {
                double b = plane.distance(current.position()); positive |= b > 1e-7; negative |= b < -1e-7;
                if ((a > 1e-7 && b < -1e-7) || (a < -1e-7 && b > 1e-7)) points.add(previous.lerp(current, a / (a - b)));
                else if (Math.abs(b) <= 1e-7) points.add(current);
                previous = current; a = b;
            }
            boolean interior = normal.dot(plane.normal) > 0 ? negative : positive;
            if (points.size() < 2 || !(positive && negative || boundary && interior)) continue;
            var first = points.getFirst(); var last = points.stream().max(Comparator.comparingDouble(v -> v.position().distanceToSqr(first.position()))).orElseThrow();
            if (first.position().distanceToSqr(last.position()) > 1e-14) edges.add(new Edge(first, last));
        }
        List<List<BladeMesh.Vertex>> result = new ArrayList<>();
        // Closed components are joined first. PH's open web is closed separately after head/base loops.
        List<List<BladeMesh.Vertex>> open = new ArrayList<>();
        while (!edges.isEmpty()) {
            Edge first = edges.removeFirst(); List<BladeMesh.Vertex> loop = new ArrayList<>(List.of(first.a, first.b));
            boolean advanced = true;
            while (advanced && !near(loop.getFirst(), loop.getLast())) {
                advanced = false;
                for (int i = 0; i < edges.size(); i++) {
                    Edge e = edges.get(i);
                    if (near(loop.getLast(), e.a) || near(loop.getLast(), e.b)) {
                        loop.add(near(loop.getLast(), e.a) ? e.b : e.a); edges.remove(i); advanced = true; break;
                    }
                    if (near(loop.getFirst(), e.a) || near(loop.getFirst(), e.b)) {
                        loop.addFirst(near(loop.getFirst(), e.a) ? e.b : e.a); edges.remove(i); advanced = true; break;
                    }
                }
            }
            if (near(loop.getFirst(), loop.getLast())) { loop.removeLast(); finish(result, loop, normal, surfaceUv(polygons, normal, loop)); }
            else open.add(loop);
        }
        while (!open.isEmpty()) {
            List<BladeMesh.Vertex> chain = open.removeFirst();
            while (!open.isEmpty()) {
                int best = -1; boolean reverse = false; double distance = chain.getLast().position().distanceToSqr(chain.getFirst().position());
                for (int i = 0; i < open.size(); i++) for (boolean flip : new boolean[] {false, true}) {
                    var p = flip ? open.get(i).getLast() : open.get(i).getFirst();
                    double d = p.position().distanceToSqr(chain.getLast().position());
                    if (d < distance) { distance = d; best = i; reverse = flip; }
                }
                if (best < 0) break;
                var next = open.remove(best); if (reverse) Collections.reverse(next); chain.addAll(next);
            }
            finish(result, chain, normal, surfaceUv(polygons, normal, chain));
        }
        return result;
    }
    private static boolean near(BladeMesh.Vertex a, BladeMesh.Vertex b) { return a.position().distanceToSqr(b.position()) < 1e-10; }
    private record Surface(float u0,float u1,float v0,float v1,String texture) {}
    private static Surface surfaceUv(List<List<BladeMesh.Vertex>> polygons, Vec3 normal, List<BladeMesh.Vertex> loop) {
        Vec3 center=Vec3.ZERO;
        for(var v:loop)center=center.add(v.position());
        center=center.scale(1d/loop.size());
        Surface result = null; double best = Double.NEGATIVE_INFINITY;
        for (var p : polygons) {
            Vec3 n = p.get(1).position().subtract(p.get(0).position()).cross(p.get(2).position().subtract(p.get(0).position())).normalize();
            float u0 = Float.POSITIVE_INFINITY, u1 = Float.NEGATIVE_INFINITY, v0 = u0, v1 = u1;
            for (var v : p) { float u = Float.intBitsToFloat(v.data()[4]), t = Float.intBitsToFloat(v.data()[5]); u0 = Math.min(u0, u); u1 = Math.max(u1, u); v0 = Math.min(v0, t); v1 = Math.max(v1, t); }
            if (u1 - u0 < 1e-8 || v1 - v0 < 1e-8) continue;
            // Prefer the outward texture island on this part of the rail. Taking abs(dot)
            // lets an underside or a neighbouring rail supply the texture of an exposed top face.
            double facing=n.dot(normal);
            Vec3 faceCenter=Vec3.ZERO;
            for(var v:p)faceCenter=faceCenter.add(v.position());
            double distance=center.distanceTo(faceCenter.scale(1d/p.size()));
            double score=facing - .2 * Math.min(2,distance) - .15 * Math.abs(n.y)*(1-Math.abs(normal.y));
            if (score > best) {
                float du = (u1 - u0) * .01f, dv = (v1 - v0) * .01f;
                result = new Surface(u0 + du, u1 - du, v0 + dv, v1 - dv,p.getFirst().texture()); best = score;
            }
        }
        return result;
    }
    private static void finish(List<List<BladeMesh.Vertex>> output, List<BladeMesh.Vertex> loop, Vec3 normal, Surface texture) {
        if (loop.size() < 3) return;
        // Ear clipping supports an I-shaped section instead of filling its concave waist with a fan.
        Vec3 x = Math.abs(normal.y) < 0.9 ? normal.cross(new Vec3(0, 1, 0)).normalize() : normal.cross(new Vec3(1, 0, 0)).normalize();
        Vec3 y = normal.cross(x);
        double signed = 0;
        Vec3 origin = loop.getFirst().position();
        for (int i = 0; i < loop.size(); i++) signed += loop.get(i).position().subtract(origin).cross(loop.get((i + 1) % loop.size()).position().subtract(origin)).dot(normal);
        if (signed < 0) Collections.reverse(loop);
        double minX = loop.stream().mapToDouble(v -> v.position().dot(x)).min().orElseThrow(), maxX = loop.stream().mapToDouble(v -> v.position().dot(x)).max().orElseThrow();
        double minY = loop.stream().mapToDouble(v -> v.position().dot(y)).min().orElseThrow(), maxY = loop.stream().mapToDouble(v -> v.position().dot(y)).max().orElseThrow();
        float u0 = Float.POSITIVE_INFINITY, u1 = Float.NEGATIVE_INFINITY, v0 = u0, v1 = u1;
        for (var v : loop) { float u = Float.intBitsToFloat(v.data()[4]), t = Float.intBitsToFloat(v.data()[5]); u0 = Math.min(u0, u); u1 = Math.max(u1, u); v0 = Math.min(v0, t); v1 = Math.max(v1, t); }
        // Never span several UV islands: the intervening atlas pixels may be transparent.
        if (texture != null) { u0 = texture.u0; u1 = texture.u1; v0 = texture.v0; v1 = texture.v1; }
        List<BladeMesh.Vertex> remaining = new ArrayList<>();
        for (var v : loop) {
            int[] data = v.data().clone();
            data[4] = Float.floatToRawIntBits((float) (u0 + (u1 - u0) * (v.position().dot(x) - minX) / Math.max(1e-9, maxX - minX)));
            data[5] = Float.floatToRawIntBits((float) (v0 + (v1 - v0) * (v.position().dot(y) - minY) / Math.max(1e-9, maxY - minY)));
            remaining.add(new BladeMesh.Vertex(v.position(), data,texture==null?v.texture():texture.texture));
        }
        while (remaining.size() >= 3) {
            boolean found = false;
            for (int i = 0; i < remaining.size(); i++) {
                var a = remaining.get((i + remaining.size() - 1) % remaining.size()); var b = remaining.get(i); var c = remaining.get((i + 1) % remaining.size());
                double turn = b.position().subtract(a.position()).cross(c.position().subtract(b.position())).dot(normal);
                if (turn < 1e-12) continue;
                boolean occupied = false;
                for (var p : remaining) if (p != a && p != b && p != c && inside(p.position(), a.position(), b.position(), c.position(), normal)) { occupied = true; break; }
                if (occupied) continue;
                output.add(List.of(a, b, c)); remaining.remove(i); found = true; break;
            }
            if (!found) break;
        }
    }
    private static boolean inside(Vec3 p, Vec3 a, Vec3 b, Vec3 c, Vec3 n) {
        return b.subtract(a).cross(p.subtract(a)).dot(n) > 1e-10
            && c.subtract(b).cross(p.subtract(b)).dot(n) > 1e-10 && a.subtract(c).cross(p.subtract(c)).dot(n) > 1e-10;
    }
}
