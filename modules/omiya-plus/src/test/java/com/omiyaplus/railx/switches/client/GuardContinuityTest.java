package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class GuardContinuityTest {
    static List<TurnoutLayout.Track> slip(double length,double gauge) {
        var geometry=DoubleSlipGeometry.solve(new Vec3(-length/2,0,-4),new Vec3(-length/2,0,4),new Vec3(length/2,0,-4),new Vec3(length/2,0,4),new Vec3(0,1,0),gauge);
        List<TurnoutLayout.Track> tracks=new ArrayList<>();
        for(boolean reverse:new boolean[]{false,true})for(int through=0;through<2;through++){
            var a=geometry.routes().get(through);var b=geometry.routes().get(reverse?through+2:3-through);
            if(reverse){a=a.reverse();b=b.reverse();}
            var ra=runtimeRoute(a,gauge);var rb=runtimeRoute(b,gauge);
            double toe=Math.min(a.bladeStart,b.bladeStart);
            var dimensions=TurnoutDimensions.doubleSlip(ra,rb,toe,.09593,.14);assertNotNull(dimensions,"sampled heel: L="+length+" gauge="+gauge+" reverse="+reverse+" through="+through);
            for(int i=0;i<2;i++){
                var route=i==0?ra:rb;
                tracks.add(new TurnoutLayout.Track(route,route.length,.09593,.14,toe+dimensions.bladeLength(),dimensions.side()*(i==0?1:-1),"toe:"+reverse+":"+through,gauge,toe));
            }
        }
        return tracks;
    }
    private static RailRoute runtimeRoute(SlipCurve source,double gauge) {
        // FourEndTurnout stores sliced curves at 8/m; RailRoute then samples
        // graph edges at 4/m. Exercise that path, not the denser solver input.
        var c=source.slice(0,source.length);int count=(int)Math.ceil(c.length*4);
        Vec3[] p=new Vec3[count+1],r=new Vec3[count+1];
        for(int i=0;i<=count;i++){double t=(double)i/count;p[i]=c.position(t);r[i]=c.tangent(t).cross(c.up);}
        return new RailRoute(p,r,gauge);
    }
    @Test void centralSlipGuardsCoverBothApproaches()throws Exception {
        for(double length:new double[]{24,32,48,72,80})for(double gauge:new double[]{.965,.5275}){
            var tracks=slip(length,gauge);var plan=TurnoutLayout.plan(tracks);var result=GuardNetwork.connect(tracks,plan,3);
            TurnoutGeometryV4Test.write("v12-slip-"+length+"-"+gauge,tracks,result,List.of());
            for(boolean reversed:new boolean[]{false,true}) {
                if(reversed){tracks=new ArrayList<>(tracks);Collections.reverse(tracks);plan=TurnoutLayout.plan(tracks);result=GuardNetwork.connect(tracks,plan,3);}
                var obstacles=GuardNetwork.occupancy(tracks,plan.cuts());
                for(var line:result.lines())assertTrue(GuardNetwork.clear(line,line.attachedTo()==null&&line.attachedEnd()==null?obstacles:
                    GuardNetwork.approachOccupancy(tracks,plan.cuts(),line.attachedTo(),line.attachedEnd())));
                // Four toes, both rails. Validate physical coverage rather than
                // the owning discovery direction or merely checking existing meshes.
                for(var track:tracks)for(int side:new int[]{-1,1}) {
                    double covered=coverage(result,track,side,0,track.bladeStart()-.2);
                    assertTrue(covered>.8,"missing fixed approach guard: L="+length+" gauge="+gauge+" toe="+track.junction()+" side="+side+" reverse="+reversed+" coverage="+covered);
                }
                for(var piece:plan.pieces())for(var track:tracks) {
                    if(!TurnoutAssembly.samePhysicalRoute(piece.track(),track))continue;
                    var interval=GuardNetwork.map(new GuardNetwork.Interval(piece.track(),piece.side(),piece.from(),piece.to()),track);
                    assertNotNull(interval);
                    assertTrue(interval.to()<=track.bladeStart()-.34||interval.from()>=track.bladeLength()+.34,
                        "guard crosses the working blades at the opposite toe");
                }
            }
        }
    }
    private static double coverage(GuardNetwork.Result result,TurnoutLayout.Track track,int side,double from,double to) {
        double covered=0;var guide=new TurnoutLayout.Piece(track,side,0,track.limit(),false,false);
        for(var line:result.lines())for(int i=1;i<line.points().size();i++) {
            var a=line.points().get(i-1).center();var b=line.points().get(i).center();var mid=a.lerp(b,.5);var frame=track.route().project(mid);
            if(frame.distance()>=from&&frame.distance()<=to&&guide.center(frame.distance()).distanceTo(mid)<.145)covered+=a.distanceTo(b);
        }
        return covered;
    }
    @Test void aLocalEndOrMiddleConflictKeepsTheRestOfTheGuard() {
        var route=TurnoutGeometryV3Test.line(Vec3.ZERO,new Vec3(20,0,0));
        var track=new TurnoutLayout.Track(route,route.length,.096,.14,0);
        var guard=GuardNetwork.fromPiece(new TurnoutLayout.Piece(track,1,2,12));
        for(double station:new double[]{2,7}) {
            var running=GuardNetwork.occupancy(List.of(track),List.of());
            var point=new TurnoutLayout.Piece(track,1,2,12).center(station);
            running.add(point.add(0,0,-.3),point.add(0,0,.3),.1);
            assertFalse(GuardNetwork.clear(guard,running));
            var fragments=GuardNetwork.freeFragments(guard,running,new RailClearance());
            assertEquals(station==2?1:2,fragments.size());
            double kept=0;for(var fragment:fragments){assertTrue(GuardNetwork.clear(fragment,running));
                for(int i=1;i<fragment.points().size();i++)kept+=fragment.points().get(i-1).center().distanceTo(fragment.points().get(i).center());}
            assertTrue(kept>8,"local conflict discarded the clear span");
        }
    }
    @Test void sampledCurveFramesAreContinuousAndPerpendicularAtJoins() {
        var curve=DoubleSlipGeometry.solve(new Vec3(-24,0,-4),new Vec3(-24,0,4),new Vec3(24,0,-4),new Vec3(24,0,4),new Vec3(0,1,0),.965).routes().get(2);
        var route=DoubleSlipBladeTest.route(curve,.965);double station=0;
        for(int i=1;i<curve.points.size()-1;i++) {
            station+=curve.points.get(i-1).distanceTo(curve.points.get(i));
            var a=route.at(station-1e-6);var b=route.at(station+1e-6);
            assertEquals(0,a.forward().dot(a.right()),1e-10);
            assertTrue(a.forward().distanceTo(b.forward())<1e-5,"frame jumped at a curve sample");
        }
    }
    @Test void longCrossoversKeepOuterGuardsAtAllFourEnds()throws Exception {
        for(double length:new double[]{32,80,96})for(double gauge:new double[]{.965,.5275})for(boolean diagonal:new boolean[]{false,true}) {
            List<TurnoutLayout.Track> tracks=new ArrayList<>();
            for(int end:new int[]{-1,1})for(int side:new int[]{-1,1}) {
                RailRoute[] routes=new RailRoute[2];
                for(int branch=0;branch<2;branch++) {
                    int count=(int)(length*8)+1;Vec3[] p=new Vec3[count],r=new Vec3[count];
                    for(int i=0;i<count;i++) {
                        double t=(double)i/(count-1),z,dz;
                        if(diagonal){z=side*(branch==0?4-8*t:4-8*t*(1-t));dz=side*(branch==0?-8:-8+16*t)/length;}
                        else{z=side*2*(branch==0?1:1-2*t*t*(3-2*t));dz=branch==0?0:-side*24*t*(1-t)/length;}
                        p[i]=new Vec3(end*(length/2-length*t),0,z).yRot(.37f);
                        r[i]=new Vec3(-end,0,dz).normalize().cross(new Vec3(0,1,0)).yRot(.37f);
                    }
                    routes[branch]=new RailRoute(p,r,gauge);
                }
                var d=TurnoutDimensions.solve(routes[0],routes[1],.096,.14,.62);assertNotNull(d);
                for(int branch=0;branch<2;branch++)tracks.add(new TurnoutLayout.Track(routes[branch],routes[branch].length,.096,.14,d.bladeLength(),d.side()*(branch==0?1:-1),end+":"+side));
            }
            var plan=TurnoutLayout.plan(tracks);var network=GuardNetwork.connect(tracks,plan,3);
            TurnoutGeometryV4Test.write("v12-crossover-"+length+"-"+gauge+"-"+diagonal,tracks,network,List.of());
            for(int i=0;i<tracks.size();i+=2) {
                var track=tracks.get(i);
                assertTrue(coverage(network,track,-track.bladeSide(),0,track.limit()/2)>.8,
                    "crossover outer guard missing: L="+length+" gauge="+gauge+" diagonal="+diagonal+" toe="+track.junction());
            }
            for(var line:network.lines())assertTrue(GuardNetwork.clear(line,GuardNetwork.approachOccupancy(tracks,plan.cuts(),line.attachedTo(),line.attachedEnd())));
        }
    }
}
