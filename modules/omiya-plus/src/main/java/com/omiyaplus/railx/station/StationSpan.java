package com.omiyaplus.railx.station;

import com.omiyaplus.railx.placement.FineHeading;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.*;
import java.util.*;

public record StationSpan(Kind kind, BlockPos control, Vec3 a, Vec3 b, Vec3 handleA, Vec3 handleB, String model, boolean reverse,double walkingHalfWidth, double cant) {
    public StationSpan(Kind kind, BlockPos control, Vec3 a, Vec3 b, Vec3 handleA, Vec3 handleB, String model, boolean reverse){
        this(kind,control,a,b,handleA,handleB,model,reverse,defaultWidth(kind),0);
    }
    private static double defaultWidth(Kind kind){return kind==Kind.ESCALATOR?.625:kind==Kind.STAIRS?1.125:2.45;}
    public enum Kind { CANOPY, STAIRS, ESCALATOR }
    public StationSpan {
        if(!Double.isFinite(cant)||Math.abs(cant)>20)throw new IllegalArgumentException("横倾限 ±20°");
        if(!Double.isFinite(walkingHalfWidth)||walkingHalfWidth<.2||walkingHalfWidth>6)throw new IllegalArgumentException("步行面半宽须在 0.2 至 6 格之间");
        if(handleA.distanceTo(a)>100||handleB.distanceTo(b)>100||Math.abs(a.x)>30_000_000||Math.abs(a.z)>30_000_000||Math.abs(b.x)>30_000_000||Math.abs(b.z)>30_000_000)throw new IllegalArgumentException("设施路径越界");
        if (a.distanceTo(b)>96 || a.distanceTo(b)<1 || !Double.isFinite(a.lengthSqr()+b.lengthSqr()+handleA.lengthSqr()+handleB.lengthSqr())
                || !(model.equals("") || model.matches("[a-f0-9]{64}")))
            throw new IllegalArgumentException("端点距离须在 1 至 96 格之间");
    }
    public static Vec3 heading(Vec3 direction) {
        Vec3 axis=FineHeading.tangent(FineHeading.snap(FineHeading.angle(direction)));
        return axis.dot(direction)<0 ? axis.scale(-1) : axis;
    }
    public static StationSpan place(Kind kind, BlockPos control, Vec3 first, Vec3 last, Vec3 firstAxis, Vec3 lastAxis){
        Vec3 delta=last.subtract(first).multiply(1,0,1);
        double run=delta.length();
        if(run<1.5 || run>96)throw new IllegalArgumentException("水平跨度须为 1.5 至 96 格");
        if(kind==Kind.CANOPY) {
            Vec3 u=heading(firstAxis), v=heading(lastAxis);
            if(u.dot(delta)<0)u=u.scale(-1);
            if(v.dot(delta)<0)v=v.scale(-1);
            if(Math.abs(first.y-last.y)>run*.5)throw new IllegalArgumentException("雨棚高差过大");
            return new StationSpan(kind,control,first,last,first.add(u.scale(run/3)),last.subtract(v.scale(run/3)),"",false);
        }
        Vec3 axis=heading(delta);
        Vec3 end=first.add(axis.scale(delta.dot(axis))).add(0,last.y-first.y,0);
        Vec3 a=first.y<end.y?first:end, b=first.y<end.y?end:first;
        double slope=(b.y-a.y)/run;
        if(slope<.10 || slope>.80)throw new IllegalArgumentException("请调整出口距离，使坡度在 10% 至 80% 之间");
        return new StationSpan(kind,control,a,b,a.lerp(b,1d/3),a.lerp(b,2d/3),"",false);
    }
    public StationSpan appearance(String id,boolean reversed){return new StationSpan(kind,control,a,b,handleA,handleB,id,reversed,StationModels.width(id,defaultWidth(kind)),cant);}
    public Vec3 at(double t){
        if(kind!=Kind.CANOPY)return a.lerp(b,t);
        double u=1-t;
        return a.scale(u*u*u).add(handleA.scale(3*u*u*t)).add(handleB.scale(3*u*t*t)).add(b.scale(t*t*t));
    }
    public Vec3 canopyPoint(int module,int count,double x,double y,double z){
        double t=(module+z/4)/count;
        Vec3 mid=at(t),along=at(t+.0001).subtract(at(t-.0001)).multiply(1,0,1).normalize();
        return mid.add(along.z*x,y+crossRise(x),-along.x*x);
    }
    public double crossRise(double x){return x*Math.tan(Math.toRadians(cant));}
    public double run(){return Math.hypot(b.x-a.x,b.z-a.z);}
    public int modules(){return Math.max(1,(int)Math.round(kind==Kind.CANOPY?run()/4:Math.max(run()/4,(b.y-a.y)/2)));}
    public Vec3 along(){return b.subtract(a).multiply(1,0,1).normalize();}
    public double halfWidth(){return walkingHalfWidth;}
    public double landing(){return kind==Kind.ESCALATOR?.875:13d/16;}
    public String asset(){return model.isEmpty()?"station:"+kind.name().toLowerCase(Locale.ROOT):model;}
    public CompoundTag save(){
        var n=new CompoundTag();n.putDouble("Cant",cant);n.putString("Kind",kind.name());n.putLong("Control",control.asLong());
        put(n,"A",a);put(n,"B",b);put(n,"HA",handleA);put(n,"HB",handleB);
        n.putString("Model",model);n.putBoolean("Reverse",reverse);n.putDouble("HalfWidth",walkingHalfWidth);return n;
    }
    public static StationSpan read(CompoundTag n){return new StationSpan(Kind.valueOf(n.getString("Kind")),BlockPos.of(n.getLong("Control")),
        vec(n,"A"),vec(n,"B"),vec(n,"HA"),vec(n,"HB"),n.getString("Model"),n.getBoolean("Reverse"),n.contains("HalfWidth")?n.getDouble("HalfWidth"):defaultWidth(Kind.valueOf(n.getString("Kind"))),n.getDouble("Cant"));}
    public static void put(CompoundTag n,String k,Vec3 v){n.putDouble(k+"x",v.x);n.putDouble(k+"y",v.y);n.putDouble(k+"z",v.z);}
    public static Vec3 vec(CompoundTag n,String k){return new Vec3(n.getDouble(k+"x"),n.getDouble(k+"y"),n.getDouble(k+"z"));}
}
