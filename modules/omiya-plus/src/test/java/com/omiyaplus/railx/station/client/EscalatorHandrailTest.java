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
    @Test void movingTreadsMeetBothCombsWithoutPassingThroughThem() {
        var start = new Vec3(15032.53, 60.25, -2076.5);
        for (double grade : new double[]{.10, .25, .5, .79, .8}) {
            for (double run : new double[]{1.5, 3.74, 5.99, 15, 63}) {
                var end = start.add(.6 * run, grade * run, .8 * run);
                var span = new StationSpan(StationSpan.Kind.ESCALATOR, BlockPos.containing(start),
                        start, end, start.lerp(end, 1d/3), start.lerp(end, 2d/3), "", false,
                        .625, -12, BlockPos.containing(start), BlockPos.containing(end), 15);
                int count = span.modules();
                var first = new StationRenderer.Part(span, null, span.asset(), 0, count, start, span.at(1d/count));
                var last = new StationRenderer.Part(span, null, span.asset(), count-1, count, span.at(1-1d/count), end);
                for (float side : new float[]{-.625f, .625f}) {
                    var lower = StationRenderer.point(first, new Vector3f(side, 0, 0), "lower_landing", null);
                    var upper = StationRenderer.point(last, new Vector3f(side, 2, 4), "upper_landing", null);
                    for (int frame=0; frame<=32; frame++) {
                        double phase = frame/32d;
                        var low = StationRenderer.Tread.LOWER;
                        var high = StationRenderer.Tread.UPPER;
                        var belt = StationRenderer.Tread.RUN;
                        var seam = moved(first, low, side, .25f, .5f, phase);
                        assertEquals(0, lower.distanceTo(moved(first, low, side, 0, 0, phase)), 1e-5);
                        assertEquals(0, upper.distanceTo(moved(last, high, side, 2, 4, phase)), 1e-5);
                        assertEquals(0, seam.distanceTo(moved(first, belt, side, .25f, .5f, phase)), 1e-5);
                        assertEquals(0, moved(last, belt, side, 2, 4, phase)
                                .distanceTo(moved(last, high, side, 1.75f, 3.5f, phase)), 1e-5);
                        assertEquals(phase * run / (8 * count), seam.subtract(lower).dot(span.along()), 1e-5);
                    }
                }
            }
        }
    }

    private static Vec3 moved(StationRenderer.Part p, StationRenderer.Tread part, float x, float y, float z, double phase) {
        var origin = Vec3.atLowerCornerOf(BlockPos.containing(p.start()));
        var world = StationRenderer.point(p, new Vector3f(x, y, z), "steps", null);
        var matrix = StationRenderer.treadTransform(p.span(), part, origin, phase);
        var local = matrix.transformPosition(world.subtract(origin).toVector3f());
        return origin.add(local.x, local.y, local.z);
    }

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
