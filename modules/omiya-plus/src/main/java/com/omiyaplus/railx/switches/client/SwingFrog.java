package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.BladeAnimation;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Common crossing: two fixed heel rails join one shared swinging nose.
 * Unlike a switch diamond, its two positive legs never move independently. */
final class SwingFrog {
    record Shape(List<List<BladeMesh.Vertex>> wings,List<List<List<BladeMesh.Vertex>>> poses) {}
    static boolean supports(MovableFrog.Core c){return Objects.equals(c.a().track().junction(),c.b().track().junction())
        &&c.a().side()==c.a().track().bladeSide()&&c.b().side()==c.b().track().bladeSide();}

    static double lead(MovableFrog.Core c){return Math.min(c.a().clearance(),c.a().reach()*.7);}
    static Vec3 tip(MovableFrog.Core c,double pose){
        var a=c.a();var b=c.b();double lead=lead(c);
        Vec3 pa=a.track().route().rail(a.crossing()-lead,a.side()),pb=b.track().route().rail(b.crossing()-lead,b.side());
        Vec3 across=pb.subtract(pa).normalize();
        double tipWidth=Math.max(a.track().width(),b.track().width())*.06;
        return pa.add(across.scale(a.track().width()+tipWidth-.001)).lerp(pb.subtract(across.scale(b.track().width()+tipWidth-.001)),pose);
    }
    static Vec3 axis(MovableFrog.Core c){return c.a().track().route().at(c.a().crossing()).forward()
        .add(c.b().track().route().at(c.b().crossing()).forward()).normalize();}
    static Vec3 center(MovableFrog.Core c,MovableFrog.Arm arm,double t,double pose){
        Vec3 start=tip(c,pose);var heel=arm.track().route().at(arm.crossing()+arm.reach());
        Vec3 end=arm.track().route().rail(heel.distance(),arm.side());double length=end.distanceTo(start);
        Vec3 first=start.add(axis(c).scale(length/3)),last=end.subtract(heel.forward().scale(length/3));
        double u=1-t;return start.scale(u*u*u).add(first.scale(3*u*u*t)).add(last.scale(3*u*t*t)).add(end.scale(t*t*t));
    }
    static Shape build(MovableFrog.Core core,List<List<BladeMesh.Vertex>> sourceA,List<List<BladeMesh.Vertex>> sourceB){
        List<List<BladeMesh.Vertex>> wings=new ArrayList<>();List<FlangeCut> obstacles=new ArrayList<>();
        for(boolean first:new boolean[]{true,false}){
            var arm=first?core.a():core.b();var other=first?core.b():core.a();var source=first?sourceA:sourceB;
            var line=wing(core,arm,other);wings.addAll(GuardMesh.buildWing(line,source));
            for(int i=1;i<line.points().size();i++){
                var a=line.points().get(i-1);var b=line.points().get(i);var f=b.center().subtract(a.center()).normalize();
                var right=f.cross(a.up()).normalize();double width=arm.track().width()+.0005;
                obstacles.add(new FlangeCut(a.center().lerp(b.center(),.5),f,right,a.up(),a.center().distanceTo(b.center())/2+.001,-width,width));
            }
        }
        List<List<List<BladeMesh.Vertex>>> poses=new ArrayList<>();
        for(int i=0;i<=16;i++){
            double pose=i/16d;List<List<BladeMesh.Vertex>> vee=new ArrayList<>();
            Vec3 rootA=core.a().track().route().rail(core.a().crossing()+core.a().reach(),core.a().side());
            Vec3 rootB=core.b().track().route().rail(core.b().crossing()+core.b().reach(),core.b().side());
            Vec3 up=core.a().track().route().at(core.a().crossing()).up();
            Vec3 splitDirection=rootA.lerp(rootB,.5).subtract(tip(core,pose)).normalize();
            Vec3 normal=splitDirection.cross(up).normalize();if(rootA.subtract(rootB).dot(normal)<0)normal=normal.scale(-1);
            final Vec3 planeNormal=normal;final Vec3 origin=tip(core,pose);
            for(boolean first:new boolean[]{true,false}){
                var mesh=leg(core,first?core.a():core.b(),first?sourceA:sourceB,pose);
                // The two half profiles share one seam. Internal overlap faces
                // are removed without adding a cap inside the solid nose.
                for(var p:mesh){var q=BladeMesh.clip(p,v->v.position().subtract(origin).dot(planeNormal),first);if(!q.isEmpty())vee.add(q);}
            }
            poses.add(MeshClip.subtract(vee,obstacles));
        }
        return new Shape(List.copyOf(wings),List.copyOf(poses));
    }
    private static GuardNetwork.Line wing(MovableFrog.Core c,MovableFrog.Arm arm,MovableFrog.Arm other){
        List<GuardNetwork.Point> points=new ArrayList<>();double from=-arm.reach(),to=Math.min(arm.reach(),arm.clearance());
        double sign=Math.signum(arm.track().route().rail(arm.crossing()-lead(c),arm.side())
            .subtract(other.track().route().rail(other.crossing()-lead(c),other.side())).dot(other.track().route().at(other.crossing()).right()));
        int count=(int)Math.ceil((to-from)/.25);
        List<Vec3> centers=new ArrayList<>();
        for(int i=0;i<=count;i++){double s=from+(to-from)*i/count;var f=other.track().route().at(other.crossing()+s);
            Vec3 own=arm.track().route().rail(arm.crossing()+s,arm.side());
            Vec3 outside=other.track().route().rail(other.crossing()+s,other.side()).add(f.right().scale(sign*(arm.track().width()+other.track().width()+arm.track().gap())));
            centers.add(own.lerp(outside,BladeAnimation.smooth((s+lead(c))/Math.max(.1,lead(c)))));
        }
        for(int i=0;i<centers.size();i++){var up=arm.track().route().at(arm.crossing()).up();
            var direction=centers.get(Math.min(centers.size()-1,i+1)).subtract(centers.get(Math.max(0,i-1))).normalize();
            points.add(new GuardNetwork.Point(centers.get(i),up,up.cross(direction).normalize()));}
        return new GuardNetwork.Line(arm.track(),arm.side(),List.copyOf(points),false,arm.track());
    }
    private static List<List<BladeMesh.Vertex>> leg(MovableFrog.Core c,MovableFrog.Arm arm,List<List<BladeMesh.Vertex>> source,double pose){
        double low=source.stream().flatMap(List::stream).mapToDouble(v->v.position().z).min().orElseThrow()+.001;
        double high=source.stream().flatMap(List::stream).mapToDouble(v->v.position().z).max().orElseThrow()-.001;
        List<List<BladeMesh.Vertex>> result=new ArrayList<>();int steps=(int)Math.ceil((lead(c)+arm.reach())/.25);
        for(int i=0;i<steps;i++)for(var p:source){var q=BladeMesh.clip(p,v->v.position().z-low,true);q=BladeMesh.clip(q,v->high-v.position().z,true);
            if(q.isEmpty())continue;List<BladeMesh.Vertex> mapped=new ArrayList<>();
            for(var v:q){double t=(i+(v.position().z-low)/(high-low))/steps;mapped.add(new BladeMesh.Vertex(position(c,arm,t,v.position(),pose),v.data(),v.texture()));}result.add(mapped);
        }
        for(var cap:MeshClip.caps(source,new MeshClip.Plane(new Vec3(0,0,1),-(low+high)/2),new Vec3(0,0,-1)))
            result.add(cap.stream().map(v->new BladeMesh.Vertex(position(c,arm,0,v.position(),pose),v.data(),v.texture())).toList());
        return result;
    }
    private static Vec3 position(MovableFrog.Core c,MovableFrog.Arm arm,double t,Vec3 local,double pose){
        var up=arm.track().route().at(arm.crossing()+arm.reach()*t).up();
        Vec3 tangent=center(c,arm,Math.min(1,t+.0001),pose).subtract(center(c,arm,Math.max(0,t-.0001),pose)).normalize();
        double width=.06+.94*BladeAnimation.smooth(t/.6);
        return center(c,arm,t,pose).add(0,3/16d,0).subtract(tangent.cross(up).normalize().scale(local.x*width)).add(up.scale(local.y-.12890625));
    }
}
