package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class GuardPointTest {
    @Test void compoundLayoutsActuallyGenerateMergedNosesOnBothEnds()throws Exception{
        var geometry=com.omiyaplus.railx.switches.DoubleSlipGeometry.solve(new Vec3(-24,0,-4),new Vec3(-24,0,4),new Vec3(24,0,-4),new Vec3(24,0,4),new Vec3(0,1,0),.965);
        var source=TurnoutGeometryV3Test.ph();
        int fixture=0;
        for(var tracks:List.of(TurnoutGeometryV5Test.slip(),TurnoutGeometryV5Test.diagonalSlip(),TurnoutGeometryV14Test.tracks(geometry,.106125))){
            var plan=TurnoutLayout.plan(tracks);var network=GuardNetwork.connect(tracks,plan,3);
            var returns=BladeWingJoin.replacements(network.lines(),plan.crossings());
            var noses=FixedFrogNose.plan(plan,returns,List.of());
            assertEquals(fixture<2?4:2,noses.size(),"merged noses missing from compound "+fixture);
            List<List<BladeMesh.Vertex>> emitted=new ArrayList<>();
            for(var nose:noses){
                var mesh=FixedFrogNose.build(nose,source,source,plan.cuts());assertFalse(mesh.isEmpty());
                emitted.addAll(mesh);
                double front=mesh.stream().flatMap(List::stream).mapToDouble(v->v.position().subtract(nose.tip()).dot(nose.axis())).min().orElseThrow();
                assertEquals(0,front,.025,"clipping erased the pointed end");
            }
            var output=java.nio.file.Path.of("build/geometry-v16/compound-noses-"+fixture+++".json");java.nio.file.Files.createDirectories(output.getParent());
            java.nio.file.Files.writeString(output,new com.google.gson.Gson().toJson(emitted.stream().map(p->p.stream().map(v->List.of(v.position().x,v.position().y,v.position().z)).toList()).toList()));
        }
    }
    @Test void complexFreeEndsArePointedButAttachedSeamsAndDiamondLoopsKeepFullSection()throws Exception{
        var source=TurnoutGeometryV3Test.ph();int free=0,attached=0,closed=0;
        for(var tracks:List.of(TurnoutGeometryV5Test.slip(),TurnoutGeometryV5Test.diagonalSlip(),TurnoutGeometryV7Test.fork(.5275,.106125,false,32))){
            var plan=TurnoutLayout.plan(tracks);var network=GuardNetwork.connect(tracks,plan,3);
            for(var line:network.lines()){
                var mesh=GuardMesh.build(line,source);assertFalse(mesh.isEmpty());
                double length=0;for(int i=1;i<line.points().size();i++)length+=line.points().get(i-1).center().distanceTo(line.points().get(i).center());
                if(line.closed()){closed++;assertEquals(1,GuardMesh.endWidth(line,0,length));continue;}
                for(boolean end:new boolean[]{false,true}){
                    var connection=end?line.attachedEnd():line.attachedTo();var p=end?line.points().getLast():line.points().getFirst();
                    double station=end?length:0;
                    if(connection!=null){attached++;assertEquals(1,GuardMesh.endWidth(line,station,length));}
                    else{
                        free++;assertEquals(0,GuardMesh.endWidth(line,station,length));
                        // Every swept endpoint collapses onto the same vertical edge.
                        var tip=p.center().add(0,3/16d,0);
                        assertTrue(mesh.stream().flatMap(List::stream).anyMatch(v->v.position().subtract(tip).cross(p.up()).length()<1e-6));
                    }
                }
                for(var poly:mesh)for(var v:poly)assertTrue(Double.isFinite(v.position().x)&&Float.isFinite(Float.intBitsToFloat(v.data()[4])));
            }
        }
        assertTrue(free>=8&&attached>=8&&closed>=2,"exercise compound, attached and closed ends");
    }
    @Test void reverseRepresentationOfMergedNoseProducesTheSamePoint()throws Exception{
        var tracks=TurnoutGeometryV7Test.fork(.965,.106125,false,32);var plan=TurnoutLayout.plan(tracks);var network=GuardNetwork.connect(tracks,plan,3);
        var returns=BladeWingJoin.replacements(network.lines(),plan.crossings());var expected=FixedFrogNose.plan(plan,returns,List.of());assertEquals(1,expected.size());
        // Reverse only one route: its return starts at the intersection instead of ending there.
        var reverse=new ArrayList<TurnoutLayout.Track>();
        for(int k=0;k<tracks.size();k++){
            var t=tracks.get(k);if(k==0){reverse.add(t);continue;}
            Vec3[] p=new Vec3[257],r=new Vec3[257];for(int i=0;i<p.length;i++){var f=t.route().at(t.route().length*(1-i/256d));p[i]=f.center();r[i]=f.right().scale(-1);}
            var route=new RailRoute(p,r,t.gaugeHalf());reverse.add(new TurnoutLayout.Track(route,route.length,t.width(),t.gap(),0));
        }
        var next=TurnoutLayout.plan(reverse);var noses=FixedFrogNose.plan(next,returns,List.of());assertEquals(1,noses.size());
        assertTrue(noses.getFirst().tip().distanceTo(expected.getFirst().tip())<.01);
        var source=TurnoutGeometryV3Test.ph();var mesh=FixedFrogNose.build(noses.getFirst(),source,source,next.cuts());assertFalse(mesh.isEmpty());
        for(var arm:List.of(noses.getFirst().a(),noses.getFirst().b()))assertEquals(arm.track().route().rail(arm.heel(),arm.side()),FixedFrogNose.center(noses.getFirst(),arm,1));
    }
}
