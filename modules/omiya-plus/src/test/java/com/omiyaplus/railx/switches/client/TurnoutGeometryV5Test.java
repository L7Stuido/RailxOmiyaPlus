package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutGeometryV5Test {
    static List<TurnoutLayout.Track> fork(double length,double spread,boolean symmetric) {
        RailRoute[] routes=new RailRoute[2];
        for(int branch=0;branch<2;branch++){
            int count=(int)(length*8)+1;Vec3[] p=new Vec3[count],r=new Vec3[count];
            double side=branch==1?1:symmetric?-1:0;
            for(int i=0;i<count;i++){double s=length*i/(count-1);p[i]=new Vec3(s,0,side*spread*Math.pow(s/length,2));r[i]=new Vec3(1,0,side*2*spread*s/(length*length)).normalize().cross(new Vec3(0,1,0));}
            routes[branch]=new RailRoute(p,r);
        }
        var d=TurnoutDimensions.solve(routes[0],routes[1],.096,.14,.62);assertNotNull(d);
        return List.of(new TurnoutLayout.Track(routes[0],routes[0].length,.096,.14,d.bladeLength(),1,"test"),
            new TurnoutLayout.Track(routes[1],routes[1].length,.096,.14,d.bladeLength(),-1,"test"));
    }
    @Test void shortSymmetricAndLongTurnoutsHaveTwoContinuousInnerWings() throws Exception {
        List<String> failures=new ArrayList<>();
        for(double length:new double[]{12,20,32,48,96})for(double spread:new double[]{3,5,8})for(boolean symmetric:new boolean[]{false,true}){
            var tracks=fork(length,spread,symmetric);var plan=TurnoutLayout.plan(tracks);var result=GuardNetwork.connect(tracks,plan,3);
            String name="L"+length+"S"+spread+"Y"+symmetric;
            if(result.attachments()!=2)failures.add(name+"="+result.attachments());
            for(var line:result.lines())if(line.attachedTo()!=null){
                assertTrue(GuardNetwork.clear(line,GuardNetwork.approachOccupancy(tracks,plan.cuts(),line.attachedTo())));
                var tip=line.points().getFirst().center();var f=line.attachedTo().route().project(tip);
                assertTrue(f.distance()>line.attachedTo().bladeLength());
                assertTrue(tip.distanceTo(line.attachedTo().route().rail(f.distance(),line.attachedTo().bladeSide()))<.025);
            }
            TurnoutGeometryV4Test.write("v5-"+name,tracks,result,List.of());
        }
        assertTrue(failures.isEmpty(),failures.toString());
    }
    static List<TurnoutLayout.Track> slip(){
        List<TurnoutLayout.Track> tracks=new ArrayList<>();
        for(int end:new int[]{-1,1})for(int side:new int[]{-1,1}){
            RailRoute[] routes=new RailRoute[2];
            for(int branch=0;branch<2;branch++){Vec3[] p=new Vec3[257],r=new Vec3[257];
                for(int i=0;i<p.length;i++){double t=i/256d;double z=side*2*(branch==0?1:1-2*t*t*(3-2*t));
                    p[i]=new Vec3(end*(24-48*t),0,z);double dz=branch==0?0:-side*24*t*(1-t)/48;
                    r[i]=new Vec3(-end,0,dz).normalize().cross(new Vec3(0,1,0));}routes[branch]=new RailRoute(p,r);}
            var d=TurnoutDimensions.solve(routes[0],routes[1],.096,.14,.62);assertNotNull(d);
            for(int i=0;i<2;i++)tracks.add(new TurnoutLayout.Track(routes[i],routes[i].length,.096,.14,d.bladeLength(),d.side()*(i==0?1:-1),"slip"+end+":"+side));
        }return tracks;
    }
    @Test void actualFourToeDoubleSlipRetainsContinuousWings()throws Exception{
        var tracks=slip();var plan=TurnoutLayout.plan(tracks);var network=GuardNetwork.connect(tracks,plan,3);
        TurnoutGeometryV4Test.write("v5-double-slip",tracks,network,List.of());
        assertTrue(network.diamonds()>=1);assertTrue(network.attachments()>=4);
        for(var line:network.lines()){
            var clear=line.attachedTo()!=null||line.attachedEnd()!=null?GuardNetwork.approachOccupancy(tracks,plan.cuts(),line.attachedTo(),line.attachedEnd()):GuardNetwork.occupancy(tracks,plan.cuts());
            assertTrue(GuardNetwork.clear(line,clear));
            for(int i=1;i<line.points().size();i++)assertTrue(line.points().get(i).center().distanceTo(line.points().get(i-1).center())<.7);
        }
        var sleepers=SleeperLayout.plan(districts(tracks));writeSleepers("double-slip",sleepers);writePreview("double-slip",tracks,network,sleepers);
    }
    static List<SleeperLayout.District> districts(List<TurnoutLayout.Track> tracks){
        Map<String,List<SleeperLayout.Route>> byFork=new TreeMap<>();
        for(var t:tracks)byFork.computeIfAbsent(t.junction(),k->new ArrayList<>()).add(new SleeperLayout.Route(t.route(),0,t.limit()));
        return byFork.entrySet().stream().map(e->new SleeperLayout.District(e.getKey(),e.getValue(),e.getValue().getFirst().route().at(0).forward())).toList();
    }
    @Test void sleepersCoverForkCrossSectionsAndLeaveOutsideUnchanged(){
        var tracks=fork(32,5,true);var plan=SleeperLayout.plan(districts(tracks));assertTrue(plan.ties.size()>10&&plan.ties.size()<50);
        assertTrue(plan.ties.stream().allMatch(t->t.center().x<20),"separated branch sleepers must remain ordinary");
        for(var tie:plan.ties){assertEquals(0,tie.forward().z,.005);
            for(var track:tracks){var p=track.route().project(tie.center()).center();
                double s=track.route().project(p).distance();
                for(int side:new int[]{-1,1})assertTrue(Math.abs(track.route().rail(s,side).subtract(tie.center()).dot(tie.lateral()))<tie.length()/2);}}
        assertFalse(plan.contains(new Vec3(-2,0,0)));assertFalse(plan.contains(new Vec3(34,0,0)));assertFalse(plan.contains(new Vec3(16,2,0)));
        for(int i=1;i<plan.ties.size();i++)assertEquals(.5,plan.ties.get(i).center().subtract(plan.ties.get(i-1).center()).dot(plan.ties.get(i).forward()),.002);
    }
    @Test void compoundSleeperDirectionsAndRowsAreUnique(){
        var plan=SleeperLayout.plan(districts(slip()));
        assertFalse(plan.ties.isEmpty());
        for(var tie:plan.ties){assertEquals(0,tie.forward().z,1e-6);assertTrue(tie.length()<7.1);
            if(Math.abs(tie.center().x)>20)assertTrue(tie.length()<3.5,"separate toe clusters were bridged");}
        for(int i=0;i<plan.ties.size();i++)for(int j=i+1;j<plan.ties.size();j++){
            var a=plan.ties.get(i);var b=plan.ties.get(j);
            if(Math.abs(a.center().x-b.center().x)<.01)assertTrue(Math.abs(a.center().z-b.center().z)>(a.length()+b.length())/2);
        }
    }
    static List<TurnoutLayout.Track> diagonalSlip(){
        List<TurnoutLayout.Track> tracks=new ArrayList<>();
        for(int end:new int[]{-1,1})for(int side:new int[]{-1,1}){
            RailRoute[] routes=new RailRoute[2];
            for(int branch=0;branch<2;branch++){Vec3[] p=new Vec3[385],r=new Vec3[385];
                for(int i=0;i<p.length;i++){double t=i/(double)(p.length-1);double z=side*(branch==0?4-8*t:4-8*t*(1-t));
                    double dz=side*(branch==0?-8:-8+16*t)/48;
                    p[i]=new Vec3(end*(24-48*t),0,z);r[i]=new Vec3(-end,0,dz).normalize().cross(new Vec3(0,1,0));}routes[branch]=new RailRoute(p,r);}
            var d=TurnoutDimensions.solve(routes[0],routes[1],.096,.14,.62);assertNotNull(d);
            for(int i=0;i<2;i++)tracks.add(new TurnoutLayout.Track(routes[i],routes[i].length,.096,.14,d.bladeLength(),d.side()*(i==0?1:-1),"diagonal"+end+":"+side));
        }
        return tracks;
    }
    @Test void realDiagonalDoubleSlipHasFourIndependentToePairs()throws Exception{
        var tracks=diagonalSlip();var plan=TurnoutLayout.plan(tracks);var network=GuardNetwork.connect(tracks,plan,3);
        TurnoutGeometryV4Test.write("v5-diagonal-slip",tracks,network,List.of());
        assertTrue(network.diamonds()>=1);assertTrue(network.attachments()>=4,"both ends need wing returns: "+network.attachments());
        var ties=SleeperLayout.plan(districts(tracks));writeSleepers("diagonal-slip",ties);
        writePreview("diagonal-slip",tracks,network,ties);
        assertFalse(ties.ties.isEmpty());
        for(var t:ties.ties){assertTrue(t.length()>2.8&&t.length()<12);assertEquals(0,t.forward().z,1e-6);}
    }
    static void writePreview(String name,List<TurnoutLayout.Track> tracks,GuardNetwork.Result network,SleeperLayout.Plan ties)throws Exception{
        List<List<double[]>> running=new ArrayList<>();var plan=TurnoutLayout.plan(tracks);var cuts=plan.cuts();
        var replacements=BladeWingJoin.replacements(network.lines(),plan.crossings());
        for(var track:tracks)for(int side:new int[]{-1,1})for(double s=0;s<track.limit();s+=.1){
            var fa=track.route().at(s);var fb=track.route().at(Math.min(track.limit(),s+.1));var a=track.route().rail(s,side);var b=track.route().rail(Math.min(track.limit(),s+.1),side);
            var polygon=List.of(a.add(fa.right().scale(track.width())),b.add(fb.right().scale(track.width())),
                b.subtract(fb.right().scale(track.width())),a.subtract(fa.right().scale(track.width()))).stream().map(p->new BladeMesh.Vertex(p,new int[8])).toList();
            var box=TurnoutScene.meshBounds(List.of(polygon));
            for(var part:RailRule.partition(polygon,BladeWingJoin.rules(track.route(),replacements),false,null))
                FlangeCut.apply(part,cuts.stream().filter(c->c.bounds().intersects(box)).toList()).forEach(p->running.add(p.stream().map(v->new double[]{v.position().x,v.position().y,v.position().z}).toList()));
        }
        boolean narrow=tracks.getFirst().gaugeHalf()<.7;
        var template=new SleeperGeometry.Template(narrow?TurnoutGeometryV3Test.phModel("assets/railways/models/block/narrow_gauge_base/tie.obj"):TurnoutGeometryV3Test.ph("tie.obj"),tracks.getFirst().gaugeHalf());
        var sleeperMesh=ties.ties.stream().flatMap(t->template.build(t,cuts).stream()).map(p->p.stream().map(v->new double[]{v.position().x,v.position().y,v.position().z}).toList()).toList();
        var source=narrow?TurnoutGeometryV3Test.phModel("assets/railways/models/block/narrow_gauge_base/segment_left.obj"):TurnoutGeometryV3Test.ph();var guards=network.lines().stream().flatMap(l->GuardMesh.build(l,source).stream())
            .map(p->p.stream().map(v->new double[]{v.position().x,v.position().y,v.position().z}).toList()).toList();
        java.nio.file.Files.createDirectories(java.nio.file.Path.of("build/geometry-v5"));
        java.nio.file.Files.writeString(java.nio.file.Path.of("build/geometry-v5/"+name+"-preview.json"),new com.google.gson.Gson().toJson(Map.of("running",running,"sleepers",sleeperMesh,"guards",guards)));
    }
    static void writeSleepers(String name,SleeperLayout.Plan plan)throws Exception{
        var rectangles=plan.ties.stream().map(t->List.of(t.center().add(t.lateral().scale(t.length()/2)).add(t.forward().scale(.125)),
            t.center().subtract(t.lateral().scale(t.length()/2)).add(t.forward().scale(.125)),
            t.center().subtract(t.lateral().scale(t.length()/2)).subtract(t.forward().scale(.125)),
            t.center().add(t.lateral().scale(t.length()/2)).subtract(t.forward().scale(.125))).stream().map(p->new double[]{p.x,p.y,p.z}).toList()).toList();
        java.nio.file.Files.createDirectories(java.nio.file.Path.of("build/geometry-v5"));
        java.nio.file.Files.writeString(java.nio.file.Path.of("build/geometry-v5/"+name+"-sleepers.json"),new com.google.gson.Gson().toJson(rectangles));
    }
    @Test void tiltedSleepersKeepEveryCrossSectionOnItsOriginalPlane()throws Exception{
        var source=fork(32,5,true);var matrix=new org.joml.Matrix4d().rotateZ(.08).rotateX(.12);Vec3 origin=new Vec3(20_000_000,80,20_000_000);
        java.util.function.Function<Vec3,Vec3> rotate=p->{var v=matrix.transformDirection(new org.joml.Vector3d(p.x,p.y,p.z));return new Vec3(v.x,v.y,v.z);};
        List<SleeperLayout.Route> routes=new ArrayList<>();
        for(var t:source){Vec3[] p=new Vec3[129],r=new Vec3[129];
            for(int i=0;i<p.length;i++){var f=t.route().at(t.limit()*i/(p.length-1));p[i]=rotate.apply(f.center()).add(origin);r[i]=rotate.apply(f.right());}
            var route=new RailRoute(p,r);routes.add(new SleeperLayout.Route(route,0,route.length));}
        var plan=SleeperLayout.plan(List.of(new SleeperLayout.District("tilted",routes,rotate.apply(new Vec3(1,0,0)))));
        var up=rotate.apply(new Vec3(0,1,0));assertFalse(plan.ties.isEmpty());
        for(var tie:plan.ties)assertEquals(0,tie.center().subtract(origin).dot(up),1e-5);
        writeSleepers("tilted",plan);
    }
    @Test void phStraightTrackKeepsCompleteSteelAndRemovesAllOldSleepersAndClips()throws Exception{
        var track=TurnoutGeometryV4Test.track(new Vec3(-5,0,.5),new Vec3(5,0,.5));
        List<RailRule> rules=new ArrayList<>();for(int side:new int[]{-1,1})rules.add(new RailRule(new BladePath(track.route(),null,10,side,.3,0,.2),0,10,null,false,List.of()));
        var plan=new SleeperLayout.Plan(List.of(new SleeperLayout.Tie(new Vec3(.25,0,.5),new Vec3(1,0,0),new Vec3(0,1,0),4,track.route()),
            new SleeperLayout.Tie(new Vec3(.75,0,.5),new Vec3(1,0,0),new Vec3(0,1,0),4,track.route())));
        var mesh=TurnoutGeometryV3Test.ph("x_ortho.obj");var removed=SleeperGeometry.removed(mesh,rules,plan);
        assertFalse(removed.isEmpty());
        for(int i=0;i<mesh.size();i++){
            var p=mesh.get(i);double span=p.stream().mapToDouble(v->v.position().x).max().orElseThrow()-p.stream().mapToDouble(v->v.position().x).min().orElseThrow();
            double top=p.stream().mapToDouble(v->v.position().y).max().orElseThrow();
            if(span>.9&&top>.13)assertFalse(removed.contains(i),"steel face removed");
            if(span<.3&&top>.06&&top<.065)assertTrue(removed.contains(i),"concrete sleeper face remains");
        }
        assertEquals(removed,SleeperGeometry.removed(mesh,List.of(rules.getFirst()),plan,new Vec3(1,0,0)),
            "a flexi endpoint with one surveyed stock rail must retain both running surfaces");
        assertEquals(32,mesh.size()-removed.size(),"PH has 32 running-rail faces (open web ends); all tie and chair faces must be removed");
        var shifted=mesh.stream().map(p->p.stream().map(v->new BladeMesh.Vertex(v.position().add(20,0,0),v.data())).toList()).toList();
        assertTrue(SleeperGeometry.removed(shifted,rules,plan).isEmpty(),"non-turnout model changed");
    }
    @Test void phSleeperStretchKeepsHeightUvAndWinding()throws Exception{
        var source=TurnoutGeometryV3Test.ph("tie.obj");assertTrue(SleeperGeometry.supported(source));
        var route=TurnoutGeometryV4Test.track(Vec3.ZERO,new Vec3(10,0,0)).route();
        var forward=new Vec3(1,0,0);var up=new Vec3(0,1,0);var center=new Vec3(2,0,0);
        var seats=List.of(-2.7,-1.3,1.3,2.7).stream().map(z->new SleeperLayout.Seat(center.add(0,0,z),forward,up)).toList();
        var tie=new SleeperLayout.Tie(center,forward,up,6.89,route,seats);
        var template=new SleeperGeometry.Template(source);assertEquals(42,template.body.size());assertEquals(10,template.chairs.size());
        var mesh=template.build(tie);int bodyCount=mesh.size()-seats.size()*template.chairs.size();assertTrue(bodyCount>0);
        var bounds=TurnoutScene.meshBounds(mesh);assertEquals(6.89,bounds.getZsize(),.001);assertTrue(bounds.getXsize()<.27);
        for(var face:mesh.subList(0,bodyCount)){
            assertTrue(TurnoutGeometryV3Test.area(face)>1e-10);
            var b=TurnoutScene.meshBounds(List.of(face));assertTrue(b.getZsize()<.501,"bearer UVs span a stretched face");
            for(var v:face){assertEquals(-1,v.data()[3]);assertTrue(Float.isFinite(Float.intBitsToFloat(v.data()[4])));}
        }
        for(int seat=0;seat<seats.size();seat++)for(int p=0;p<template.chairs.size();p++){
            var before=template.chairs.get(p);var after=mesh.get(bodyCount+seat*template.chairs.size()+p);
            for(int v=0;v<before.size();v++){
                assertArrayEquals(before.get(v).data(),after.get(v).data());
                assertEquals(before.get(v).position().distanceTo(before.get((v+1)%before.size()).position()),
                    after.get(v).position().distanceTo(after.get((v+1)%after.size()).position()),1e-9,"clip stretched");
                double offset=after.get(v).position().subtract(seats.get(seat).center()).dot(seats.get(seat).lateral());
                assertEquals(before.get(v).position().x,offset,1e-9,"clip missed rail seat");
            }
        }
    }
    private static Vec3 normal(List<BladeMesh.Vertex> p){return p.get(1).position().subtract(p.get(0).position()).cross(p.get(2).position().subtract(p.get(0).position()));}
    @Test void obliqueRailSeatsFollowSteelAndCloseFrogSeatsDoNotStack(){
        var tracks=fork(20,8,true);var plan=SleeperLayout.plan(districts(tracks));int checked=0;
        for(var tie:plan.ties)for(var seat:tie.seats()){
            double nearest=Double.POSITIVE_INFINITY;
            for(var track:tracks)for(int side:new int[]{-1,1}){var f=track.route().project(seat.center());nearest=Math.min(nearest,seat.center().distanceTo(track.route().rail(f.distance(),side)));}
            assertTrue(nearest<.008,"clip centre is not on an oblique rail: "+nearest);
            assertEquals(0,seat.center().subtract(tie.center()).dot(tie.forward()),.001);
            assertTrue(Math.abs(seat.center().subtract(tie.center()).dot(tie.lateral()))<=tie.length()/2-SleeperLayout.OVERHANG+.001);
            for(var other:tie.seats())if(other!=seat)assertTrue(other.center().distanceTo(seat.center())>=.04);
            checked++;
        }
        assertTrue(checked>20);
    }
    @Test void shortTurnoutPreviewUsesContinuousWingsAndSharedBearers()throws Exception{
        var tracks=fork(12,3,true);var plan=TurnoutLayout.plan(tracks);var network=GuardNetwork.connect(tracks,plan,3);var ties=SleeperLayout.plan(districts(tracks));
        assertEquals(2,network.attachments());writePreview("short-symmetric",tracks,network,ties);
    }
    @Test void unsupportedSleeperTemplatesRemainEmpty(){
        var route=TurnoutGeometryV4Test.track(Vec3.ZERO,new Vec3(10,0,0)).route();
        var tie=new SleeperLayout.Tie(Vec3.ZERO,new Vec3(1,0,0),new Vec3(0,1,0),6,route);
        assertFalse(SleeperGeometry.supported(List.of()));assertTrue(SleeperGeometry.build(tie,List.of()).isEmpty());
    }
    @Test void flangeChannelsRemoveWholeClipsButKeepTheBearerBody()throws Exception{
        var route=TurnoutGeometryV4Test.track(Vec3.ZERO,new Vec3(10,0,0)).route();
        var seat=new SleeperLayout.Seat(Vec3.ZERO,new Vec3(1,0,0),new Vec3(0,1,0));
        var tie=new SleeperLayout.Tie(Vec3.ZERO,seat.forward(),seat.up(),6,route,List.of(seat));
        var template=new SleeperGeometry.Template(TurnoutGeometryV3Test.ph("tie.obj"));
        var cut=new FlangeCut(Vec3.ZERO,seat.forward(),seat.lateral(),seat.up(),.5,.096,.236);
        var result=template.build(tie,List.of(cut));
        var bodyOnly=template.build(new SleeperLayout.Tie(Vec3.ZERO,seat.forward(),seat.up(),6,route,List.of()));
        assertTrue(result.size()>bodyOnly.size()+5,"remaining rail-seat texture must be retained as well as the outside clip");
        for(int i=0;i<bodyOnly.size();i++)for(int j=0;j<bodyOnly.get(i).size();j++)assertEquals(bodyOnly.get(i).get(j).position(),result.get(i).get(j).position());
        for(var p:result.subList(result.size()-5,result.size()))for(var v:p)assertTrue(v.position().dot(seat.lateral())<0);
        for(var p:result.subList(bodyOnly.size(),result.size()-5))for(var v:p)
            assertFalse(v.position().dot(seat.lateral())>.096001&&v.position().dot(seat.lateral())<.235999,"seat decal crosses the flange channel");
    }
    @Test void curvedSleeperMasksMatchTheReversedRenderingEndpoint(){
        var curve=new com.simibubi.create.content.trains.track.BezierConnection(
            net.createmod.catnip.data.Couple.create(new net.minecraft.core.BlockPos(0,0,0),new net.minecraft.core.BlockPos(20,0,5)),
            net.createmod.catnip.data.Couple.create(Vec3.ZERO,new Vec3(20,0,5)),
            net.createmod.catnip.data.Couple.create(new Vec3(1,0,0),new Vec3(-1,0,0)),
            net.createmod.catnip.data.Couple.create(new Vec3(0,1,0),new Vec3(0,1,0)),true,false,null);
        var hidden=new BitSet();hidden.set(2);hidden.set(5);
        var mask=new TurnoutBinding.CurveMask(curve,new BitSet[]{new BitSet(),new BitSet()},null,hidden);
        var reverse=curve.secondary();int count=curve.getSegmentCount();
        for(int i=1;i<=count;i++){
            assertEquals(hidden.get(i),mask.hidesTie(curve,i));
            assertEquals(hidden.get(i),mask.hidesTie(reverse,count-i+1));
        }
    }
    @Test void rotatedDoubleSlipUsesItsCommonAxisEvenAcrossTheNorthSouthSignBoundary(){
        for(double angle:new double[]{Math.PI/2,Math.PI/2-.015,Math.PI/2+.015,Math.PI/4,Math.PI-.015}){
            java.util.function.Function<Vec3,Vec3> rotate=p->new Vec3(p.x*Math.cos(angle)-p.z*Math.sin(angle),p.y,p.x*Math.sin(angle)+p.z*Math.cos(angle));
            List<TurnoutLayout.Track> tracks=new ArrayList<>();
            for(var track:diagonalSlip()){
                Vec3[] points=new Vec3[385],rights=new Vec3[385];
                for(int i=0;i<points.length;i++){var f=track.route().at(track.limit()*i/(points.length-1));points[i]=rotate.apply(f.center());rights[i]=rotate.apply(f.right());}
                var route=new RailRoute(points,rights);tracks.add(new TurnoutLayout.Track(route,route.length,track.width(),track.gap(),track.bladeLength(),track.bladeSide(),track.junction()));
            }
            var plan=SleeperLayout.plan(districts(tracks));assertFalse(plan.ties.isEmpty());
            var expected=rotate.apply(new Vec3(1,0,0));
            for(var tie:plan.ties)assertTrue(Math.abs(tie.forward().dot(expected))>.9999,"wrong district axis after rotation "+angle);
            for(var tie:plan.ties)assertEquals(Math.rint(tie.center().dot(expected)/.5),tie.center().dot(expected)/.5,.005);
        }
    }
}
