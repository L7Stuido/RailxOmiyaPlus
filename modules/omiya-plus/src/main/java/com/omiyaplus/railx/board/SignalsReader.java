package com.omiyaplus.railx.board;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;
import java.lang.reflect.Method;
import java.util.*;

/** Read-only, server-thread bridge. No OS classes are resolved when the mod is absent. */
public final class SignalsReader {
    public record Choice(String id,String name,List<Choice> tracks) {}
    private record Key(String dimension,String station) {}
    private record Station(Choice choice,Map<String,String> approaches,BoardFeed.Snapshot passenger) {}
    private static final Map<Key,Station> snapshots=new HashMap<>();
    private record View(Key station,String track,boolean hall){}
    private static final Map<View,BoardFeed> views=new HashMap<>();
    private static MinecraftServer current;
    private static long epoch=-1;
    private static StationSignsReader fixed;
    private static Method get,stations,getStation,routes,passenger,operations,snapshot,departing,contains;
    private static PublishedBoards published;
    private static Map<String,String> names=Map.of();
    private static boolean initialized, warned;
    private static final Map<Class<?>,Map<String,Method>> accessors=new HashMap<>();
    private static Object field(Object obj,String key) throws ReflectiveOperationException{
        var fields=accessors.computeIfAbsent(obj.getClass(),type->new HashMap<>());
        var method=fields.get(key);
        if(method==null){method=obj.getClass().getMethod(key);fields.put(key,method);}
        return method.invoke(obj);
    }
    private static String string(Object obj,String key)throws ReflectiveOperationException{return String.valueOf(field(obj,key));}
    private static boolean ready(){
        if(!initialized){
            initialized=true;
            if(ModList.get().isLoaded("omiyasignals"))try{
                var type=Class.forName("jp.omiyalab.omiyasignals.data.DispatchSavedData");
                stations=type.getMethod("stations"); getStation=type.getMethod("getStation",UUID.class);
                routes=type.getMethod("routesForStation",UUID.class);get=type.getMethod("get",MinecraftServer.class);
                try{fixed=new StationSignsReader(Class.forName("jp.omiyalab.omiyasignals.api.StationSigns"));}
                catch(ClassNotFoundException|NoSuchMethodException absent){/* Pre-1.1.161 */ }
                try{passenger=Class.forName("jp.omiyalab.omiyasignals.api.PassengerDisplays")
                        .getMethod("snapshotV1",MinecraftServer.class,UUID.class);}
                catch(ClassNotFoundException|NoSuchMethodException absent){/* OS 0.1.3 */}
                try{
                    var ops=Class.forName("com.shanhaii.omiyadashpanels.operations.RailwayOperations");
                    operations=ops.getMethod("get",MinecraftServer.class);snapshot=ops.getMethod("snapshot");
                    departing=Class.forName("jp.omiyalab.omiyasignals.model.ActiveStationRoute").getMethod("departing",
                        Class.forName("jp.omiyalab.omiyasignals.model.StationZone"));
                }catch(ClassNotFoundException|NoSuchMethodException absent){/* Standalone OS */}
            }catch(ReflectiveOperationException ex){warn(ex);}
        }
        return get!=null;
    }
    private static void warn(Exception ex){
        if(!warned){warned=true;LogUtils.getLogger().warn("OmiyaSignals display data unavailable",ex);}
    }
    /** A name is unambiguous only inside one station of this dimension. */
    public static Optional<String> stationNameAt(ServerLevel level, net.minecraft.core.BlockPos pos) {
        if (!ready()) return Optional.empty();
        try {
            String dimension = level.dimension().location().toString();
            String match = null;
            for (var zone : (Collection<?>) stations.invoke(get.invoke(null, level.getServer()))) {
                if (!dimension.equals(string(zone,"dimension"))) continue;
                if (contains == null) contains = zone.getClass().getMethod("contains", double.class, double.class);
                if (!(boolean) contains.invoke(zone, pos.getX() + .5, pos.getZ() + .5)) continue;
                if (match != null) return Optional.empty();
                match = string(zone,"name");
            }
            if (match == null || match.isBlank()) return Optional.empty();
            return Optional.of(BoardDesign.clean(BoardFeed.stationLabel(match),96));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            warn(ex);
            return Optional.empty();
        }
    }
    private static Object zone(ServerLevel level,net.minecraft.core.BlockPos pos,Fixture.Placement placement,BoardDesign binding,Object data,String dimension)throws ReflectiveOperationException{
        Object zone = null;
        if (!binding.station().isEmpty()) {
            zone = getStation.invoke(data,UUID.fromString(binding.station()));
            if (zone == null || !dimension.equals(string(zone,"dimension"))) return null;
        } else {
            for (var candidate : (Collection<?>) stations.invoke(data)) {
                if (!dimension.equals(string(candidate,"dimension"))) continue;
                if (contains == null) contains = candidate.getClass().getMethod("contains",double.class,double.class);
                if (!(boolean) contains.invoke(candidate,pos.getX()+.5+placement.x()/16d,pos.getZ()+.5+placement.z()/16d)) continue;
                if (zone != null) return null;
                zone = candidate;
            }
        }
        return zone;
    }
    static StationSignsReader.Options fixedOptions(ServerLevel level,net.minecraft.core.BlockPos pos,Fixture.Placement placement,BoardDesign binding,boolean editor){
        if(!ready() || fixed==null)return null;
        try{
            String dimension=level.dimension().location().toString();
            Object zone=!editor && !placement.signBinding().face().isEmpty()?null:zone(level,pos,placement,binding,get.invoke(null,level.getServer()),dimension);
            return fixed.resolve(level,pos,placement,binding,zone==null?"":string(zone,"id"),editor);
        }catch(ReflectiveOperationException|RuntimeException ex){
            warn(ex);return new StationSignsReader.Options(StationSignData.EMPTY,List.of(),StationSignData.EMPTY);
        }
    }
    private record SignKey(String dimension,String station,String track) {}
    private static final Map<SignKey,StationSignData> signs = new HashMap<>();
    private static Map<StationSignData.Platform,Set<String>> destinations;
    private static MinecraftServer signServer;
    private static long signEpoch = -1;

    public static StationSignData signAt(ServerLevel level, net.minecraft.core.BlockPos pos, BoardDesign binding) {
        return signAt(level,pos,Fixture.Placement.ZERO,binding);
    }
    public static StationSignData signAt(ServerLevel level, net.minecraft.core.BlockPos pos, Fixture.Placement placement, BoardDesign binding) {
        var options=fixedOptions(level,pos,placement,binding,false);
        if(options!=null)return options.selected();
        if (!ready()) return StationSignData.EMPTY;
        try {
            var server = level.getServer();
            long period = server.getTickCount()/100;
            if (server != signServer || period != signEpoch) {
                signs.clear();
                destinations = null;
                signServer = server;
                signEpoch = period;
            }
            var data = get.invoke(null,server);
            String dimension = level.dimension().location().toString();
            Object zone=zone(level,pos,placement,binding,data,dimension);
            if (zone == null) return StationSignData.EMPTY;
            String id = string(zone,"id");
            var key = new SignKey(dimension,id,binding.track());
            var cached = signs.get(key);
            if (cached != null) return cached;
            String trackId = "", platform = "", lineName = "", color = "", towards = "";
            var edges = new HashSet<>();
            var tracks = (Collection<?>) field(zone,"tracks");
            for (var track : tracks) {
                boolean selected = tracks.size()==1 && binding.track().isEmpty() || string(track,"id").equals(binding.track());
                if (selected) {
                    trackId = string(track,"id");
                    platform = label(string(track,"name"),96);
                }
                if (selected || binding.track().isEmpty()) edges.addAll((Collection<?>) field(track,"edgeIds"));
            }
            if (binding.track().isEmpty() && trackId.isEmpty())
                for (var approach : (Collection<?>) field(zone,"approaches")) edges.add(field(approach,"edgeId"));
            Object line = null;
            for (var candidate : (Collection<?>) field(data,"lines")) {
                if (Collections.disjoint(edges,(Collection<?>) field(candidate,"edgeIds"))) continue;
                if (line != null) { line = null; break; }
                line = candidate;
            }
            if (line != null) {
                lineName = label(string(line,"name"),96);
                String rgb = string(line,"color").replaceFirst("^#","");
                if (rgb.matches("[0-9A-Fa-f]{6}")) color = rgb;
            }
            if (!trackId.isEmpty() && operations != null && snapshot != null) {
                if (destinations == null) {
                    var stationNames = new HashMap<String,String>();
                    for (var s : (Collection<?>) stations.invoke(data)) stationNames.put(string(s,"id"),string(s,"name"));
                    destinations = StationSignData.destinations((com.google.gson.JsonObject) snapshot.invoke(operations.invoke(null,server)),stationNames);
                }
                var candidates = new HashSet<>(destinations.getOrDefault(new StationSignData.Platform(id,trackId),Set.of()));
                // Unassigned departures on a multi-track station cannot establish a track-specific direction.
                var unassigned=destinations.getOrDefault(new StationSignData.Platform(id,""),Set.of());
                if(tracks.size()==1 || !candidates.isEmpty())candidates.addAll(unassigned);
                if (candidates.size()==1) towards = label(BoardFeed.stationLabel(candidates.iterator().next()),94);
            }
            var result = new StationSignData(id,label(BoardFeed.stationLabel(string(zone,"name")),96),trackId,platform,lineName,color,towards);
            signs.put(key,result);
            return result;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            warn(ex);
            return StationSignData.EMPTY;
        }
    }
    private static String label(String value,int limit) {
        if (value.chars().anyMatch(Character::isISOControl)) return "";
        return value.substring(0,Math.min(limit,value.length()));
    }
    private static Choice choice(Object station)throws ReflectiveOperationException{
        var tracks=new ArrayList<Choice>();
        for(var t:(Collection<?>)field(station,"tracks")){
            if(tracks.size()>=128)break;
            tracks.add(new Choice(string(t,"id"),shortName(string(t,"name")),List.of()));
        }
        return new Choice(string(station,"id"),shortName(string(station,"name")),List.copyOf(tracks));
    }
    private static String shortName(String s){return s.substring(0,Math.min(s.length(),48));}
    public static List<Choice> catalog(ServerLevel level){
        if(!ready())return List.of();
        try{
            var data=get.invoke(null,level.getServer());var result=new ArrayList<Choice>();
            for(var st:(Collection<?>)stations.invoke(data))
                if(level.dimension().location().toString().equals(string(st,"dimension")))result.add(choice(st));
            result.sort(Comparator.comparing(Choice::name)); return result;
        }catch(ReflectiveOperationException|RuntimeException e){warn(e);return List.of();}
    }
    private static Station read(ServerLevel level,String station){
        try{
            var server=level.getServer();var id=UUID.fromString(station);var data=get.invoke(null,server);var st=getStation.invoke(data,id);
            if(st==null||!level.dimension().location().toString().equals(string(st,"dimension")))return null;
            var choice=choice(st);var notices=new TreeMap<String,String>();
            var arrivals=new HashMap<String,PublishedBoards.Arrival>();
            for(var r:(Collection<?>)routes.invoke(data,id)){
                if(departing!=null&&(boolean)departing.invoke(r,st))continue;
                boolean approaching="approach".equals(string(r,"phase"))&&!string(r,"occupyingTrainId").isBlank();
                String source=string(r,"source");
                if(source.startsWith("run:"))arrivals.put(source.substring(4),new PublishedBoards.Arrival(string(r,"trackId"),approaching));
                if(!approaching)continue;
                String track=string(r,"trackId");
                String name=choice.tracks.stream().filter(t->t.id.equals(track)).map(Choice::name).findFirst().orElse("");
                notices.put(track,"列車接近　"+name);
            }
            BoardFeed.Snapshot calls=null;
            if(passenger!=null){
                String json=(String)passenger.invoke(null,server,id);
                if(json!=null && json.length()<=1048576)calls=BoardDesign.JSON.fromJson(json,BoardFeed.Snapshot.class);
            }
            if(calls==null && operations!=null){
                if(published==null){
                    var all=new HashMap<String,String>();
                    for(var zone:(Collection<?>)stations.invoke(data))all.put(string(zone,"id"),string(zone,"name"));
                    names=all;
                    published=new PublishedBoards((com.google.gson.JsonObject)snapshot.invoke(operations.invoke(null,server)),names);
                }
                calls=published.station(choice,names,arrivals);
            }
            return new Station(choice,notices,calls);
        }catch(ReflectiveOperationException|RuntimeException ex){warn(ex);return null;}
    }
    public static BoardFeed feed(ServerLevel level,BoardDesign design,boolean hall){
        if(design.station().isEmpty()||!ready())return BoardFeed.MANUAL;
        var server=level.getServer();long second=server.getTickCount()/20;
        if(current!=server||epoch!=second){current=server;epoch=second;snapshots.clear();views.clear();published=null;}
        var key=new Key(level.dimension().location().toString(),design.station());
        if(!snapshots.containsKey(key))snapshots.put(key,read(level,design.station()));
        var s=snapshots.get(key);if(s==null)return BoardFeed.MANUAL;
        var notice=hall?s.approaches.values().stream().findFirst().orElse(""):s.approaches.getOrDefault(design.track(),"");
        if(s.passenger!=null)try{
            return views.computeIfAbsent(new View(key,design.track(),hall),v->{
                var board=BoardFeed.passenger(s.passenger,v.track,v.hall);
                return board.notice().isEmpty()&&!notice.isEmpty()?new BoardFeed(board.rows(),notice,true):board;
            });
        }catch(RuntimeException ex){warn(ex);}
        return new BoardFeed(List.of(),notice,false);
    }
    private SignalsReader(){}
}
