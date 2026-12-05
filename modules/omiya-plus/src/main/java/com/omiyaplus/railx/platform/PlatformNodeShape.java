package com.omiyaplus.railx.platform;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;
import java.util.*;

/** Rasterizes the rotated 2 m x 1 m deck, keeping diagonal collision close to the model. */
public final class PlatformNodeShape {
    public static VoxelShape create(Vec3 axis,Vec3 offset) {
        return create(axis,new Vec3(0,1,0),offset);
    }
    public static VoxelShape create(Vec3 axis,Vec3 normal,Vec3 offset) {
        if(Math.abs(axis.y)>1e-8||normal.distanceToSqr(new Vec3(0,1,0))>1e-12) {
            var frame=PlatformFrame.of(axis,normal);VoxelShape result=Shapes.empty();
            for(double x=-1;x<1-1e-8;x+=.125)for(double z=-.5;z<.5-1e-8;z+=.125) {
                net.minecraft.world.phys.AABB box=null;
                for(double side:new double[]{x,x+.125})for(double along:new double[]{z,z+.125})for(double y:new double[]{PlatformGeometry.BOTTOM,PlatformGeometry.TOP}) {
                    Vec3 p=new Vec3(.5,0,.5).add(offset).add(frame.transform(side,y,along));
                    box=box==null?new net.minecraft.world.phys.AABB(p,p):box.minmax(new net.minecraft.world.phys.AABB(p,p));
                }
                result=Shapes.joinUnoptimized(result,Shapes.create(box),BooleanOp.OR);
            }
            return result;
        }
        Vec3 t=new Vec3(axis.x,0,axis.z).normalize(),r=new Vec3(t.z,0,-t.x),c=new Vec3(.5,0,.5).add(offset);
        List<Vec3> poly=List.of(c.add(t.scale(-.5)).add(r.scale(-1)),c.add(t.scale(-.5)).add(r),c.add(t.scale(.5)).add(r),c.add(t.scale(.5)).add(r.scale(-1)));
        double min=poly.stream().mapToDouble(p->p.x).min().orElseThrow(),max=poly.stream().mapToDouble(p->p.x).max().orElseThrow();
        VoxelShape shape=Shapes.empty();
        for(int x=(int)Math.floor(min*32);x<(int)Math.ceil(max*32);x++) {
            List<Vec3> strip=clip(clip(poly,x/32.0,true),(x+1)/32.0,false);if(strip.size()<3)continue;
            double lo=strip.stream().mapToDouble(p->p.z).min().orElseThrow(),hi=strip.stream().mapToDouble(p->p.z).max().orElseThrow();
            if(hi-lo<1e-8)continue;
            shape=Shapes.joinUnoptimized(shape,Shapes.box(x/32.0,offset.y+PlatformGeometry.BOTTOM,lo,(x+1)/32.0,offset.y+PlatformGeometry.TOP,hi),BooleanOp.OR);
        }
        return shape.optimize();
    }
    private static List<Vec3> clip(List<Vec3> in,double x,boolean right) {
        List<Vec3> out=new ArrayList<>();if(in.isEmpty())return out;
        Vec3 last=in.getLast();boolean was=right?last.x>=x:last.x<=x;
        for(Vec3 p:in){boolean inside=right?p.x>=x:p.x<=x;if(inside!=was)out.add(last.lerp(p,(x-last.x)/(p.x-last.x)));if(inside)out.add(p);last=p;was=inside;}
        return out;
    }
}
