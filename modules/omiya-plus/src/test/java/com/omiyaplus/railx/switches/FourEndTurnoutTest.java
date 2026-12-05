package com.omiyaplus.railx.switches;

import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.*;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FourEndTurnoutTest {
    @Test void parallelEndpointAxesConnectSmoothlyFromEveryEnd(){
        for(double length:new double[]{32,48,80}){
            var g=new TurnoutEndpointsTest.Graph();var a=g.node(-length/2,-4);var b=g.node(-length/2,4);var c=g.node(length/2,-4);var d=g.node(length/2,4);
            var axis=new Vec3(1,0,0);
            for(var left:List.of(a,b))for(var right:List.of(c,d))curve(g,left,right,axis,axis);
            for(var n:List.of(a,b,c,d)){var p=n.getLocation().getLocation();g.join(n,g.node(p.x+Math.signum(p.x)*12,p.z));}
            for(var n:List.of(a,b,c,d)){
                var solved=assertDoesNotThrow(()->FourEndTurnout.solve(new TurnoutEndpoints.End(g,n)),"parallel endpoint axes: "+length);
                assertEquals(8,solved.curves().size());
                for(var entry:solved.curves().entrySet()){
                    var original=entry.getKey().getTurn();var curve=entry.getValue();
                    assertEquals(1,curve.tangent(0).dot(original.axes.getFirst()),1e-8);
                    assertEquals(-1,curve.tangent(1).dot(original.axes.getSecond()),1e-8);
                    assertTrue(curve.radius>=3);
                }
                assertEquals(2,solved.geometry().routes().stream().filter(r->r.sharedLead).count(),"through approaches must remain visible even when curved");
            }
        }
    }
    static void curve(TurnoutEndpointsTest.Graph g,TrackNode a,TrackNode b,Vec3 in,Vec3 out){
        var pa=a.getLocation().getLocation();var pb=b.getLocation().getLocation();
        var c=new BezierConnection(Couple.create(BlockPos.containing(pa),BlockPos.containing(pb)),Couple.create(pa,pb),Couple.create(in,out.scale(-1)),Couple.create(new Vec3(0,1,0),new Vec3(0,1,0)),true,false,null);
        g.edges.get(a).put(b,new TrackEdge(a,b,c,null));g.edges.get(b).put(a,new TrackEdge(b,a,c.secondary(),null));
    }
    @Test void realCubicFourEndsAreRecognizedFromEveryEndAndSourceGeometryIsUnchanged(){
        var g=new TurnoutEndpointsTest.Graph();var a=g.node(-24,-4);var b=g.node(-24,4);var c=g.node(24,-4);var d=g.node(24,4);
        var ad=new Vec3(48,0,8).normalize();var bc=new Vec3(48,0,-8).normalize();g.join(a,d);g.join(b,c);curve(g,a,c,ad,bc);curve(g,b,d,bc,ad);
        for(var pair:List.of(Map.entry(a,ad.scale(-1)),Map.entry(b,bc.scale(-1)),Map.entry(c,bc),Map.entry(d,ad))){var p=pair.getKey().getLocation().getLocation().add(pair.getValue().scale(12));g.join(pair.getKey(),g.node(p.x,p.z));}
        var original=g.edges.get(a).get(c).getTurn();var middle=original.getPosition(.5);
        for(var n:List.of(a,b,c,d)){var solved=FourEndTurnout.solve(new TurnoutEndpoints.End(g,n));assertEquals(4,solved.ends().size());assertEquals(4,solved.paths().size());assertEquals(4,solved.curves().size());assertEquals(middle,original.getPosition(.5));}
    }
    @Test void straightRectangleLoopDoesNotBecomeDoubleSlip(){
        var g=new TurnoutEndpointsTest.Graph();var a=g.node(-24,-4);var b=g.node(-24,4);var c=g.node(24,-4);var d=g.node(24,4);
        for(var left:List.of(a,b))for(var right:List.of(c,d))g.join(left,right);
        for(var n:List.of(a,b,c,d)){var p=n.getLocation().getLocation();g.join(n,g.node(p.x+Math.signum(p.x)*10,p.z));}
        for(var n:List.of(a,b,c,d))assertTrue(FourEndTurnout.available(new TurnoutEndpoints.End(g,n)),"geometry refusal should be explained after selecting the mode");
        assertThrows(IllegalArgumentException.class,()->FourEndTurnout.solve(new TurnoutEndpoints.End(g,a)));
    }
    @Test void restoringCrossoverAcceptsParallelAndDisjointStraightSegments(){
        var g=new TurnoutEndpointsTest.Graph();var a=g.node(0,0);var b=g.node(10,0);var c=g.node(0,2);var d=g.node(10,2);
        g.join(a,b);g.join(c,d);
        assertTrue(TurnoutLayoutServer.intersections(g.edges.get(a).get(b),g.edges.get(c).get(d)).isEmpty());
        var e=g.node(5,-3);var f=g.node(5,3);g.join(e,f);
        var hits=TurnoutLayoutServer.intersections(g.edges.get(a).get(b),g.edges.get(e).get(f));assertEquals(1,hits.size());
        assertArrayEquals(new double[]{5,3},hits.iterator().next(),1e-7);
    }
}
