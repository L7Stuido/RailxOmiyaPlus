package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Connected guard paths. End flares exist only at exposed ends, never at internal joins. */
final class GuardNetwork {
    record Point(Vec3 center, Vec3 up, Vec3 lateral) {}
    record Line(TurnoutLayout.Track track, int side, List<Point> points, boolean closed, TurnoutLayout.Track attachedTo,TurnoutLayout.Track attachedEnd) {
        Line(TurnoutLayout.Track track,int side,List<Point> points,boolean closed,TurnoutLayout.Track attachedTo){this(track,side,points,closed,attachedTo,null);}
    }
    record Interval(TurnoutLayout.Track track, int side, double from, double to) {}
    record Diamond(Line line, List<Interval> intervals) {}
    record Result(List<Line> lines, int diamonds, int attachments, Map<Line,TurnoutLayout.Piece> pieces) {}
    private record Pair(TurnoutLayout.Track a, TurnoutLayout.Track b) {}
    private record Hit(double a, double b, Vec3 point) {}
    static Result connect(List<TurnoutLayout.Track> tracks, TurnoutLayout.Plan plan, double maxJoin) {
        RailClearance running = occupancy(tracks, plan.cuts());
        List<Diamond> diamonds = new ArrayList<>(); Set<Pair> checked = new HashSet<>();
        for (var crossing : plan.crossings()) {
            var a = crossing.a().track(); var b = crossing.b().track();
            if (checked.contains(new Pair(b, a)) || !checked.add(new Pair(a, b))) continue;
            Diamond diamond = diamond(a, b, running);
            if (diamond == null || diamonds.stream().anyMatch(d -> centroid(d.line).distanceToSqr(centroid(diamond.line)) < 1)) continue;
            diamonds.add(diamond); reserve(running, diamond.line);
        }
        List<TurnoutLayout.Piece> pieces = new ArrayList<>();
        for (var original : plan.pieces()) {
            List<TurnoutLayout.Piece> remaining = List.of(original);
            for (var diamond : diamonds) for (var interval : diamond.intervals) {
                List<TurnoutLayout.Piece> next = new ArrayList<>();
                for (var p : remaining) {
                    var mapped = map(interval, p.track());
                    if (mapped == null || mapped.side != p.side() || mapped.to < p.from() || mapped.from > p.to()) { next.add(p); continue; }
                    if (mapped.from - p.from() > .8) next.add(new TurnoutLayout.Piece(p.track(), p.side(), p.from(), mapped.from - .15));
                    if (p.to() - mapped.to > .8) next.add(new TurnoutLayout.Piece(p.track(), p.side(), mapped.to + .15, p.to()));
                }
                remaining = next;
            }
            pieces.addAll(remaining);
        }
        List<Line> lines = new ArrayList<>(); diamonds.forEach(d -> lines.add(d.line));
        Map<Line,TurnoutLayout.Piece> bases = new IdentityHashMap<>();
        int attachments = 0;
        RailClearance placed = new RailClearance(); diamonds.forEach(d -> reserve(placed, d.line));
        Map<TurnoutLayout.Track, RailClearance> approaches = new IdentityHashMap<>();
        for (var piece : pieces) {
            Line line = fromPiece(piece);
            Line attached = attach(attachmentOwner(piece, tracks), tracks, plan.cuts(), approaches);
            var reversed=reversePiece(piece,tracks);
            Line reverseAttached=reversed==null?null:attach(reversed,tracks,plan.cuts(),approaches);
            if(reverseAttached!=null){
                Line combined=combine(piece,attached,reverseAttached);
                var obstacles=approachOccupancy(tracks,plan.cuts(),combined.attachedTo,combined.attachedEnd);
                if(clear(combined,obstacles)&&clear(combined,placed))attached=combined;
            }
            if (attached != null && clear(attached, placed)) line = attached;
            // Diamond subtraction creates new exposed ends: recheck their flares as well.
            RailClearance allowed = line.attachedEnd!=null?approachOccupancy(tracks,plan.cuts(),line.attachedTo,line.attachedEnd):line.attachedTo == null ? running : approaches.get(line.attachedTo);
            line=alignSeams(line);
            if (clear(line, allowed) && clear(line, placed)) {
                bases.put(line,piece); lines.add(line); reserve(placed, line);
                if (line.attachedTo != null) attachments++;
                if (line.attachedEnd != null) attachments++;
            } else {
                // A short flare/miter collision must not discard metres of
                // clear guard. Only split the unattached source: a partial
                // connector must never hide a fixed blade tail it cannot join.
                for(var fragment:freeFragments(fromPiece(piece),running,placed)) {
                    var route=piece.track().route();
                    bases.put(fragment,new TurnoutLayout.Piece(piece.track(),piece.side(),
                        route.project(fragment.points.getFirst().center).distance(),route.project(fragment.points.getLast().center).distance()));
                    lines.add(fragment); reserve(placed,fragment);
                }
            }
        }
        return new Result(List.copyOf(lines), diamonds.size(), attachments, bases);
    }
    static Line edit(Line original, TurnoutLayout.Piece base, com.omiyaplus.railx.switches.GuardPlan.Edit edit,
                     List<TurnoutLayout.Track> tracks, TurnoutLayout.Plan plan) {
        if (!edit.visible()) return null;
        if (base == null || edit.equals(com.omiyaplus.railx.switches.GuardPlan.Edit.DEFAULT)) return original;
        double from=Math.clamp(base.from()-edit.start()*.25,0,base.track().limit());
        double to=Math.clamp(base.to()+edit.end()*.25,0,base.track().limit());
        if(to-from<.125)return null;
        var piece=new TurnoutLayout.Piece(base.track(),base.side(),from,to);
        var approaches=new IdentityHashMap<TurnoutLayout.Track,RailClearance>();
        Line first=edit.joinStart()?attach(attachmentOwner(piece,tracks),tracks,plan.cuts(),approaches):null;
        var reverse=edit.joinEnd()?reversePiece(piece,tracks):null;
        Line last=reverse==null?null:attach(reverse,tracks,plan.cuts(),approaches);
        Line line=first==null?fromPiece(piece):alignSeams(first);
        if(last!=null) {
            var combined=combine(piece,first,last);
            if(clear(combined,approachOccupancy(tracks,plan.cuts(),combined.attachedTo,combined.attachedEnd)))
                line=alignSeams(combined);
        }
        if(edit.a()==com.omiyaplus.railx.switches.GuardPlan.Join.FORCE && line.attachedTo==null)
            line=force(line,false,tracks);
        if(edit.b()==com.omiyaplus.railx.switches.GuardPlan.Join.FORCE && line.attachedEnd==null)
            line=force(line,true,tracks);
        return line;
    }

    private static Line force(Line line,boolean end,List<TurnoutLayout.Track> tracks) {
        var points=line.points();
        int index=end?points.size()-1:0;
        Vec3 tip=points.get(index).center();
        var axis=line.track().route().project(tip).forward().scale(end?1:-1);
        TurnoutLayout.Track target=null;
        double best=Double.POSITIVE_INFINITY, station=0;
        for(var candidate:tracks) {
            if(candidate.junction()==null || candidate.bladeSide()==0)continue;
            var projected=candidate.route().project(tip);
            double sign=Math.signum(projected.forward().dot(axis));
            for(double reach=.25;reach<=32;reach+=.25) {
                double d=projected.distance()+sign*reach;
                if(d<candidate.bladeLength() || d>candidate.limit())continue;
                Vec3 delta=candidate.route().rail(d,candidate.bladeSide()).subtract(tip);
                double along=delta.dot(axis);
                if(along<=.1 || Math.abs(candidate.route().at(d).forward().dot(axis))<.60)continue;
                double lateral=delta.subtract(axis.scale(along)).length();
                double score=along+4*lateral;
                if(along<lateral*1.5 || score>=best)continue;
                best=score;station=d;target=candidate;
            }
        }
        if(target==null)return line;
        var frame=target.route().at(station);
        Vec3 anchor=target.route().rail(station,target.bladeSide());
        Vec3 tangent=frame.forward().scale(Math.signum(frame.forward().dot(axis)));
        double length=anchor.distanceTo(tip); int steps=Math.max(2,(int)Math.ceil(length/.2));
        var joined=new ArrayList<Point>(points);
        for(int i=1;i<=steps;i++){
            double t=i/(double)steps,u=1-t;
            Vec3 center=tip.scale(u*u*u).add(tip.add(axis.scale(length/3)).scale(3*u*u*t))
                .add(anchor.subtract(tangent.scale(length/3)).scale(3*u*t*t)).add(anchor.scale(t*t*t));
            var up=points.get(index).up().lerp(frame.up(),t).normalize();
            var direction=center.subtract(end?joined.getLast().center():joined.getFirst().center()).normalize();
            var point=new Point(center,up,up.cross(direction.scale(end?1:-1)).normalize());
            if(end)joined.add(point);else joined.addFirst(point);
        }
        return alignSeams(new Line(line.track(),line.side(),List.copyOf(joined),false,
            end?line.attachedTo():target,end?target:line.attachedEnd()));
    }
    static RailClearance occupancy(List<TurnoutLayout.Track> tracks, List<FlangeCut> cuts) {
        RailClearance result = new RailClearance();
        for (var t : tracks) for (int side : new int[] {-1, 1}) for (double s = 0; s < t.limit(); s += .25)
            result.add(t.route().rail(s, side), t.route().rail(Math.min(t.limit(), s + .25), side), t.width());
        cuts.forEach(result::reserve); return result;
    }
    static Diamond diamond(TurnoutLayout.Track a, TurnoutLayout.Track b, RailClearance occupancy) {
        // Four inward offset rail intersections bound the central rhombus. A turnout's
        // single frog cannot form it, nor can two guard pieces merely near each other.
        double insetA = 2*a.width()+a.gap()+.035, insetB = 2*b.width()+b.gap()+.035;
        Hit[][] corners = new Hit[2][2];
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
            corners[i][j] = offsetIntersection(a, i*2-1, insetA, b, j*2-1, insetB);
            if (corners[i][j] == null) return null;
        }
        List<Vec3> points = new ArrayList<>(); List<Vec3> ups = new ArrayList<>(); List<Interval> intervals = new ArrayList<>();
        append(points, ups, intervals, a, -1, corners[0][0].a, corners[0][1].a, insetA);
        append(points, ups, intervals, b, 1, corners[0][1].b, corners[1][1].b, insetB);
        append(points, ups, intervals, a, 1, corners[1][1].a, corners[1][0].a, insetA);
        append(points, ups, intervals, b, -1, corners[1][0].b, corners[0][0].b, insetB);
        weld(points, ups, .045);
        if (points.size() < 4) return null;
        Line line = line(a, 1, points, ups, true);
        double width = Math.max(a.width(), b.width());
        for (int i = 0; i < line.points.size(); i++) {
            var p = line.points.get(i); var q = line.points.get((i+1)%line.points.size());
            if (!occupancy.free(p.center, q.center, width+.003)) return null;
            // Validate the actual miter footprint, including acute diamond noses.
            for (int side : new int[] {-1, 1}) if (!occupancy.free(p.center.add(p.lateral.scale(side*width)), q.center.add(q.lateral.scale(side*width)), .004)) return null;
        }
        double perimeter = 0; for (int i=0;i<points.size();i++) perimeter += points.get(i).distanceTo(points.get((i+1)%points.size()));
        if (perimeter > 80 || perimeter < 2) return null;
        return new Diamond(line, List.copyOf(intervals));
    }
    private static void append(List<Vec3> points, List<Vec3> ups, List<Interval> intervals, TurnoutLayout.Track t, int side, double from, double to, double inset) {
        intervals.add(new Interval(t, side, Math.min(from,to), Math.max(from,to)));
        int count = Math.max(1,(int)Math.ceil(Math.abs(to-from)/.25));
        for(int i=0;i<count;i++) { double s=from+(to-from)*i/count; var f=t.route().at(s); points.add(f.center().add(f.right().scale(side*(t.gaugeHalf()-inset)))); ups.add(f.up()); }
    }
    /** Offset intersections are solved independently on each route. Weld their
     * shared corner before sweeping the mesh so the central nose has one point,
     * rather than two nearly coincident pointed caps. */
    private static void weld(List<Vec3> points, List<Vec3> ups, double tolerance) {
        if (points.size() < 2) return;
        for (int i = points.size() - 1; i >= 1; i--) {
            if (points.get(i).distanceTo(points.get(i - 1)) > tolerance) continue;
            Vec3 p = points.get(i - 1).add(points.get(i)).scale(.5);
            Vec3 up = ups.get(i - 1).add(ups.get(i)).normalize();
            points.set(i - 1, p); ups.set(i - 1, up); points.remove(i); ups.remove(i);
        }
        if (points.size() > 2 && points.getFirst().distanceTo(points.getLast()) <= tolerance) {
            Vec3 p = points.getFirst().add(points.getLast()).scale(.5);
            Vec3 up = ups.getFirst().add(ups.getLast()).normalize();
            points.set(0, p); ups.set(0, up); points.removeLast(); ups.removeLast();
        }
    }
    private static Hit offsetIntersection(TurnoutLayout.Track a,int sideA,double insetA,TurnoutLayout.Track b,int sideB,double insetB) {
        for (double s=0;s<a.limit();s+=.5) {
            double end=Math.min(a.limit(),s+.5); Vec3 p=offset(a,s,sideA,insetA), q=offset(a,end,sideA,insetA);
            var projection=b.route().project(p.lerp(q,.5));
            // The closest centreline station is within a few metres of an offset crossing.
            for(double t=Math.max(0,projection.distance()-3);t<Math.min(b.limit(),projection.distance()+3);t+=.5) {
                double finish=Math.min(b.limit(),t+.5); Vec3 r=offset(b,t,sideB,insetB), v=offset(b,finish,sideB,insetB);
                Vec3 u=q.subtract(p), w=v.subtract(r), delta=r.subtract(p), up=a.route().at(s).up();
                double den=u.cross(w).dot(up); if(Math.abs(den)<.035*u.length()*w.length())continue;
                double x=delta.cross(w).dot(up)/den,y=delta.cross(u).dot(up)/den;
                if(x<0||x>1||y<0||y>1||p.lerp(q,x).distanceToSqr(r.lerp(v,y))>.0025)continue;
                double sa=s+x*(end-s),sb=t+y*(finish-t);
                if(a.moving(sa,.25)||b.moving(sb,.25))continue;
                return new Hit(sa,sb,p.lerp(q,x).lerp(r.lerp(v,y),.5));
            }
        }
        return null;
    }
    private static Vec3 offset(TurnoutLayout.Track t,double s,int side,double inset) { var f=t.route().at(s);return f.center().add(f.right().scale(side*(t.gaugeHalf()-inset))); }
    static Line fromPiece(TurnoutLayout.Piece p) {
        List<Vec3> points=new ArrayList<>(),ups=new ArrayList<>();int count=Math.max(1,(int)Math.ceil((p.to()-p.from())/.25));
        for(int i=0;i<=count;i++){double s=p.from()+(p.to()-p.from())*i/count;points.add(p.center(s));ups.add(p.track().route().at(s).up());}
        return line(p.track(),p.side(),points,ups,false);
    }
    static Line line(TurnoutLayout.Track track,int side,List<Vec3> points,List<Vec3> ups,boolean closed) {
        List<Point> result=new ArrayList<>();
        for(int i=0;i<points.size();i++){
            Vec3 p=points.get(i),up=ups.get(i);
            Vec3 before=i==0&&!closed?points.get(1).subtract(p):p.subtract(points.get((i+points.size()-1)%points.size()));
            Vec3 after=i==points.size()-1&&!closed?before:points.get((i+1)%points.size()).subtract(p);
            Vec3 left=up.cross(before.normalize()).normalize(),right=up.cross(after.normalize()).normalize(),sum=left.add(right).normalize();
            double divisor=Math.max(.25,Math.abs(sum.dot(left)));
            result.add(new Point(p,up,sum.scale(1/divisor)));
        }
        return new Line(track,side,List.copyOf(result),closed,null);
    }
    static Interval map(Interval interval,TurnoutLayout.Track target){
        if(interval.track==target)return interval;
        var a=target.route().project(interval.track.route().at(interval.from).center());var b=target.route().project(interval.track.route().at(interval.to).center());
        if(Math.min(a.distance(),b.distance())<0||Math.max(a.distance(),b.distance())>target.limit()
            ||a.center().distanceTo(interval.track.route().at(interval.from).center())>.02||b.center().distanceTo(interval.track.route().at(interval.to).center())>.02)return null;
        for(double s=interval.from;s<=interval.to;s+=.25){var f=interval.track.route().at(s);var near=target.route().project(f.center());
            if(near.center().distanceTo(f.center())>.02||Math.abs(near.forward().dot(f.forward()))<.999)return null;}
        return new Interval(target,interval.side*(a.forward().dot(interval.track.route().at(interval.from).forward())>0?1:-1),Math.min(a.distance(),b.distance()),Math.max(a.distance(),b.distance()));
    }
    private static Line alignSeams(Line line){
        List<Point> points=new ArrayList<>(line.points);
        for(boolean end:new boolean[]{false,true}){
            var target=end?line.attachedEnd:line.attachedTo;if(target==null)continue;
            int i=end?points.size()-1:0;var point=points.get(i);var frame=target.route().project(point.center);
            var direction=end?point.center.subtract(points.get(i-1).center):points.get(1).center.subtract(point.center);
            var tangent=frame.forward().scale(direction.dot(frame.forward())<0?-1:1);
            points.set(i,new Point(target.route().rail(frame.distance(),target.bladeSide()),frame.up(),frame.up().cross(tangent).normalize()));
        }
        return new Line(line.track,line.side,List.copyOf(points),line.closed,line.attachedTo,line.attachedEnd);
    }
    private static Vec3 centroid(Line line){return line.points.stream().map(Point::center).reduce(Vec3.ZERO,Vec3::add).scale(1d/line.points.size());}
    private static void reserve(RailClearance occupancy,Line line){for(int i=1;i<line.points.size();i++)occupancy.add(line.points.get(i-1).center,line.points.get(i).center,line.track.width());if(line.closed)occupancy.add(line.points.getLast().center,line.points.getFirst().center,line.track.width());}
    static boolean clear(Line line, RailClearance occupancy){
        for(int i=1;i<line.points.size()+(line.closed?1:0);i++){
            var a=line.points.get(i-1); var b=line.points.get(i%line.points.size());
            if(!clear(a,b,line.track.width(),occupancy))return false;
        }
        return true;
    }
    private static boolean clear(Point a,Point b,double width,RailClearance occupancy) {
        if(!occupancy.free(a.center,b.center,width+.003))return false;
        for(int side:new int[]{-1,1})if(!occupancy.free(a.center.add(a.lateral.scale(side*width)),b.center.add(b.lateral.scale(side*width)),.003))return false;
        return true;
    }
    static List<Line> freeFragments(Line line,RailClearance running,RailClearance placed) {
        if(line.closed||line.attachedTo!=null||line.attachedEnd!=null)throw new IllegalArgumentException("Only free guards can be split");
        List<Line> result=new ArrayList<>();int start=0;double length=0;
        for(int i=1;i<=line.points.size();i++) {
            boolean free=i<line.points.size()&&clear(line.points.get(i-1),line.points.get(i),line.track.width(),running)
                &&clear(line.points.get(i-1),line.points.get(i),line.track.width(),placed);
            if(free)length+=line.points.get(i-1).center.distanceTo(line.points.get(i).center);
            else {
                if(length>=.8) {
                    // Keep the already checked cross sections. Newly exposed
                    // ends receive normal textured caps in GuardMesh.
                    result.add(new Line(line.track,line.side,List.copyOf(line.points.subList(start,i)),false,null));
                }
                start=i;length=0;
            }
        }
        return result;
    }
    static boolean siblings(TurnoutLayout.Track a, TurnoutLayout.Track b) {
        return a != b && a.junction() != null && a.junction().equals(b.junction())
            && a.bladeSide() == -b.bladeSide() && b.bladeLength() > 0
            && a.route().at(0).center().distanceToSqr(b.route().at(0).center()) < .0004
            && a.route().at(0).forward().dot(b.route().at(0).forward()) > .95;
    }
    private static TurnoutLayout.Piece attachmentOwner(TurnoutLayout.Piece p, List<TurnoutLayout.Track> tracks) {
        if(tracks.stream().anyMatch(t -> siblings(p.track(),t)))return p;
        // A physical rail can be discovered through several branch pairs. Restore a
        // complete pair after candidate deduplication, without borrowing a nearby rail.
        for(var t:tracks){
            if(!tracks.stream().anyMatch(other -> siblings(t,other)))continue;
            var a=t.route().project(p.track().route().at(p.from()).center());
            var b=t.route().project(p.track().route().at(p.to()).center());
            if(a.distance()<0||b.distance()>t.limit()||a.forward().dot(p.track().route().at(p.from()).forward())<.999)continue;
            boolean same=true;
            for(double s=p.from();s<=p.to();s+=.25){var f=p.track().route().at(s);var near=t.route().project(f.center());
                if(near.center().distanceTo(f.center())>.002||near.forward().dot(f.forward())<.999){same=false;break;}}
            if(same)return new TurnoutLayout.Piece(t,p.side(),a.distance(),b.distance(),p.flareStart(),p.flareEnd());
        }
        return p;
    }
    static RailClearance approachOccupancy(List<TurnoutLayout.Track> tracks,List<FlangeCut> cuts,TurnoutLayout.Track... targets){
        // The connector intentionally touches its fixed rail. Keep 5 mm clearance
        // from channels/other steel instead of the 13 mm used for free guard ends.
        RailClearance result=new RailClearance(.002); cuts.forEach(result::reserve);
        for(var rail:tracks)for(int side:new int[]{-1,1})for(double s=0;s<rail.limit();s+=.25){
            double end=Math.min(rail.limit(),s+.25); Vec3 a=rail.route().rail(s,side),b=rail.route().rail(end,side);
            boolean shared=false;
            for(var target:targets)if(target!=null){var fa=target.route().project(a); var fb=target.route().project(b);
                // The .25m occupancy capsule can straddle the heel. Exempt that
                // shared segment too; the connector itself starts beyond heel+.1.
                shared|=Math.min(fa.distance(),fb.distance())>=target.bladeLength()-.25&&Math.max(fa.distance(),fb.distance())<=target.limit()+.001
                    && a.distanceTo(target.route().rail(fa.distance(),target.bladeSide()))<.025
                    && b.distanceTo(target.route().rail(fb.distance(),target.bladeSide()))<.025;}
            if(!shared)result.add(a,b,rail.width());
        }
        return result;
    }
    private static TurnoutLayout.Piece reversePiece(TurnoutLayout.Piece p,List<TurnoutLayout.Track> tracks){
        for(var t:tracks){
            if(t.bladeSide()!=-p.side()||tracks.stream().noneMatch(o->siblings(t,o)))continue;
            var a=t.route().project(p.track().route().at(p.to()).center());var b=t.route().project(p.track().route().at(p.from()).center());
            if(a.distance()<0||b.distance()>t.limit()||a.forward().dot(p.track().route().at(p.to()).forward())>-.999)continue;
            boolean same=true;for(double s=p.from();s<=p.to();s+=.25){var f=p.track().route().at(s);
                if(t.route().project(f.center()).center().distanceTo(f.center())>.002){same=false;break;}}
            if(same)return new TurnoutLayout.Piece(t,-p.side(),a.distance(),b.distance(),p.flareEnd(),p.flareStart());
        }return null;
    }
    private static Line combine(TurnoutLayout.Piece p,Line first,Line reversed){
        List<Vec3> points=new ArrayList<>(),ups=new ArrayList<>();
        var base=fromPiece(new TurnoutLayout.Piece(p.track(),p.side(),p.from(),p.to(),first==null,p.flareEnd()&&reversed==null));
        if(first!=null)for(var point:first.points){if(point.center.distanceTo(base.points.getFirst().center)<.001)break;points.add(point.center);ups.add(point.up);}
        for(var point:base.points){points.add(point.center);ups.add(point.up);}
        List<Point> tail=new ArrayList<>();
        for(var point:reversed.points){if(point.center.distanceTo(base.points.getLast().center)<.001)break;tail.add(point);}
        Collections.reverse(tail);for(var point:tail){points.add(point.center);ups.add(point.up);}
        var result=line(p.track(),p.side(),points,ups,false);
        return new Line(p.track(),p.side(),result.points,false,first==null?null:first.attachedTo,reversed.attachedTo);
    }
    private static Line attach(TurnoutLayout.Piece p,List<TurnoutLayout.Track> tracks,List<FlangeCut> cuts,Map<TurnoutLayout.Track,RailClearance> approaches){
        if(p.side()!=p.track().bladeSide())return null;
        double reach = Math.min(32, Math.max(6,p.from()-p.track().bladeLength()+1));
        {
            double distance=p.from();var f=p.track().route().at(distance);
            var bare=new TurnoutLayout.Piece(p.track(),p.side(),p.from(),p.to(),false,p.flareEnd());
            Vec3 tip=bare.center(distance),outward=f.forward().scale(-1);
            for(var target:tracks) {
                if(!siblings(p.track(),target))continue;
                // The internal curved rail belongs to a complete slip route.
                // Returning it onto a through-route guard changes its gauge and
                // can capture the blade at the opposite end of the diamond.
                // A straight frog wing may still return beside that running rail.
                if(internalRunningCurve(target))continue;
                var obstacles=approaches.computeIfAbsent(target,t->approachOccupancy(tracks,cuts,t));
                var projected=target.route().project(tip);
                for(double delta=.125;delta<=reach;delta+=.125){
                    double s=projected.distance()+delta*(projected.forward().dot(outward)>0?1:-1);
                    if(s<target.bladeLength()+.1||s>target.limit())continue;
                    Vec3 anchor=target.route().rail(s,target.bladeSide()),diff=anchor.subtract(tip);
                    if(diff.length()>reach||diff.normalize().dot(outward)<.35)continue;
                    // Require the connection to approach along the fixed continuation of the blade.
                    Vec3 tangent=target.route().at(s).forward();if(Math.abs(tangent.dot(outward))<.45)continue;
                    if(tangent.dot(outward)<0)tangent=tangent.scale(-1);
                    List<Vec3> connector=new ArrayList<>();boolean clear=true;
                    int steps=Math.max(16,(int)Math.ceil(diff.length()/.2));
                    for(int i=0;i<=steps;i++){
                        double t=i/(double)steps,u=1-t;Vec3 point=tip.scale(u*u*u).add(tip.add(outward.scale(diff.length()/3)).scale(3*u*u*t))
                            .add(anchor.subtract(tangent.scale(diff.length()/3)).scale(3*u*t*t)).add(anchor.scale(t*t*t));
                        if(!connector.isEmpty()){
                            Vec3 prev=connector.getLast();
                            if(!obstacles.free(prev,point,p.track().width()+.003)){clear=false;break;}
                        }
                        connector.add(point);
                    }
                    if(!clear)continue;
                    Line original=fromPiece(bare);List<Vec3> pts=new ArrayList<>(),ups=new ArrayList<>();
                    Collections.reverse(connector);connector.removeLast();
                    for(var point:connector){pts.add(point);ups.add(target.route().project(point).up().lerp(f.up(),point.distanceTo(anchor)/diff.length()).normalize());}
                    for(var point:original.points){pts.add(point.center);ups.add(point.up);}
                    var connected=line(p.track(),p.side(),pts,ups,false);
                    connected=new Line(connected.track,connected.side,connected.points,false,target);
                    if(clear(connected,obstacles))return connected;
                }
            }
        }
        return null;
    }
    private static boolean internalRunningCurve(TurnoutLayout.Track track){
        if(track.bladeStart()<=0)return false;
        for(var span:track.route().spans)if(span.edge().isTurn()){
            var curve=com.omiyaplus.railx.switches.SlipRegistry.curve(span.edge().getTurn());
            if(curve!=null&&curve.sharedLead)return true;
        }
        // Also works for sampled geometry without live graph edges. Inspect
        // the internal blade span, not a possibly curved external approach.
        double length=track.bladeLength()-track.bladeStart();if(length<=.2)return false;
        return track.route().at(track.bladeStart()+length*.1).forward()
            .cross(track.route().at(track.bladeLength()-length*.1).forward()).length()>1e-4;
    }
}
