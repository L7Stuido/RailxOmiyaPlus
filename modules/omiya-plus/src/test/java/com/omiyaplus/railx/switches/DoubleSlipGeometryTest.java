package com.omiyaplus.railx.switches;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DoubleSlipGeometryTest {
    @Test void curvedApproachesKeepEndpointDirectionsCoreAndSharedLeadCoincidence(){
        for(double gauge:new double[]{.5275,.965,1.465})for(double rotation:new double[]{0,.37,1.2}){
            var up=new Vec3(0,1,0);var ends=List.of(new Vec3(-48,0,-8),new Vec3(-18,0,3),new Vec3(24,0,-4),new Vec3(60,0,10))
                .stream().map(p->p.yRot((float)rotation).add(218,64,-73)).toList();
            var dirs=List.of(new Vec3(1,0,0),new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(-1,0,0)).stream().map(p->p.yRot((float)rotation)).toList();
            var baseline=DoubleSlipGeometry.solve(ends.get(0),ends.get(1),ends.get(2),ends.get(3),up,gauge);
            var solved=DoubleSlipGeometry.solve(ends.get(0),ends.get(1),ends.get(2),ends.get(3),up,gauge,dirs);
            int[][] pairs={{0,3},{1,2},{1,3},{0,2}};
            for(int i=0;i<4;i++){
                var curve=solved.routes().get(i);var old=baseline.routes().get(i);
                assertTrue(curve.position(0).distanceTo(ends.get(pairs[i][0]))<1e-8);
                assertTrue(curve.position(1).distanceTo(ends.get(pairs[i][1]))<1e-8);
                assertEquals(1,curve.tangent(0).dot(dirs.get(pairs[i][0])),1e-7);
                assertEquals(-1,curve.tangent(1).dot(dirs.get(pairs[i][1])),1e-7);
                assertEquals(i>=2,curve.sharedLead);
                for(double s=0;s<=1;s+=.02){
                    var a=curve.position((curve.bladeStart+(curve.bladeEnd-curve.bladeStart)*s)/curve.length);
                    var b=old.position((old.bladeStart+(old.bladeEnd-old.bladeStart)*s)/old.length);
                    assertTrue(a.distanceTo(b)<.001,"approach editing moved the central diamond");
                }
                for(int j=1;j<curve.points.size();j++){
                    var a=curve.tangents.get(j-1);var b=curve.tangents.get(j);double ds=curve.points.get(j-1).distanceTo(curve.points.get(j));
                    assertTrue(Math.atan2(a.cross(b).length(),a.dot(b))/ds<=1.01/curve.radius,"curvature jump/minimum radius");
                }
            }
            for(boolean reverse:new boolean[]{false,true})for(int i=0;i<2;i++){
                var a=solved.routes().get(i);var b=solved.routes().get(reverse?i+2:3-i);if(reverse){a=a.reverse();b=b.reverse();}
                assertEquals(a.bladeStart,b.bladeStart,1e-7);
                for(double s=0;s<a.bladeStart;s+=.1)assertTrue(a.position(s/a.length).distanceTo(b.position(s/b.length))<1e-8,"shared lead diverged before toe");
            }
        }
    }
    @Test void backwardAndTooTightApproachesAreStillRejected(){
        var a=new Vec3(-12,0,-4);var b=new Vec3(-12,0,4);var c=new Vec3(12,0,-4);var d=new Vec3(12,0,4);var up=new Vec3(0,1,0);
        assertEquals("direction",assertThrows(IllegalArgumentException.class,()->DoubleSlipGeometry.solve(a,b,c,d,up,.965,
            List.of(new Vec3(-1,0,0),new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(-1,0,0)))).getMessage());
        assertEquals("radius",assertThrows(IllegalArgumentException.class,()->DoubleSlipGeometry.solve(a,b,c,d,up,.965,
            List.of(new Vec3(.2,0,.98).normalize(),new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(-1,0,0)))).getMessage());
    }
    @Test void usableAnglesOutsideTheOldWindowAreDeterminedByActualClearance(){
        for(double angle:new double[]{1.40625,2.8125,3.9,38.1,40,45})for(double gauge:new double[]{.5275,.965,1.465}){
            double half=Math.toRadians(angle)/2,run=Math.max(12,1.9*gauge/Math.sin(2*half)+5);
            double x=run*Math.cos(half),z=run*Math.sin(half);
            if(gauge==.5275&&angle>=40){
                var failure=assertThrows(IllegalArgumentException.class,()->DoubleSlipGeometry.solve(new Vec3(-x,0,-z),new Vec3(-x,0,z),new Vec3(x,0,-z),new Vec3(x,0,z),new Vec3(0,1,0),gauge));
                assertTrue(Set.of("radius","clearance").contains(failure.getMessage()),"real geometric limit, not an angle gate");continue;
            }
            var plan=assertDoesNotThrow(()->DoubleSlipGeometry.solve(new Vec3(-x,0,-z),new Vec3(-x,0,z),new Vec3(x,0,-z),new Vec3(x,0,z),new Vec3(0,1,0),gauge),"angle="+angle+" gauge="+gauge);
            for(var curve:plan.routes()){
                assertTrue(curve.radius>=3*gauge/.965);
                assertTrue(curve.bladeStart>0&&curve.bladeEnd<curve.length);
                assertTrue(curve.points.size()<=SlipCurve.MAX_POINTS);
            }
        }
        var error=assertThrows(IllegalArgumentException.class,()->DoubleSlipGeometry.solve(new Vec3(-20,0,-.3),new Vec3(-20,0,.3),new Vec3(20,0,-.3),new Vec3(20,0,.3),new Vec3(0,1,0),.965));
        assertEquals("clearance",error.getMessage(),"shallow angle with insufficient room must explain the real failure");
    }
    @Test void shallowSteepAndWideLayoutsKeepTheTurnInwardAndHaveNoCentralStraight()throws Exception{
        var exported=new ArrayList<Map<String,Object>>();
        for(double degrees:new double[]{4.1,8,16,28,37.9})for(double gauge:new double[]{.5275,.965,1.465}){
            double half=Math.toRadians(degrees)/2,reach=1.9*gauge/Math.sin(2*half);
            double run=Math.max(12,reach+5),x=run*Math.cos(half),z=run*Math.sin(half);
            var plan=DoubleSlipGeometry.solve(new Vec3(-x,0,-z),new Vec3(-x,0,z),new Vec3(x,0,-z),new Vec3(x,0,z),new Vec3(0,1,0),gauge);
            for(int i=2;i<4;i++){
                var c=plan.routes().get(i);assertTrue(c.radius>=3*gauge/.965);
                double mid=(c.bladeStart+c.bladeEnd)/2;
                assertTrue(c.tangent((mid-.1)/c.length).distanceTo(c.tangent((mid+.1)/c.length))>1e-5);
                double toeZ=Math.abs(c.position(c.bladeStart/c.length).z);
                assertTrue(Math.abs(c.position(mid/c.length).z)<toeZ,"curve must bow inward");
                for(int n=1;n<c.points.size();n++)assertTrue(c.points.get(n).x>c.points.get(n-1).x,"backtracking");
            }
        }
        for(double length:new double[]{24,48,80})for(double gauge:new double[]{.965,.5275}){
            var plan=DoubleSlipGeometry.solve(new Vec3(-length/2,0,-4),new Vec3(-length/2,0,4),new Vec3(length/2,0,-4),new Vec3(length/2,0,4),new Vec3(0,1,0),gauge);
            exported.add(Map.of("length",length,"gauge",gauge,"radius",plan.routes().get(2).radius,
                "routes",plan.routes().stream().map(c->c.points.stream().map(p->List.of(p.x,p.z)).toList()).toList()));
        }
        var output=java.nio.file.Path.of("build/geometry-v13/continuous-slip.json");java.nio.file.Files.createDirectories(output.getParent());
        java.nio.file.Files.writeString(output,new com.google.gson.Gson().toJson(exported));
    }
    @Test void allRoutesKeepEndsTangentsAndReverseArcLengthForBothGauges(){
        for(double length:new double[]{24,32,48,72,80})for(double gauge:new double[]{.965,.5275})for(double rotation:new double[]{0,.37,1.2}){
            var up=new Vec3(0,1,0);var origin=new Vec3(217,64,-93);
            var ends=List.of(new Vec3(-length/2,0,-4),new Vec3(-length/2,0,4),new Vec3(length/2,0,-4),new Vec3(length/2,0,4)).stream().map(p->p.yRot((float)rotation).add(origin)).toList();
            var plan=DoubleSlipGeometry.solve(ends.get(0),ends.get(1),ends.get(2),ends.get(3),up,gauge);
            int[][] pairs={{0,3},{1,2},{1,3},{0,2}};
            for(int i=0;i<4;i++){var curve=plan.routes().get(i);var reverse=curve.reverse();assertTrue(curve.position(0).distanceTo(ends.get(pairs[i][0]))<1e-5);assertTrue(curve.position(1).distanceTo(ends.get(pairs[i][1]))<1e-5);
                assertEquals(curve.length,reverse.length,1e-7);assertTrue(curve.bladeStart>0);assertTrue(curve.bladeEnd<curve.length);
                for(double t=0;t<=1;t+=.02){assertTrue(curve.position(t).distanceTo(reverse.position(1-t))<1e-7);assertTrue(curve.tangent(t).dot(reverse.tangent(1-t))<-.999999);assertTrue(Math.abs(curve.normal(t).dot(curve.tangent(t)))<1e-8);}
                for(int j=1;j<curve.tangents.size();j++)assertTrue(curve.tangents.get(j).dot(curve.tangents.get(j-1))>.995,"discontinuous tangent");
            }
            assertTrue(plan.routes().get(0).tangent(0).dot(plan.routes().get(3).tangent(0))>.999999);
            assertTrue(plan.routes().get(1).tangent(0).dot(plan.routes().get(2).tangent(0))>.999999);
        }
    }
    @Test void impossibleAndGradeSeparatedLayoutsAreRejected(){
        assertThrows(IllegalArgumentException.class,()->DoubleSlipGeometry.solve(new Vec3(-4,0,-4),new Vec3(-4,0,4),new Vec3(4,0,-4),new Vec3(4,0,4),new Vec3(0,1,0),.965));
        assertThrows(IllegalArgumentException.class,()->DoubleSlipGeometry.solve(new Vec3(-24,0,-4),new Vec3(-24,2,4),new Vec3(24,2,-4),new Vec3(24,0,4),new Vec3(0,1,0),.965));
    }
    @Test void curvedRoutesEaseCurvatureAtBothStraightJoinsAndKeepTheMinimumRadius(){
        for(double length:new double[]{24,48,80})for(double gauge:new double[]{.965,.5275}) {
            var geometry=DoubleSlipGeometry.solve(new Vec3(-length/2,0,-4),new Vec3(-length/2,0,4),new Vec3(length/2,0,-4),new Vec3(length/2,0,4),new Vec3(0,1,0),gauge);
            for(var curve:geometry.routes().subList(2,4)) {
                double previous=0;int transitions=0;
                for(int i=1;i<curve.points.size();i++) {
                    double ds=curve.points.get(i).distanceTo(curve.points.get(i-1));
                    var a=curve.tangents.get(i-1);var b=curve.tangents.get(i);
                    double curvature=Math.atan2(a.cross(b).length(),a.dot(b))/ds;
                    assertTrue(curvature<=1.001/curve.radius,"minimum radius exceeded");
                    if((curvature>1e-7)!=(previous>1e-7)) {
                        transitions++;
                        assertTrue(Math.max(curvature,previous)<.06/curve.radius,"abrupt join: L="+length+" gauge="+gauge+" kR="+(Math.max(curvature,previous)*curve.radius));
                    }
                    previous=curvature;
                }
                assertEquals(2,transitions,"one continuous internal turn must only meet its two approach straights");
                double middle=(curve.bladeStart+curve.bladeEnd)/2/curve.length;
                assertTrue(curve.tangent(middle-.01).distanceTo(curve.tangent(middle+.01))>1e-5,"central straight remains");
                assertTrue(curve.radius>=3*gauge/.965,"gauge minimum radius");
                assertTrue(curve.points.size()<=SlipCurve.MAX_POINTS);
            }
        }
    }
}
