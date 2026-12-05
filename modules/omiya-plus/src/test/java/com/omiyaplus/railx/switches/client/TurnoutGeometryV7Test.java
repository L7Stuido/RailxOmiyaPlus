package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutGeometryV7Test {
    static List<TurnoutLayout.Track> fork(double gauge,double width,boolean mirror,double length){
        List<TurnoutLayout.Track> result=new ArrayList<>();RailRoute[] routes=new RailRoute[2];
        for(int branch=0;branch<2;branch++){
            Vec3[] p=new Vec3[257],r=new Vec3[257];double sign=mirror?-1:1;
            for(int i=0;i<p.length;i++){double t=i/256d;p[i]=new Vec3(length*t,0,branch*sign*5*t*t);
                r[i]=new Vec3(1,0,branch*sign*10*t/length).normalize().cross(new Vec3(0,1,0));}
            routes[branch]=new RailRoute(p,r,gauge);
        }
        var d=TurnoutDimensions.solve(routes[0],routes[1],width,.14,.62);assertNotNull(d);
        for(int i=0;i<2;i++)result.add(new TurnoutLayout.Track(routes[i],routes[i].length,width,.14,d.bladeLength(),d.side()*(i==0?1:-1),"fork"));
        return result;
    }
    @Test void narrowGuardsSurviveOnBothSidesIncludingMirroredTurnouts()throws Exception{
        var source=TurnoutGeometryV3Test.phModel("assets/railways/models/block/narrow_gauge_base/segment_left.obj");
        double width=source.stream().flatMap(List::stream).mapToDouble(v->Math.abs(v.position().x)).max().orElseThrow();
        for(boolean mirror:new boolean[]{false,true})for(double length:new double[]{12,32,64}){
            var tracks=fork(TrackGauge.NARROW_HALF,width,mirror,length);var plan=TurnoutLayout.plan(tracks);
            var network=GuardNetwork.connect(tracks,plan,3);String fixture=mirror+":"+length;
            assertEquals(2,network.attachments(),fixture);
            for(var track:tracks){
                assertTrue(network.lines().stream().anyMatch(l->l.track()==track&&l.side()==-track.bladeSide()),"missing outer guard "+fixture);
                assertTrue(network.lines().stream().anyMatch(l->l.attachedTo()==track||l.attachedEnd()==track),"missing inner return "+fixture);
            }
            for(var line:network.lines())assertTrue(GuardNetwork.clear(line,GuardNetwork.approachOccupancy(tracks,plan.cuts(),line.attachedTo(),line.attachedEnd())));
            if(length==32&&!mirror)TurnoutGeometryV5Test.writePreview("v7-narrow",tracks,network,SleeperLayout.plan(TurnoutGeometryV5Test.districts(tracks)));
        }
    }
    @Test void bladeWingSeamsRemoveTheOldTailOnBothDirections()throws Exception{
        for(boolean mirror:new boolean[]{false,true})for(double gauge:new double[]{TrackGauge.STANDARD_HALF,TrackGauge.NARROW_HALF}){
            var tracks=fork(gauge,.106125,mirror,32);var plan=TurnoutLayout.plan(tracks);var network=GuardNetwork.connect(tracks,plan,3);
            var replacements=BladeWingJoin.replacements(network.lines(),plan.crossings());assertEquals(2,replacements.size());
            for(var interval:replacements){
                assertTrue(interval.to()>interval.from());assertTrue(interval.from()>interval.track().bladeLength());
                var rules=BladeWingJoin.rules(interval.track().route(),replacements);assertFalse(rules.isEmpty());
                double s=(interval.from()+interval.to())/2;var f=interval.track().route().at(s);var c=interval.track().route().rail(s,interval.side());
                var polygon=List.of(c.add(f.forward().scale(-.01)),c.add(f.forward().scale(.01)),c.add(f.forward().scale(.01)).add(0,.1,0),c.add(f.forward().scale(-.01)).add(0,.1,0))
                    .stream().map(p->new BladeMesh.Vertex(p,new int[8])).toList();
                var fallback=new BladeMesh();assertTrue(RailRule.partitionSolid(List.of(polygon),rules,List.of(),fallback).isEmpty());
                assertTrue(fallback.isEmpty(),"discarded tail was copied back into the static mesh");
                var route=interval.track().route();Vec3[] p=new Vec3[257],r=new Vec3[257];
                for(int i=0;i<p.length;i++){var frame=route.at(route.length*(1-i/256d));p[i]=frame.center();r[i]=frame.right().scale(-1);}
                assertFalse(BladeWingJoin.rules(new RailRoute(p,r,gauge),replacements).isEmpty(),"reverse graph representation escaped replacement");
            }
            for(var line:network.lines())if(line.attachedTo()!=null){
                var point=line.points().getFirst();var target=line.attachedTo();var frame=target.route().project(point.center());
                assertEquals(0,point.center().distanceTo(target.route().rail(frame.distance(),target.bladeSide())),.001);
                assertEquals(1,Math.abs(point.lateral().dot(frame.right())),1e-6,"seam cross sections do not coincide");
            }
        }
    }
    @Test void duplicateReversedTracksDoNotCauseSharedSleepers(){
        Vec3 a=Vec3.ZERO,b=new Vec3(20,0,0),right=new Vec3(0,0,1);
        var route=new RailRoute(new Vec3[]{a,b},new Vec3[]{right,right});
        var reversed=new RailRoute(new Vec3[]{b,a},new Vec3[]{right.scale(-1),right.scale(-1)});
        var plan=SleeperLayout.plan(List.of(new SleeperLayout.District("duplicate",List.of(new SleeperLayout.Route(route,0,20),new SleeperLayout.Route(reversed,0,20)),new Vec3(1,0,0))));
        assertTrue(plan.ties.isEmpty());
    }
    @Test void independentOverlappingClustersNeverBridgeTheEmptyMiddle(){
        List<SleeperLayout.Route> routes=new ArrayList<>();
        for(double z:new double[]{-4,-3,3,4}){
            var r=TurnoutGeometryV3Test.line(new Vec3(0,0,z),new Vec3(20,0,z));routes.add(new SleeperLayout.Route(r,0,20));}
        var plan=SleeperLayout.plan(List.of(new SleeperLayout.District("clusters",routes,new Vec3(1,0,0))));
        assertEquals(82,plan.ties.size());assertFalse(plan.contains(new Vec3(10,0,0)));
        assertTrue(plan.ties.stream().allMatch(t->t.length()<4&&Math.abs(t.center().z)>3));
    }
    @Test void narrowFlaredEndsHaveRoomForBothRailProfiles(){
        var t=fork(TrackGauge.NARROW_HALF,.106125,false,32).getFirst();
        var a=new TurnoutLayout.Piece(t,-1,15,20);var b=new TurnoutLayout.Piece(t,1,15,20);
        for(double s=15;s<=20;s+=.05)assertTrue(a.center(s).distanceTo(b.center(s))>2*t.width()+.02);
    }
    @Test void phSideLightingSamplesAboveTheOpaqueSupport()throws Exception{
        var source=TurnoutGeometryV3Test.ph("tie.obj");var template=new SleeperGeometry.Template(source);
        var route=TurnoutGeometryV3Test.line(Vec3.ZERO,new Vec3(10,0,0));
        var mesh=template.build(new SleeperLayout.Tie(new Vec3(3,64,0),new Vec3(1,0,0),new Vec3(0,1,0),6,route,List.of()));
        int sides=0;
        for(var p:mesh){var normal=p.get(1).position().subtract(p.get(0).position()).cross(p.get(2).position().subtract(p.get(0).position())).normalize();
            if(Math.abs(normal.y)>.05)continue;sides++;
            assertEquals(64,BladeMesh.lightPosition(p.stream().map(BladeMesh.Vertex::position).toArray(Vec3[]::new),normal).getY());}
        assertTrue(sides>10);
        Files.createDirectories(Path.of("build/geometry-v7"));
        Files.writeString(Path.of("build/geometry-v7/bearer.json"),new com.google.gson.Gson().toJson(mesh.stream().map(p->p.stream()
            .map(v->new double[]{v.position().x,v.position().y,v.position().z,Float.intBitsToFloat(v.data()[4]),Float.intBitsToFloat(v.data()[5])}).toList()).toList()));
    }
    @Test void narrowChairsStayCenteredOnTheirOwnGauge()throws Exception{
        var template=new SleeperGeometry.Template(TurnoutGeometryV3Test.phModel("assets/railways/models/block/narrow_gauge_base/tie.obj"),TrackGauge.NARROW_HALF);
        assertFalse(template.chairs.isEmpty());
        var bounds=TurnoutScene.meshBounds(template.chairs);
        assertTrue(Math.abs(bounds.getCenter().x)<.065,"narrow chairs shifted by the standard gauge correction");
    }
    @Test void actualSnrRenderGaugeConstantsMatchTheAddon()throws Exception{
        String directory=System.getProperty("omiya.runtimeMods");
        org.junit.jupiter.api.Assumptions.assumeTrue(directory != null, "Provide the optional Railways runtime fixture");
        try(var paths=Files.list(Path.of(directory));var jar=new JarFile(paths.filter(p->p.getFileName().toString().startsWith("railways-0.3.0-beta.2")).findFirst().orElseThrow().toFile())){
            var node=new ClassNode();new ClassReader(jar.getInputStream(jar.getJarEntry("com/railwayteam/railways/mixin/client/MixinBezierConnection$SegmentAngles.class"))).accept(node,0);
            var method=node.methods.stream().filter(m->m.name.equals("railways$adjustRailOffset")).findFirst().orElseThrow();
            var constants=Arrays.stream(method.instructions.toArray()).filter(i->i instanceof LdcInsnNode).map(i->((LdcInsnNode)i).cst).toList();
            assertTrue(constants.contains(.4375));assertTrue(constants.contains(.5));
            assertEquals(.965-.4375,TrackGauge.NARROW_HALF);assertEquals(.965+.5,TrackGauge.WIDE_HALF);
        }
    }
}
