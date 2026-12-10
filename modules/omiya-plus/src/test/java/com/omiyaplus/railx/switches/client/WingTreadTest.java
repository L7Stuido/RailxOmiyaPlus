package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class WingTreadTest {
    private static final double WIDTH = .08;
    private static final Vec3 UP = new Vec3(0,1,0);
    private static final Vec3 RIGHT = new Vec3(-1,0,0);
    private static final String TOP = "pack:polished";
    private static final String SIDE = "pack:rust";

    private static BladeMesh.Vertex vertex(double x,double y,double z,String sprite) {
        int[] data = new int[8];
        data[4] = Float.floatToRawIntBits((float)(sprite.equals(TOP) ? x : y));
        data[5] = Float.floatToRawIntBits((float)z);
        return new BladeMesh.Vertex(new Vec3(x,y,z),data,sprite);
    }

    private static final List<List<BladeMesh.Vertex>> STEEL = List.of(
        List.of(vertex(-WIDTH,.2,0,TOP),vertex(-WIDTH,.2,1,TOP),vertex(WIDTH,.2,1,TOP),vertex(WIDTH,.2,0,TOP)),
        List.of(vertex(WIDTH,.2,0,SIDE),vertex(WIDTH,.2,1,SIDE),vertex(WIDTH,.1,1,SIDE),vertex(WIDTH,.1,0,SIDE)));

    private final RailRoute route = TurnoutGeometryV3Test.line(Vec3.ZERO,new Vec3(0,0,12));
    private final TurnoutLayout.Track track = new TurnoutLayout.Track(route,12,WIDTH,.14,1,1,"toe");

    private GuardNetwork.Point point(double station,double offset) {
        return new GuardNetwork.Point(route.rail(station,1).add(RIGHT.scale(offset)),UP,RIGHT);
    }

    private static boolean covers(List<List<BladeMesh.Vertex>> mesh,Vec3 point,String material) {
        for (var face : mesh) {
            if (!face.getFirst().texture().equals(material)) continue;
            var a = face.getFirst().position();
            for(int i=1;i+1<face.size();i++){
                var b=face.get(i).position(); var c=face.get(i+1).position();
                double area=b.subtract(a).cross(c.subtract(a)).y;
                if(Math.abs(area)<1e-9) continue;
                double winding=Math.signum(area);
                if(b.subtract(a).cross(point.subtract(a)).y*winding>=-1e-8
                    && c.subtract(b).cross(point.subtract(b)).y*winding>=-1e-8
                    && a.subtract(c).cross(point.subtract(c)).y*winding>=-1e-8) return true;
            }
        }
        return false;
    }

    private void check(List<List<BladeMesh.Vertex>> mesh,double station,double offset,String material) {
        var p=point(station,offset).center();
        assertTrue(covers(mesh,p,material),"missing "+material+" at "+p);
        assertFalse(covers(mesh,p,material.equals(TOP)?SIDE:TOP),"overlaid materials at "+p);
    }

    @Test void onlyTheRunningStripKeepsItsSpriteOnAPartiallyOverlappingWing() {
        var line=new GuardNetwork.Line(track,1,List.of(point(2,0),point(3,.08),point(4,.08),point(5,.28)),false,track);
        var mesh=GuardMesh.buildWing(line,STEEL,List.of());
        check(mesh,3.3,.04,TOP);
        check(mesh,3.3,.12,SIDE);
    }

    @Test void theWingCarriesTheTreadUntilTheFrogTakesOverInEitherDirection() {
        var points=List.of(point(2,0),point(3,.24),point(4,.24),point(5,.24),point(6,.24));
        var interval=new GuardNetwork.Interval(track,1,2,4.43);
        for(boolean reverse:new boolean[]{false,true}){
            var line=new GuardNetwork.Line(track,1,reverse?points.reversed():points,false,reverse?null:track,reverse?track:null);
            var mesh=GuardMesh.buildWing(line,STEEL,List.of(interval));
            check(mesh,4.42,.24,TOP);
            check(mesh,4.44,.24,SIDE);
        }
        var detached=new GuardNetwork.Line(track,1,points,false,null);
        check(GuardMesh.buildWing(detached,STEEL,List.of(interval)),3.5,.24,SIDE);
    }
}
