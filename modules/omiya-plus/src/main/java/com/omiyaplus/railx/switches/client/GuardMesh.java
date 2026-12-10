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
    /** Lay the loaded rail-head side texture across the check rail's upper face. */
    static List<List<BladeMesh.Vertex>> checkRailMaterial(List<List<BladeMesh.Vertex>> source) {
        if (source.isEmpty()) return source;
        var bounds=TurnoutScene.meshBounds(source);
        var side=source.stream().filter(face -> Math.abs(normal(face).x)>.75)
            .filter(face -> TurnoutScene.meshBounds(List.of(face)).getZsize()>1e-5)
            .max(Comparator.comparingDouble(face -> TurnoutScene.meshBounds(List.of(face)).getCenter().y));
        if (side.isEmpty()) return source;
        var donor=side.get();
        var box=TurnoutScene.meshBounds(List.of(donor));
        if (box.getYsize()<1e-6) return source;
        List<List<BladeMesh.Vertex>> result=new ArrayList<>(source.size());
        for (var face : source) {
            var top=TurnoutScene.meshBounds(List.of(face));
            if (normal(face).y<.65 || top.maxY<box.maxY-.015 || top.getXsize()<1e-6) {
                result.add(face);
                continue;
            }
            var mapped=new ArrayList<BladeMesh.Vertex>(face.size());
            for (var vertex : face) {
                var p=vertex.position();
                double y=box.minY+box.getYsize()*(p.x-top.minX)/top.getXsize();
                double z=Math.clamp(p.z,box.minZ,box.maxZ);
                mapped.add(sideVertex(donor,vertex,y,z));
            }
            result.add(mapped);
        }
        return result;
    }
    private static Vec3 normal(List<BladeMesh.Vertex> polygon) {
        var a=polygon.getFirst().position();
        var area=Vec3.ZERO;
        for (int i=1;i+1<polygon.size();i++)
            area=area.add(polygon.get(i).position().subtract(a).cross(polygon.get(i+1).position().subtract(a)));
        return area.normalize();
    }
    private static BladeMesh.Vertex sideVertex(List<BladeMesh.Vertex> side,BladeMesh.Vertex target,double y,double z) {
        var a=side.getFirst();
        for (int i=1;i+1<side.size();i++) {
            var b=side.get(i); var c=side.get(i+1);
            var ab=b.position().subtract(a.position()); var ac=c.position().subtract(a.position());
            double det=ab.y*ac.z-ab.z*ac.y;
            if (Math.abs(det)<1e-12) continue;
            double dy=y-a.position().y, dz=z-a.position().z;
            double u=(dy*ac.z-dz*ac.y)/det, v=(ab.y*dz-ab.z*dy)/det;
            int[] data=target.data().clone();
            for (int k=4;k<=5;k++) {
                float start=Float.intBitsToFloat(a.data()[k]);
                double value=start+u*(Float.intBitsToFloat(b.data()[k])-start)+v*(Float.intBitsToFloat(c.data()[k])-start);
                float min=start,max=start;
                for(var corner:side){float uv=Float.intBitsToFloat(corner.data()[k]);min=Math.min(min,uv);max=Math.max(max,uv);}
                data[k]=Float.floatToRawIntBits((float)Math.clamp(value,min,max));
            }
            return new BladeMesh.Vertex(target.position(),data,a.texture());
        }
        return target;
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
