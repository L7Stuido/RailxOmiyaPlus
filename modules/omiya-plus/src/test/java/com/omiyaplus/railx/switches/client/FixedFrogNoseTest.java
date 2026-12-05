package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class FixedFrogNoseTest {
    @Test void fixedMergeHasPointedTexturedNoseAndKeepsFlangeChannelsClear()throws Exception{
        for(double gauge:new double[]{.965,.5275})for(double length:new double[]{12,32,72})for(boolean mirror:new boolean[]{false,true}){
            var source=gauge>.7?TurnoutGeometryV3Test.ph():TurnoutGeometryV3Test.phModel("assets/railways/models/block/narrow_gauge_base/segment_left.obj");
            double width=source.stream().flatMap(List::stream).mapToDouble(v->Math.abs(v.position().x)).max().orElseThrow();
            var tracks=TurnoutGeometryV7Test.fork(gauge,width,mirror,length);var plan=TurnoutLayout.plan(tracks);
            var network=GuardNetwork.connect(tracks,plan,3);var returns=BladeWingJoin.replacements(network.lines(),plan.crossings());
            var noses=FixedFrogNose.plan(plan,returns,List.of());
            assertEquals(1,noses.size(),"fixed merged nose: gauge="+gauge+" length="+length+" mirror="+mirror);
            var nose=noses.getFirst();var mesh=FixedFrogNose.build(nose,source,source,plan.cuts());assertFalse(mesh.isEmpty());
            var stations=mesh.stream().flatMap(List::stream).mapToDouble(v->v.position().subtract(nose.tip()).dot(nose.axis())).summaryStatistics();
            assertEquals(0,stations.getMin(),.025,"channel clipped the pointed tip away");
            var front=mesh.stream().flatMap(List::stream).filter(v->v.position().subtract(nose.tip()).dot(nose.axis())<.02).toList();
            assertFalse(front.isEmpty());
            assertTrue(front.stream().allMatch(v->Math.abs(v.position().subtract(nose.tip()).dot(nose.axis().cross(nose.up())))<.015),"nose is still flat/full width");
            for(var p:mesh){
                assertTrue(p.stream().allMatch(v->Double.isFinite(v.position().x)&&Float.isFinite(Float.intBitsToFloat(v.data()[4]))&&Float.isFinite(Float.intBitsToFloat(v.data()[5]))));
                var center=p.stream().map(BladeMesh.Vertex::position).reduce(Vec3.ZERO,Vec3::add).scale(1d/p.size());
                for(var cut:plan.cuts())assertFalse(cut.planes().stream().allMatch(plane->plane.distance(center)>1e-5),"nose blocks flange channel");
            }
            for(var arm:List.of(nose.a(),nose.b()))assertEquals(arm.track().route().rail(arm.heel(),arm.side()),FixedFrogNose.center(nose,arm,1));
            for(double s=.05;s<nose.lead();s+=.05){double station=s;assertTrue(mesh.stream().anyMatch(p->{var range=p.stream().mapToDouble(v->v.position().subtract(nose.tip()).dot(nose.axis())).summaryStatistics();return range.getMin()<=station+.005&&range.getMax()>=station-.005;}),"broken nose at "+s);}
            if(length==32&&!mirror){
                List<List<BladeMesh.Vertex>> rails=new ArrayList<>();
                for(var arm:List.of(nose.a(),nose.b())){
                    List<GuardNetwork.Point> points=new ArrayList<>();for(double s=arm.heel();s<arm.heel()+4;s+=.125){var f=arm.track().route().at(s);points.add(new GuardNetwork.Point(arm.track().route().rail(s,arm.side()),f.up(),f.right().scale(-1)));}
                    rails.addAll(GuardMesh.build(new GuardNetwork.Line(arm.track(),arm.side(),points,false,arm.track()),source));
                }
                var wings=network.lines().stream().filter(l->l.attachedTo()!=null).flatMap(l->GuardMesh.build(l,source).stream()).toList();
                Files.createDirectories(Path.of("build/geometry-v15"));Files.writeString(Path.of("build/geometry-v15/nose-"+gauge+".json"),new com.google.gson.Gson().toJson(Map.of("nose",export(mesh),"rails",export(rails),"wings",export(wings))));
            }
        }
    }
    @Test void freeGuardEndsAndMovingCrossingsAreNotReplaced(){
        var tracks=TurnoutGeometryV5Test.fork(32,5,true);var plan=TurnoutLayout.plan(tracks);var network=GuardNetwork.connect(tracks,plan,3);
        assertTrue(FixedFrogNose.plan(plan,List.of(),List.of()).isEmpty());
        var returns=BladeWingJoin.replacements(network.lines(),plan.crossings());
        var noses=FixedFrogNose.plan(plan,returns,List.of());assertFalse(noses.isEmpty());
        assertTrue(FixedFrogNose.plan(plan,returns,noses.stream().flatMap(n->n.intervals().stream()).toList()).isEmpty());
    }
    @Test void symmetricAndCompoundNosesStayInsideFixedReturnIntervals()throws Exception{
        var source=TurnoutGeometryV3Test.ph();
        for(var tracks:List.of(TurnoutGeometryV5Test.fork(32,5,true),TurnoutGeometryV5Test.slip(),TurnoutGeometryV5Test.diagonalSlip())){
            var layout=TurnoutLayout.plan(tracks);var network=GuardNetwork.connect(tracks,layout,3);
            var returns=BladeWingJoin.replacements(network.lines(),layout.crossings());var noses=FixedFrogNose.plan(layout,returns,List.of());
            if(tracks.size()==2)assertEquals(1,noses.size());
            for(var nose:noses){
                var mesh=FixedFrogNose.build(nose,source,source,layout.cuts());assertFalse(mesh.isEmpty());
                for(var arm:List.of(nose.a(),nose.b()))for(var track:tracks){
                    var interval=new GuardNetwork.Interval(arm.track(),arm.side(),arm.crossing()-nose.lead(),arm.heel());
                    var mapped=GuardNetwork.map(interval,track);if(mapped==null||mapped.side()!=track.bladeSide())continue;
                    assertFalse(mapped.from()<track.bladeLength()&&mapped.to()>track.bladeStart(),"fixed nose intersects opposite moving blade");
                }
            }
        }
    }
    private static List<List<double[]>> export(List<List<BladeMesh.Vertex>> mesh){return mesh.stream().map(p->p.stream().map(v->new double[]{v.position().x,v.position().y,v.position().z}).toList()).toList();}
}
