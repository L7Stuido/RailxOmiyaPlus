package com.omiyaplus.railx.board;

import static org.junit.jupiter.api.Assertions.*;
import com.google.gson.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class PassengerBoardsTest {
    private static final SignalsReader.Choice station=new SignalsReader.Choice("S","始発",List.of(
        new SignalsReader.Choice("1","1番線",List.of()),new SignalsReader.Choice("2","2番線",List.of())));
    private static JsonObject json(String s){return JsonParser.parseString(s).getAsJsonObject();}
    private static JsonObject route(String dest){return json("""
        {"id":"line","published":true,"steps":[{"action":"ORIGIN","stationId":"S","trackId":"1","station":"始発","departureOffsetSeconds":180},
        {"action":"PASS","station":"通過駅"},{"action":"STOP","station":"中間駅"},{"action":"TERMINATE","station":"DEST"}]}
        """.replace("DEST",dest));}
    private static JsonObject data(){return json("{seconds:86000, routes:[], previousPublications:[], services:[], runs:[]}");}
    private static JsonObject run(JsonObject route,String id){
        var r=json("{service:'a',trainNumber:'134M',state:'MANUAL',departure:86300,step:0,arrived:-1}");
        r.add("route",route);r.addProperty("id",id);return r;
    }
    @Test void stationSignsV1RotatesPhysicalEndsAndHonoursLanguageAndManualOverrides(){
        var station=json("{id:'S',name:'dispatch',names:{local:'中央駅',zh:'中央站',kana:'ちゅうおう',latin:'Chuo'},numbers:{L:'07'}}");
        var line=json("{id:'L',name:'dispatch line',color:'#E26C68',passenger:{ja:'空港線',zh:'机场线',en:'Airport Line',code:'AP'}}");
        var face=json("{id:'F',lineId:'L',trackId:'T',label:'2A',direction:{local:'空港方面',zh:'机场方向',en:'Airport-bound'},towardEnd:'A',endA:{geometry:{outward:{x:-1,z:0}},neighbor:{names:{local:'西町',latin:'West'}}},endB:{geometry:{outward:{x:1,z:0}},neighbor:{names:{local:'東港',latin:'East'}}}}");
        var data=PassengerSign.read(station,face,line);
        var raw=Fixture.Placement.ZERO.withPanels(Map.of(),true);
        var initial=BoardDesign.initial(0);
        var north=data.overlay("station-post",raw,initial).panels().get("station_north");
        assertEquals(List.of("西町","東港","West","Chuo","East"),List.of(4,5,6,7,8).stream().map(north.fields()::get).toList());
        assertEquals("07",north.fields().get(3));assertEquals(0,north.band());
        var reverse=data.overlay("station-post",raw,initial.rotate(128)).panels().get("station_south");
        assertEquals("東港",reverse.fields().get(4));assertEquals(1,reverse.band());
        var along=data.overlay("station-post",raw,initial.rotate(64)).panels().get("station_north");
        assertEquals("",along.fields().get(4));assertEquals(2,along.band());
        var manual=raw.bind(new Fixture.SignBinding("","",1,true));
        var art=data.overlay("station",manual,initial.rotate(64)).panels().get("station_north");
        assertEquals("中央站",art.fields().get(0));assertEquals("East",art.fields().get(6));
        var head=data.overlay("departure",manual,initial).panels().get("led-head_south");
        assertEquals(List.of("2A","机场线","Airport Line","AP","机场方向","Airport-bound"),
            List.of(0,1,2,3,4,5).stream().map(head.fields()::get).toList());
        var noFace=PassengerSign.read(station,new JsonObject(),new JsonObject());
        var partial=noFace.overlay("station",raw,initial).panels().get("station_north");
        assertEquals("Chuo",partial.fields().get(7));assertEquals("",partial.fields().get(3));assertEquals(2,partial.band());
    }
    @Test void fixedDirectionRequiresPublishedTerminiAndKeepsBranchesAmbiguous(){
        var d=data();var published=route("東京");
        d.getAsJsonArray("previousPublications").add(published);
        var draft=route("草稿");draft.addProperty("published",false);d.getAsJsonArray("routes").add(draft);
        var key=new StationSignData.Platform("S","1");
        assertEquals(Set.of("東京"),StationSignData.destinations(d,Map.of()).get(key));
        var branch=route("横浜");branch.addProperty("id","branch");d.getAsJsonArray("routes").add(branch);
        assertEquals(Set.of("東京","横浜"),StationSignData.destinations(d,Map.of()).get(key));
        branch.getAsJsonArray("steps").add(json("{action:'LOOP',loopTo:0}"));
        assertEquals(Set.of("東京",""),StationSignData.destinations(d,Map.of()).get(key));
    }
    @Test void automaticArtKeepsHandwrittenFieldsImagesAndLegacyOptIn(){
        var data=new StationSignData("s","熱海","t","2","東海道線","EF672A","東京");
        var art=new Fixture.Art(Map.of(0,"手書き",4,"原名",7,""),"",Map.of(),Set.of(),"ABCD12");
        var image=new Fixture.Art(Map.of(),"a".repeat(64));
        var raw=Fixture.Placement.ZERO.withPanels(Map.of("station_north",art,"station_south",image),true);
        var result=data.overlay("station-post",raw);
        assertEquals("手書き",result.panels().get("station_north").fields().get(0));
        assertEquals("",result.panels().get("station_north").fields().get(7));
        assertEquals("ABCD12",result.panels().get("station_north").lineColor());
        assertEquals(image,result.panels().get("station_south"));
        assertEquals(3,raw.panels().get("station_north").fields().size());
        assertSame(Fixture.Placement.ZERO,data.overlay("station",Fixture.Placement.ZERO));
        assertEquals(raw,Fixture.Placement.parse(BoardDesign.JSON.toJson(raw)));
        var fields=Fixture.mesh("station-post").slots();
        assertTrue(fields.get("station_north").get(4).x()<fields.get("station_north").get(5).x());
        assertTrue(fields.get("station_south").get(4).x()>fields.get("station_south").get(5).x());
    }
    @Test void longStopListSurvivesPublishedRouteAndNetworkWithCleanNames(){
        var data=data();
        var r=route("東海道線－熱海");
        var steps=r.getAsJsonArray("steps");
        var terminal=steps.remove(steps.size()-1);
        steps.add(json("{action:'STOP',station:'途中通過',transit:true}"));
        var expected=new ArrayList<>(List.of("中間駅"));
        for(int i=1;i<=50;i++){
            steps.add(json("{action:'STOP',station:'东海道线-第"+i+"站'}"));
            expected.add("第"+i+"站");
        }
        steps.add(terminal);
        expected.add("熱海");
        var origin=steps.get(0).getAsJsonObject();
        origin.remove("stationId");
        origin.addProperty("station","東海道線-始発");
        data.getAsJsonArray("runs").add(run(r,"train"));
        var names=Map.of("S","東海道線-始発","other","南北線-始発");
        var snapshot=new PublishedBoards(data,names).station(station,names,Map.of());
        var feed=BoardFeed.passenger(snapshot,"1",false);
        var row=feed.rows().getFirst();
        assertEquals("熱海",row.destination());
        assertEquals(String.join("・",expected),row.via());
        assertEquals(feed,BoardDesign.JSON.fromJson(BoardDesign.JSON.toJson(feed),BoardFeed.class));
    }
    @Test void oversizedItineraryEndsAtAWholeStopAndKeepsTheDestination(){
        String stops=BoardFeed.stopText("小田原・".repeat(500)+"熱海","熱海");
        assertTrue(stops.length()<=BoardDesign.MAX_STOPS_TEXT);
        assertTrue(stops.endsWith("小田原…・熱海"));
    }
    @Test void prefixesAreForAutomaticStationLabelsOnly(){
        var manual=new BoardDesign.Row("10:12","S10","东海道线-热海","Echigo-Yuzawa","1",0,"东海道线-横滨・東海道線 — 熱海",false);
        assertEquals("东海道线-热海",manual.destination());
        var fromOldServer=new BoardFeed(List.of(manual),"",true).rows().getFirst();
        assertEquals("热海",fromOldServer.destination());
        assertEquals("横滨・熱海",fromOldServer.via());
        assertEquals("Echigo-Yuzawa",fromOldServer.english());
        for(var name:List.of("新幹線","東京-北口","東海道線-","A-B","東海道線"))
            assertEquals(name,BoardFeed.stationLabel(name));
        var sign=PassengerSign.read(json("{name:'东海道线-热海'}"),json("{}"),json("{name:'东海道线'}"));
        assertEquals("热海",sign.name());
        assertEquals("东海道线",sign.line());
        var call=new BoardFeed.Call("id","2","1","scheduled",0,"10:12","S10","东海道线-热海","","2",0,0,"",false);
        assertEquals("热海 行は 2 に変更",BoardFeed.passenger(new BoardFeed.Snapshot(1,List.of(call)),"1",false).notice());
    }
    @Test void midnightUsesPublishedRevisionAndOperatingDay(){
        var d=data();var draft=route("草稿");draft.addProperty("published",false);
        d.getAsJsonArray("routes").add(draft);d.getAsJsonArray("previousPublications").add(route("東京"));
        d.getAsJsonArray("services").add(json("{id:'a',route:'line',trainNumber:'134M',departureSecond:86300,daily:true,effectiveDay:0,operatingDays:1}"));
        var snap=new PublishedBoards(d).station(station,Map.of(),Map.of());var feed=BoardFeed.passenger(snap,"1",false);
        assertEquals(1,feed.rows().size());assertEquals("24:01",feed.rows().getFirst().time());
        assertEquals("東京",feed.rows().getFirst().destination());assertEquals("中間駅・東京",feed.rows().getFirst().via());
    }
    @Test void changedTrackPassingAndActualDeparture(){
        var d=data();var r=run(route("東京"),"stop");d.getAsJsonArray("runs").add(r);
        var passRoute=route("大阪");passRoute.getAsJsonArray("steps").get(0).getAsJsonObject().addProperty("action","PASS");
        var pass=run(passRoute,"pass");d.getAsJsonArray("runs").add(pass);
        var routes=Map.of("stop",new PublishedBoards.Arrival("2",false),"pass",new PublishedBoards.Arrival("1",true));
        var pub=new PublishedBoards(d);var snap=pub.station(station,Map.of(),routes);
        assertTrue(BoardFeed.passenger(snap,"1",false).notice().contains("通過"));assertTrue(BoardFeed.passenger(snap,"1",false).rows().isEmpty());
        assertEquals("2番線",BoardFeed.passenger(snap,"",true).rows().getFirst().platform());
        assertTrue(BoardFeed.passenger(snap,"2",false).notice().contains("変更"));
        assertTrue(BoardFeed.passenger(pub.station(station,Map.of(),Map.of("stop",new PublishedBoards.Arrival("2",true))),"2",false).notice().contains("まもなく"));
        r.addProperty("arrived",86500);assertEquals(1,BoardFeed.passenger(new PublishedBoards(d).station(station,Map.of(),routes),"2",false).rows().size());
        r.addProperty("step",1);assertTrue(BoardFeed.passenger(new PublishedBoards(d).station(station,Map.of(),routes),"2",false).rows().isEmpty());
    }
    @Test void allDirectedHeadingsAndIndependentFacesSurviveSerialization(){
        for(int i=-1;i<=256;i++){
            var d=BoardDesign.initial(i);assertEquals(d,BoardDesign.parse(d.json()));assertEquals(Math.floorMod(i,256),d.heading());
            assertNotEquals(d.front().getFirst().symbol(),d.back().getFirst().symbol());
        }
    }
    @Test void legacyFixturesAndPanelDimensionsRoundTrip(){
        var old=Fixture.Placement.parse("{\"x\":3,\"y\":0,\"z\":0,\"pitch\":0,\"yaw\":0,\"roll\":0,\"panels\":{}}");
        assertEquals(Fixture.Placement.ZERO.at(3,0,0),old);
        var size=new Fixture.Placement(0,0,0,0,0,0,Map.of(),512,32,"");
        assertEquals(size,Fixture.Placement.parse(BoardDesign.JSON.toJson(size)));
        assertThrows(IllegalArgumentException.class,()->new Fixture.Placement(0,0,0,0,0,0,Map.of(),513,0,""));
        for(String key:List.of("station","queue","boarding")){
            var bounds=Fixture.panelBounds(key);
            var scale=Fixture.transform(key,BoardDesign.initial(0),size).getScale(new org.joml.Vector3f());
            assertEquals(32,bounds.getXsize()*scale.x,.0001);
            if(Fixture.floorSign(key)){
                assertEquals(2,bounds.getZsize()*scale.z,.0001);
                assertEquals(1,scale.y,.0001);
            }else assertEquals(2,bounds.getYsize()*scale.y,.0001);
        }
    }
}
