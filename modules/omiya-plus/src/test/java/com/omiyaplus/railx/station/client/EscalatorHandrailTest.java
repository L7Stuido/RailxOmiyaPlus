package com.omiyaplus.railx.station.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.omiyaplus.railx.station.StationSpan;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EscalatorHandrailTest {
    @Test void meshRingsMeetBothLandingsAndEachOtherAtEveryGrade() throws Exception {
        assertNotNull(com.omiyaplus.railx.station.StationModels.builtin("station:escalator"));
        try(var stream=getClass().getResourceAsStream("/assets/railxomiyaplus/station/jp_station_escalator.bbmodel")){
            assertNotNull(stream);
            var json=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
            var elements=json.getAsJsonArray("elements").asList().stream().map(v->v.getAsJsonObject()).toList();
            for(double grade:new double[]{.1,.25,.5,.79,.8}){
                var a=new Vec3(123,.75,765);
                var b=a.add(9,grade*15,12);
                var s=new StationSpan(StationSpan.Kind.ESCALATOR,BlockPos.containing(a),a,b,a.lerp(b,1d/3),a.lerp(b,2d/3),"",false,.625,-3,BlockPos.containing(a),BlockPos.containing(b),5);
                for(String side:List.of("left","right")){
                    var belt=elements.stream().filter(e->e.get("name").getAsString().equals(side+"_running_handrail")).findFirst().orElseThrow();
                    List<Vec3> previous=null;
                    for(int i=0;i<s.modules();i++){
                        var part=new StationRenderer.Part(s,null,s.asset(),i,s.modules(),s.at(i/(double)s.modules()),s.at((i+1d)/s.modules()));
                        var lower=ring(belt,part,0);
                        var upper=ring(belt,part,64);
                        if(i==0)matches(landing(elements,side,part,false),lower);
                        else matches(previous,lower);
                        if(i+1==s.modules())matches(landing(elements,side,part,true),upper);
                        previous=upper;
                    }
                }
            }
        }
    }

    private static List<Vec3> ring(JsonObject mesh,StationRenderer.Part part,int z){
        var points=new ArrayList<Vec3>();
        for(var raw:mesh.getAsJsonObject("vertices").entrySet()){
            var v=raw.getValue().getAsJsonArray();
            if(v.get(2).getAsInt()==z)
                points.add(StationRenderer.point(part,new Vector3f(v.get(0).getAsFloat()/16,v.get(1).getAsFloat()/16,z/16f),"handrails",null));
        }
        return points;
    }
    private static List<Vec3> landing(List<JsonObject> elements,String side,StationRenderer.Part part,boolean upper){
        var cube=elements.stream().filter(e->e.get("name").getAsString().equals("belt_return"))
            .filter(e->(e.getAsJsonArray("from").get(0).getAsFloat()<0)==side.equals("left"))
            .filter(e->(e.getAsJsonArray("from").get(2).getAsFloat()>0)==upper).findFirst().orElseThrow();
        var lo=cube.getAsJsonArray("from");var hi=cube.getAsJsonArray("to");
        float z=(upper?lo:hi).get(2).getAsFloat()/16;
        var points=new ArrayList<Vec3>();
        for(var x:List.of(lo,hi))for(var y:List.of(lo,hi))
            points.add(StationRenderer.point(part,new Vector3f(x.get(0).getAsFloat()/16,y.get(1).getAsFloat()/16,z),upper?"upper_landing":"lower_landing",null));
        return points;
    }
    private static void matches(List<Vec3> expected,List<Vec3> actual){
        assertEquals(4,expected.size());assertEquals(4,actual.size());
        for(var corner:expected)assertTrue(actual.stream().anyMatch(v->v.distanceTo(corner)<1e-6),corner.toString());
    }
}
