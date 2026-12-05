package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Convex channel subtraction preserves both outside fragments and interpolated UVs. */
public record FlangeCut(Vec3 origin, Vec3 along, Vec3 inward, Vec3 up, double halfLength, double inner, double outer,
                        double bottom, double top, Set<RailRoute> movingRoutes, Set<RailRoute> sourceRoutes, List<MeshClip.Plane> boundary) {
    public FlangeCut { movingRoutes=Set.copyOf(movingRoutes);sourceRoutes=Set.copyOf(sourceRoutes);boundary=List.copyOf(boundary); }
    public FlangeCut(Vec3 origin,Vec3 along,Vec3 inward,Vec3 up,double halfLength,double inner,double outer,double bottom,double top,Set<RailRoute> movingRoutes,Set<RailRoute> sourceRoutes){
        this(origin,along,inward,up,halfLength,inner,outer,bottom,top,movingRoutes,sourceRoutes,List.of());
    }
    public FlangeCut(Vec3 origin,Vec3 along,Vec3 inward,Vec3 up,double halfLength,double inner,double outer,double bottom,double top,Set<RailRoute> movingRoutes){
        this(origin,along,inward,up,halfLength,inner,outer,bottom,top,movingRoutes,Set.of());
    }
    public FlangeCut(Vec3 origin,Vec3 along,Vec3 inward,Vec3 up,double halfLength,double inner,double outer,double bottom,double top){
        this(origin,along,inward,up,halfLength,inner,outer,bottom,top,Set.of());
    }
    public FlangeCut(Vec3 origin, Vec3 along, Vec3 inward, Vec3 up, double halfLength, double inner, double outer) {
        this(origin, along, inward, up, halfLength, inner, outer, -0.16, 0.7);
    }
    FlangeCut protecting(Set<RailRoute> routes){return routes.isEmpty()?this:new FlangeCut(origin,along,inward,up,halfLength,inner,outer,bottom,top,routes,sourceRoutes,boundary);}
    FlangeCut beside(Set<RailRoute> routes){return new FlangeCut(origin,along,inward,up,halfLength,inner,outer,bottom,top,movingRoutes,routes,boundary);}
    boolean affects(BladePath blade){return blade==null||!movingRoutes.contains(blade.route);}
    List<MeshClip.Plane> planes() {
        if (!boundary.isEmpty()) return boundary;
        return List.of(new MeshClip.Plane(along, halfLength - origin.dot(along)),
            new MeshClip.Plane(along.scale(-1), halfLength + origin.dot(along)),
            new MeshClip.Plane(inward, -inner - origin.dot(inward)),
            new MeshClip.Plane(inward.scale(-1), outer + origin.dot(inward)),
            new MeshClip.Plane(up, -bottom - origin.dot(up)),
            new MeshClip.Plane(up.scale(-1), top + origin.dot(up)));
    }
    public net.minecraft.world.phys.AABB bounds() {
        var box = new net.minecraft.world.phys.AABB(origin, origin);
        for (double s : new double[] {-halfLength, halfLength}) for (double t : new double[] {inner, outer})
            for (double y : new double[] {bottom, top}) {
                Vec3 v = origin.add(along.scale(s)).add(inward.scale(t)).add(up.scale(y));
                box = box.minmax(new net.minecraft.world.phys.AABB(v, v));
            }
        return box;
    }
    boolean intersects(Vec3 a, Vec3 b, double radius) {
        double from = 0, to = 1;
        for (var plane : planes()) {
            double x = plane.distance(a) + radius, y = plane.distance(b) + radius;
            if (x < 0 && y < 0) return false;
            if (x < 0) from = Math.max(from, x / (x - y));
            if (y < 0) to = Math.min(to, x / (x - y));
        }
        return from <= to;
    }
    public List<List<BladeMesh.Vertex>> subtract(List<BladeMesh.Vertex> polygon) {
        List<List<BladeMesh.Vertex>> kept = new ArrayList<>();
        List<BladeMesh.Vertex> inside = polygon;
        for (var plane : planes()) {
            var outside = BladeMesh.clip(inside, v -> plane.distance(v.position()), false);
            if (outside.size() >= 3) kept.add(outside);
            inside = BladeMesh.clip(inside, v -> plane.distance(v.position()), true);
            if (inside.size() < 3) break;
        }
        return kept;
    }
    public static List<List<BladeMesh.Vertex>> apply(List<BladeMesh.Vertex> polygon, List<FlangeCut> cuts) {
        List<List<BladeMesh.Vertex>> result = List.of(polygon);
        for (var cut : cuts) {
            List<List<BladeMesh.Vertex>> next = new ArrayList<>();
            for (var p : result) next.addAll(cut.subtract(p));
            result = next;
        }
        return result;
    }
}
