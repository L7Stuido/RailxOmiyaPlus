package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutGeometryV14Test {
    static RailRoute sampled(SlipCurve c,double gauge){
        int n=(int)Math.ceil(c.length*4);Vec3[] p=new Vec3[n+1],r=new Vec3[n+1];
        for(int i=0;i<=n;i++){p[i]=c.position((double)i/n);r[i]=c.tangent((double)i/n).cross(c.up);}
        return new RailRoute(p,r,gauge);
    }
    static List<TurnoutLayout.Track> tracks(DoubleSlipGeometry.Plan plan,double width){
        List<TurnoutLayout.Track> tracks=new ArrayList<>();
        for(boolean reverse:new boolean[]{false,true})for(int through=0;through<2;through++){
            var a=plan.routes().get(through);var b=plan.routes().get(reverse?through+2:3-through);if(reverse){a=a.reverse();b=b.reverse();}
            var ra=sampled(a,plan.halfGauge());var rb=sampled(b,plan.halfGauge());double toe=Math.min(a.bladeStart,b.bladeStart);
            var d=TurnoutDimensions.doubleSlip(ra,rb,toe,a.length-a.bladeEnd,b.length-b.bladeEnd,width,.14);
            assertNotNull(d,"missing asymmetric toe "+reverse+":"+through+" gauge="+plan.halfGauge());
            for(int i=0;i<2;i++){var r=i==0?ra:rb;tracks.add(new TurnoutLayout.Track(r,r.length,width,.14,toe+d.bladeLength(),d.side()*(i==0?1:-1),"toe:"+reverse+":"+through,plan.halfGauge(),toe));}
        }
        return tracks;
    }
    @Test void unequalApproachesRetainAllEightRenderedBlades()throws Exception{
        for(double gauge:new double[]{.965,.5275}){
            var source=gauge>.7?TurnoutGeometryV3Test.ph():TurnoutGeometryV3Test.phModel("assets/railways/models/block/narrow_gauge_base/segment_left.obj");
            double width=source.stream().flatMap(List::stream).mapToDouble(v->Math.abs(v.position().x)).max().orElseThrow();
            var plan=DoubleSlipGeometry.solve(new Vec3(-48,0,-8),new Vec3(-18,0,3),new Vec3(24,0,-4),new Vec3(60,0,10),new Vec3(0,1,0),gauge);
            var tracks=tracks(plan,width);var layout=TurnoutLayout.plan(tracks,3);
            List<RailRule> rules=new ArrayList<>();List<BladeMesh> meshes=new ArrayList<>();
            for(var t:tracks){var sibling=tracks.stream().filter(s->s!=t&&Objects.equals(s.junction(),t.junction())).findFirst().orElseThrow();
                var mesh=new BladeMesh();meshes.add(mesh);var path=new BladePath(t.route(),sibling.route(),t.bladeLength()-t.bladeStart(),t.bladeSide(),width,.14,.2,t.bladeStart());
                rules.add(new RailRule(path,t.bladeStart(),t.bladeLength(),mesh,true,List.of()));}
            // Process each physical rail once, with both ends' rules sharing the same input.
            List<TurnoutLayout.Track> unique=new ArrayList<>();
            for(var t:tracks)if(unique.stream().noneMatch(u->TurnoutAssembly.samePhysicalRoute(t,u)))unique.add(t);
            for(var t:unique)for(int side:new int[]{-1,1}){
                var local=rules.stream().filter(r->TurnoutAssembly.samePhysicalRoute(t,tracks.get(rules.indexOf(r)))).toList();
                List<GuardNetwork.Point> points=new ArrayList<>();
                for(double d=0;d<t.limit();d+=.25){var f=t.route().at(d);points.add(new GuardNetwork.Point(t.route().rail(d,side),f.up(),f.right().scale(-1)));}
                var f=t.route().at(t.limit());points.add(new GuardNetwork.Point(t.route().rail(t.limit(),side),f.up(),f.right().scale(-1)));
                var model=GuardMesh.build(new GuardNetwork.Line(t,side,points,false,null),source);
                RailRule.partitionSolid(model,local,layout.cuts(),new BladeMesh());
            }
            for(int i=0;i<meshes.size();i++)for(double opening:new double[]{0,.1,.2}){
                var mesh=meshes.get(i).posed(opening);var t=tracks.get(i);assertFalse(mesh.isEmpty(),"rendered toe missing: "+t.junction());
                for(double s=t.bladeStart()+.2;s<t.bladeLength()-.2;s+=.2){final double station=s;
                    assertTrue(mesh.stream().anyMatch(p->{var range=p.stream().mapToDouble(v->t.route().project(v.position()).distance()).summaryStatistics();return range.getMin()<=station&&range.getMax()>=station;}),"gap in moving rail: "+t.junction()+" "+s);}
            }
        }
    }
    @Test void reversedRouteCopiesDoNotMakeMutualFrogCuts(){
        var plan=DoubleSlipGeometry.solve(new Vec3(-48,0,-8),new Vec3(-18,0,3),new Vec3(24,0,-4),new Vec3(60,0,10),new Vec3(0,1,0),.965);
        var tracks=tracks(plan,.09593);var layout=TurnoutLayout.plan(tracks,3);
        for(int i=0;i<layout.crossings().size();i++)for(int j=0;j<i;j++){
            var a=layout.crossings().get(i);var b=layout.crossings().get(j);
            var p=a.a().track().route().rail(a.sa(),a.a().side());var q=b.a().track().route().rail(b.sa(),b.a().side());
            assertTrue(p.distanceTo(q)>.08,"same physical crossing discovered twice: "+p+" / "+q);
        }
    }
    @Test void neighbouringRailsKeepTheTwoOutsideFasteners()throws Exception{
        var source=TurnoutGeometryV3Test.ph("tie.obj");var template=new SleeperGeometry.Template(source);
        var forward=new Vec3(1,0,0);var up=new Vec3(0,1,0);var route=TurnoutGeometryV3Test.line(Vec3.ZERO,forward.scale(5));
        var seats=List.of(new SleeperLayout.Seat(new Vec3(0,0,-.16),forward,up),new SleeperLayout.Seat(new Vec3(0,0,.16),forward,up));
        var tie=new SleeperLayout.Tie(Vec3.ZERO,forward,up,3,route,seats);
        var body=template.build(new SleeperLayout.Tie(Vec3.ZERO,forward,up,3,route,List.of()));var mesh=template.build(tie);
        assertTrue(mesh.size()>body.size(),"all close-rail fasteners omitted");
        for(var seat:seats){
            var outer=template.chairGroups.stream().filter(group->{double x=TurnoutScene.meshBounds(group).getCenter().x;return seat.center().z*seat.lateral().z*x>0;}).findFirst().orElseThrow();
            for(var p:outer)for(var v:p){var expected=seat.center().add(0,3/16d,0).add(seat.lateral().scale(v.position().x))
                .add(seat.up().scale(v.position().y-.12890625)).add(seat.forward().scale(v.position().z-template.zCenter));
                assertTrue(mesh.stream().flatMap(List::stream).anyMatch(out->out.position().distanceToSqr(expected)<1e-16),"outside fastener missing");}
        }
    }
    @Test void channelsRetainTheirSourceOwnershipThroughBothRouteDirections(){
        var plan=DoubleSlipGeometry.solve(new Vec3(-48,0,-8),new Vec3(-18,0,3),new Vec3(24,0,-4),new Vec3(60,0,10),new Vec3(0,1,0),.965);
        var tracks=tracks(plan,.09593);var layout=TurnoutLayout.plan(tracks,3);
        assertFalse(layout.cuts().isEmpty());
        for(var cut:layout.cuts()){
            assertEquals(2,cut.sourceRoutes().size(),"both orientations of the source rail must survive its own channel");
            assertTrue(tracks.stream().anyMatch(t->!cut.sourceRoutes().contains(t.route())),"other crossing rails must still be cut");
        }
    }
}
