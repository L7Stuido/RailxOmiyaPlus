package com.omiyaplus.railx.switches;

import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Layouts and effective paths belong to the addon, not RailX's graph wire format. */
public final class TurnoutLayouts extends SavedData {
    // Below the 1 MiB clientbound payload limit, including NBT/edge metadata.
    public static final int MAX_TOTAL_SAMPLES=16000;
    public record Component(Map<String,Double> toes,Map<String,SlipCurve> curves,Set<String> edges) {
        public Component{toes=Map.copyOf(toes);curves=Map.copyOf(curves);edges=Set.copyOf(edges);
            if(curves.size()>32||edges.size()>512||curves.values().stream().mapToInt(c->c.points.size()).sum()>MAX_TOTAL_SAMPLES)throw new IllegalArgumentException("size");}
        public String id(){return toes.keySet().stream().sorted().findFirst().orElseThrow();}
    }
    private final Map<String,Component> values=new TreeMap<>();
    private long revision;
    public long revision(){return revision;}
    public Map<String,Component> values(){return Collections.unmodifiableMap(values);}
    public void set(Set<String> nodes,Component component){values.values().removeIf(c->!Collections.disjoint(c.toes.keySet(),nodes));if(component!=null)values.put(component.id(),component);revision++;setDirty();}
    public static TurnoutLayouts get(ServerLevel level){return level.getDataStorage().computeIfAbsent(new Factory<>(TurnoutLayouts::new,TurnoutLayouts::load),"railxomiyaplus_turnout_layouts");}
    public static TurnoutLayouts load(CompoundTag tag,HolderLookup.Provider registries){var out=new TurnoutLayouts();if(tag.getInt("Version")!=SlipCurve.VERSION)return out;
        var list=tag.getList("Components",10);for(int i=0;i<list.size();i++)try{var c=read(list.getCompound(i));out.values.put(c.id(),c);}catch(RuntimeException ignored){}return out;}
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){tag.putInt("Version",SlipCurve.VERSION);ListTag list=new ListTag();values.values().forEach(c->list.add(write(c)));tag.put("Components",list);return tag;}
    public static CompoundTag write(Component c){var tag=new CompoundTag();tag.putInt("Version",SlipCurve.VERSION);var toes=new CompoundTag();c.toes.forEach(toes::putDouble);tag.put("Toes",toes);
        var curves=new CompoundTag();c.curves.forEach((key,curve)->{var data=new CompoundTag();long[] points=new long[curve.points.size()*6];for(int i=0;i<curve.points.size();i++){var p=curve.points.get(i);var t=curve.tangents.get(i);double[] coords={p.x,p.y,p.z,t.x,t.y,t.z};for(int j=0;j<6;j++)points[i*6+j]=Double.doubleToLongBits(coords[j]);}
            data.putLongArray("Samples",points);data.putDouble("UpX",curve.up.x);data.putDouble("UpY",curve.up.y);data.putDouble("UpZ",curve.up.z);data.putDouble("Radius",curve.radius);data.putDouble("BladeStart",curve.bladeStart);data.putDouble("BladeEnd",curve.bladeEnd);data.putBoolean("SharedLead",curve.sharedLead);curves.put(key,data);});tag.put("Curves",curves);
        ListTag edges=new ListTag();c.edges.stream().sorted().forEach(e->edges.add(StringTag.valueOf(e)));tag.put("Edges",edges);return tag;}
    public static Component read(CompoundTag tag){
        if(tag.getInt("Version")!=SlipCurve.VERSION)throw new IllegalArgumentException("Layout version");var toesTag=tag.getCompound("Toes");if(toesTag.size()!=4)throw new IllegalArgumentException("Four ends required");
        Map<String,Double> toes=new TreeMap<>();for(String key:toesTag.getAllKeys()){double d=toesTag.getDouble(key);if(key.length()>512||!Double.isFinite(d)||d<0||d>256)throw new IllegalArgumentException("Invalid toe");toes.put(key,d);}
        Map<String,SlipCurve> curves=new TreeMap<>();var curvesTag=tag.getCompound("Curves");if(curvesTag.size()>32)throw new IllegalArgumentException("Too many curve sections");
        int totalSamples=0;
        for(String key:curvesTag.getAllKeys()){if(!key.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid curve key");var data=curvesTag.getCompound(key);long[] values=data.getLongArray("Samples");if(values.length%6!=0||values.length>SlipCurve.MAX_POINTS*6||(totalSamples+=values.length/6)>MAX_TOTAL_SAMPLES)throw new IllegalArgumentException("Invalid samples");
            List<Vec3> points=new ArrayList<>(),tangents=new ArrayList<>();for(int i=0;i<values.length;i+=6){points.add(new Vec3(Double.longBitsToDouble(values[i]),Double.longBitsToDouble(values[i+1]),Double.longBitsToDouble(values[i+2])));tangents.add(new Vec3(Double.longBitsToDouble(values[i+3]),Double.longBitsToDouble(values[i+4]),Double.longBitsToDouble(values[i+5])));}
            curves.put(key,new SlipCurve(points,tangents,new Vec3(data.getDouble("UpX"),data.getDouble("UpY"),data.getDouble("UpZ")),data.getDouble("Radius"),data.getDouble("BladeStart"),data.getDouble("BladeEnd"),data.contains("SharedLead",Tag.TAG_BYTE)?data.getBoolean("SharedLead"):data.getDouble("Radius")<1e8));}
        Set<String> edges=new HashSet<>();var list=tag.getList("Edges",8);if(list.size()>512)throw new IllegalArgumentException("Too many edges");for(int i=0;i<list.size();i++){String edge=list.getString(i);if(edge.length()>1024)throw new IllegalArgumentException("Invalid edge");edges.add(edge);}return new Component(toes,curves,edges);
    }
    public static Component component(FourEndTurnout.Solved solved){Map<String,SlipCurve> curves=new TreeMap<>();solved.curves().forEach((edge,curve)->curves.put(SlipRegistry.signature(edge.getTurn()),curve));
        Set<String> edges=new HashSet<>();for(var path:solved.paths())for(var edge:path.edges())edges.add(TurnoutIds.edge(edge));var component=new Component(solved.bladeStarts(),curves,edges);
        try{var bytes=new java.io.ByteArrayOutputStream();NbtIo.write(write(component),new java.io.DataOutputStream(bytes));if(bytes.size()>900000)throw new IllegalArgumentException("size");}
        catch(java.io.IOException e){throw new IllegalArgumentException("size");}return component;}
}
