package com.omiyaplus.railx.switches;

import com.simibubi.create.content.trains.graph.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutEndpointsTest {
    static final class Graph extends TrackGraph {
        final Map<TrackNode,Map<TrackNode,TrackEdge>> edges=new IdentityHashMap<>();
        @Override public Map<TrackNode,TrackEdge> getConnectionsFrom(TrackNode n){return edges.getOrDefault(n,Map.of());}
        TrackNode node(double x,double z){var n=new TrackNode(new TrackNodeLocation(x,0,z).in(Level.OVERWORLD),edges.size()+1,new Vec3(0,1,0));edges.put(n,new IdentityHashMap<>());return n;}
        void join(TrackNode a,TrackNode b){edges.get(a).put(b,new TrackEdge(a,b,null,null));edges.get(b).put(a,new TrackEdge(b,a,null,null));}
    }
    @Test void everyDoubleSlipToeSelectsAllFourEnds(){
        var g=new Graph();var a=g.node(-24,-2);var b=g.node(-24,2);var c=g.node(24,-2);var d=g.node(24,2);
        for(var left:List.of(a,b))for(var right:List.of(c,d))g.join(left,right);
        for(var n:List.of(a,b,c,d)){var p=n.getLocation().getLocation();g.join(n,g.node(p.x+Math.signum(p.x)*10,p.z));}
        var ids=Set.of(TurnoutIds.node(a.getLocation()),TurnoutIds.node(b.getLocation()),TurnoutIds.node(c.getLocation()),TurnoutIds.node(d.getLocation()));
        for(var n:List.of(a,b,c,d))assertEquals(ids,TurnoutEndpoints.group(new TurnoutEndpoints.End(g,n)));
    }
    @Test void facingIndependentTurnoutsStaySeparateAndWalkThroughDegreeTwoNodes(){
        var g=new Graph();var a=g.node(0,0);var middle=g.node(12,0);var b=g.node(24,0);
        g.join(a,g.node(-10,0));g.join(a,g.node(12,2));g.join(a,middle);g.join(middle,b);
        g.join(b,g.node(34,0));g.join(b,g.node(12,-2));
        for(var n:List.of(a,b))assertEquals(Set.of(TurnoutIds.node(n.getLocation())),TurnoutEndpoints.group(new TurnoutEndpoints.End(g,n)));
    }
    @Test void eitherBranchExitCanReachItsOwningTurnout(){
        var g=new Graph();var toe=g.node(0,0);var a=g.node(20,0);var b=g.node(20,4);var approach=g.node(-10,0);
        g.join(toe,a);g.join(toe,b);g.join(toe,approach);
        assertSame(toe,TurnoutEndpoints.fromBranchEnd(new TurnoutEndpoints.End(g,a)).node());
        assertSame(toe,TurnoutEndpoints.fromBranchEnd(new TurnoutEndpoints.End(g,b)).node());
        assertNull(TurnoutEndpoints.fromBranchEnd(new TurnoutEndpoints.End(g,approach)),"an arbitrary approach must not change the next independent switch");
    }
}
