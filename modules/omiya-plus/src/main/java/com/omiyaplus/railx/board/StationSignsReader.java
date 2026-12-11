package com.omiyaplus.railx.board;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import java.lang.reflect.Method;
import java.util.*;
import static com.omiyaplus.railx.board.PassengerSign.*;

/** Optional v1 bridge. Cache compact data, leaving OS track polylines on the server. */
final class StationSignsReader {
    private final Method snapshot,candidates;
    private MinecraftServer server;
    private record Snapshot(long tick,String revision,String dimension,StationSignData station,Map<String,StationSignData> faces) {}
    private record Site(String dimension,double x,double y,double z) {}
    private record Candidate(String station,String face) {}
    private record Nearby(long tick,List<Candidate> faces) {}
    private final Map<String,Snapshot> stations=new HashMap<>();
    private final Map<Site,Nearby> sites=new LinkedHashMap<>(128,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<Site,Nearby> entry){return size()>4096;}
    };
    StationSignsReader(Class<?> api)throws NoSuchMethodException{
        snapshot=api.getMethod("snapshotV1",MinecraftServer.class,UUID.class);
        candidates=api.getMethod("candidatesV1",MinecraftServer.class,String.class,double.class,double.class,double.class,double.class);
    }
    private JsonObject checked(Method method,Object... args)throws ReflectiveOperationException{
        var value=(JsonObject)method.invoke(null,args);
        if(value==null || !"1".equals(text(value,"schemaVersion")))throw new IllegalStateException("Unsupported StationSigns schema");
        return value;
    }
    private Snapshot station(String id)throws ReflectiveOperationException{
        var old=stations.get(id);long now=server.getTickCount();
        if(old!=null && now-old.tick<100)return old;
        var raw=checked(snapshot,server,UUID.fromString(id));
        String revision=text(raw,"revision");
        if(old!=null && !revision.isEmpty() && old.revision.equals(revision)){
            var fresh=new Snapshot(now,revision,old.dimension,old.station,old.faces);
            stations.put(id,fresh);return fresh;
        }
        var lines=new HashMap<String,JsonObject>();
        for(var line:PublishedBoards.objects(raw,"lines"))lines.put(text(line,"id"),line);
        var info=obj(raw,"station");var empty=new JsonObject();
        var faces=new LinkedHashMap<String,StationSignData>();
        for(var face:PublishedBoards.objects(raw,"platformFaces")){
            var data=PassengerSign.read(info,face,lines.getOrDefault(text(face,"lineId"),empty));
            faces.put(text(face,"id"),data);
        }
        var fresh=new Snapshot(now,revision,text(info,"dimension"),PassengerSign.read(info,empty,empty),faces);
        stations.put(id,fresh);return fresh;
    }
    private List<Candidate> nearby(Site site)throws ReflectiveOperationException{
        long now=server.getTickCount();var old=sites.get(site);
        if(old!=null && now-old.tick<300)return old.faces;
        var raw=checked(candidates,server,site.dimension,site.x,site.y,site.z,12d);
        var found=new ArrayList<Candidate>();
        for(var entry:PublishedBoards.objects(raw,"candidates"))
            found.add(new Candidate(text(entry,"stationId"),text(entry,"faceId")));
        sites.put(site,new Nearby(now,List.copyOf(found)));
        return found;
    }
    record Options(StationSignData automatic, List<StationSignData> choices, StationSignData selected) {}
    Options resolve(ServerLevel level,BlockPos pos,Fixture.Placement placement,BoardDesign binding,
                    String zone,boolean editor)throws ReflectiveOperationException{
        if(server!=level.getServer()){server=level.getServer();stations.clear();sites.clear();}
        var choice=placement.signBinding();
        var site=new Site(level.dimension().location().toString(),pos.getX()+.5+placement.x()/16d,
            pos.getY()+.5+placement.y()/16d,pos.getZ()+.5+placement.z()/16d);
        // An explicit binding remains usable across unloads and when the sign is moved away from the track.
        if(!editor && !choice.face().isEmpty())return new Options(StationSignData.EMPTY,List.of(),bound(site,choice,binding));
        Set<Candidate> around=new LinkedHashSet<>(nearby(site));
        var ids=new LinkedHashSet<String>();
        if(!binding.station().isEmpty())ids.add(binding.station());
        else if(!zone.isEmpty())ids.add(zone);
        else for(var candidate:around)ids.add(candidate.station);
        var choices=new ArrayList<StationSignData>();
        StationSignData auto=StationSignData.EMPTY;
        for(String id:ids){
            var snap=station(id);
            if(!site.dimension.equals(snap.dimension()))continue;
            if(ids.size()==1)auto=snap.station;
            boolean explicit=id.equals(binding.station());
            for(var face:snap.faces.values()){
                if(!binding.track().isEmpty() && !binding.track().equals(face.trackId()))continue;
                if(explicit || around.contains(new Candidate(id,face.passenger().faceId())))choices.add(face);
            }
        }
        if(choices.size()==1 && ids.size()==1)auto=choices.getFirst();
        StationSignData selected=choice.face().isEmpty()?auto:bound(site,choice,binding);
        if(!choice.face().isEmpty() && selected.passenger()!=null && !selected.passenger().faceId().isEmpty() && !choices.contains(selected))
            choices.add(selected);
        return new Options(auto,List.copyOf(choices),selected);
    }
    private StationSignData bound(Site site,Fixture.SignBinding binding,BoardDesign design)throws ReflectiveOperationException{
        if(!design.station().isEmpty() && !design.station().equals(binding.station()))return StationSignData.EMPTY;
        var snap=station(binding.station());
        if(!site.dimension.equals(snap.dimension()))return StationSignData.EMPTY;
        var face=snap.faces.get(binding.face());
        return face!=null && (design.track().isEmpty() || face.trackId().equals(design.track()))?face:snap.station;
    }
}
