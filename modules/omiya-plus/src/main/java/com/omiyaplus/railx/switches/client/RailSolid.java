package com.omiyaplus.railx.switches.client;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.world.phys.Vec3;
import org.joml.*;
import java.util.*;

/** Solid envelopes measured from the actual baked model transform, with no rounded height levels. */
final class RailSolid {
    static List<FlangeCut> modelVolumes(List<BakedQuad> quads,Matrix4f transform,Vec3 offset){
        return modelVolumes(quads,transform,offset,false);
    }
    static List<FlangeCut> modelVolumes(List<BakedQuad> quads,Matrix4f transform,Vec3 offset,boolean fullWidth){
        var polygons=quads.stream().map(q->BladeMesh.read(q,transform,offset)).toList();
        Vector3f o=transform.transformPosition(new Vector3f());
        Vector3f x=transform.transformDirection(new Vector3f(1,0,0)).normalize(),y=transform.transformDirection(new Vector3f(0,1,0)).normalize(),z=transform.transformDirection(new Vector3f(0,0,1)).normalize();
        return worldVolumes(polygons,new Vec3(o.x,o.y,o.z).add(offset),new Vec3(z.x,z.y,z.z),new Vec3(x.x,x.y,x.z),new Vec3(y.x,y.y,y.z),fullWidth);
    }
    /** Extrude only the running surface which survives the stock rail's own cuts. */
    static List<FlangeCut> retainedHead(List<List<BladeMesh.Vertex>> model, FlangeCut envelope,
                                        List<RailRule> rules, List<FlangeCut> channels) {
        List<FlangeCut> result = new ArrayList<>();
        double highest = model.stream().flatMap(List::stream)
            .mapToDouble(v -> v.position().subtract(envelope.origin()).dot(envelope.up())).max().orElse(0);
        var nearby = channels.stream().filter(c -> c.bounds().intersects(envelope.bounds())).toList();
        for (var face : model) {
            var normal = face.get(1).position().subtract(face.getFirst().position())
                .cross(face.get(2).position().subtract(face.getFirst().position())).normalize();
            if (normal.dot(envelope.up()) < .65 || face.stream().noneMatch(v ->
                v.position().subtract(envelope.origin()).dot(envelope.up()) >= highest - .01)) continue;
            for (var kept : RailRule.partition(face, rules, false, null)) {
                for (var surface : FlangeCut.apply(kept, nearby)) {
                    Vec3 center = Vec3.ZERO;
                    for (var v : surface) center = center.add(v.position());
                    center = center.scale(1d / surface.size());
                    var planes = new ArrayList<MeshClip.Plane>();
                    for (int i = 0; i < surface.size(); i++) {
                        var a = surface.get(i).position();
                        var edge = surface.get((i+1)%surface.size()).position().subtract(a);
                        var inward = envelope.up().cross(edge).normalize();
                        if (inward.lengthSqr() < .5) continue;
                        if (inward.dot(center.subtract(a)) < 0) inward = inward.scale(-1);
                        planes.add(new MeshClip.Plane(inward, -inward.dot(a)));
                    }
                    if (planes.size() < 3) continue;
                    var boxPlanes = envelope.planes();
                    planes.add(boxPlanes.get(4));
                    planes.add(boxPlanes.get(5));
                    result.add(new FlangeCut(envelope.origin(),envelope.along(),envelope.inward(),envelope.up(),
                        envelope.halfLength(),envelope.inner(),envelope.outer(),envelope.bottom(),envelope.top(),
                        Set.of(),Set.of(),planes));
                }
            }
        }
        return result;
    }
    static List<FlangeCut> worldVolumes(List<List<BladeMesh.Vertex>> polygons,Vec3 origin,Vec3 forward,Vec3 right,Vec3 up){
        return worldVolumes(polygons,origin,forward,right,up,false);
    }
    static List<FlangeCut> worldVolumes(List<List<BladeMesh.Vertex>> polygons,Vec3 origin,Vec3 forward,Vec3 right,Vec3 up,boolean fullWidth){
        if(polygons.isEmpty())return List.of();
        var local=polygons.stream().map(p->p.stream().map(v->{var d=v.position().subtract(origin);return new BladeMesh.Vertex(new Vec3(-d.dot(right),d.dot(up),d.dot(forward)),v.data(),v.texture());}).toList()).toList();
        double from=local.stream().flatMap(List::stream).mapToDouble(v->v.position().z).min().orElse(0),to=local.stream().flatMap(List::stream).mapToDouble(v->v.position().z).max().orElse(0);
        if (fullWidth) {
            // A single vertical shoulder follows the edges of the actual running surface.
            // The extra height clears a neighbouring rail on a slightly different tangent.
            var bounds=TurnoutScene.meshBounds(local);
            double topBand=bounds.maxY-.25*bounds.getYsize();
            var head=local.stream().flatMap(List::stream).filter(v->v.position().y>=topBand)
                .mapToDouble(v->v.position().x).summaryStatistics();
            double left=head.getCount()==0?bounds.minX:head.getMin();
            double rightEdge=head.getCount()==0?bounds.maxX:head.getMax();
            return List.of(new FlangeCut(origin.add(forward.scale((from+to)/2)),forward,right,up,
                (to-from)/2+.0002,-rightEdge-.0001,-left+.0001,bounds.minY-.125,bounds.maxY+.125));
        }
        List<FlangeCut> result=new ArrayList<>();
        for(var band:FrogGeometry.sectionBands(local))result.add(new FlangeCut(origin.add(forward.scale((from+to)/2)),forward,right,up,
            (to-from)/2+.0002,band[2],band[3],band[0],band[1]));
        return result;
    }
}
