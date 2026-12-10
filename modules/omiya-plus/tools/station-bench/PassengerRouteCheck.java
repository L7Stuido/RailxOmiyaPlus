package com.omiyaplus.railx.research;

import com.google.gson.*;
import com.omiyaplus.railx.board.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

/** Isolated game fixture: populate the real OS stores with two runs and two route phases. */
final class PassengerRouteCheck {
    private static JsonObject json(String s){return JsonParser.parseString(s).getAsJsonObject();}
    private static Object store(MinecraftServer s,String type)throws Exception{return Class.forName(type).getMethod("get",MinecraftServer.class).invoke(null,s);}
    private static String makeRun(Object ops,UUID station,UUID track,String number,boolean pass)throws Exception{
        var route=json("{name:'対向列車',steps:[{action:'ORIGIN',station:'始発',offsetSeconds:0},{station:'乗換駅',offsetSeconds:120,departureOffsetSeconds:150},{action:'TERMINATE',station:'東京',offsetSeconds:600}]}");
        var step=route.getAsJsonArray("steps").get(1).getAsJsonObject();
        step.addProperty("action",pass?"PASS":"STOP");step.addProperty("stationId",station.toString());step.addProperty("trackId",track.toString());
        var type=ops.getClass();var r=type.getMethod("putRoute",JsonObject.class).invoke(ops,route);
        var id=(UUID)r.getClass().getMethod("id").invoke(r);
        type.getMethod("publish",UUID.class,int.class).invoke(ops,id,(int)r.getClass().getMethod("revision").invoke(r));
        var service=json("{departureSecond:25000,daily:false}");service.addProperty("route",id.toString());service.addProperty("trainNumber",number);
        var s=type.getMethod("putService",JsonObject.class).invoke(ops,service);
        var run=type.getMethod("departNow",UUID.class).invoke(ops,s.getClass().getMethod("id").invoke(s));
        run.getClass().getField("pathOnly").setBoolean(run,false);
        run.getClass().getField("step").setInt(run,1);
        return run.getClass().getField("id").get(run).toString();
    }
    private static void route(Object db,UUID station,UUID track,String run,boolean pass)throws Exception{
        var model=Class.forName("jp.omiyalab.omiyasignals.model.ActiveStationRoute");
        var j=json("{switches:{},pathEdgeIds:[],pathSections:[],lockedSections:[],overlapSections:[],crossingEdges:[],headings:[],couplingTarget:''}");
        j.addProperty("id",UUID.randomUUID().toString());j.addProperty("stationId",station.toString());j.addProperty("trackId",track.toString());
        j.addProperty("approachId",UUID.randomUUID().toString());j.addProperty("movement",pass?"through":"arrival");
        j.addProperty("source","run:"+run);j.addProperty("phase",pass?"approach":"set");j.addProperty("occupyingTrainId",pass?"test-train":"");
        db.getClass().getMethod("applyStationRoute",model).invoke(db,BoardDesign.JSON.fromJson(j,model));
    }
    private static BoardDesign binding(UUID station,UUID track){
        var d=BoardDesign.initial(0);
        return new BoardDesign(0,3,d.mount(),d.front(),d.back(),station.toString(),track.toString(),List.of(),true);
    }
    static void check(ServerLevel world)throws Exception{
        var server=world.getServer();var station=UUID.randomUUID();var one=UUID.randomUUID();var two=UUID.randomUUID();
        var db=store(server,"jp.omiyalab.omiyasignals.data.DispatchSavedData");
        var zone=Class.forName("jp.omiyalab.omiyasignals.model.StationZone");
        var st=json("{name:'乗換駅',color:'#224466',group:'',dimension:'minecraft:overworld',polygon:[],maxX:3,maxZ:3,approaches:[],tracks:[]}");
        st.addProperty("id",station.toString());
        for(var track:List.of(one,two)){
            var j=json("{edgeIds:[],endpointIds:[],spans:[],matchPattern:''}");j.addProperty("id",track.toString());
            j.addProperty("name",track.equals(one)?"1番線":"2番線");st.getAsJsonArray("tracks").add(j);
        }
        db.getClass().getMethod("putStation",zone).invoke(db,BoardDesign.JSON.fromJson(st,zone));
        var ops=store(server,"com.shanhaii.omiyadashpanels.operations.RailwayOperations");
        route(db,station,two,makeRun(ops,station,one,"8011",false),false);
        route(db,station,one,makeRun(ops,station,one,"8012",true),true);
        var a=SignalsReader.feed(world,binding(station,one),false);var b=SignalsReader.feed(world,binding(station,two),false);
        var hall=SignalsReader.feed(world,binding(station,one),true);
        if(!a.notice().contains("通過")||a.rows().stream().anyMatch(r->r.service().equals("8012"))
            ||!b.notice().contains("変更")||b.rows().stream().noneMatch(r->r.service().equals("8011"))
            ||hall.rows().stream().noneMatch(r->r.service().equals("8011")&&r.platform().equals("2番線")))throw new AssertionError(List.of(a,b,hall));
        System.out.println("PASSENGER_OS_ROUTE_PASS");
    }
    private PassengerRouteCheck(){}
}
