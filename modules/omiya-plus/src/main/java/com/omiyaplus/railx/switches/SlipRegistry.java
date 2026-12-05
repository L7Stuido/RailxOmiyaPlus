package com.omiyaplus.railx.switches;

import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.io.*;
import java.security.*;

public final class SlipRegistry {
    private record Snapshot(Map<String,SlipCurve> curves,Map<String,Double> toes){}
    private static final Map<String,Snapshot> SERVER=new java.util.concurrent.ConcurrentHashMap<>(),CLIENT=new java.util.concurrent.ConcurrentHashMap<>();
    public static volatile long clientRevision;
    private static final Map<String,Set<net.minecraft.core.BlockPos>> CLIENT_REFRESH=new HashMap<>();
    private SlipRegistry(){}
    public static void install(String dimension,Collection<TurnoutLayouts.Component> components,boolean client){
        Map<String,SlipCurve> curves=new HashMap<>();Map<String,Double> toes=new HashMap<>();for(var c:components){curves.putAll(c.curves());toes.putAll(c.toes());}
        var old=(client?CLIENT:SERVER).put(dimension,new Snapshot(Map.copyOf(curves),Map.copyOf(toes)));if(client){
            synchronized(CLIENT_REFRESH){var refresh=CLIENT_REFRESH.computeIfAbsent(dimension,k->new HashSet<>());rememberEnds(refresh,curves.values());if(old!=null)rememberEnds(refresh,old.curves.values());}clientRevision++;
        }
    }
    private static void rememberEnds(Set<net.minecraft.core.BlockPos> refresh,Collection<SlipCurve> curves){for(var c:curves){refresh.add(net.minecraft.core.BlockPos.containing(c.points.getFirst()));refresh.add(net.minecraft.core.BlockPos.containing(c.points.getLast()));}}
    public static Set<net.minecraft.core.BlockPos> takeClientRefresh(String dimension){synchronized(CLIENT_REFRESH){var positions=CLIENT_REFRESH.remove(dimension);return positions==null?Set.of():positions;}}
    public static void clear(boolean client){(client?CLIENT:SERVER).clear();if(client){synchronized(CLIENT_REFRESH){CLIENT_REFRESH.clear();}clientRevision++;}}
    public static boolean hasLayouts(String dimension,boolean client){var s=(client?CLIENT:SERVER).get(dimension);return s!=null&&!s.curves.isEmpty();}
    public static Object snapshot(String dimension,boolean client){return (client?CLIENT:SERVER).get(dimension);}
    public static double toe(String dimension,String node,boolean client){var snapshot=(client?CLIENT:SERVER).get(dimension);return snapshot==null?-1:snapshot.toes.getOrDefault(node,-1d);}
    public static void attach(BezierConnection c,String dimension,boolean client){if(!(c instanceof SlipAccess access))return;var snapshot=(client?CLIENT:SERVER).get(dimension);
        long source=snapshot==null||snapshot.curves.isEmpty()?0:sourceStamp(c);
        if(access.omiya$stamp()==snapshot&&access.omiya$sourceStamp()==source)return;access.omiya$stamp(snapshot);access.omiya$sourceStamp(source);
        var next=snapshot==null||snapshot.curves.isEmpty()?null:snapshot.curves.get(signature(c));if(access.omiya$curve()!=next)access.omiya$curve(next);}
    private static long sourceStamp(BezierConnection c){
        // No allocations or SHA in the sampling path. Also catches in-place Flexi edits.
        long h=31L*c.bePositions.getFirst().asLong()+c.bePositions.getSecond().asLong();
        h=mix(h,c.starts.getFirst());h=mix(h,c.starts.getSecond());h=mix(h,c.axes.getFirst());h=mix(h,c.axes.getSecond());h=mix(h,c.normals.getFirst());h=mix(h,c.normals.getSecond());
        h=h*31+System.identityHashCode(c.getMaterial());if(c.smoothing!=null)h=(h*31+c.smoothing.getFirst())*31+c.smoothing.getSecond();return h;
    }
    private static long mix(long h,Vec3 p){return ((h*31+Double.doubleToLongBits(p.x))*31+Double.doubleToLongBits(p.y))*31+Double.doubleToLongBits(p.z);}
    public static SlipCurve curve(BezierConnection c){return c instanceof SlipAccess a?a.omiya$curve():null;}
    public static String signature(BezierConnection c){
        // Starts and axes are mutable in RailX. Do not memoize across track editing.
        try{var digest=MessageDigest.getInstance("SHA-256");try(var out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest))){
            for(var p:c.bePositions)out.writeLong(p.asLong());for(var pair:List.of(c.starts,c.axes,c.normals))for(var v:pair){out.writeLong(Math.round(v.x*100000));out.writeLong(Math.round(v.y*100000));out.writeLong(Math.round(v.z*100000));}
            out.writeUTF(c.getMaterial().id.toString());out.writeBoolean(c.hasGirder);if(c.smoothing!=null)for(int n:c.smoothing)out.writeInt(n);
        }return HexFormat.of().formatHex(digest.digest());}catch(IOException|NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
