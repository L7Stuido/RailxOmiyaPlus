package com.omiyaplus.railx.switches.client;

import java.util.*;

/** One side and longitudinal interval; many rules may share a block or Bezier connection. */
public record RailRule(BladePath path, double from, double to, BladeMesh target, boolean deform, List<FlangeCut> cuts, boolean discard) {
    public RailRule(BladePath path,double from,double to,BladeMesh target,boolean deform,List<FlangeCut> cuts){
        this(path,from,to,target,deform,cuts,false);
    }
    public RailRule { cuts = List.copyOf(cuts); }
    public boolean matches(List<BladeMesh.Vertex> polygon) {
        for (var v : polygon) {
            var f = path.project(v.position());
            var delta = v.position().subtract(f.center());
            double height = delta.dot(f.up());
            if (Math.abs(delta.dot(f.right()) - path.side * path.route.gaugeHalf) > Math.max(0.23, path.halfWidth + 0.07)
                || height < -0.16 || height > 0.7) return false;
        }
        return true;
    }
    public List<List<BladeMesh.Vertex>> remove(List<BladeMesh.Vertex> polygon, boolean collect, BladeMesh fallback) {
        if (!matches(polygon)) return List.of(polygon);
        var middle = BladeMesh.clip(polygon, v -> path.project(v.position()).distance() - from, true);
        middle = BladeMesh.clip(middle, v -> path.project(v.position()).distance() - to, false);
        if (middle.size() < 3) return List.of(polygon);
        if (collect && !discard) {
            BladeMesh mesh = target == null ? fallback : target;
            if (mesh != null) for (var part : FlangeCut.apply(middle, deform?cuts.stream().filter(c->c.affects(path)).toList():cuts)) {
                if (deform) mesh.add(part, path); else mesh.addStatic(part);
            }
        }
        List<List<BladeMesh.Vertex>> kept = new ArrayList<>();
        var before = BladeMesh.clip(polygon, v -> path.project(v.position()).distance() - from, false);
        var after = BladeMesh.clip(polygon, v -> path.project(v.position()).distance() - to, true);
        if (before.size() >= 3) kept.add(before);
        if (after.size() >= 3) kept.add(after);
        return kept;
    }
    public static List<List<BladeMesh.Vertex>> partition(List<BladeMesh.Vertex> polygon, List<RailRule> rules, boolean collect, BladeMesh fallback) {
        List<List<BladeMesh.Vertex>> remaining = List.of(polygon);
        for (RailRule rule : rules) {
            List<List<BladeMesh.Vertex>> next = new ArrayList<>();
            for (var part : remaining) next.addAll(rule.remove(part, collect, fallback));
            remaining = next;
        }
        return remaining;
    }
    static List<List<BladeMesh.Vertex>> partitionSolid(List<List<BladeMesh.Vertex>> polygons, List<RailRule> rules,
                                                       List<FlangeCut> cuts, BladeMesh fallback) {
        List<List<BladeMesh.Vertex>> remaining = polygons;
        for (RailRule rule : rules) {
            List<List<BladeMesh.Vertex>> next = new ArrayList<>(), removed = new ArrayList<>(), matching = new ArrayList<>();
            for (var polygon : remaining) {
                if (!rule.matches(polygon)) { next.add(polygon); continue; }
                matching.add(polygon);
                var middle = BladeMesh.clip(polygon, v -> rule.path.project(v.position()).distance() - rule.from, true);
                middle = BladeMesh.clip(middle, v -> rule.path.project(v.position()).distance() - rule.to, false);
                if (!middle.isEmpty()) removed.add(middle);
                next.addAll(rule.remove(polygon, false, null));
            }
            if (rule.discard || rule.deform) {
                // The fixed steel on the far side of a discarded or moving
                // section can become visible through the wheel flange channel.
                for (boolean end : new boolean[]{false, true}) {
                    if (end && rule.deform) continue; // The fixed heel meets the blade throughout its throw.
                    var frame = rule.path.route.at(end ? rule.to : rule.from);
                    var outward = frame.forward().scale(end ? -1 : 1);
                    next.addAll(MeshClip.endCaps(matching,
                        new MeshClip.Plane(outward, -frame.center().dot(outward)), outward));
                }
            }
            if (!removed.isEmpty() && !rule.discard) {
                for (boolean end : new boolean[] {false, true}) {
                    var frame = rule.path.route.at(end ? rule.to : rule.from);
                    var normal = frame.forward().scale(end ? 1 : -1);
                    removed.addAll(MeshClip.endCaps(matching, new MeshClip.Plane(normal, -frame.center().dot(normal)), normal));
                }
                var mesh = rule.target == null ? fallback : rule.target;
                if (mesh != null) {
                    List<FlangeCut> allCuts = new ArrayList<>(cuts); allCuts.addAll(rule.cuts);
                    mesh.addSolid(removed, rule.deform ? rule.path : null, allCuts);
                }
            }
            remaining = next;
        }
        return MeshClip.subtract(remaining, cuts);
    }
}
