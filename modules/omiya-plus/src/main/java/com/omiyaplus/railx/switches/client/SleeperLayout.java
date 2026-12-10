package com.omiyaplus.railx.switches.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.*;
import java.util.*;

/** One transverse bearer at each station of a turnout district, built only on the worker. */
final class SleeperLayout {
    static final double SPACING=.5, OVERHANG=.48;
    record Route(RailRoute route,double from,double to) {}
    record District(String id,List<Route> routes,Vec3 forward) {}
    record Seat(Vec3 center,Vec3 forward,Vec3 up) {
        Vec3 lateral(){return up.cross(forward).normalize();}
    }
    private record Segment(RailRoute.Frame a,RailRoute.Frame b,RailRoute route) {}
    private record Footprint(RailRoute route,Vec3 center,Vec3 forward,Vec3 up,double lo,double hi) {}
    record Tie(Vec3 center,Vec3 forward,Vec3 up,double length,RailRoute material,List<Seat> seats) {
        Tie(Vec3 center,Vec3 forward,Vec3 up,double length,RailRoute material){this(center,forward,up,length,material,
            List.of(new Seat(center.add(up.cross(forward).scale(-material.gaugeHalf)),forward,up),
                new Seat(center.add(up.cross(forward).scale(material.gaugeHalf)),forward,up)));}
        Vec3 lateral(){return up.cross(forward).normalize();}
        boolean contains(Vec3 p){var d=p.subtract(center);return Math.abs(d.dot(forward))<=SPACING*.51
            &&Math.abs(d.dot(lateral()))<=length/2+.08&&Math.abs(d.dot(up))<.4;}
        AABB bounds(){return new AABB(center.add(lateral().scale(length/2)),center.subtract(lateral().scale(length/2))).inflate(.55);}
    }
    static final class Plan {
        final List<Tie> ties; private final Map<Long,List<Tie>> cells=new HashMap<>();
        Plan(List<Tie> ties){this.ties=List.copyOf(ties);for(var tie:ties){var box=tie.bounds();
            for(var p:BlockPos.betweenClosed(BlockPos.containing(box.minX/4,box.minY/4,box.minZ/4),BlockPos.containing(box.maxX/4,box.maxY/4,box.maxZ/4)))
                cells.computeIfAbsent(p.asLong(),k->new ArrayList<>()).add(tie);}}
        boolean contains(Vec3 p){return cells.getOrDefault(BlockPos.containing(p.x/4,p.y/4,p.z/4).asLong(),List.of()).stream().anyMatch(t->t.contains(p));}
        boolean near(AABB b){return ties.stream().anyMatch(t->t.bounds().intersects(b));}
    }
    static Plan plan(List<District> districts){
        List<List<District>> groups=new ArrayList<>();
        for(var district:districts){List<District> group=new ArrayList<>();group.add(district);
            boolean joined;do{joined=false;for(var it=groups.iterator();it.hasNext();){var other=it.next();
                if(other.stream().anyMatch(a->group.stream().anyMatch(b->overlap(a,b)))){group.addAll(other);it.remove();joined=true;}}}while(joined);groups.add(group);}
        List<Tie> ties=new ArrayList<>();
        for(var group:groups){
            group.sort(Comparator.comparing(District::id));Vec3 reference=canonical(group.getFirst().forward());
            // Align against one common axis. Canonicalising each branch by X sign
            // separately makes near-north/south diagonals cancel their Z component.
            Vec3 sharedAxis=group.stream().map(d->d.forward().dot(reference)<0?d.forward().scale(-1):d.forward()).reduce(Vec3.ZERO,Vec3::add).normalize();
            var routes=group.stream().flatMap(d->d.routes().stream()).distinct().toList();if(routes.isEmpty())continue;
            Vec3 origin=routes.getFirst().route.at(routes.getFirst().from).center();
            double min=Double.POSITIVE_INFINITY,max=-min;
            List<Segment> segments=new ArrayList<>();
            for(var r:routes)for(double s=r.from;s<r.to;s+=.25){var fa=r.route.at(s);var fb=r.route.at(Math.min(r.to,s+.25));var a=fa.center();var b=fb.center();
                min=Math.min(min,Math.min(a.subtract(origin).dot(sharedAxis),b.subtract(origin).dot(sharedAxis)));
                max=Math.max(max,Math.max(a.subtract(origin).dot(sharedAxis),b.subtract(origin).dot(sharedAxis)));segments.add(new Segment(fa,fb,r.route));}
            // Both legs of a curved turnout turn away from its toe tangent. Space the
            // bearers along their common centreline and intersect the actual rails at each row.
            RailRoute spine = group.size()==1 && routes.size()==2 ? centreline(routes.get(0),routes.get(1)) : null;
            if (spine!=null) { min=0; max=spine.length; }
            Vec3 initial=spine==null?sharedAxis:spine.at(0).forward();
            double phase=Math.floor(origin.dot(initial)/SPACING)*SPACING-origin.dot(initial);
            for(double station=Math.ceil((min-phase)/SPACING)*SPACING+phase;station<=max+1e-6;station+=SPACING){
                var frame=spine==null?null:spine.at(station);
                Vec3 forward=frame==null?sharedAxis:frame.forward();
                Vec3 base=frame==null?origin.add(forward.scale(station)):frame.center();
                Vec3 up=frame==null?routes.getFirst().route.at(routes.getFirst().from).up():frame.up();
                Vec3 across=up.cross(forward).normalize();
                List<Footprint> footprints=new ArrayList<>();
                for(var segment:segments){var fa=segment.a;var fb=segment.b;
                    double a=fa.center().subtract(base).dot(forward),b=fb.center().subtract(base).dot(forward);
                    if(Math.abs(a-b)<1e-9||Math.min(a,b)>1e-6||Math.max(a,b)<-1e-6)continue;
                    double t=Math.clamp(-a/(b-a),0,1);Vec3 p=fa.center().lerp(fb.center(),t);
                    Vec3 dir=fa.forward().lerp(fb.forward(),t).normalize();if(dir.dot(forward)<0)dir=dir.scale(-1);
                    Vec3 aligned=dir;
                    if(footprints.stream().anyMatch(f->(spine==null || f.route==segment.route) && f.center.distanceToSqr(p)<.0004&&f.forward.dot(aligned)>.999
                        &&Math.abs(f.route.gaugeHalf-segment.route.gaugeHalf)<.001))continue;
                    double lateral=p.subtract(base).dot(across);
                    double radius=(segment.route.gaugeHalf+OVERHANG)/Math.max(.4,Math.abs(dir.dot(forward)));
                    footprints.add(new Footprint(segment.route,p,dir,fa.up().lerp(fb.up(),t).normalize(),lateral-radius,lateral+radius));
                }
                footprints.sort(Comparator.comparingDouble(Footprint::lo));
                List<List<Footprint>> clusters=new ArrayList<>();
                for(var footprint:footprints){List<Footprint> cluster=new ArrayList<>();cluster.add(footprint);
                    for(var it=clusters.iterator();it.hasNext();){var previous=it.next();
                        if(previous.stream().anyMatch(f->Math.min(f.hi,footprint.hi)-Math.max(f.lo,footprint.lo)>.035
                            &&Math.abs(f.center.subtract(footprint.center).dot(f.up))<.2)){cluster.addAll(previous);it.remove();}}
                    clusters.add(cluster);}
                for(var cluster:clusters){
                    if(cluster.size()<2)continue; // Separate tracks retain their ordinary sleepers.
                    Vec3 tieUp=cluster.stream().map(Footprint::up).reduce(Vec3.ZERO,Vec3::add).normalize();
                    var heights=cluster.stream().mapToDouble(f->f.center.subtract(base).dot(tieUp)).summaryStatistics();
                    if(heights.getMax()-heights.getMin()>.2)continue;
                    List<Seat> seats=new ArrayList<>();
                    for(var segment:segments){if(cluster.stream().noneMatch(f->f.route==segment.route))continue;
                        var fa=segment.a;var fb=segment.b;
                        for(int side:new int[]{-1,1}){
                            Vec3 ra=fa.center().add(fa.right().scale(side*segment.route.gaugeHalf));
                            Vec3 rb=fb.center().add(fb.right().scale(side*segment.route.gaugeHalf));
                            double a=ra.subtract(base).dot(forward),b=rb.subtract(base).dot(forward);
                            if(Math.abs(a-b)<1e-9||Math.min(a,b)>1e-6||Math.max(a,b)<-1e-6)continue;
                            double t=Math.clamp(-a/(b-a),0,1);Vec3 p=ra.lerp(rb,t);
                            Vec3 dir=fa.forward().lerp(fb.forward(),t).normalize();if(dir.dot(forward)<0)dir=dir.scale(-1);
                            if(seats.stream().noneMatch(s->s.center.distanceToSqr(p)<.0016))seats.add(new Seat(p,dir,fa.up().lerp(fb.up(),t).normalize()));
                        }}
                    double lo=cluster.stream().mapToDouble(Footprint::lo).min().orElseThrow();
                    double hi=cluster.stream().mapToDouble(Footprint::hi).max().orElseThrow();
                    for(var seat:seats){double x=seat.center.subtract(base).dot(across);lo=Math.min(lo,x-OVERHANG);hi=Math.max(hi,x+OVERHANG);}
                    Vec3 center=base.add(across.scale((lo+hi)/2)).add(tieUp.scale(heights.getAverage()));
                    // Keep both seats when two rails run close together. Individual
                    // fasteners are checked against their neighbouring rail in the mesh pass.
                    ties.add(new Tie(center,across.cross(tieUp).normalize(),tieUp,hi-lo,cluster.getFirst().route,List.copyOf(seats)));
                }
            }
        }
        return new Plan(ties);
    }
    private static RailRoute centreline(Route a, Route b) {
        double overlap=Math.min(a.to-a.from,b.to-b.from);
        if (overlap<.01) return null;
        int steps=(int)Math.ceil(overlap/.25);
        Vec3[] points=new Vec3[steps+1], rights=new Vec3[steps+1];
        for(int i=0;i<=steps;i++){
            double d=overlap*i/steps;
            var first=a.route.at(a.from+d);
            var second=b.route.at(b.from+d);
            points[i]=first.center().lerp(second.center(),.5);
            rights[i]=first.right().add(second.right()).normalize();
        }
        return new RailRoute(points,rights);
    }
    private static Vec3 canonical(Vec3 v){return v.x<-.0001||Math.abs(v.x)<.0001&&v.z<0?v.scale(-1):v;}
    private static boolean overlap(District a,District b){
        if(Math.abs(a.forward.dot(b.forward))<.85)return false;
        for(var ar:a.routes)for(var br:b.routes)for(double s=ar.from;s<=ar.to;s+=1){
            var p=ar.route.at(s).center();var f=br.route.project(p);
            if(f.distance()>=br.from-.1&&f.distance()<=br.to+.1&&f.center().distanceToSqr(p)<.16)return true;}
        return false;
    }
}
