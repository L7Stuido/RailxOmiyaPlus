package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Sweep original rail surfaces along a connected path; only exposed ends get textured caps. */
final class GuardMesh {
    static List<List<BladeMesh.Vertex>> trimAttachment(List<List<BladeMesh.Vertex>> mesh, List<FlangeCut> solids) {
        if (solids.isEmpty()) return mesh;
        List<List<BladeMesh.Vertex>> result = new ArrayList<>();
        for (var polygon : mesh) {
            var bounds = TurnoutScene.meshBounds(List.of(polygon));
            // The meeting faces are internal to existing steel; adding caps here
            // would recreate the protruding/coplanar slivers at the merge.
            result.addAll(FlangeCut.apply(polygon, solids.stream().filter(c -> c.bounds().intersects(bounds)).toList()));
        }
        return result;
    }
    static List<List<BladeMesh.Vertex>> build(GuardNetwork.Line line, List<List<BladeMesh.Vertex>> source) {
        double min=source.stream().flatMap(List::stream).mapToDouble(v->v.position().z).min().orElse(0)+.001;
        double max=source.stream().flatMap(List::stream).mapToDouble(v->v.position().z).max().orElse(0)-.001;
        if(max-min<.01)return List.of();
        List<List<BladeMesh.Vertex>> result = new ArrayList<>();
        var points = line.points();
        int count = points.size();
        double length = 0;
        int segments = line.closed() ? count : count - 1;
        for (int i=0; i<segments; i++) length += points.get(i).center().distanceTo(points.get((i+1)%count).center());
        double station = 0, pitch = max-min;
        for (int i=0; i<segments; i++) {
            var a=points.get(i); var b=points.get((i+1)%count);
            double span=a.center().distanceTo(b.center());
            if (span < 1e-8) continue;
            double end=station+span;
            for (long tile=(long)Math.floor(station/pitch); tile*pitch < end-1e-9; tile++) {
                double tileStart=tile*pitch;
                double from=min+Math.max(0,station-tileStart), to=min+Math.min(pitch,end-tileStart);
                for (var face : source) {
                    var slice=BladeMesh.clip(face,v->v.position().z-from,true);
                    slice=BladeMesh.clip(slice,v->to-v.position().z,true);
                    if(slice.isEmpty()) continue;
                    List<BladeMesh.Vertex> polygon=new ArrayList<>();
                    for (var v:slice) {
                        double at=tileStart+v.position().z-min;
                        double width=endWidth(line,at,length);
                        var local=new Vec3(v.position().x*width,v.position().y,v.position().z);
                        var mapped=position(a,b,Math.clamp((at-station)/span,0,1),local);
                        polygon.add(BladeMesh.taperedVertex(face,v,local.x,mapped));
                    }
                    result.add(polygon);
                }
            }
            station=end;
        }
        // Free wing/guard ends taper to a vertical edge. Attached ends remain
        // full section, and closed diamond loops have no exposed end at all.
        return result;
    }
    static double endWidth(GuardNetwork.Line line,double station,double length){
        if(line.closed())return 1;
        double taper=Math.min(.9,length*.4),distance=Double.POSITIVE_INFINITY;
        if(line.attachedTo()==null)distance=station;
        if(line.attachedEnd()==null)distance=Math.min(distance,length-station);
        double t=Math.clamp(distance/Math.max(.001,taper),0,1);
        return t*(2-t);
    }
    private static Vec3 position(GuardNetwork.Point a,GuardNetwork.Point b,double t,Vec3 local){
        return a.center().lerp(b.center(),t).add(0,3/16d,0).add(a.lateral().lerp(b.lateral(),t).scale(local.x))
            .add(a.up().lerp(b.up(),t).scale(local.y-.12890625));
    }
}
