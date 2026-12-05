package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutGeometryV8Test {
    @Test void singleTurnoutHasOneSharedSwingingNoseAndTwoFixedHeels()throws Exception{
        for(double gauge:new double[]{TrackGauge.STANDARD_HALF,TrackGauge.NARROW_HALF})for(boolean mirror:new boolean[]{false,true}){
            var source=gauge<.7?TurnoutGeometryV3Test.phModel("assets/railways/models/block/narrow_gauge_base/segment_left.obj"):TurnoutGeometryV3Test.ph();
            double width=source.stream().flatMap(List::stream).mapToDouble(v->Math.abs(v.position().x)).max().orElseThrow();
            var tracks=TurnoutGeometryV7Test.fork(gauge,width,mirror,32);var plan=TurnoutLayout.plan(tracks);
            var core=MovableFrog.plan(tracks,plan,new HashSet<>(tracks)).stream().filter(SwingFrog::supports).findFirst().orElseThrow();
            var shape=SwingFrog.build(core,source,source);assertFalse(shape.wings().isEmpty());assertEquals(17,shape.poses().size());
            assertTrue(SwingFrog.tip(core,0).distanceTo(SwingFrog.tip(core,1))>.08,"nose does not throw");
            for(int step=0;step<17;step++){
                double pose=step/16d;
                for(var arm:List.of(core.a(),core.b())){
                    assertEquals(SwingFrog.tip(core,pose),SwingFrog.center(core,arm,0,pose),"two independent tips instead of one nose");
                    assertTrue(arm.track().route().rail(arm.crossing()+arm.reach(),arm.side()).distanceTo(SwingFrog.center(core,arm,1,pose))<1e-8,"heel moved");
                }
                var polygons=shape.poses().get(step);assertFalse(polygons.isEmpty());
                assertTrue(polygons.stream().flatMap(List::stream).anyMatch(v->v.position().subtract(SwingFrog.tip(core,pose)).multiply(1,0,1).length()<.02),"nose clipped away");
                for(var p:polygons)for(var v:p)assertTrue(Double.isFinite(v.position().x)&&Float.isFinite(Float.intBitsToFloat(v.data()[4])));
            }
            Files.createDirectories(Path.of("build/geometry-v8"));
            Files.writeString(Path.of("build/geometry-v8/swing-"+gauge+"-"+mirror+".json"),new com.google.gson.Gson().toJson(Map.of(
                "wings",export(shape.wings()),"poses",shape.poses().stream().map(TurnoutGeometryV8Test::export).toList())));
        }
    }
    @Test void movingFrogsHaveFixedHeelsAndClearBothSelectedRoutes()throws Exception{
        for(var tracks:List.of(TurnoutGeometryV5Test.fork(32,5,false),TurnoutGeometryV5Test.diagonalSlip(),
            TurnoutGeometryV5Test.slip(),TurnoutGeometryV7Test.fork(TrackGauge.NARROW_HALF,.106125,false,32))){
            var plan=TurnoutLayout.plan(tracks);var cores=MovableFrog.plan(tracks,plan,new HashSet<>(tracks));
            assertFalse(cores.isEmpty(),"no movable crossing on "+tracks.getFirst().junction());
            var source=tracks.getFirst().gaugeHalf()<.7?TurnoutGeometryV3Test.phModel("assets/railways/models/block/narrow_gauge_base/segment_left.obj"):TurnoutGeometryV3Test.ph();
            List<Object> preview=new ArrayList<>();
            for(var core:cores)for(boolean first:new boolean[]{true,false}){
                var a=first?core.a():core.b();var b=first?core.b():core.a();
                for(int end:new int[]{-1,1}){
                    var local=new Vec3(0,.2,0);
                    assertEquals(MovableFrog.position(a,b,end,1,local,0),MovableFrog.position(a,b,end,1,local,1),"heel moved");
                    for(double t=0;t<=1;t+=.01){
                        var p=MovableFrog.position(a,b,end,t,local,1);var f=b.track().route().project(p);
                        double across=Math.abs(p.subtract(f.center()).dot(f.right())-b.side()*b.track().gaugeHalf());
                        assertTrue(across>b.track().width()+b.track().gap()-.02,"open nose blocks selected rail: "+across);
                    }
                }
                var closed=MovableFrog.geometry(a,b,source,0);var open=MovableFrog.geometry(a,b,source,1);
                assertFalse(closed.isEmpty());assertEquals(closed.size(),open.size());
                for(double pose:new double[]{0,.5,1}){
                    var geometry=MovableFrog.geometry(a,b,source,pose);
                    for(var p:geometry)for(var v:p){assertTrue(Double.isFinite(v.position().x));assertTrue(Float.isFinite(Float.intBitsToFloat(v.data()[4])));}
                    preview.add(Map.of("first",first,"pose",pose,"mesh",geometry.stream().map(p->p.stream().map(v->new double[]{v.position().x,v.position().y,v.position().z}).toList()).toList()));
                }
            }
            Files.createDirectories(Path.of("build/geometry-v8"));Files.writeString(Path.of("build/geometry-v8/moving-"+tracks.getFirst().junction().replace(':','_')+".json"),new com.google.gson.Gson().toJson(preview));
        }
    }
    @Test void internalCompoundCutsKeepEveryMovingBladeButExternalCrossingsStillCut()throws Exception{
        var source=TurnoutGeometryV3Test.ph();
        for(var tracks:List.of(TurnoutGeometryV5Test.slip(),TurnoutGeometryV5Test.diagonalSlip())){
            var plan=TurnoutLayout.plan(tracks);assertFalse(plan.cuts().isEmpty());
            for(var track:tracks){
                assertTrue(plan.cuts().stream().allMatch(c->c.movingRoutes().contains(track.route())),"compound route ownership lost");
                var path=new BladePath(track.route(),null,track.bladeLength(),track.bladeSide(),track.width(),track.gap(),.2);
                List<GuardNetwork.Point> points=new ArrayList<>();
                for(double d=0;d<track.bladeLength();d+=.25){var f=track.route().at(d);points.add(new GuardNetwork.Point(track.route().rail(d,track.bladeSide()),f.up(),f.right().scale(-1)));}
                var f=track.route().at(track.bladeLength());points.add(new GuardNetwork.Point(track.route().rail(track.bladeLength(),track.bladeSide()),f.up(),f.right().scale(-1)));
                var model=GuardMesh.build(new GuardNetwork.Line(track,track.bladeSide(),points,false,null),source);
                var plain=new BladeMesh();RailRule.partitionSolid(model,List.of(new RailRule(path,0,path.length,plain,true,List.of())),List.of(),new BladeMesh());
                var protectedMesh=new BladeMesh();RailRule.partitionSolid(model,List.of(new RailRule(path,0,path.length,protectedMesh,true,List.of())),plan.cuts(),new BladeMesh());
                assertEquals(plain.faceCount(),protectedMesh.faceCount(),"animated blade was clipped by internal crossing");
                var external=new FlangeCut(track.route().at(path.length/2).center(),f.forward(),f.right(),f.up(),path.length*2,-4,4);
                var cutMesh=new BladeMesh();RailRule.partitionSolid(model,List.of(new RailRule(path,0,path.length,cutMesh,true,List.of())),List.of(external),new BladeMesh());
                assertTrue(cutMesh.posed(0).isEmpty(),"unrelated crossing no longer cuts the moving blade");
            }
        }
    }
    @Test void renderedDeformedBladeRemainsContinuousAtClosedMiddleAndOpenPoses()throws Exception{
        List<Object> output=new ArrayList<>();var tracks=TurnoutGeometryV5Test.diagonalSlip();var plan=TurnoutLayout.plan(tracks);var source=TurnoutGeometryV3Test.ph();
        for(var track:tracks){
            var sibling=tracks.stream().filter(t->t!=track&&Objects.equals(t.junction(),track.junction())).findFirst().orElseThrow();
            var path=new BladePath(track.route(),sibling.route(),track.bladeLength(),track.bladeSide(),track.width(),track.gap(),.2);
            List<GuardNetwork.Point> points=new ArrayList<>();
            for(double d=0;d<=path.length+.25;d+=.25){d=Math.min(d,path.length);var f=track.route().at(d);points.add(new GuardNetwork.Point(track.route().rail(d,track.bladeSide()),f.up(),f.right().scale(-1)));if(d==path.length)break;}
            var model=GuardMesh.build(new GuardNetwork.Line(track,track.bladeSide(),points,false,null),source);
            var mesh=new BladeMesh();RailRule.partitionSolid(model,List.of(new RailRule(path,0,path.length,mesh,true,List.of())),plan.cuts(),new BladeMesh());
            for(double opening:new double[]{0,.1,.2}){
                var polygons=mesh.posed(opening);assertFalse(polygons.isEmpty());
                for(double s=.2;s<path.length-.2;s+=.2){final double station=s;
                    assertTrue(polygons.stream().anyMatch(p->{double min=p.stream().mapToDouble(v->path.project(v.position()).distance()).min().orElseThrow();
                        double max=p.stream().mapToDouble(v->path.project(v.position()).distance()).max().orElseThrow();return min<=station&&max>=station;}),"blade has a missing station: "+track.junction()+":"+s);}
                output.add(Map.of("opening",opening,"mesh",polygons.stream().map(p->p.stream().map(v->new double[]{v.position().x,v.position().y,v.position().z}).toList()).toList()));
            }
        }
        Files.createDirectories(Path.of("build/geometry-v8"));Files.writeString(Path.of("build/geometry-v8/compound-blades.json"),new com.google.gson.Gson().toJson(output));
    }
    @Test void neutralBearerTopUsesTheOrdinaryCentreTextureAndSeatsStayLocal()throws Exception{
        for(String model:new String[]{"assets/create/models/block/track/tie.obj","assets/create/models/block/track/tie4.obj","assets/railways/models/block/narrow_gauge_base/tie.obj"}){
            var source=TurnoutGeometryV3Test.phModel(model);double gauge=model.contains("narrow")?TrackGauge.NARROW_HALF:TrackGauge.STANDARD_HALF;
            var template=new SleeperGeometry.Template(source,gauge);assertFalse(template.neutralTop.isEmpty(),model);assertFalse(template.seatTop.isEmpty(),model);
            var route=TurnoutGeometryV3Test.line(Vec3.ZERO,new Vec3(10,0,0));
            var tie=new SleeperLayout.Tie(Vec3.ZERO,new Vec3(1,0,0),new Vec3(0,1,0),6,route,List.of());
            var mesh=template.build(tie);int topFaces=0;
            Files.createDirectories(Path.of("build/geometry-v8"));
            var seats=List.of(-2d,0d,2d).stream().map(z->new SleeperLayout.Seat(new Vec3(0,0,z),tie.forward(),tie.up())).toList();
            var seated=new SleeperLayout.Tie(tie.center(),tie.forward(),tie.up(),6,route,seats);
            Files.writeString(Path.of("build/geometry-v8/bearer-"+(model.contains("narrow")?"narrow":model.contains("tie4")?"wood":"standard")+".json"),new com.google.gson.Gson().toJson(Map.of(
                "original",export(source),"bearer",export(template.build(seated)))));
            for(var p:mesh){var n=p.get(1).position().subtract(p.get(0).position()).cross(p.get(2).position().subtract(p.get(0).position())).normalize();
                if(n.y<.99)continue;topFaces++;
                for(var v:p){double u=Float.intBitsToFloat(v.data()[4]),uv=Float.intBitsToFloat(v.data()[5]);
                    assertTrue(template.neutralTop.stream().anyMatch(q->{
                        double minU=q.stream().mapToDouble(w->Float.intBitsToFloat(w.data()[4])).min().orElseThrow(),maxU=q.stream().mapToDouble(w->Float.intBitsToFloat(w.data()[4])).max().orElseThrow();
                        double minV=q.stream().mapToDouble(w->Float.intBitsToFloat(w.data()[5])).min().orElseThrow(),maxV=q.stream().mapToDouble(w->Float.intBitsToFloat(w.data()[5])).max().orElseThrow();
                        return u>=minU-1e-6&&u<=maxU+1e-6&&uv>=minV-1e-6&&uv<=maxV+1e-6;}),"baseplate UV tiled in empty bearer");}
            }
            assertTrue(topFaces>10);
        }
        assertEquals(1,BladeMesh.shade(new Vec3(0,1,0)));
    }
    static List<List<double[]>> export(List<List<BladeMesh.Vertex>> mesh){return mesh.stream().map(p->p.stream().map(v->new double[]{v.position().x,v.position().y,v.position().z,Float.intBitsToFloat(v.data()[4]),Float.intBitsToFloat(v.data()[5])}).toList()).toList();}
}
