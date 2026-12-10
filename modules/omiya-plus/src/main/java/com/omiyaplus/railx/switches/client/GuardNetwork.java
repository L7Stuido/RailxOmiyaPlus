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
                     List<TurnoutLayout.Track> tracks, TurnoutLayout.Plan plan,List<Line> neighbours) {
        if (!edit.visible()) return null;
        if (base == null) return original;
        double from=Math.clamp(base.from()-edit.start()*.25,0,base.track().limit());
        double to=Math.clamp(base.to()+edit.end()*.25,0,base.track().limit());
        if(to-from<.125)return null;
        var piece=new TurnoutLayout.Piece(base.track(),base.side(),from,to,base.flareStart(),base.flareEnd());
        Line line=original;
        if(!edit.equals(com.omiyaplus.railx.switches.GuardPlan.Edit.DEFAULT)){
            var approaches=new IdentityHashMap<TurnoutLayout.Track,RailClearance>();
            Line first=edit.joinStart()?attach(attachmentOwner(piece,tracks),tracks,plan.cuts(),approaches):null;
            var reverse=edit.joinEnd()?reversePiece(piece,tracks):null;
            Line last=reverse==null?null:attach(reverse,tracks,plan.cuts(),approaches);
            line=first==null?fromPiece(piece):alignSeams(first);
            if(last!=null) {
                var combined=combine(piece,first,last);
                if(clear(combined,approachOccupancy(tracks,plan.cuts(),combined.attachedTo,combined.attachedEnd)))
                    line=alignSeams(combined);
            }
        }
        if(edit.joinStart() && line.attachedTo==null)
            line=joinEnd(original,line,piece,false,edit.a(),tracks,plan,neighbours);
        if(edit.joinEnd() && line.attachedEnd==null)
            line=joinEnd(original,line,piece,true,edit.b(),tracks,plan,neighbours);
        line=foldWing(line,piece,false,tracks,plan,neighbours,original);
        return foldWing(line,piece,true,tracks,plan,neighbours,original);
    }

    private static Line foldWing(Line line,TurnoutLayout.Piece piece,boolean end,List<TurnoutLayout.Track> tracks,
                                 TurnoutLayout.Plan plan,List<Line> neighbours,Line original){
        var target=end?line.attachedEnd:line.attachedTo;
        if(target==null)return line;
        // Work from the resolved attachment: guard IDs, endpoint edits and seam selection
        // all refer to the original piece, including pieces discovered from the other toe.
        var fixed=end?line.points.getLast():line.points.getFirst();
        var frame=piece.track().route().at(end?piece.to():piece.from());
        var bare=new TurnoutLayout.Piece(piece.track(),piece.side(),piece.from(),piece.to(),false,false);
        var from=bare.center(frame.distance());
        int boundary=-1;
        for(int i=0;i<line.points.size();i++)
            if(line.points.get(i).center.distanceToSqr(from)<.0001){boundary=i;break;}
        if(boundary<0 || (end?line.points.size()-1-boundary:boundary)<2)return line;
        var start=line.points.get(boundary);
        var incoming=frame.forward().scale(end?1:-1);
        var at=target.route().project(fixed.center);
        var outgoing=at.forward().scale(Math.signum(at.forward().dot(incoming)));
        var connector=wingConnector(start.center,incoming,fixed.center,outgoing);
        if(connector.isEmpty())return line;
        var coords=new ArrayList<Vec3>();var ups=new ArrayList<Vec3>();
        for(var p:line.points){coords.add(p.center);ups.add(p.up);}
        int first=end?boundary:0, last=end?coords.size()-1:boundary;
        coords.subList(first,last+1).clear();ups.subList(first,last+1).clear();
        if(!end)Collections.reverse(connector);
        coords.addAll(first,connector);
        var startUp=end?start.up:fixed.up;
        var endUp=end?fixed.up:start.up;
        for(int i=0;i<connector.size();i++)
            ups.add(first+i,startUp.lerp(endUp,i/(double)(connector.size()-1)).normalize());
        var bent=line(line.track,line.side,coords,ups,false);
        var candidate=alignSeams(new Line(line.track,line.side,bent.points,false,line.attachedTo,line.attachedEnd));
        var obstacles=approachOccupancy(tracks,List.of(),plan.assembly(),line.attachedTo,line.attachedEnd);
        for(var other:neighbours)if(other!=original)reserve(obstacles,other);
        double width=line.track.width();
        var bounds=new net.minecraft.world.phys.AABB(start.center,fixed.center).inflate(width+start.center.distanceTo(fixed.center)*.3);
        var channels=plan.cuts().stream().filter(c->c.bounds().intersects(bounds)).map(FlangeCut::planes).toList();
        for(int j=Math.max(1,first);j<Math.min(candidate.points.size(),first+connector.size()+1);j++){
            var a=candidate.points.get(j-1);var b=candidate.points.get(j);
            if(!clear(a,b,width,obstacles))return line;
            // Test the actual mitered strip. A spherical margin rejects the legitimate
            // tangent contact between a straight wing and the edge of its flangeway.
            for(var channel:channels)if(channel.stream().noneMatch(plane->
                plane.distance(a.center)+width*Math.abs(plane.normal().dot(a.lateral))<=1e-7 &&
                plane.distance(b.center)+width*Math.abs(plane.normal().dot(b.lateral))<=1e-7))return line;
        }
        return candidate;
    }
    /** Intersect the two tangent rays in the rail plane. Keep their bend local to the throat. */
    static List<Vec3> wingConnector(Vec3 start,Vec3 incoming,Vec3 end,Vec3 outgoing) {
        var chord=end.subtract(start);
        var normal=incoming.cross(outgoing);
        double det=normal.lengthSqr();
        if(det>1e-5 && incoming.dot(outgoing)>.75){
            double before=chord.cross(outgoing).dot(normal)/det;
            double after=incoming.cross(chord).dot(normal)/det;
            var left=start.add(incoming.scale(before));
            var right=end.subtract(outgoing.scale(after));
            if(before>.08 && after>.08 && left.distanceToSqr(right)<.0004){
                // A short bend between the two tangent legs, centred on their intersection.
                double trim=Math.min(1/16d,Math.min(before,after)*.25);
                var a=left.subtract(incoming.scale(trim));
                var b=right.add(outgoing.scale(trim));
                var corner=left.lerp(right,.5);
                var points=new ArrayList<Vec3>();
                points.add(start);
                sampleLeg(points,a);
                points.add(a.lerp(corner,.5).lerp(corner.lerp(b,.5),.5));
                points.add(b);
                sampleLeg(points,end);
                return points;
            }
        }
        return List.of();
    }
    private static void sampleLeg(List<Vec3> points,Vec3 end){
        var start=points.getLast();
        int steps=Math.max(1,(int)Math.ceil(start.distanceTo(end)/.15));
        for(int i=1;i<=steps;i++)points.add(i==steps?end:start.lerp(end,(double)i/steps));
    }
    private record Seam(TurnoutLayout.Track target,double station,double score){}
    private static Line joinEnd(Line original,Line line,TurnoutLayout.Piece piece,boolean end,
                                com.omiyaplus.railx.switches.GuardPlan.Join mode,List<TurnoutLayout.Track> tracks,TurnoutLayout.Plan plan,List<Line> neighbours){
        boolean forced=mode==com.omiyaplus.railx.switches.GuardPlan.Join.FORCE;
        // Automatic returns belong to the acute ends of a compound slip. Keep unrelated
        // parallel railways and the four outer check rails out of the candidate set.
        if(!forced && piece.track().bladeStart()<=0)return line;
        var bare=new TurnoutLayout.Piece(piece.track(),piece.side(),piece.from(),piece.to(),false,false);
        double d=end?piece.to():piece.from();
        Vec3 tip=bare.center(d);
        var frame=piece.track().route().at(d);
        Vec3 axis=frame.forward().scale(end?1:-1);
        var paired=new ArrayList<Vec3>();
        if(!forced){
            for(var other:neighbours){
                if(other==line || plan.assembly().sharedMovingRoutes(other.track,piece.track()).isEmpty())continue;
                for(boolean last:new boolean[]{false,true}){
                    if((last?other.attachedEnd:other.attachedTo)==null)continue;
                    int i=last?other.points.size()-1:0;
                    Vec3 at=other.points.get(i).center();
                    Vec3 tangent=at.subtract(other.points.get(last?i-1:1).center()).normalize();
                    if(at.distanceToSqr(tip)<16 && at.subtract(tip).dot(axis)>0 && tangent.dot(axis)>.75)paired.add(at);
                }
            }
            if(paired.isEmpty())return line;
        }
        var seams=new ArrayList<Seam>();
        for(var candidate:tracks){
            if(candidate.junction()==null || candidate.bladeSide()==0 || candidate==piece.track())continue;
            if(!forced && (plan.assembly().sharedMovingRoutes(candidate,piece.track()).isEmpty()))continue;
            var projection=candidate.route().project(tip);
            double dir=Math.signum(projection.forward().dot(axis));

            Seam best=null;
            double reach=forced?32:5;
            for(double advance=.25;advance<=reach;advance+=.125){
                double station=projection.distance()+dir*advance;
                if(station<candidate.bladeLength()+.10 || station>candidate.limit())continue;
                Vec3 target=candidate.route().rail(station,candidate.bladeSide());
                Vec3 delta=target.subtract(tip);
                double along=delta.dot(axis);if(along<.25 || along>reach)continue;
                Vec3 tangent=candidate.route().at(station).forward().scale(dir);
                if(tangent.dot(axis)<.75)continue;
                double lateral=delta.subtract(axis.scale(along)).length();
                if(lateral>along*(forced?.45:.3))continue;
                // A cubic with both control points on opposite sides of its chord
                // develops an S bend. Prefer the meeting point where the chord bisects
                // the two tangents and both endpoints turn in the same direction.
                var chord=delta.normalize();double bend=chord.distanceTo(axis.add(tangent).normalize());
                if(!forced && (bend>.045 || delta.dot(tangent)<0 || lateral>.75))continue;
                if(!forced && paired.stream().noneMatch(at->at.distanceToSqr(target)<2.25))continue;
                double score=8*bend+along*.035+lateral*.04;
                if(best==null || score<best.score)best=new Seam(candidate,station,score);
            }
            if(best!=null)seams.add(best);
        }
        seams.sort(Comparator.comparingDouble(Seam::score));
        for(var seam:seams){
            var joined=connectEnd(line,piece,end,seam,tip,axis);
            if(forced)return joined;
            var obstacles=approachOccupancy(tracks,plan.cuts(),plan.assembly(),joined.attachedTo,joined.attachedEnd);
            for(var other:neighbours)if(other!=original)reserve(obstacles,other);
            if(clear(joined,obstacles))return joined;
        }
        return line;
    }
    private static Line connectEnd(Line original,TurnoutLayout.Piece piece,boolean end,Seam seam,Vec3 tip,Vec3 axis){
        // Rebuild the connected end without its free-end flare. Preserve the opposite
        // connector and its sampled geometry if the guard already meets steel there.
        var adjusted=new TurnoutLayout.Piece(piece.track(),piece.side(),piece.from(),piece.to(),
            end && original.attachedTo==null && piece.flareStart(),!end && original.attachedEnd==null && piece.flareEnd());
        var points=new ArrayList<Vec3>();var ups=new ArrayList<Vec3>();
        for(var p:original.points){
            var f=piece.track().route().project(p.center);
            boolean inPiece=f.distance()>=piece.from()-1e-6 && f.distance()<=piece.to()+1e-6;
            points.add(inPiece?adjusted.center(f.distance()):p.center);ups.add(p.up);
        }
        int i=end?points.size()-1:0;points.set(i,tip);
        var frame=seam.target.route().at(seam.station);
        var anchor=seam.target.route().rail(seam.station,seam.target.bladeSide());
        var tangent=frame.forward().scale(Math.signum(frame.forward().dot(axis)));
        var startUp=ups.get(i);double length=anchor.distanceTo(tip);
        int steps=Math.max(2,(int)Math.ceil(length/.15));
        for(int j=1;j<=steps;j++){
            double t=j/(double)steps,u=1-t;
            var next=tip.scale(u*u*u).add(tip.add(axis.scale(length/3)).scale(3*u*u*t))
                .add(anchor.subtract(tangent.scale(length/3)).scale(3*u*t*t)).add(anchor.scale(t*t*t));
            var up=startUp.lerp(frame.up(),t).normalize();
            if(end){points.add(next);ups.add(up);}else{points.addFirst(next);ups.addFirst(up);}
        }
        var geometry=line(original.track,original.side,points,ups,false);
        return alignSeams(new Line(original.track,original.side,geometry.points,false,
            end?original.attachedTo:seam.target,end?seam.target:original.attachedEnd));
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
        return approachOccupancy(tracks,cuts,null,targets);
    }
    private static RailClearance approachOccupancy(List<TurnoutLayout.Track> tracks,List<FlangeCut> cuts,
                                                  TurnoutAssembly assembly,TurnoutLayout.Track... targets){
        // The connector intentionally touches its fixed rail. Keep 5 mm clearance
        // from channels/other steel instead of the 13 mm used for free guard ends.
        RailClearance result=new RailClearance(.002); cuts.forEach(result::reserve);
        for(var rail:tracks)for(int side:new int[]{-1,1})for(double s=0;s<rail.limit();s+=.25){
            double end=Math.min(rail.limit(),s+.25); Vec3 a=rail.route().rail(s,side),b=rail.route().rail(end,side);
            boolean shared=false;
            for(var target:targets)if(target!=null){var fa=target.route().project(a); var fb=target.route().project(b);
                // The .25m occupancy capsule can straddle the heel. Exempt that
                // shared segment too; the connector itself starts beyond heel+.1.
                // Two blade routes of the same slip can still describe the same physical
                // railhead while their sampled centrelines separate at the heel.
                double tolerance=.025;
                if(assembly!=null && side==rail.bladeSide() && !assembly.sharedMovingRoutes(rail,target).isEmpty()
                    && Math.abs(fa.forward().dot(rail.route().at(s).forward()))>.995
                    && Math.abs(fb.forward().dot(rail.route().at(end).forward()))>.995)
                    tolerance=Math.max(tolerance,Math.min(rail.width(),target.width()));
                shared|=Math.min(fa.distance(),fb.distance())>=target.bladeLength()-.25&&Math.max(fa.distance(),fb.distance())<=target.limit()+.001
                    && a.distanceTo(target.route().rail(fa.distance(),target.bladeSide()))<tolerance
                    && b.distanceTo(target.route().rail(fb.distance(),target.bladeSide()))<tolerance;}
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
