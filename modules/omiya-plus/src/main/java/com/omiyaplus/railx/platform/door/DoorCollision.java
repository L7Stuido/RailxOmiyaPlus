package com.omiyaplus.railx.platform.door;

import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;

/** Same rigid hierarchy as rendering. Rasterized horizontal polygons bound error to 1/32 m. */
public final class DoorCollision {
    public static AABB bounds(DoorInstance d,DoorModel m){
        return transform(d,m.sweep,new Matrix4f());
    }
    private static AABB transform(DoorInstance d,AABB box,Matrix4f pose) {
        AABB local=DoorModel.box(new Vector3f((float)box.minX,(float)box.minY,(float)box.minZ),
            new Vector3f((float)box.maxX,(float)box.maxY,(float)box.maxZ),new Matrix4f(d.transform()).mul(pose));
        return local.move(d.origin);
    }
    public static List<AABB> boxes(DoorInstance d,DoorModel model,double phase,boolean movingOnly) {
        var solids=movingOnly?model.solids.stream().filter(s->moves(model,s.bone())).toList():model.solids;
        return raster(d,solids,model.pose(phase));
    }
    public static List<AABB> boxes(DoorInstance d,DoorModel model,List<Double> phases){return raster(d,model.solids,model.pose(phases));}
    public static List<AABB> envelopeBoxes(DoorInstance d,DoorModel model){return raster(d,model.motionSolids,new Matrix4f[]{new Matrix4f()});}
    private static List<AABB> raster(DoorInstance d,List<DoorModel.Solid> solids,Matrix4f[] bones){
        List<AABB> boxes=new ArrayList<>();
        for(var solid:solids){
            Matrix4f pose=new Matrix4f(d.transform()).mul(bones[solid.bone()]).mul(solid.local());
            AABB b=solid.box();List<Vec3> points=new ArrayList<>();double low=Double.POSITIVE_INFINITY,high=Double.NEGATIVE_INFINITY;
            for(int i=0;i<8;i++){
                var v=pose.transformPosition(new Vector3f((float)((i&1)==0?b.minX:b.maxX),
                    (float)((i&2)==0?b.minY:b.maxY),(float)((i&4)==0?b.minZ:b.maxZ)));
                points.add(new Vec3(v.x,0,v.z));low=Math.min(low,v.y);high=Math.max(high,v.y);
            }
            var poly=hull(points);if(poly.size()<3)continue;
            double minX=poly.stream().mapToDouble(p->p.x).min().orElse(0),maxX=poly.stream().mapToDouble(p->p.x).max().orElse(0);
            if(maxX-minX<1e-6||high-low<1e-6)continue;
            for(double x=Math.floor(minX*32)/32;x<maxX-1e-8;x+=1d/32){
                var clipped=clip(clip(poly,x,true),x+1d/32,false);if(clipped.size()<3)continue;
                double z0=clipped.stream().mapToDouble(p->p.z).min().orElse(0),z1=clipped.stream().mapToDouble(p->p.z).max().orElse(0);
                if(z1-z0>1e-7)boxes.add(new AABB(Math.max(x,minX),low,z0,Math.min(x+1d/32,maxX),high,z1).move(d.origin));
            }
        }return boxes;
    }
    public static boolean moves(DoorModel model,int bone){
        return model.motionRoot(bone)>=0;
    }
    /** Short sequential swept intervals, then a local contact search. A non-monotone whole clip is never bisected. */
    public static double safePhase(DoorInstance door,DoorModel model,double next,List<AABB> entities) {
        return safePhase(door,model,-1,door.motion.phase,next,entities);
    }
    public static double safePhase(DoorInstance door,DoorModel model,int part,double start,double next,List<AABB> entities) {
        if(entities.isEmpty())return next;double previous=start;
        int steps=Math.max(1,(int)Math.ceil(Math.abs(next-previous)*model.travelPerPhase/.025));
        for(int i=1;i<=steps;i++){
            double p=start+(next-start)*i/steps;
            if(sweepHits(door,model,part,previous,p,entities)){
                double safe=previous,hit=p;
                for(int j=0;j<10;j++){double mid=(safe+hit)/2;if(sweepHits(door,model,part,safe,mid,entities))hit=mid;else safe=mid;}
                return safe;
            }previous=p;
        }return next;
    }
    private static boolean sweepHits(DoorInstance d,DoorModel m,int part,double a,double b,List<AABB> entities) {
        var pa=m.pose(a);var pb=m.pose(b);
        for(var s:m.solids)if(moves(m,s.bone())&&(part<0||m.motionRoot(s.bone())==part)){
            // Subdivide the rigid solid before bounding the sweep, avoiding huge diagonal AABBs.
            AABB box=s.box();int n=Math.max(1,(int)Math.ceil(box.getXsize()*32));
            for(int i=0;i<n;i++){
                var slice=new AABB(box.minX+box.getXsize()*i/n,box.minY,box.minZ,box.minX+box.getXsize()*(i+1)/n,box.maxY,box.maxZ);
                double padding=.001+m.travelPerPhase*Math.abs(b-a)/2;
                AABB swept=transform(d,slice,new Matrix4f(pa[s.bone()]).mul(s.local()))
                    .minmax(transform(d,slice,new Matrix4f(pb[s.bone()]).mul(s.local()))).inflate(padding);
                for(var e:entities)if(swept.intersects(e))return true;
            }
        }return false;
    }
    private static List<Vec3> hull(List<Vec3> points){
        points=new ArrayList<>(points);points.sort(Comparator.comparingDouble((Vec3 p)->p.x).thenComparingDouble(p->p.z));
        List<Vec3> h=new ArrayList<>();for(var p:points){while(h.size()>1&&cross(h.get(h.size()-2),h.getLast(),p)<=1e-10)h.removeLast();h.add(p);}
        int lower=h.size();for(int i=points.size()-2;i>=0;i--){var p=points.get(i);while(h.size()>lower&&cross(h.get(h.size()-2),h.getLast(),p)<=1e-10)h.removeLast();h.add(p);}
        if(h.size()>1)h.removeLast();return h;
    }
    private static double cross(Vec3 a,Vec3 b,Vec3 c){return (b.x-a.x)*(c.z-a.z)-(b.z-a.z)*(c.x-a.x);}
    private static List<Vec3> clip(List<Vec3> in,double x,boolean right){
        List<Vec3> out=new ArrayList<>();if(in.isEmpty())return out;var last=in.getLast();boolean was=right?last.x>=x:last.x<=x;
        for(var p:in){boolean yes=right?p.x>=x:p.x<=x;if(yes!=was)out.add(last.lerp(p,(x-last.x)/(p.x-last.x)));if(yes)out.add(p);was=yes;last=p;}return out;
    }
}

