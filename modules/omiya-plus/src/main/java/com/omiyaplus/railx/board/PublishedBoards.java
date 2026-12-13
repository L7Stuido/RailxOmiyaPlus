package com.omiyaplus.railx.board;

import com.google.gson.*;
import java.util.*;

/** Projects the same published operations snapshot used by the OS timetable editor. */
final class PublishedBoards {
    record Arrival(String track,boolean approaching) {}
    // A suffix is shared by all preceding calls instead of copying the whole route per stop.
    private record NextStop(String key,NextStop next) {}
    record Stop(String station,String track,String destination,String number,String state,long time,long serviceDay,
                String run,int index,boolean current,int late,boolean timed,NextStop subsequent){}
    final Map<String,List<Stop>> stops=new HashMap<>();
    private final Map<String,String> idsByName=new HashMap<>();
    private final long now;
    private static final long DAY=86400;
    static String s(JsonObject o,String k){return o.has(k)&&!o.get(k).isJsonNull()?o.get(k).getAsString():"";}
    static long n(JsonObject o,String k,long fallback){return o.has(k)&&!o.get(k).isJsonNull()?o.get(k).getAsLong():fallback;}
    static boolean flag(JsonObject o,String k){return o.has(k)&&!o.get(k).isJsonNull()&&o.get(k).getAsBoolean();}
    static List<JsonObject> objects(JsonObject o,String key){
        var result=new ArrayList<JsonObject>();
        if(o.has(key))for(var v:o.getAsJsonArray(key))result.add(v.getAsJsonObject());
        return result;
    }
    PublishedBoards(JsonObject snapshot){this(snapshot,Map.of());}
    PublishedBoards(JsonObject snapshot,Map<String,String> stationNames){
        stationNames.forEach((id,name)->idsByName.merge(name,id,(first,other)->""));
        now=n(snapshot,"seconds",0);long today=now/DAY;
        var routes=new HashMap<String,JsonObject>();
        for(var r:objects(snapshot,"previousPublications"))routes.put(s(r,"id"),r);
        for(var r:objects(snapshot,"routes"))if(flag(r,"published"))routes.put(s(r,"id"),r);
        var dispatched=new HashSet<String>();
        for(var run:objects(snapshot,"runs")){
            long start=n(run,"departure",0);var state=s(run,"state");var route=run.getAsJsonObject("route");
            dispatched.add(s(run,"service")+"/"+start/DAY);
            if(route==null||!flag(route,"published")||flag(run,"pathOnly")||Set.of("COMPLETE","CANCELLED").contains(state))continue;
            add(route,s(run,"trainNumber"),s(run,"id"),start+n(run,"cycleOffset",0),start/DAY,run);
        }
        for(var service:objects(snapshot,"services")){
            var route=routes.get(s(service,"route"));long sec=n(service,"departureSecond",-1);
            if(route==null||flag(route,"untimed")||sec<0)continue;
            long first=Math.max(today,n(service,"effectiveDay",0)),last=Math.min(today+7,n(service,"finalDay",Long.MAX_VALUE));
            if(!flag(service,"daily"))last=Math.min(last,n(service,"effectiveDay",0));
            for(long day=first;day<=last;day++){
                long start=day*DAY+sec;
                if(start<now||(n(service,"operatingDays",127)&(1<<Math.floorMod(day,7)))==0||dispatched.contains(s(service,"id")+"/"+day))continue;
                add(route,s(service,"trainNumber"),s(service,"id")+"/"+day,start,day,null);
                // Tomorrow's service is included even if today's train is still at its platform.
                if(day>today)break;
            }
        }
    }
    private void add(JsonObject route,String number,String id,long start,long serviceDay,JsonObject run){
        var steps=objects(route,"steps");
        int first=run==null?0:(int)n(run,"step",0);
        String destination="";
        for(int i=steps.size()-1;i>=0;i--){
            var step=steps.get(i);if(Set.of("TERMINATE","STOP").contains(s(step,"action"))&&!flag(step,"transit")){
                destination=s(step,"station").strip();if(!s(step,"stationId").isEmpty())destination="@"+s(step,"stationId")+"|"+destination;break;
            }
        }
        if(destination.isEmpty())destination="行先未設定";
        NextStop subsequent=null;
        for(int i=steps.size()-1;i>=Math.max(0,first);i--){
            var st=steps.get(i);String action=s(st,"action"),station=s(st,"stationId");
            if(station.isEmpty())station=idsByName.getOrDefault(s(st,"station"),"");
            if(flag(st,"transit")||!Set.of("ORIGIN","STOP","PASS","TERMINATE").contains(action))continue;
            boolean current=run!=null&&i==first,at=current&&n(run,"arrived",-1)>=0,timed=!flag(route,"untimed");
            long arrival=start+n(st,"offsetSeconds",0),depart=start+n(st,"departureOffsetSeconds",n(st,"offsetSeconds",0));
            int late=at&&timed?(int)Math.clamp((n(run,"arrived",arrival)-arrival)/60,0,999):0;
            String state=action.equals("PASS")?"pass":action.equals("TERMINATE")?"terminal":at?"boarding":"scheduled";
            if(!station.isEmpty()){
                var call=new Stop(station,s(st,"trackId"),destination,number,state,depart,serviceDay,id,i,current,late,timed,subsequent);
                stops.computeIfAbsent(station,k->new ArrayList<>()).add(call);
            }
            if(!action.equals("PASS")){
                String key=station.isEmpty()?s(st,"station"):"@"+station+"|"+s(st,"station");
                subsequent=new NextStop(key,subsequent);
            }
        }
    }
    BoardFeed.Snapshot station(SignalsReader.Choice station,Map<String,String> stationNames,Map<String,Arrival> arrivals){
        var calls=new ArrayList<BoardFeed.Call>();var tracks=new HashMap<String,String>();for(var t:station.tracks())tracks.put(t.id(),t.name());
        for(var call:stops.getOrDefault(station.id(),List.of())){
            String state=call.state,track=call.track;var route=call.current?arrivals.get(call.run):null;
            if(route!=null){
                track=route.track;
                if(route.approaching&&!state.equals("boarding"))state=switch(state){case "pass"->"passing";case "terminal"->"terminalApproach";default->"approaching";};
            }
            String dest=stationName(call.destination,stationNames);
            long local=call.time-call.serviceDay*DAY;
            if(call.time/DAY>now/DAY+1 && !call.current)continue;
            String time=call.timed?String.format(Locale.ROOT,"%02d:%02d",local>=0&&local<2*DAY?local/3600:Math.floorMod(local,DAY)/3600,Math.floorMod(local,3600)/60):"--:--";
            calls.add(new BoardFeed.Call(call.run+"/"+call.index,track,call.track,state,call.time,time,shorten(call.number,16),
                shorten(dest,32),"",shorten(tracks.getOrDefault(track,""),24),0,call.late,
                stopList(call.subsequent,stationNames,dest),call.serviceDay>now/DAY));
        }
        return new BoardFeed.Snapshot(1,calls);
    }
    private static String stopList(NextStop stop,Map<String,String> names,String destination){
        var text=new StringBuilder();
        for(;stop!=null;stop=stop.next){
            String name=stationName(stop.key,names);
            if(name.isBlank())continue;
            if(!text.isEmpty())text.append('・');
            text.append(name);
            if(text.length()>BoardDesign.MAX_STOPS_TEXT)break;
        }
        return BoardFeed.stopText(text.toString(),shorten(destination,32));
    }
    private static String stationName(String key,Map<String,String> names){
        int sep=key.indexOf('|');
        String name=key.startsWith("@")&&sep>0?names.getOrDefault(key.substring(1,sep),key.substring(sep+1)):key;
        return BoardFeed.stationLabel(name);
    }
    private static String shorten(String s,int max){return s.substring(0,Math.min(max,s.length()));}
}
