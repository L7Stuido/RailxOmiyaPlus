package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Geometry rehearsals use the production planner, occupancy and PH model sweep. */
class TurnoutComplexLayoutTest {
    static TurnoutLayout.Track track(Vec3 a, Vec3 b) { return TurnoutGeometryV4Test.track(a,b); }
    static List<TurnoutLayout.Track> turnout(String id, Vec3 origin, boolean reverse) {
        Vec3[] p=new Vec3[193], r=new Vec3[193]; double sign=reverse?-1:1;
        for(int i=0;i<p.length;i++){double s=i/4d;p[i]=origin.add(sign*s,0,sign*4*Math.pow(s/48,2));r[i]=new Vec3(sign,0,sign*8*s/(48*48d)).normalize().cross(new Vec3(0,1,0));}
        var straight=TurnoutGeometryV3Test.line(origin,origin.add(sign*48,0,0)); var branch=new RailRoute(p,r);
        var size=TurnoutDimensions.solve(straight,branch,.096,.14,.62); assertNotNull(size);
        return List.of(new TurnoutLayout.Track(straight,straight.length,.096,.14,size.bladeLength(),1,id),
            new TurnoutLayout.Track(branch,branch.length,.096,.14,size.bladeLength(),-1,id));
    }
    static GuardNetwork.Result verify(String name,List<TurnoutLayout.Track> tracks) throws Exception {
        var plan=TurnoutLayout.plan(tracks,3); var network=GuardNetwork.connect(tracks,plan,3);
        var all=GuardNetwork.occupancy(tracks,plan.cuts()); var placed=new RailClearance();
        for(var line:network.lines()){
            assertTrue(line.points().size()>1);
            var obstacles=line.attachedTo()==null&&line.attachedEnd()==null?all:GuardNetwork.approachOccupancy(tracks,plan.cuts(),line.attachedTo(),line.attachedEnd());
            assertTrue(GuardNetwork.clear(line,obstacles),name+": steel/channel intrusion");
            assertTrue(GuardNetwork.clear(line,placed),name+": duplicate guard footprint");
            if(line.attachedTo()!=null){
                assertTrue(GuardNetwork.siblings(line.track(),line.attachedTo()),name+": wrong turnout target");
                assertEquals(line.track().bladeSide(),line.side());
                var point=line.points().getFirst().center(); var target=line.attachedTo(); var f=target.route().project(point);
                assertTrue(f.distance()>target.bladeLength());
                assertTrue(point.distanceTo(target.route().rail(f.distance(),target.bladeSide()))<.01,name+": broken attachment");
            }
            if(line.attachedEnd()!=null){
                var point=line.points().getLast().center();var target=line.attachedEnd();var f=target.route().project(point);
                assertTrue(f.distance()>target.bladeLength());
                assertTrue(point.distanceTo(target.route().rail(f.distance(),target.bladeSide()))<.01,name+": broken reverse attachment");
            }
            for(int i=1;i<line.points().size()+(line.closed()?1:0);i++){
                var a=line.points().get(i-1);var b=line.points().get(i%line.points().size());
                assertTrue(a.center().distanceTo(b.center())<.65,name+": discontinuous guard");
                placed.add(a.center(),b.center(),line.track().width());
                // Independently check both extreme swept edges against every channel.
                for(int side:new int[]{-1,1})for(var cut:plan.cuts())
                    assertFalse(cut.intersects(a.center().add(a.lateral().scale(side*line.track().width())),
                        b.center().add(b.lateral().scale(side*line.track().width())),.0001),name+": miter seals a channel");
            }
        }
        TurnoutGeometryV4Test.write(name,tracks,network,List.of());
        return network;
    }
    @Test void adjacentForksCannotStealAnInnerWingAndOuterRailsRemainSeparate() throws Exception {
        var first=turnout("A",Vec3.ZERO,false);var other=turnout("B",Vec3.ZERO,false);
        var tracks=List.of(first.get(0),other.get(1),first.get(1));
        var network=verify("adjacent-fork-ownership",tracks);assertEquals(2,network.attachments());
        for(var line:network.lines())if(line.attachedTo()!=null)assertEquals("A",line.attachedTo().junction());
        assertFalse(GuardNetwork.siblings(first.get(0),other.get(1)));
        var parallel=new ArrayList<>(first);parallel.addAll(turnout("C",new Vec3(0,0,6),false));
        verify("parallel-turnouts",parallel);
    }
    @Test void doubleEndedAndReversedRoutesHaveOneCentralDiamond() throws Exception {
        var a=track(new Vec3(-24,0,0),new Vec3(24,0,0));var b=track(new Vec3(-24,0,-9.6),new Vec3(24,0,9.6));
        var reverseA=track(new Vec3(24,0,0),new Vec3(-24,0,0));var reverseB=track(new Vec3(24,0,9.6),new Vec3(-24,0,-9.6));
        var simple=verify("independent-crossing",List.of(a,b));
        var both=verify("double-ended-crossing",List.of(a,b,reverseA,reverseB));
        assertEquals(1,both.diamonds());assertEquals(simple.lines().size(),both.lines().size());
        assertEquals(4,TurnoutLayout.plan(List.of(a,b,reverseA,reverseB)).crossings().size());
    }
    @Test void facingTurnoutsAndThreeBranchesAtOneToeKeepTheirOwnAttachments() throws Exception {
        List<TurnoutLayout.Track> facing=new ArrayList<>(turnout("west",Vec3.ZERO,false));
        facing.addAll(turnout("east",new Vec3(48,0,0),true));
        var result=verify("facing-turnouts",facing);assertTrue(result.attachments()>0);
        List<TurnoutLayout.Track> ladder=new ArrayList<>(turnout("first",Vec3.ZERO,false));
        ladder.addAll(turnout("second",new Vec3(24,0,0),false));
        assertFalse(verify("consecutive-turnouts",ladder).lines().isEmpty());
        var positive=turnout("right-pair",Vec3.ZERO,false);var a=positive.get(0);var b=positive.get(1);
        Vec3[] points=new Vec3[193],rights=new Vec3[193];
        for(int i=0;i<points.length;i++){double s=i/4d;points[i]=new Vec3(s,0,-4*Math.pow(s/48,2));rights[i]=new Vec3(1,0,-8*s/(48*48d)).normalize().cross(new Vec3(0,1,0));}
        var left=new RailRoute(points,rights);var three=new ArrayList<>(positive);
        three.add(new TurnoutLayout.Track(a.route(),a.limit(),.096,.14,a.bladeLength(),-1,"left-pair"));
        three.add(new TurnoutLayout.Track(left,left.length,.096,.14,b.bladeLength(),1,"left-pair"));
        assertFalse(verify("three-branch-turnout",three).lines().isEmpty());
    }
    @Test void crossingWindowsBoundVeryLongEdgesAndKeepMarginAroundEveryHit(){
        for(double length:new double[]{20,127,256,10_000})for(double hit=0;hit<=length;hit+=.75){
            var window=CrossingSurvey.window(hit,length);
            assertTrue(window[0]>=0&&window[1]<=length&&window[1]-window[0]<=128);
            assertTrue(window[0]<=Math.max(0,hit-31.99)&&window[1]>=Math.min(length,hit+31.99));
        }
    }
    @Test void thirdTrackReservesItsChannelsBeforeCentralGuardPlacement() throws Exception {
        var a=track(new Vec3(-24,0,0),new Vec3(24,0,0));var b=track(new Vec3(-24,0,-9.6),new Vec3(24,0,9.6));
        var third=track(new Vec3(0,0,-24),new Vec3(0,0,24));
        var network=verify("three-way-crossing",List.of(a,b,third));
        assertEquals(0,network.diamonds(),"central third route must prevent filling a diamond across its channel");
        assertEquals(12,TurnoutLayout.plan(List.of(a,b,third)).crossings().size());
    }
    @Test void closeAndDistantCrossingsKeepOnlyLocalSameRouteConnections() throws Exception {
        var a=track(new Vec3(-40,0,0),new Vec3(40,0,0));var b=track(new Vec3(-40,0,-9),new Vec3(40,0,7));
        var c=track(new Vec3(-40,0,-3),new Vec3(40,0,13));
        var network=verify("separated-crossings",List.of(a,b,c));
        assertEquals(2,network.diamonds());
        for(var line:network.lines())if(line.track()==a&&!line.closed()) {
            double min=line.points().stream().mapToDouble(p->p.center().x).min().orElseThrow();
            double max=line.points().stream().mapToDouble(p->p.center().x).max().orElseThrow();
            assertTrue(max-min<20,"outer guards bridged two remote crossing neighbourhoods");
        }
    }
    @Test void mergeDoesNotExtrapolateOrMistakeCrossingCurvesForOneRoute(){
        var a=track(Vec3.ZERO,new Vec3(10,0,0));var b=track(new Vec3(10,0,0),new Vec3(20,0,0));
        var input=List.of(new TurnoutLayout.Piece(a,1,6,9),new TurnoutLayout.Piece(b,1,0,4));
        assertEquals(2,TurnoutLayout.mergeCandidates(input,GuardNetwork.occupancy(List.of(a,b),List.of()),3).size());
        Vec3[] points=new Vec3[41],rights=new Vec3[41];
        for(int i=0;i<points.length;i++){points[i]=new Vec3(i/4d,0,.15*Math.sin(i*Math.PI/10));rights[i]=new Vec3(0,0,1);}
        var curve=new RailRoute(points,rights);var c=new TurnoutLayout.Track(curve,curve.length,.096,.14,0);
        assertEquals(2,TurnoutLayout.mergeCandidates(List.of(new TurnoutLayout.Piece(a,1,0,10),new TurnoutLayout.Piece(c,1,0,c.limit())),new RailClearance(),3).size());
    }
    @Test void slopedLargeCoordinateCrossingIsStableAndElevatedTrackHasNoFalseFrog() throws Exception {
        var tracks=List.of(track(new Vec3(-24,0,0),new Vec3(24,0,0)),track(new Vec3(-24,0,-9.6),new Vec3(24,0,9.6)));
        Vec3 x=new Vec3(1,.035,0).normalize(),z=new Vec3(-.004,.11,1).normalize();z=z.subtract(x.scale(z.dot(x))).normalize();
        Vec3 origin=new Vec3(20_000_000,100,20_000_000);List<TurnoutLayout.Track> transformed=new ArrayList<>();
        for(var t:tracks){Vec3 start=t.route().at(0).center(),end=t.route().at(t.limit()).center();
            Vec3 a=origin.add(x.scale(start.x)).add(z.scale(start.z)),b=origin.add(x.scale(end.x)).add(z.scale(end.z));
            Vec3 up=z.cross(x).normalize(),right=b.subtract(a).normalize().cross(up);
            var r=new RailRoute(new Vec3[]{a,b},new Vec3[]{right,right});transformed.add(new TurnoutLayout.Track(r,r.length,.096,.14,0));}
        assertEquals(1,verify("sloped-far-crossing",transformed).diamonds());
        var elevated=track(new Vec3(-24,2,-9.6),new Vec3(24,2,9.6));
        assertEquals(0,TurnoutLayout.plan(List.of(tracks.get(0),elevated)).crossings().size());
        assertTrue(verify("grade-separated",List.of(tracks.get(0),elevated)).lines().isEmpty());
    }
    @Test void denseEightTrackYardRemainsClearWithBoundedGeometry() throws Exception {
        List<TurnoutLayout.Track> tracks=new ArrayList<>();
        for(int i=0;i<4;i++){double z=i*6-9;tracks.add(track(new Vec3(-64,0,z),new Vec3(64,0,z)));
            tracks.add(track(new Vec3(-64,0,z-32),new Vec3(64,0,z+32)));}
        var plan=TurnoutLayout.plan(tracks);assertEquals(64,plan.crossings().size());
        var network=verify("eight-track-yard",tracks);assertFalse(network.lines().isEmpty());
        List<Double> times=new ArrayList<>();
        for(int repeat=0;repeat<3;repeat++){long start=System.nanoTime();GuardNetwork.connect(tracks,TurnoutLayout.plan(tracks),3);times.add((System.nanoTime()-start)/1e6);}
        var source=TurnoutGeometryV3Test.ph();long polygons=0;
        for(var line:network.lines()){var mesh=GuardMesh.build(line,source);polygons+=mesh.size();
            for(var p:mesh)for(var v:p)assertTrue(Double.isFinite(v.position().lengthSqr()));}
        assertTrue(polygons<100_000,"unexpected guard geometry explosion");
        Files.writeString(Path.of("build/geometry-v4/dense-benchmark.json"),new com.google.gson.Gson().toJson(Map.of(
            "tracks",8,"railIntersections",plan.crossings().size(),"cuts",plan.cuts().size(),"guardLines",network.lines().size(),
            "diamonds",network.diamonds(),"guardPolygons",polygons,"workerLayoutMs",times,"isFrameTimeBenchmark",false)));
    }
    @Test void surveyResumesInsideDenseBucketsAndNeverDropsCrossingPairs() throws Exception {
        List<CrossingSurvey.Segment> segments=new ArrayList<>();Set<String> expected=new HashSet<>();
        for(int i=0;i<96;i++){double angle=i*Math.PI/96;Vec3 p=new Vec3(Math.cos(angle),0,Math.sin(angle));
            segments.add(new CrossingSurvey.Segment(new CrossingSurvey.Edge("edge"+i,null,null),p.scale(-1),p));}
        for(int i=0;i<segments.size();i++)for(int j=0;j<i;j++){var a=segments.get(i);var b=segments.get(j);
            if(CrossingSurvey.crosses(a.a(),a.b(),b.a(),b.b()))expected.add(a.source().id()+":"+b.source().id());}
        Set<String> actual=new HashSet<>();var index=new CrossingSurvey.Index((a,b)->actual.add(a.source().id()+":"+b.source().id()));
        index.begin(segments.iterator());assertFalse(index.step(1));int ticks=0;double max=0;
        while(true){long start=System.nanoTime();boolean done=index.step(64);max=Math.max(max,(System.nanoTime()-start)/1e6);if(done)break;assertTrue(++ticks<10_000);}
        assertEquals(expected,actual);assertTrue(ticks>20,"dense bucket processed as one unbounded job");
        Files.writeString(Path.of("build/geometry-v4/survey-benchmark.json"),new com.google.gson.Gson().toJson(Map.of("segments",96,"pairs",actual.size(),"slices",ticks+2,"maxSliceMs",max)));
    }
}
