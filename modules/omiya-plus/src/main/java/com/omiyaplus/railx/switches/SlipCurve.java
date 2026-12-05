package com.omiyaplus.railx.switches;

import net.minecraft.world.phys.*;
import java.util.*;

/** Shared client/server arc-length curve. Position, tangent, length and iterator all use this definition. */
public final class SlipCurve {
    public static final int VERSION=1,MAX_POINTS=4097;
    public final List<Vec3> points,tangents;
    public final Vec3 up;
    public final double length,radius,bladeStart,bladeEnd;
    /** The internal diverging route shares its approach with a through route. */
    public final boolean sharedLead;
    public final AABB bounds;
    private final double[] distance;
    public SlipCurve(List<Vec3> points,List<Vec3> tangents,Vec3 up,double radius,double bladeStart,double bladeEnd){
        this(points,tangents,up,radius,bladeStart,bladeEnd,radius<1e8);
    }
    public SlipCurve(List<Vec3> points,List<Vec3> tangents,Vec3 up,double radius,double bladeStart,double bladeEnd,boolean sharedLead){
        if(points.size()<2||points.size()>MAX_POINTS||points.size()!=tangents.size()||!Double.isFinite(radius)||radius<=0)throw new IllegalArgumentException("Invalid slip curve");
        this.points=List.copyOf(points);this.tangents=List.copyOf(tangents);this.up=up.normalize();this.radius=radius;this.sharedLead=sharedLead;
        if(!finite(up)||this.up.lengthSqr()<.99)throw new IllegalArgumentException("Invalid track plane");
        distance=new double[points.size()];AABB box=new AABB(points.getFirst(),points.getFirst());
        for(int i=0;i<points.size();i++){var p=points.get(i);var t=tangents.get(i);if(!finite(p)||!finite(t)||t.lengthSqr()<.9||t.lengthSqr()>1.1)throw new IllegalArgumentException("Invalid sample");
            if(i>0){double step=p.distanceTo(points.get(i-1));if(step<1e-7||step>2)throw new IllegalArgumentException("Invalid sample interval");distance[i]=distance[i-1]+step;}box=box.minmax(new AABB(p,p));}
        length=distance[distance.length-1];if(length>512||!Double.isFinite(bladeStart)||!Double.isFinite(bladeEnd)||bladeStart<0||bladeEnd<bladeStart||bladeEnd>length+.01)throw new IllegalArgumentException("Invalid curve span");
        this.bladeStart=bladeStart;this.bladeEnd=Math.min(length,bladeEnd);bounds=box.inflate(1.875);
    }
    private static boolean finite(Vec3 p){return Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z)&&Math.abs(p.x)<31e6&&Math.abs(p.z)<31e6&&Math.abs(p.y)<1e6;}
    private int index(double d){int i=Arrays.binarySearch(distance,d);return Math.clamp(i<0?-i-1:i,1,distance.length-1);}
    public Vec3 position(double t){double d=Math.clamp(t,0,1)*length;int i=index(d);return points.get(i-1).lerp(points.get(i),(d-distance[i-1])/(distance[i]-distance[i-1]));}
    public Vec3 tangent(double t){double d=Math.clamp(t,0,1)*length;int i=index(d);return tangents.get(i-1).lerp(tangents.get(i),(d-distance[i-1])/(distance[i]-distance[i-1])).normalize();}
    public Vec3 normal(double t){var tangent=tangent(t);return tangent.cross(up.cross(tangent)).normalize();}
    public int segments(){return Math.max(2,(int)Math.ceil(length*2));}
    public SlipCurve reverse(){List<Vec3> p=new ArrayList<>(points),t=new ArrayList<>();Collections.reverse(p);for(int i=tangents.size()-1;i>=0;i--)t.add(tangents.get(i).scale(-1));return new SlipCurve(p,t,up,radius,length-bladeEnd,length-bladeStart,sharedLead);}
    public double nearest(Vec3 point){double best=Double.POSITIVE_INFINITY,result=0;
        for(int i=1;i<points.size();i++){var a=points.get(i-1);var delta=points.get(i).subtract(a);double t=Math.clamp(point.subtract(a).dot(delta)/delta.lengthSqr(),0,1);double error=point.distanceToSqr(a.add(delta.scale(t)));if(error<best){best=error;result=distance[i-1]+t*(distance[i]-distance[i-1]);}}return result;}
    public SlipCurve slice(double from,double to){
        int n=Math.max(2,(int)Math.ceil((to-from)*8));List<Vec3> p=new ArrayList<>(),t=new ArrayList<>();
        for(int i=0;i<=n;i++){double u=(from+(to-from)*i/n)/length;p.add(position(u));t.add(tangent(u));}
        return new SlipCurve(p,t,up,radius,Math.clamp(bladeStart-from,0,to-from),Math.clamp(bladeEnd-from,0,to-from),sharedLead);
    }
}
