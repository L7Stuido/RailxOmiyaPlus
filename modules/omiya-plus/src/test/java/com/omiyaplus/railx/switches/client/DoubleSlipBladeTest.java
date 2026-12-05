package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DoubleSlipBladeTest {
    static RailRoute route(SlipCurve c,double gauge){return new RailRoute(c.points.toArray(Vec3[]::new),c.tangents.stream().map(t->t.cross(c.up)).toArray(Vec3[]::new),gauge);}
    @Test void centralFrogCutsProtectAllFourPairsAndGuardsStayOutsideChannels()throws Exception{
        for(double gauge:new double[]{.965,.5275}){
            var plan=DoubleSlipGeometry.solve(new Vec3(-24,0,-4),new Vec3(-24,0,4),new Vec3(24,0,-4),new Vec3(24,0,4),new Vec3(0,1,0),gauge);
            List<TurnoutLayout.Track> tracks=new ArrayList<>();List<BladePath> blades=new ArrayList<>();
            for(boolean reverse:new boolean[]{false,true})for(int through=0;through<2;through++){
                var a=plan.routes().get(through);var b=plan.routes().get(reverse?through+2:3-through);if(reverse){a=a.reverse();b=b.reverse();}
                var routes=List.of(route(a,gauge),route(b,gauge));double toe=Math.min(a.bladeStart,b.bladeStart);var d=TurnoutDimensions.doubleSlip(routes.get(0),routes.get(1),toe,.09593,.14);assertNotNull(d);
                for(int i=0;i<2;i++){var r=routes.get(i);int side=d.side()*(i==0?1:-1);tracks.add(new TurnoutLayout.Track(r,r.length,.09593,.14,toe+d.bladeLength(),side,"toe:"+reverse+":"+through,gauge,toe));blades.add(new BladePath(r,routes.get(1-i),d.bladeLength(),side,.09593,.14,.2,toe));}
            }
            var geometry=TurnoutLayout.plan(tracks,3);assertFalse(geometry.cuts().isEmpty());
            for(var cut:geometry.cuts())for(var blade:blades)assertFalse(cut.affects(blade),"a compound turnout must not cut its own moving rail");
            var guards=GuardNetwork.connect(tracks,geometry,3);var obstacles=GuardNetwork.occupancy(tracks,geometry.cuts());
            for(var line:guards.lines())if(line.attachedTo()==null&&line.attachedEnd()==null)assertTrue(GuardNetwork.clear(line,obstacles));
        }
    }
    @Test void adjacentInnerBladesClearEachOtherDuringIndependentThrows() {
        var up = new Vec3(0, 1, 0);
        var plan = DoubleSlipGeometry.solve(new Vec3(-24,0,-4),new Vec3(-24,0,4),
            new Vec3(24,0,-4),new Vec3(24,0,4),up,.965);
        BladePath[] inner = new BladePath[2];
        for(int i=0;i<2;i++){
            var fillet=plan.routes().get(3-i);
            var route=route(fillet,.965);
            var stock=route(plan.routes().get(i),.965);
            var dim=TurnoutDimensions.doubleSlip(route,stock,fillet.bladeStart,.096,.14);
            assertNotNull(dim);
            inner[i]=new BladePath(route,stock,dim.bladeLength(),dim.side(),.096,.14,.2,fillet.bladeStart);
        }
        var fitted=SlipBladeClearance.fit(inner[0],inner[1]);
        for(int i=0;i<2;i++){
            assertTrue(fitted[i].start>inner[i].start);
            assertEquals(inner[i].start+inner[i].length,fitted[i].start+fitted[i].length,1e-8);
        }
        for(double s=0;s<=fitted[0].length;s+=.0625){
            var a=fitted[0]; var b=fitted[1];
            var p=a.route.rail(a.start+s,a.side);
            double t=Math.clamp(b.project(p).distance(),b.start,b.start+b.length);
            var q=b.route.rail(t,b.side);
            var m=a.motion(p); var n=b.motion(q);
            for(int aStep=0;aStep<=4;aStep++)for(int bStep=0;bStep<=4;bStep++){
                var left=m.closed().add(m.openDirection().scale(a.throwDistance*aStep/4));
                var right=n.closed().add(n.openDirection().scale(b.throwDistance*bStep/4));
                assertTrue(left.distanceTo(right)>a.halfWidth+b.halfWidth);
            }
        }
    }

    @Test void fourBladePairsFitInsideDiamondWithClearFixedHeelsForPhAndNarrowRails(){
        for(double length:new double[]{24,32,48,72,80})for(double gauge:new double[]{.965,.5275}){
            var plan=DoubleSlipGeometry.solve(new Vec3(-length/2,0,-4),new Vec3(-length/2,0,4),new Vec3(length/2,0,-4),new Vec3(length/2,0,4),new Vec3(0,1,0),gauge);
            for(boolean reverse:new boolean[]{false,true})for(int through=0;through<2;through++){
                var a=plan.routes().get(through);var b=plan.routes().get(reverse?through+2:3-through);if(reverse){a=a.reverse();b=b.reverse();}
                var ra=route(a,gauge);var rb=route(b,gauge);double toe=Math.min(a.bladeStart,b.bladeStart);
                var d=TurnoutDimensions.doubleSlip(ra,rb,toe,.09593,.14);var max=ra.at(Math.min(ra.length,rb.length)/2);assertNotNull(d,"heel clearance: L="+length+" gauge="+gauge+" reverse="+reverse+" through="+through+" max="+Math.abs(rb.project(max.center()).center().subtract(max.center()).dot(max.right())));
                assertTrue(toe+d.bladeLength()<Math.min(ra.length,rb.length)/2);
                for(int i=0;i<2;i++){
                    var r=i==0?ra:rb;var sibling=i==0?rb:ra;int side=d.side()*(i==0?1:-1);var path=new BladePath(r,sibling,d.bladeLength(),side,.09593,.14,.2,toe);
                    var heel=r.rail(toe+d.bladeLength(),side);assertEquals(0,path.motion(heel).closed().distanceTo(heel),1e-7);assertEquals(0,path.motion(heel).openDirection().length(),1e-7);
                    var tip=r.rail(toe,side);assertTrue(path.motion(tip).closed().distanceTo(tip)<.3);
                }
            }
        }
    }
}
