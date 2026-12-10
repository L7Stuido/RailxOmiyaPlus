package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import java.util.*;

/** A fixed V nose replaces the blunt end left where two wing returns meet. */
final class FixedFrogNose {
    static final double TIP_EXTENSION=.25;

    record Arm(TurnoutLayout.Track track,int side,double crossing,double heel) {
        int direction(){return heel>=crossing?1:-1;}
    }
    record Nose(Arm a,Arm b,Vec3 tip,Vec3 axis,Vec3 up,double lead) {
        List<GuardNetwork.Interval> intervals(){if(a==b)return List.of(new GuardNetwork.Interval(a.track,a.side,Math.min(a.crossing,a.heel),Math.max(a.crossing,a.heel)));return List.of(
            new GuardNetwork.Interval(a.track,a.side,Math.min(a.crossing,a.heel),Math.max(a.crossing,a.heel)),
            new GuardNetwork.Interval(b.track,b.side,Math.min(b.crossing,b.heel),Math.max(b.crossing,b.heel)));}
    }
    static List<Nose> plan(TurnoutLayout.Plan layout,List<GuardNetwork.Interval> returns,List<GuardNetwork.Interval> moving){
        List<Nose> result=new ArrayList<>();
        List<GuardNetwork.Interval> protectedRails=new ArrayList<>(moving);
        Set<TurnoutLayout.Track> tracks=Collections.newSetFromMap(new IdentityHashMap<>());
        for(var cross:layout.crossings()){tracks.add(cross.a().track());tracks.add(cross.b().track());}
        for(var track:tracks)if(track.bladeLength()>track.bladeStart())protectedRails.add(new GuardNetwork.Interval(track,track.bladeSide(),track.bladeStart(),track.bladeLength()));
        for(var crossing:layout.crossings()){
            var a=crossing.a();var b=crossing.b();
            // Both original rails must already end at this crossing. Free guard
            // ends and ordinary X crossings are not a merged V nose.
            double fromA=returnedFrom(returns,a.track(),a.side(),crossing.sa()),fromB=returnedFrom(returns,b.track(),b.side(),crossing.sb());
            if(!Double.isFinite(fromA)||!Double.isFinite(fromB))continue;
            int da=fromA<crossing.sa()?1:-1,db=fromB<crossing.sb()?1:-1;
            var fa=a.track().route().at(crossing.sa());var fb=b.track().route().at(crossing.sb());
            var forwardA=fa.forward().scale(da);var forwardB=fb.forward().scale(db);
            double cosine=forwardA.dot(forwardB);if(cosine<.8||cosine>.9998)continue;
            double sineHalf=Math.sqrt((1-cosine)/2),width=Math.min(a.track().width(),b.track().width());
            double lead=(width-.001)/sineHalf;if(lead<.15||lead>3.5)continue;
            if(Math.abs(fromA-crossing.sa())<lead+.05||Math.abs(fromB-crossing.sb())<lead+.05)continue;
            double tail=Math.max(.6,Math.min(1.5,lead));
            var axis=forwardA.add(forwardB).normalize();var up=fa.up().add(fb.up()).normalize();
            var center=a.track().route().rail(crossing.sa(),a.side()).lerp(b.track().route().rail(crossing.sb(),b.side()),.5);
            var nose=new Nose(new Arm(a.track(),a.side(),crossing.sa(),crossing.sa()+da*tail),
                new Arm(b.track(),b.side(),crossing.sb(),crossing.sb()+db*tail),center.subtract(axis.scale(lead)),axis,up,lead);
            if(nose.a.heel<.1||nose.b.heel<.1||nose.a.heel>a.track().limit()-.1||nose.b.heel>b.track().limit()-.1)continue;
            if(result.stream().anyMatch(n->n.tip.distanceToSqr(nose.tip)<.04))continue;
            if(clear(nose,protectedRails))result.add(nose);
        }
        // A compound frog often has only one replaced wing return; the other
        // rail remains continuous. Taper that exposed fixed end in place,
        // without replacing or shortening the continuous stock rail.
        for(var interval:returns){
            var track=interval.track();double station=interval.to();
            boolean covered=result.stream().flatMap(n->n.intervals().stream()).anyMatch(i->{var mapped=GuardNetwork.map(i,track);
                return mapped!=null&&mapped.side()==interval.side()&&station>=mapped.from()-.04&&station<=mapped.to()+.04;});
            if(covered)continue;
            double tail=Math.min(.9,track.limit()-station-.1);if(tail<.2)continue;
            var arm=new Arm(track,interval.side(),station,station+tail);var frame=track.route().at(station);
            var nose=new Nose(arm,arm,track.route().rail(station,interval.side()),frame.forward(),frame.up(),0);
            if(clear(nose,protectedRails))result.add(nose);
        }
        return extendFixedPoints(result,protectedRails,returns,layout.cuts());
    }

    private static List<Nose> extendFixedPoints(List<Nose> original,List<GuardNetwork.Interval> protectedRails,
                                                List<GuardNetwork.Interval> returns,List<FlangeCut> channels){
        var extended=new ArrayList<Nose>();
        var consumed=Collections.newSetFromMap(new IdentityHashMap<Nose,Boolean>());
        for(var nose:original){
            if(consumed.contains(nose))continue;
            var other=nose;
            if(nose.a==nose.b){
                // Opposite discovery directions can yield two individually milled arms
                // at exactly the same V. Grow one common tip along their bisector.
                for(var next:original){
                    if(next==nose || consumed.contains(next) || next.a!=next.b || nose.tip.distanceToSqr(next.tip)>.0004)continue;
                    double dot=nose.axis.dot(next.axis);
                    if(dot>.8 && dot<.9998){other=next;break;}
                }
                if(other==nose){extended.add(nose);continue;}
            }
            var axis=nose.axis.add(other.axis).normalize();
            double delta=TIP_EXTENSION;
            for(var arm:List.of(nose.a,other.b)){
                double from=returnedFrom(returns,arm.track,arm.side,arm.crossing);
                if(!Double.isFinite(from)){delta=0;break;}
                delta=Math.min(delta,Math.abs(from-arm.crossing)-nose.lead-.05);
            }
            var origin=nose.tip.lerp(other.tip,.5);
            var tread=origin.add(0,3/16d,0);
            // A narrow frog may already end at the boundary of a flange channel.
            // Reduce the extra lead until its full centre line clears both channels.
            while(delta>=1/64d){
                var end=tread.subtract(axis.scale(delta));
                if(channels.stream().noneMatch(c->c.intersects(tread,end,.002)))break;
                delta*=.5;
            }
            if(delta>=1/64d){
                var tip=origin.subtract(axis.scale(delta));
                var candidate=new Nose(nose.a,other.b,tip,axis,nose.up.add(other.up).normalize(),nose.lead+delta);
                if(clear(candidate,protectedRails)){extended.add(candidate);consumed.add(other);continue;}
            }
            extended.add(nose);
        }
        return List.copyOf(extended);
    }
    private static boolean clear(Nose nose,List<GuardNetwork.Interval> blocked){
        for(var arm:List.of(nose.a,nose.b))for(var other:blocked){var mapped=GuardNetwork.map(other,arm.track);
            double start=arm.crossing-arm.direction()*nose.lead;
            if(mapped!=null&&mapped.side()==arm.side&&mapped.to()>Math.min(start,arm.heel)&&mapped.from()<Math.max(start,arm.heel))return false;}
        return true;
    }
    private static double returnedFrom(List<GuardNetwork.Interval> intervals,TurnoutLayout.Track track,int side,double station){
        for(var interval:intervals){var mapped=GuardNetwork.map(interval,track);
            if(mapped==null||mapped.side()!=side)continue;
            if(Math.abs(mapped.to()-station)<.04&&mapped.from()<station-.3)return mapped.from();
            if(Math.abs(mapped.from()-station)<.04&&mapped.to()>station+.3)return mapped.to();}
        return Double.NaN;
    }
    /** Mill the existing baked rail in place so its heel keeps the parent segment's exact UV, height and tangent. */
    static List<FlangeCut> millingCuts(Arm arm,List<List<BladeMesh.Vertex>> source) {
        if(source.isEmpty())return List.of();
        var route=arm.track.route();
        var bounds=TurnoutScene.meshBounds(source);
        double width=Math.max(-bounds.minX,bounds.maxX);
        var result=new ArrayList<FlangeCut>();
        int count=Math.max(1,(int)Math.ceil(Math.abs(arm.heel-arm.crossing)/.2));
        for(int i=0;i<count;i++){
            double t0=i/(double)count,t1=(i+1d)/count;
            double d0=arm.crossing+(arm.heel-arm.crossing)*t0,d1=arm.crossing+(arm.heel-arm.crossing)*t1;
            var c0=route.rail(d0,arm.side);var c1=route.rail(d1,arm.side);
            var forward=c1.subtract(c0).normalize();var frame=route.at((d0+d1)*.5);
            for(int sign:new int[]{-1,1}){
                Vec3 side=frame.right().scale(sign);double w0=width*t0,w1=width*t1;
                Vec3 a=c0.add(route.at(d0).right().scale(sign*w0));
                Vec3 b=c1.add(route.at(d1).right().scale(sign*w1));
                Vec3 inward=b.subtract(a).cross(frame.up()).normalize();
                if(inward.dot(side)<0)inward=inward.scale(-1);
                var box=new FlangeCut(c0.lerp(c1,.5),forward,side,frame.up(),c0.distanceTo(c1)/2+.00001,-.001,width+.015,-.2,.7);
                var planes=new ArrayList<>(box.planes());
                planes.set(2,new MeshClip.Plane(inward,-inward.dot(a)));
                result.add(new FlangeCut(box.origin(),forward,side,frame.up(),box.halfLength(),box.inner(),box.outer(),
                    box.bottom(),box.top(),Set.of(),Set.of(),planes));
            }
        }
        return result;
    }
    static Vec3 center(Nose nose,Arm arm,double t){
        var heel=arm.track.route().at(arm.heel);var end=arm.track.route().rail(arm.heel,arm.side);
        double length=end.distanceTo(nose.tip);double u=1-t;
        return nose.tip.scale(u*u*u).add(nose.tip.add(nose.axis.scale(length/3)).scale(3*u*u*t))
            .add(end.subtract(heel.forward().scale(arm.direction()*length/3)).scale(3*u*t*t)).add(end.scale(t*t*t));
    }
    static List<List<BladeMesh.Vertex>> build(Nose nose,List<List<BladeMesh.Vertex>> sourceA,List<List<BladeMesh.Vertex>> sourceB,List<FlangeCut> cuts){
        List<List<BladeMesh.Vertex>> result=new ArrayList<>();
        Vec3 a=nose.a.track.route().rail(nose.a.heel,nose.a.side),b=nose.b.track.route().rail(nose.b.heel,nose.b.side);
        Vec3 normal=nose.axis.cross(nose.up);if(a.subtract(b).dot(normal)<0)normal=normal.scale(-1);final Vec3 split=normal;
        for(boolean first:new boolean[]{true,false}){
            if(!first&&nose.a==nose.b)break;
            var arm=first?nose.a:nose.b;var source=first?sourceA:sourceB;
            double low=source.stream().flatMap(List::stream).mapToDouble(v->v.position().z).min().orElse(0)+.001;
            double high=source.stream().flatMap(List::stream).mapToDouble(v->v.position().z).max().orElse(0)-.001;
            if(high-low<.01)return List.of();
            // Tile at the loaded model's longitudinal pitch. Bending subdivisions
            // consume only their slice of the UV island, including the shortened last tile.
            double length = 0;
            Vec3 prev = center(nose,arm,0);
            for (int sample=1;sample<=32;sample++) {
                Vec3 next=center(nose,arm,sample/32d); length+=prev.distanceTo(next); prev=next;
            }
            if (length<.001) continue;
            for (double tile=0;tile<length;tile+=high-low) {
                double available=Math.min(high-low,length-tile);
                int steps=Math.max(1,(int)Math.ceil(available/.125));
                for (int i=0;i<steps;i++) for(var p:source) {
                    double from=available*i/steps,to=available*(i+1)/steps;
                    double z0=arm.direction()>0?low+from:high-to, z1=arm.direction()>0?low+to:high-from;
                    var q=BladeMesh.clip(p,v->v.position().z-z0,true);
                    q=BladeMesh.clip(q,v->z1-v.position().z,true);
                    if(q.isEmpty())continue;
                    List<BladeMesh.Vertex> mapped=new ArrayList<>();
                    for(var v:q) {
                        double along=arm.direction()>0?v.position().z-low:high-v.position().z;
                        double t=Math.clamp((tile+along)/length,0,1);
                        double u=Math.min(1,t/.7);
                        Vec3 local = new Vec3(v.position().x*u*(2-u),v.position().y,v.position().z);
                        mapped.add(BladeMesh.taperedVertex(p,v,local.x,position(nose,arm,t,local)));
                    }
                    // For reverse arms both local X and the longitudinal UV direction reverse.
                    q=nose.a==nose.b?mapped:BladeMesh.clip(mapped,v->v.position().subtract(nose.tip).dot(split),first);
                    if(!q.isEmpty())result.add(q);
                }
            }
        }
        if(result.isEmpty())return List.of();
        var resultBounds=TurnoutScene.meshBounds(result);
        return MeshClip.subtract(result,cuts.stream().filter(c->c.bounds().intersects(resultBounds)).toList());
    }
    private static Vec3 position(Nose nose,Arm arm,double t,Vec3 local){
        Vec3 tangent=center(nose,arm,Math.min(1,t+.0001)).subtract(center(nose,arm,Math.max(0,t-.0001))).normalize();
        // Linear at the point, gently level off to the full original section.
        // Full width and the original tangent are reached before the fixed heel.
        return center(nose,arm,t).add(0,3/16d,0).subtract(tangent.cross(nose.up).normalize().scale(local.x*arm.direction()))
            .add(nose.up.scale(local.y-.12890625));
    }
}
