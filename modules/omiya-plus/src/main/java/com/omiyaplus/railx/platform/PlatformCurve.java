package com.omiyaplus.railx.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Immutable render/collision snapshot. Native curves copy the actual track's four controls. */
public record PlatformCurve(UUID id, BlockPos start, BlockPos end, Direction startAxis,
                            Direction endAxis, int style, int paidItems, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, Vec3 n0, Vec3 n1) {
    public static final int MAX_DISTANCE = 256;
    public static final int MAX_ARC_LENGTH = MAX_DISTANCE * 3 / 2;
    public PlatformCurve(UUID id,BlockPos start,BlockPos end,Direction a,Direction b,int style,int paid) {
        this(id,start,end,a,b,style,paid,null,null,null,null,new Vec3(0,1,0),new Vec3(0,1,0));
    }
    public PlatformCurve(UUID id,BlockPos start,BlockPos end,Direction a,Direction b,int style,int paid,Vec3 p0,Vec3 p1,Vec3 p2,Vec3 p3) {
        this(id,start,end,a,b,style,paid,p0,p1,p2,p3,new Vec3(0,1,0),new Vec3(0,1,0));
    }
    public PlatformCurve {
        start = start.immutable(); end = end.immutable();
        double d = start.distSqr(end);
        if (id == null || d < 4 || d > MAX_DISTANCE * MAX_DISTANCE || (p0==null&&start.getY() != end.getY())
            || Math.abs(start.getX())>30_000_000 || Math.abs(start.getZ())>30_000_000
            || Math.abs(end.getX())>30_000_000 || Math.abs(end.getZ())>30_000_000
            || startAxis.getAxis().isVertical() || endAxis.getAxis().isVertical()
            || style < 0 || style > 1 || paidItems < 0 || paidItems > 128)
            throw new IllegalArgumentException("Invalid platform curve");
        if(p0!=null) {
            for(Vec3 p:new Vec3[]{p0,p1,p2,p3})
                if(p==null||!Double.isFinite(p.x)||!Double.isFinite(p.y)||!Double.isFinite(p.z)
                    ||p.distanceTo(Vec3.atBottomCenterOf(start))>MAX_DISTANCE*3)
                    throw new IllegalArgumentException("Invalid native platform controls");
        } else if(p1!=null||p2!=null||p3!=null)throw new IllegalArgumentException("Incomplete controls");
        if(n0==null||n1==null||!Double.isFinite(n0.lengthSqr())||!Double.isFinite(n1.lengthSqr())||n0.lengthSqr()<.5||n1.lengthSqr()<.5)
            throw new IllegalArgumentException("Invalid platform normal");
    }
    public boolean nativeCurve() { return p0!=null; }
    /** Retain the former sampling density when a connection exceeds 64 metres. */
    public int samples() { return Math.max(512,(int)Math.ceil(a().distanceTo(b())*8)); }
    public Vec3 a() { return p0==null?Vec3.atBottomCenterOf(start):p0; }
    public Vec3 b() { return p3==null?Vec3.atBottomCenterOf(end):p3; }
    private Vec3 axis(Direction direction) {
        Vec3 v = Vec3.atLowerCornerOf(direction.getNormal());
        return v.dot(b().subtract(a())) < 0 ? v.scale(-1) : v;
    }
    public Vec3 position(double t) {
        double h = a().distanceTo(b()) / 3, u = 1 - t;
        Vec3 c = p1==null?a().add(axis(startAxis).scale(h)):p1, d = p2==null?b().subtract(axis(endAxis).scale(h)):p2;
        return a().scale(u*u*u).add(c.scale(3*u*u*t)).add(d.scale(3*u*t*t)).add(b().scale(t*t*t));
    }
    public Vec3 tangent(double t) {
        double h = a().distanceTo(b()) / 3, u = 1 - t;
        Vec3 c = p1==null?a().add(axis(startAxis).scale(h)):p1, d = p2==null?b().subtract(axis(endAxis).scale(h)):p2;
        return c.subtract(a()).scale(3*u*u).add(d.subtract(c).scale(6*u*t)).add(b().subtract(d).scale(3*t*t)).normalize();
    }
    public boolean touches(BlockPos pos) { return start.equals(pos) || end.equals(pos); }
    public boolean connects(BlockPos p, BlockPos q) { return touches(p) && touches(q); }
    public int styleFrom(BlockPos node,Direction facing,int nodeStyle) {
        Vec3 along=tangent(start.equals(node)?0:1);
        return nodeStyle ^ (along.dot(Vec3.atLowerCornerOf(facing.getNormal()))<0?1:0);
    }
    public Vec3 normal(double t) { return n0.lerp(n1,t).normalize(); }
    public PlatformCurve withStyle(int value) { return new PlatformCurve(id,start,end,startAxis,endAxis,value,paidItems,p0,p1,p2,p3,n0,n1); }
    public CompoundTag save() {
        var tag = new CompoundTag(); tag.putUUID("Id",id); tag.putLong("Start",start.asLong()); tag.putLong("End",end.asLong());
        tag.putString("StartAxis",startAxis.getName()); tag.putString("EndAxis",endAxis.getName());
        tag.putInt("Style",style); tag.putInt("Paid",paidItems);
        if(nativeCurve()) { writePoint(tag,"P0",p0);writePoint(tag,"P1",p1);writePoint(tag,"P2",p2);writePoint(tag,"P3",p3);writePoint(tag,"N0",n0);writePoint(tag,"N1",n1); }
        return tag;
    }
    private static void writePoint(CompoundTag tag,String key,Vec3 p) {
        CompoundTag point=new CompoundTag();point.putDouble("X",p.x);point.putDouble("Y",p.y);point.putDouble("Z",p.z);tag.put(key,point);
    }
    private static Vec3 readPoint(CompoundTag tag,String key) {
        if(!tag.contains(key,10))throw new IllegalArgumentException("Missing platform control "+key);
        CompoundTag point=tag.getCompound(key);return new Vec3(point.getDouble("X"),point.getDouble("Y"),point.getDouble("Z"));
    }
    public static PlatformCurve load(CompoundTag tag) {
        Direction a = Direction.byName(tag.getString("StartAxis")), b = Direction.byName(tag.getString("EndAxis"));
        if (a == null || b == null) throw new IllegalArgumentException("Missing platform axis");
        return new PlatformCurve(tag.getUUID("Id"),BlockPos.of(tag.getLong("Start")),BlockPos.of(tag.getLong("End")),a,b,tag.getInt("Style"),tag.getInt("Paid"),
            tag.contains("P0")?readPoint(tag,"P0"):null,tag.contains("P0")?readPoint(tag,"P1"):null,
            tag.contains("P0")?readPoint(tag,"P2"):null,tag.contains("P0")?readPoint(tag,"P3"):null,
            tag.contains("N0")?readPoint(tag,"N0"):new Vec3(0,1,0),tag.contains("N1")?readPoint(tag,"N1"):new Vec3(0,1,0));
    }
}
