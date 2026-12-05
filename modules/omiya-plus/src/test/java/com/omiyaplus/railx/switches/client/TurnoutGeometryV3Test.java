package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutGeometryV3Test {
    @Test void thinClippedRunningFacesKeepFullTopLighting() {
        var a=new Vec3(-411.4703709,-59.6507980,-7.5668638);
        var b=new Vec3(-411.4703726,-59.6507868,-7.5516380);
        var c=new Vec3(-411.4665696,-59.6507699,-7.5292799);
        var d=new Vec3(-411.3433791,-59.6507699,-7.5504501);
        for (var end : List.of(c,d)) {
            var normal=BladeMesh.faceNormal(new Vec3[]{a,b,c,end});
            assertEquals(1,normal.length(),1e-10);
            assertTrue(BladeMesh.shade(normal)>.99);
        }
    }
    static List<List<BladeMesh.Vertex>> ph() throws Exception {
        return ph("segment_left.obj");
    }
    static List<List<BladeMesh.Vertex>> ph(String filename) throws Exception {
        return phModel("assets/create/models/block/track/"+filename);
    }
    static List<List<BladeMesh.Vertex>> phModel(String modelPath) throws Exception {
        String path = System.getProperty("omiya.phPack");
        org.junit.jupiter.api.Assumptions.assumeTrue(path != null, "Pass -PomiyaPhPack to check the user's actual OBJ model");
        List<Vec3> points = new ArrayList<>(); List<float[]> uv = new ArrayList<>(); List<List<BladeMesh.Vertex>> polygons = new ArrayList<>();
        try (var zip = new ZipFile(path)) {
            String obj = new String(zip.getInputStream(zip.getEntry(modelPath)).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            for (String line : obj.lines().toList()) {
                var words = line.trim().split("\s+");
                if (words[0].equals("v")) points.add(new Vec3(Double.parseDouble(words[1]), Double.parseDouble(words[2]), Double.parseDouble(words[3])));
                if (words[0].equals("vt")) uv.add(new float[] {Float.parseFloat(words[1]), 1 - Float.parseFloat(words[2])});
                if (words[0].equals("f")) {
                    List<BladeMesh.Vertex> face = new ArrayList<>();
                    for (int i = 1; i < words.length; i++) {
                        String[] indices = words[i].split("/"); int[] data = new int[8]; data[3] = -1;
                        var tex = uv.get(Integer.parseInt(indices[1]) - 1); data[4] = Float.floatToIntBits(tex[0]); data[5] = Float.floatToIntBits(tex[1]);
                        face.add(new BladeMesh.Vertex(points.get(Integer.parseInt(indices[0]) - 1), data));
                    }
                    polygons.add(face);
                }
            }
        }
        return polygons;
    }
    static RailRoute line(Vec3 a, Vec3 b) {
        Vec3 right = b.subtract(a).normalize().cross(new Vec3(0, 1, 0));
        return new RailRoute(new Vec3[] {a, b}, new Vec3[] {right, right});
    }
    static double area(List<BladeMesh.Vertex> p) {
        double a = 0; for (int i = 1; i + 1 < p.size(); i++) a += p.get(i).position().subtract(p.getFirst().position()).cross(p.get(i + 1).position().subtract(p.getFirst().position())).length() / 2; return a;
    }
    @Test void phRailHeadKeepsOutwardWindingAndAtlasUvOnBothSides() throws Exception {
        var source = ph();
        for (int side : new int[] {-1, 1}) {
            var track = new TurnoutLayout.Track(line(Vec3.ZERO, new Vec3(10, 0, 0)), 10, .096, .14, 0);
            var piece = new TurnoutLayout.Piece(track, side, 0, 10);
            var face = source.get(4);
            var transformed = face.stream().map(v -> new BladeMesh.Vertex(FrogGeometry.modelPosition(piece, 4 + v.position().z, v.position()), v.data())).toList();
            Vec3 normal = transformed.get(1).position().subtract(transformed.get(0).position()).cross(transformed.get(2).position().subtract(transformed.get(0).position())).normalize();
            assertTrue(normal.y > .99);
            for (int i = 0; i < face.size(); i++) assertArrayEquals(face.get(i).data(), transformed.get(i).data());
            assertEquals(.290648 + 3 / 16.0 - .12890625, transformed.get(1).position().y, .001);
        }
    }
    @Test void sectionAtAnOpenSegmentSeamMatchesThePhCrossSection() throws Exception {
        var model = ph();
        double z = .2;
        var along = new Vec3(0, 0, 1);
        var plane = new MeshClip.Plane(along, -z);
        var cut = model.stream().map(p -> BladeMesh.clip(p, v -> plane.distance(v.position()), false))
            .filter(p -> !p.isEmpty()).toList();
        var caps = MeshClip.endCaps(cut, plane, along);
        assertEquals(MeshClip.caps(model, plane, along).stream().mapToDouble(TurnoutGeometryV3Test::area).sum(),
            caps.stream().mapToDouble(TurnoutGeometryV3Test::area).sum(), 1e-7);
        assertTrue(caps.stream().allMatch(t -> t.get(1).position().subtract(t.getFirst().position())
            .cross(t.get(2).position().subtract(t.getFirst().position())).dot(along) > 0));
    }

    @Test void phSectionCapsCloseHeadFootAndOpenWebWithCorrectFacingAndUv() throws Exception {
        var model = ph();
        for (int sign : new int[] {-1, 1}) {
            Vec3 normal = new Vec3(0, 0, sign);
            var caps = MeshClip.caps(model, new MeshClip.Plane(new Vec3(0, 0, 1), -.2), normal);
            double section = caps.stream().mapToDouble(TurnoutGeometryV3Test::area).sum();
            assertTrue(section > .030 && section < .034, "PH cross-section area " + section);
            for (var cap : caps) {
                assertTrue(cap.get(1).position().subtract(cap.get(0).position()).cross(cap.get(2).position().subtract(cap.get(0).position())).dot(normal) > 0);
                for (var v : cap) { assertEquals(.2, v.position().z, 1e-7); assertTrue(Float.isFinite(Float.intBitsToFloat(v.data()[4]))); assertEquals(-1, v.data()[3]); }
                double u0 = Float.intBitsToFloat(cap.get(0).data()[4]), u1 = Float.intBitsToFloat(cap.get(1).data()[4]), u2 = Float.intBitsToFloat(cap.get(2).data()[4]);
                double v0 = Float.intBitsToFloat(cap.get(0).data()[5]), v1 = Float.intBitsToFloat(cap.get(1).data()[5]), v2 = Float.intBitsToFloat(cap.get(2).data()[5]);
                assertTrue(Math.abs((u1-u0)*(v2-v0) - (u2-u0)*(v1-v0)) > 1e-8, "cap UV must have area");
            }
        }
        var cut = new FlangeCut(new Vec3(0, 0, .2), new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), 1, 0, .08);
        var result = MeshClip.subtract(model, List.of(cut));
        assertFalse(result.isEmpty());
        try (var stream = getClass().getClassLoader().getResourceAsStream("assets/create/textures/block/standard_track.png")) {
            assertNotNull(stream); var texture = javax.imageio.ImageIO.read(stream); int samples = 0;
            for (var cap : result) if (cap.stream().allMatch(v -> Math.abs(v.position().z - .2) < 1e-6 || Math.abs(v.position().z - .28) < 1e-6)) {
                for (int i = 1; i < 20; i++) for (int j = 1; j < 20 - i; j++) {
                    double u = 0, v = 0; double[] weights = {1-(i+j)/20d, i/20d, j/20d};
                    for (int k = 0; k < 3; k++) { u += weights[k]*Float.intBitsToFloat(cap.get(k).data()[4]); v += weights[k]*Float.intBitsToFloat(cap.get(k).data()[5]); }
                    assertTrue((texture.getRGB(Math.clamp((int)(u*texture.getWidth()),0,texture.getWidth()-1),Math.clamp((int)(v*texture.getHeight()),0,texture.getHeight()-1)) >>> 24) >= 128, "cap samples a transparent texture pixel"); samples++;
                }
            }
            assertTrue(samples >= 2000);
        }
        for (var p : result) {
            Vec3 centroid = p.stream().map(BladeMesh.Vertex::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / p.size());
            assertFalse(centroid.z > .200001 && centroid.z < .279999, "steel remains in the channel");
        }
        write("ph-cut-mesh.json", result);
        Vec3 shift = new Vec3(20_000_000, 128, 20_000_000);
        var moved = model.stream().map(p -> p.stream().map(v -> new BladeMesh.Vertex(v.position().add(shift), v.data())).toList()).toList();
        var farCaps = MeshClip.caps(moved, new MeshClip.Plane(new Vec3(0, 0, 1), -shift.z - .2), new Vec3(0, 0, 1));
        assertEquals(MeshClip.caps(model, new MeshClip.Plane(new Vec3(0, 0, 1), -.2), new Vec3(0, 0, 1)).stream().mapToDouble(TurnoutGeometryV3Test::area).sum(),
            farCaps.stream().mapToDouble(TurnoutGeometryV3Test::area).sum(), 1e-7);
    }
    @Test void phWholeProfileIncludingFootBelongsToMovingRail() throws Exception {
        var route = line(Vec3.ZERO, new Vec3(10, 0, 0)); var path = new BladePath(route, null, 4, 1, .096, .14, .2);
        var rule = new RailRule(path, 0, 4, new BladeMesh(), true, List.of());
        for (var p : ph()) {
            var world = p.stream().map(v -> new BladeMesh.Vertex(new Vec3(2 + v.position().z, v.position().y - .12890625, .965 - v.position().x), v.data())).toList();
            assertTrue(rule.matches(world));
        }
    }
    @Test void centerOverlapUsesRealSectionBandsAndLeavesNoSteelInsideOwner() throws Exception {
        var model = ph(); var bands = FrogGeometry.sectionBands(model);
        assertFalse(bands.isEmpty());
        assertTrue(bands.stream().anyMatch(b -> b[0] < .15 && b[1] > .15 && b[3] - b[2] < .07), "web must retain its narrow profile");
        double angle = .22; List<List<BladeMesh.Vertex>> crossing = new ArrayList<>();
        for (var polygon : model) crossing.add(polygon.stream().map(v -> {
            var p = v.position(); double z = (p.z - .25)*8;
            return new BladeMesh.Vertex(new Vec3(p.x*Math.cos(angle)+z*Math.sin(angle),p.y,-p.x*Math.sin(angle)+z*Math.cos(angle)),v.data());
        }).toList());
        List<FlangeCut> owner = new ArrayList<>();
        for (double[] b : bands) owner.add(new FlangeCut(Vec3.ZERO, new Vec3(0,0,1), new Vec3(1,0,0), new Vec3(0,1,0),4,-b[3],-b[2],b[0],b[1]));
        var result = MeshClip.subtract(crossing, owner); assertFalse(result.isEmpty());
        for (var p : result) {
            Vec3 center = p.stream().map(BladeMesh.Vertex::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0/p.size());
            for (var volume : owner) assertFalse(volume.planes().stream().allMatch(plane -> plane.distance(center) > 1e-6));
        }
        write("ph-center-overlap.json",result);
    }
    @Test void complexCrossingChannelsExistInsideBladeZoneAndBeyondFirstFrog() {
        var a = new TurnoutLayout.Track(line(new Vec3(-16, 0, 0), new Vec3(16, 0, 0)), 32, .096, .14, 24);
        var b = new TurnoutLayout.Track(line(new Vec3(-16, 0, -8), new Vec3(16, 0, 8)), Math.sqrt(1280), .096, .14, 24);
        var plan = TurnoutLayout.plan(List.of(a, b));
        assertEquals(4, plan.crossings().size()); assertFalse(plan.cuts().isEmpty());
        assertTrue(plan.crossings().stream().anyMatch(c -> c.sa() < 24 && c.sb() < 24));
        var elevated = new TurnoutLayout.Track(line(new Vec3(-16, 2, -8), new Vec3(16, 2, 8)), Math.sqrt(1280), .096, .14, 0);
        assertEquals(0, TurnoutLayout.plan(List.of(a, elevated)).crossings().size());
    }
    @Test void auxiliaryIntervalsAvoidAllRunningRailsChannelsAndEachOther() throws Exception {
        var a = new TurnoutLayout.Track(line(new Vec3(-16, 0, 0), new Vec3(16, 0, 0)), 32, .096, .14, 0);
        var b = new TurnoutLayout.Track(line(new Vec3(-16, 0, -8), new Vec3(16, 0, 8)), Math.sqrt(1280), .096, .14, 0);
        var reverse = new TurnoutLayout.Track(line(new Vec3(16, 0, 0), new Vec3(-16, 0, 0)), 32, .096, .14, 0);
        var plan = TurnoutLayout.plan(List.of(a, b, reverse)); assertEquals(4, plan.crossings().size()); assertFalse(plan.pieces().isEmpty());
        RailClearance occupancy = new RailClearance();
        for (var track : List.of(a, b)) for (int side : new int[] {-1, 1}) occupancy.add(track.route().rail(0, side), track.route().rail(track.limit(), side), track.width());
        plan.cuts().forEach(occupancy::reserve);
        for (var p : plan.pieces()) {
            int count = (int) Math.ceil((p.to() - p.from()) / .125); double step = (p.to() - p.from()) / count;
            for (int i = 0; i < count; i++) assertTrue(occupancy.free(p.center(p.from() + i * step), p.center(p.from() + (i + 1) * step), p.track().width() + .003));
            for (int i = 0; i < count; i++) occupancy.add(p.center(p.from() + i * step), p.center(p.from() + (i + 1) * step), p.track().width());
        }
        if (System.getProperty("omiya.phPack") == null) return; // Optional PH mesh export.
        var mesh = ph(); List<List<BladeMesh.Vertex>> preview = new ArrayList<>();
        for (var p : plan.pieces()) for (double s = p.from(); s < p.to(); s += .4) {
            double start = s, end = Math.min(p.to(), s + .4);
            for (var poly : mesh) preview.add(poly.stream().map(v -> new BladeMesh.Vertex(FrogGeometry.modelPosition(p, start + (v.position().z + .008842) / .529721 * (end - start), v.position()), v.data())).toList());
        }
        write("ph-auxiliary-mesh.json", preview);
        List<List<double[]>> running = new ArrayList<>();
        for (var t : List.of(a, b)) for (int side : new int[] {-1, 1}) {
            List<double[]> rail = new ArrayList<>();
            for (double s = 0; s <= t.limit(); s += .1) { var v = t.route().rail(s, side); rail.add(new double[] {v.x, v.z}); } running.add(rail);
        }
        Files.writeString(Path.of("build/geometry-v3/running-rails.json"), new com.google.gson.Gson().toJson(running));
    }
    @Test void acceleratedProjectionMatchesBruteForceAtLargeCoordinates() throws Exception {
        Vec3[] p = new Vec3[1025], r = new Vec3[1025];
        for (int i = 0; i < p.length; i++) { p[i] = new Vec3(20_000_000 + i*.125, 100 + Math.sin(i*.002), 20_000_000 + Math.sin(i*.004)*6); r[i] = new Vec3(0, 0, 1); }
        var route = new RailRoute(p, r); Random random = new Random(17);
        long linearNanos = 0, indexedNanos = 0;
        for (int j = 0; j < 1500; j++) {
            Vec3 q = new Vec3(20_000_000 + random.nextDouble()*135-3, 100+random.nextDouble()*2, 20_000_000+random.nextDouble()*14-7);
            double best = Double.POSITIVE_INFINITY; Vec3 expected = null; long start = System.nanoTime();
            for (int i = 1; i < p.length; i++) { var d = p[i].subtract(p[i-1]); double t = Math.clamp(q.subtract(p[i-1]).dot(d)/d.lengthSqr(), i == 1 ? -4 : 0, i == p.length-1 ? 5 : 1); var point = p[i-1].add(d.scale(t)); double error = point.distanceToSqr(q); if (error < best) { best = error; expected = point; } }
            long linear = System.nanoTime() - start; start = System.nanoTime(); var actual = route.project(q); long indexed = System.nanoTime() - start;
            assertTrue(expected.distanceTo(actual.center()) < 1e-7);
            if (j >= 500) { linearNanos += linear; indexedNanos += indexed; }
        }
        Files.createDirectories(Path.of("build/geometry-v3"));
        Files.writeString(Path.of("build/geometry-v3/projection-benchmark.json"), new com.google.gson.Gson().toJson(Map.of("queries", 1000, "segments", 1024, "linearMs", linearNanos/1e6, "indexedMs", indexedNanos/1e6)));
    }
    private static void write(String name, List<List<BladeMesh.Vertex>> mesh) throws Exception {
        var value = mesh.stream().map(p -> p.stream().map(v -> new double[] {v.position().x, v.position().y, v.position().z, Float.intBitsToFloat(v.data()[4]), Float.intBitsToFloat(v.data()[5])}).toList()).toList();
        Files.createDirectories(Path.of("build/geometry-v3"));
        Files.writeString(Path.of("build/geometry-v3", name), new com.google.gson.Gson().toJson(value));
    }
}
