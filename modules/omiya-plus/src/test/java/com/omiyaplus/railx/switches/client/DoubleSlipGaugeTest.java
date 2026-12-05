package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DoubleSlipGaugeTest {
    @Test void internalRunningRailsAreNotReplacedByDiamondGuards()throws Exception{
        var failures=new ArrayList<String>();
        for(double length:new double[]{24,48,80})for(double gauge:new double[]{.965,.5275}){
            var geometry=DoubleSlipGeometry.solve(new Vec3(-length/2,0,-4),new Vec3(-length/2,0,4),new Vec3(length/2,0,-4),new Vec3(length/2,0,4),new Vec3(0,1,0),gauge);
            var tracks=TurnoutGeometryV14Test.tracks(geometry,.106125);var plan=TurnoutLayout.plan(tracks);
            var network=GuardNetwork.connect(tracks,plan,3);
            var replacements=BladeWingJoin.replacements(network.lines(),plan.crossings());
            for(var interval:replacements){var r=interval.track().route();
                if(r.at(0).forward().dot(r.at(r.length).forward())<.999)
                    failures.add("length="+length+" gauge="+gauge+" discarded curved rail="+(interval.to()-interval.from())+"m");}
            var source=gauge>.7?TurnoutGeometryV3Test.ph():TurnoutGeometryV3Test.phModel("assets/railways/models/block/narrow_gauge_base/segment_left.obj");
            var allReplacements=new ArrayList<>(replacements);var noses=FixedFrogNose.plan(plan,replacements,List.of());
            var mesh=new ArrayList<List<BladeMesh.Vertex>>();
            for(var nose:noses){mesh.addAll(FixedFrogNose.build(nose,source,source,plan.cuts()));allReplacements.addAll(nose.intervals());}
            for(var t:tracks.subList(0,4)){
                var routeMesh=new ArrayList<List<BladeMesh.Vertex>>();
                var rules=new ArrayList<RailRule>();var blades=new ArrayList<BladeMesh>();
                for(var other:tracks)if(TurnoutAssembly.samePhysicalRoute(t,other)){
                    var sibling=tracks.stream().filter(s->s!=other&&Objects.equals(s.junction(),other.junction())).findFirst().orElseThrow();
                    var blade=new BladeMesh();blades.add(blade);
                    var path=new BladePath(other.route(),sibling.route(),other.bladeLength()-other.bladeStart(),other.bladeSide(),other.width(),other.gap(),.2,other.bladeStart());
                    rules.add(new RailRule(path,other.bladeStart(),other.bladeLength(),blade,true,List.of()));
                }
                rules.addAll(BladeWingJoin.rules(t.route(),allReplacements));
                var cuts=plan.cuts().stream().filter(c->!c.sourceRoutes().contains(t.route())).toList();
                for(int side:new int[]{-1,1}){
                    var points=new ArrayList<GuardNetwork.Point>();for(double s=0;s<t.limit();s+=.125){var f=t.route().at(s);points.add(new GuardNetwork.Point(t.route().rail(s,side),f.up(),f.right().scale(-1)));}
                    var f=t.route().at(t.limit());points.add(new GuardNetwork.Point(t.route().rail(t.limit(),side),f.up(),f.right().scale(-1)));
                    var original=GuardMesh.build(new GuardNetwork.Line(t,side,points,false,t,t),source);
                    var fixed=new BladeMesh();routeMesh.addAll(RailRule.partitionSolid(original,rules,cuts,fixed));routeMesh.addAll(fixed.posed(0));
                }
                for(var blade:blades)routeMesh.addAll(blade.posed(0));
                if(t.route().at(0).forward().dot(t.route().at(t.limit()).forward())<.999){
                    int checked=0;
                    for(double s=t.bladeStart()+.4;s<t.limit()-t.bladeStart()-.4;s+=.25){
                        var frame=t.route().at(s);var expected=t.route().rail(s,t.bladeSide()).add(0,3/16d,0);boolean moving=false;
                        for(var rule:rules)if(rule.deform()&&rule.matches(List.of(new BladeMesh.Vertex(expected,new int[8])))){
                            double station=rule.path().project(expected).distance();if(station>=rule.from()&&station<=rule.to()){
                                expected=rule.path().motion(expected).closed();moving=true;break;
                            }
                        }
                        final Vec3 point=expected;
                        if(!moving&&cuts.stream().anyMatch(c->c.intersects(point,point,.01)))continue;
                        assertTrue(sectionPresent(routeMesh,expected,frame),"missing curved inner rail: length="+length+" gauge="+gauge+" station="+s);
                        checked++;
                    }
                    assertTrue(checked>4,"must inspect emitted steel along both blade halves and the fixed middle");
                }
                mesh.addAll(routeMesh);
            }
            var output=java.nio.file.Path.of("build/geometry-v17/gauge-"+length+"-"+gauge+".json");java.nio.file.Files.createDirectories(output.getParent());
            java.nio.file.Files.writeString(output,new com.google.gson.Gson().toJson(Map.of(
                "mesh",mesh.stream().map(p->p.stream().map(v->List.of(v.position().x,v.position().z)).toList()).toList(),
                "rails",tracks.subList(0,4).stream().flatMap(t->java.util.stream.IntStream.of(-1,1).mapToObj(side->{var points=new ArrayList<List<Double>>();for(double s=0;s<=t.limit();s+=.125){var p=t.route().rail(s,side);points.add(List.of(p.x,p.z));}return points;})).toList(),
                "guards",network.lines().stream().map(l->l.points().stream().map(p->List.of(p.center().x,p.center().z)).toList()).toList(),
                "removed",replacements.stream().map(i->{var points=new ArrayList<List<Double>>();for(double s=i.from();s<=i.to();s+=.125){var p=i.track().route().rail(s,i.side());points.add(List.of(p.x,p.z));}return points;}).toList())));
        }
        assertTrue(failures.isEmpty(),"Fixed running rails must retain their route and gauge: "+failures);
    }
    private static boolean sectionPresent(List<List<BladeMesh.Vertex>> mesh,Vec3 point,RailRoute.Frame frame){
        for(var polygon:mesh){double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;var a=polygon.getLast().position();
            for(var vertex:polygon){var b=vertex.position();double da=a.subtract(point).dot(frame.forward()),db=b.subtract(point).dot(frame.forward());
                if((da<=0&&db>=0||db<=0&&da>=0)&&Math.abs(da-db)>1e-10){
                    var p=a.lerp(b,da/(da-db));double lateral=p.subtract(point).dot(frame.right());min=Math.min(min,lateral);max=Math.max(max,lateral);
                }a=b;
            }
            if(min<=.04&&max>=-.04)return true;
        }return false;
    }
}
