package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.BladeAnimation;
import com.omiyaplus.railx.switches.TurnoutStyle;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Local articulated crossing noses. Fixed heels retain the loaded rail profile;
 * the unused noses withdraw out of the selected wheel corridor. Both end poses
 * are built on the geometry worker, never by the frame renderer. */
final class MovableFrog {
    record Arm(TurnoutLayout.Track track,int side,double crossing,double reach,double clearance) {
        GuardNetwork.Interval interval(){return new GuardNetwork.Interval(track,side,crossing-reach,crossing+reach);}
    }
    record Core(Arm a,Arm b) {
        List<GuardNetwork.Interval> intervals(){return List.of(a.interval(),b.interval());}
    }
    record Control(TurnoutBinding owner,int branch,boolean first) {
        double value(double now){double open=owner.animation.value(now);if(branch==1)open=1-open;return first?open:1-open;}
    }
    record Part(AABB bounds,BladeMesh first,BladeMesh second,List<Control> controls,List<BladeMesh> swingPoses) {
        double value(double now){
            // The most recently changed real route controls a shared crossing.
            // Stable ordering resolves untouched defaults at opposite ends.
            Control newest=controls.getFirst();
            for(var c:controls)if(c.owner.animation.changedAt()>newest.owner.animation.changedAt())newest=c;
            return newest.value(now);
        }
    }
    record Result(List<Core> cores,List<Part> parts,List<GuardNetwork.Interval> intervals) {
        static final Result EMPTY=new Result(List.of(),List.of(),List.of());
    }

    static Result build(List<TurnoutLayout.Track> tracks,TurnoutLayout.Plan plan,
                        Map<TurnoutLayout.Track,FrogGeometry.Owner> owners,
                        Map<RailRoute,List<List<List<BladeMesh.Vertex>>>> materials){
        var enabled=tracks.stream().filter(t->owners.get(t).binding().style==TurnoutStyle.MOVABLE).toList();
        if(enabled.isEmpty())return Result.EMPTY;
        var cores=plan(tracks,plan,new HashSet<>(enabled));
        List<Part> parts=new ArrayList<>();List<GuardNetwork.Interval> intervals=new ArrayList<>();
        for(var core:cores){
            var sourceA=materials.get(core.a.track.route()).get(core.a.side==-1?0:1);
            var sourceB=materials.get(core.b.track.route()).get(core.b.side==-1?0:1);
            BladeMesh a,b;List<BladeMesh> swingPoses=new ArrayList<>();
            if(SwingFrog.supports(core)){
                var shape=SwingFrog.build(core,sourceA,sourceB);a=new BladeMesh();b=new BladeMesh();shape.wings().forEach(a::addStatic);
                for(var polygons:shape.poses()){var mesh=new BladeMesh();polygons.forEach(mesh::addStatic);swingPoses.add(mesh);}
            }else{a=mesh(core.a,core.b,sourceA);b=mesh(core.b,core.a,sourceB);}
            List<Control> controls=new ArrayList<>();
            for(var t:enabled){var owner=owners.get(t);
                if(TurnoutAssembly.samePhysicalRoute(t,core.a.track))controls.add(new Control(owner.binding(),owner.branch(),true));
                else if(TurnoutAssembly.samePhysicalRoute(t,core.b.track))controls.add(new Control(owner.binding(),owner.branch(),false));
            }
            controls.sort(Comparator.comparing(c->c.owner.id));
            Vec3 center=core.a.track.route().rail(core.a.crossing,core.a.side);
            double extent=Math.max(core.a.reach,core.b.reach)+1;
            parts.add(new Part(new AABB(center,center).inflate(extent),a,b,List.copyOf(controls),List.copyOf(swingPoses)));
            intervals.addAll(core.intervals());
        }
        return new Result(cores,List.copyOf(parts),List.copyOf(intervals));
    }

    static List<Core> plan(List<TurnoutLayout.Track> tracks,TurnoutLayout.Plan layout,Set<TurnoutLayout.Track> enabled){
        List<Core> result=new ArrayList<>();
        for(var crossing:layout.crossings()){
            var a=crossing.a();var b=crossing.b();
            if(!enabled.contains(a.track())||!enabled.contains(b.track())
                ||layout.assembly().sharedMovingRoutes(a.track(),b.track()).isEmpty())continue;
            double sine=a.track().route().at(crossing.sa()).forward().cross(b.track().route().at(crossing.sb()).forward()).length();
            if(sine<.07)continue;
            // Space includes the complete rail foot as well as the flange gap.
            double clear=(a.track().width()+b.track().width()+Math.max(a.track().gap(),b.track().gap())+.06)/sine;
            double reach=clear+Math.max(.65,clear*.35);
            if(reach>7)continue;
            var core=new Core(new Arm(a.track(),a.side(),crossing.sa(),reach,clear),new Arm(b.track(),b.side(),crossing.sb(),reach,clear));
            boolean free=true;
            for(var interval:core.intervals()){
                if(interval.from()<.25||interval.to()>interval.track().limit()-.25){free=false;break;}
                for(var track:tracks){var mapped=GuardNetwork.map(interval,track);if(mapped==null)continue;
                    if(mapped.side()==track.bladeSide()&&track.bladeLength()>track.bladeStart()
                        &&mapped.from()<track.bladeLength()+.25&&mapped.to()>track.bladeStart()-.25){free=false;break;}
                    for(var previous:result)for(var occupied:previous.intervals()){
                        var prior=GuardNetwork.map(occupied,track);
                        if(prior!=null&&prior.side()==mapped.side()&&prior.to()+.1>mapped.from()&&prior.from()-.1<mapped.to())free=false;
                    }
                }
            }
            // A third physical rail through this local mechanism needs its own
            // interlocking geometry. Keep the already valid fixed frog there.
            if(free)for(var other:layout.crossings()){
                if(other==crossing)continue;
                for(var interval:core.intervals())for(var s:List.of(other.a(),other.b())){
                    var mapped=GuardNetwork.map(interval,s.track());double d=s==other.a()?other.sa():other.sb();
                    if(mapped!=null&&mapped.side()==s.side()&&d>mapped.from()&&d<mapped.to())free=false;
                }
            }
            if(free)result.add(core);
        }
        return List.copyOf(result);
    }

    /** A switch-diamond pair of pointed rails bends laterally away from the
     * active wheel corridor. No telescoping rail: heel position and tangent
     * stay fixed, and the tip stroke is measured in the other rail's plane. */
    static Vec3 position(Arm arm,Arm other,int end,double t,Vec3 local,double opening){
        double distance=arm.crossing+end*arm.reach*t;
        var frame=arm.track.route().at(distance);
        double envelope=1-BladeAnimation.smooth(t);
        var otherFrame=other.track.route().at(other.crossing);
        Vec3 tip=arm.track.route().rail(arm.crossing+end*arm.clearance,arm.side);
        double away=tip.subtract(other.track.route().rail(other.crossing,other.side)).dot(otherFrame.right());
        double stroke=other.track.width()+Math.max(arm.track.gap(),other.track.gap())+arm.track.width()*.06+.04;
        Vec3 shift=otherFrame.right().scale(Math.signum(away)*stroke*envelope*opening);
        Vec3 center=arm.track.route().rail(distance,arm.side).add(shift);
        double taper=1-.94*envelope*opening;
        return center.add(0,3/16d,0).subtract(frame.right().scale(local.x*taper))
            .add(frame.up().scale(local.y-.12890625));
    }

    static List<List<BladeMesh.Vertex>> geometry(Arm arm,Arm other,List<List<BladeMesh.Vertex>> source,double opening){
        double low=source.stream().flatMap(List::stream).mapToDouble(v->v.position().z).min().orElse(0)+.001;
        double high=source.stream().flatMap(List::stream).mapToDouble(v->v.position().z).max().orElse(0)-.001;
        if(high-low<.01)return List.of();
        List<List<BladeMesh.Vertex>> skin=new ArrayList<>(),result=new ArrayList<>();
        for(var p:source){var q=BladeMesh.clip(p,v->v.position().z-low,true);q=BladeMesh.clip(q,v->high-v.position().z,true);if(!q.isEmpty())skin.add(q);}
        int steps=Math.max(4,(int)Math.ceil(arm.reach/.25));
        for(int end:new int[]{-1,1}){
            for(int i=0;i<steps;i++)for(var p:skin){
                List<BladeMesh.Vertex> q=new ArrayList<>();
                for(var v:p){double fraction=(v.position().z-low)/(high-low);
                    // Always orient source +Z with the route to preserve winding.
                    double t=(i+(end>0?fraction:1-fraction))/steps;
                    q.add(new BladeMesh.Vertex(position(arm,other,end,t,v.position(),opening),v.data(),v.texture()));}
                result.add(q);
            }
            for(var cap:MeshClip.caps(source,new MeshClip.Plane(new Vec3(0,0,1),-(low+high)/2),new Vec3(0,0,-end)))
                result.add(cap.stream().map(v->new BladeMesh.Vertex(position(arm,other,end,0,v.position(),opening),v.data(),v.texture())).toList());
        }
        return result;
    }
    static BladeMesh mesh(Arm arm,Arm other,List<List<BladeMesh.Vertex>> source){
        var closed=geometry(arm,other,source,0);var open=geometry(arm,other,source,1);BladeMesh result=new BladeMesh();
        for(int i=0;i<closed.size();i++)result.addMorph(closed.get(i),open.get(i));return result;
    }
    static List<FlangeCut> volumes(List<GuardNetwork.Interval> intervals){
        List<FlangeCut> cuts=new ArrayList<>();
        for(var interval:intervals)for(double s=interval.from();s<interval.to();s+=.25){
            double end=Math.min(interval.to(),s+.25),mid=(s+end)/2;var f=interval.track().route().at(mid);
            // Auxiliary rails must clear the whole throw and the bent wing,
            // not just the original running rail's resting profile.
            double width=3*interval.track().width()+interval.track().gap()+.04;
            cuts.add(new FlangeCut(interval.track().route().rail(mid,interval.side()),f.forward(),f.right(),f.up(),(end-s)/2+.01,-width,width));
        }return List.copyOf(cuts);
    }
}
