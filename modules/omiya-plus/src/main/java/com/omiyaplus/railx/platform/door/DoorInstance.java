package com.omiyaplus.railx.platform.door;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.UUID;

public final class DoorInstance {
    public final UUID id, curve;
    public final double parameter;
    public final boolean reversed, end, mirrored;
    public final Vec3 origin, along;
    public final String model;
    public DoorMotion motion=new DoorMotion();
    public DoorInstance(UUID id,UUID curve,double parameter,boolean reversed,boolean end,Vec3 origin,Vec3 along,String model) {
        this(id,curve,parameter,reversed,end,origin,along,model,false);
    }
    public DoorInstance(UUID id,UUID curve,double parameter,boolean reversed,boolean end,Vec3 origin,Vec3 along,String model,boolean mirrored) {
        this.id=id;this.curve=curve;this.parameter=parameter;this.reversed=reversed;this.end=end;
        this.mirrored=end&&mirrored;
        this.origin=origin;this.along=along.normalize();this.model=end&&DoorConfig.pairedEnd(model)?(mirrored?DoorConfig.SS43_END2:DoorConfig.SS43_END):model;
        DoorConfig.range(parameter,0,1);DoorConfig.range(origin.x,-30000000,30000000);
        DoorConfig.range(origin.y,-2048,2048);DoorConfig.range(origin.z,-30000000,30000000);
        if(!Double.isFinite(along.lengthSqr())||along.horizontalDistanceSqr()<.99)throw new IllegalArgumentException("Invalid door tangent");
        DoorConfig.asset(model,false);
    }
    private boolean reflectGeometry(){return mirrored&&!DoorConfig.pairedEnd(model);}
    /** Model X follows the red line, model Y is vertical, model Z points toward its right. */
    public Matrix4f transform() {
        float sign=reflectGeometry()?-1:1;
        return new Matrix4f().setColumn(0,new org.joml.Vector4f((float)along.x*sign,0,(float)along.z*sign,0))
            .setColumn(1,new org.joml.Vector4f(0,1,0,0))
            .setColumn(2,new org.joml.Vector4f((float)-along.z,0,(float)along.x,0));
    }
    public Vec3 world(Vec3 local) {
        return origin.add(along.scale(local.x*(reflectGeometry()?-1:1))).add(0,local.y,0).add(-along.z*local.z,0,along.x*local.z);
    }
    public CompoundTag save(){
        var t=new CompoundTag();t.putUUID("Id",id);t.putUUID("Curve",curve);t.putDouble("T",parameter);
        t.putBoolean("Reverse",reversed);t.putBoolean("End",end);t.putBoolean("Mirrored",mirrored);point(t,"Origin",origin);point(t,"Along",along);
        t.putString("Model",model);t.put("Motion",motion.save());return t;
    }
    public static DoorInstance load(CompoundTag t){
        var d=new DoorInstance(t.getUUID("Id"),t.getUUID("Curve"),t.getDouble("T"),t.getBoolean("Reverse"),t.getBoolean("End"),
            point(t,"Origin"),point(t,"Along"),t.getString("Model"),t.getBoolean("Mirrored"));d.motion=DoorMotion.load(t.getCompound("Motion"));return d;
    }
    public static void point(CompoundTag t,String key,Vec3 v){
        var p=new CompoundTag();p.putDouble("X",v.x);p.putDouble("Y",v.y);p.putDouble("Z",v.z);t.put(key,p);
    }
    public static Vec3 point(CompoundTag t,String key){
        var p=t.getCompound(key);return new Vec3(p.getDouble("X"),p.getDouble("Y"),p.getDouble("Z"));
    }
}

