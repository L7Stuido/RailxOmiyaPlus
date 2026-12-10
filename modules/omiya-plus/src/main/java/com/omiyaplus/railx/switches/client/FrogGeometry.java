package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Model emission follows the complete spatial plan; no discovery or layout in the render loop. */
public final class FrogGeometry {
    record Owner(TurnoutBinding binding, int branch) {}
    record Join(TurnoutLayout.Track owner, int side, double distance, double extent, TurnoutLayout.Track target,Set<RailRoute> movingRoutes) {}
    record Guard(GuardNetwork.Line line, TurnoutBinding owner, List<List<BladeMesh.Vertex>> source, TurnoutScene.GuardRow row) {}
    record Nose(TurnoutBinding owner,FixedFrogNose.Nose shape,List<List<BladeMesh.Vertex>> polygons) {}
    record Result(List<FlangeCut> cuts, int crossings, List<Join> joins, int diamonds, int attachments, List<Guard> guards,List<GuardNetwork.Interval> replacements,MovableFrog.Result moving,List<Nose> noses) {}
    private FrogGeometry() {}
    static Result build(List<TurnoutBinding> bindings, Map<RailRoute, List<List<List<BladeMesh.Vertex>>>> materials, boolean enabled, double joinDistance) {
        if (!enabled) return new Result(List.of(), 0, List.of(), 0, 0, List.of(),List.of(),MovableFrog.Result.EMPTY,List.of());
        var owners=owners(bindings);
        var tracks = new ArrayList<>(owners.keySet());
        var plan = TurnoutLayout.plan(tracks, joinDistance);
        List<Join> joins = new ArrayList<>();
        Set<RailRoute> measuredRoutes = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var crossing : plan.crossings()) {
            var a = crossing.a(); var b = crossing.b();
            boolean measured=owners.get(a.track()).binding().plan.modelWidth() || owners.get(b.track()).binding().plan.modelWidth()
                || tracks.stream().filter(t->owners.get(t).binding().plan.modelWidth())
                    .anyMatch(t->TurnoutAssembly.samePhysicalRoute(t,a.track()) || TurnoutAssembly.samePhysicalRoute(t,b.track()));
            if (measured) {
                measuredRoutes.add(a.track().route());
                measuredRoutes.add(b.track().route());
                boolean movesA=a.side()==a.track().bladeSide() && a.track().moving(crossing.sa(),.25);
                boolean movesB=b.side()==b.track().bladeSide() && b.track().moving(crossing.sb(),.25);
                if (movesA && movesB) continue;
                // At a heel the static running rail owns its full profile in every pose.
                // The plan may encounter the same physical crossing from its opposite end.
                boolean keepA=!movesA && (movesB || preferred(a.track(),b.track(),crossing.sa(),crossing.sb()));
                var main=keepA?a:b;
                joins.add(new Join(main.track(),main.side(),keepA?crossing.sa():crossing.sb(),crossing.extent(),
                    (keepA?b:a).track(),Set.of()));
            } else {
                if (a.track().moving(crossing.sa(), .25) || b.track().moving(crossing.sb(), .25)) continue;
                joins.add(new Join(a.track(), a.side(), crossing.sa(), crossing.extent(), b.track(),plan.assembly().sharedMovingRoutes(a.track(),b.track())));
            }
        }
        var network = GuardNetwork.connect(tracks, plan, joinDistance);
        var moving=MovableFrog.build(tracks,plan,owners,materials);
        var lines=network.lines().stream().filter(line->!moving.intervals().stream().anyMatch(interval->{
            for(var target:Arrays.asList(line.attachedTo(),line.attachedEnd()))if(target!=null){
                var mapped=GuardNetwork.map(interval,target);if(mapped!=null&&mapped.side()==target.bladeSide())return true;
            }return false;
        })).toList();
        List<Guard> guards = new ArrayList<>();
        var rendered = new ArrayList<GuardNetwork.Line>();
        for (var line : lines) {
            var owner = owners.get(line.track()).binding();
            var source = materials.get(line.track().route()).get(line.side() == -1 ? 0 : 1);
            var anchor = owner;
            if (anchor.crossingOnly) {
                var mid = line.points().get(line.points().size()/2).center();
                anchor = bindings.stream().filter(b -> !b.crossingOnly && b.style.detailed())
                    .min(Comparator.<TurnoutBinding>comparingDouble(b -> Arrays.stream(b.routes)
                        .mapToDouble(r -> {
                            var f=r.project(mid); double d=Math.clamp(f.distance(),0,b.surveyed.getOrDefault(r,0d));
                            return Math.min(r.rail(d,1).distanceToSqr(mid),r.rail(d,-1).distanceToSqr(mid));
                        }).min().orElse(Double.MAX_VALUE)).thenComparing(b->b.id)).orElse(null);
            }
            var base = network.pieces().get(line);
            var actual = line;
            TurnoutScene.GuardRow row = null;
            if (anchor != null) {
                // Identify the unedited piece. Length, visibility and joins may all change independently.
                long key=guardId(line,base);
                actual = GuardNetwork.edit(line,base,anchor.plan.guard(key),tracks,plan,lines);
                var preview = actual == null ? line : actual;
                row = new TurnoutScene.GuardRow(anchor.nodeId,key,line.closed(),preview.points().stream().map(GuardNetwork.Point::center).toList());
            }
            if (actual != null) rendered.add(actual);
            guards.add(new Guard(actual,owner,source,row));
        }
        List<GuardNetwork.Interval> replacements=new ArrayList<>(BladeWingJoin.replacements(rendered,plan.crossings()));
        var channels=treadChannels(plan.cuts(),measuredRoutes,materials);
        List<Nose> noses=new ArrayList<>();
        for(var nose:FixedFrogNose.plan(plan,replacements,moving.intervals())){
            var a=nose.a();var b=nose.b();
            if(a==b){
                noses.add(new Nose(owners.get(a.track()).binding(),nose,List.of()));
                continue;
            }
            var mesh=FixedFrogNose.build(nose,materials.get(a.track().route()).get(a.side()==-1?0:1),
                materials.get(b.track().route()).get(b.side()==-1?0:1),channels);
            if(mesh.isEmpty())continue;
            noses.add(new Nose(owners.get(a.track()).binding(),nose,mesh));replacements.addAll(nose.intervals());
        }
        replacements.addAll(moving.intervals());
        return new Result(channels, plan.crossings().size(), joins, network.diamonds(), network.attachments(), List.copyOf(guards),List.copyOf(replacements),moving,List.copyOf(noses));
    }
    private static List<FlangeCut> treadChannels(List<FlangeCut> cuts,Set<RailRoute> measuredRoutes,
            Map<RailRoute,List<List<List<BladeMesh.Vertex>>>> materials) {
        if (measuredRoutes.isEmpty()) return cuts;
        Map<RailRoute,double[]> shoulders=new IdentityHashMap<>();
        for(var route:measuredRoutes){
            var models=materials.get(route);
            if(models==null || models.stream().anyMatch(List::isEmpty))continue;
            var edges=new double[2];
            for(int i=0;i<2;i++){
                var model=models.get(i);var bounds=TurnoutScene.meshBounds(model);
                Vec3 origin = new Vec3(0, 0, (bounds.minZ + bounds.maxZ) * .5);
                var section = new RailRoute.Frame(origin, new Vec3(1,0,0), new Vec3(0,1,0), new Vec3(0,0,1), 0);
                var tread = new ArrayList<Vec3>();
                TurnoutScene.Prepared.treadSection(model, section, origin, origin, tread);
                int side=i==0?-1:1;
                edges[i] = tread.stream().mapToDouble(v -> v.x * side).max().orElse(0);
            }
            shoulders.put(route,edges);
        }
        List<FlangeCut> adjusted=new ArrayList<>();
        for(var cut:cuts){
            var source=cut.sourceRoutes().stream().filter(shoulders::containsKey).findFirst().orElse(null);
            if(source==null){adjusted.add(cut);continue;}
            var frame=source.project(cut.origin());
            int side=cut.inward().dot(frame.right())>0?0:1;
            double inner=shoulders.get(source)[side];
            // Start at the real running edge. Leave the far boundary in place so
            // flange clearance and the legacy identifiers of nearby guards stay stable.
            if(inner<=0 || inner>=cut.inner()-.001){adjusted.add(cut);continue;}
            adjusted.add(new FlangeCut(cut.origin(),cut.along(),cut.inward(),cut.up(),cut.halfLength(),
                inner,cut.outer(),cut.bottom(),cut.top(),cut.movingRoutes(),cut.sourceRoutes()));
        }
        return List.copyOf(adjusted);
    }
    private static Map<TurnoutLayout.Track,Owner> owners(List<TurnoutBinding> bindings) {
        Map<TurnoutLayout.Track, Owner> owners = new LinkedHashMap<>();
        for (var binding : bindings) for (int i = 0; i < binding.routes.length; i++) {
            if(!binding.style.detailed())continue;
            var p = binding.paths[i];
            if (binding.crossingOnly && bindings.stream().filter(b -> !b.crossingOnly).flatMap(b -> Arrays.stream(b.routes))
                .anyMatch(r -> covers(r,binding.routes[0]) && r.spans.stream().anyMatch(s -> s.edge() == binding.edges[0] || s.edge().node1 == binding.edges[0].node2 && s.edge().node2 == binding.edges[0].node1))) continue;
            var track = new TurnoutLayout.Track(binding.routes[i], binding.surveyed.getOrDefault(binding.routes[i], 0d), p.halfWidth, p.gap, p.start+p.length, p.side, binding.crossingOnly ? null : binding.id, binding.routes[i].gaugeHalf, p.start);
            owners.put(track, new Owner(binding, i));
        }
        return owners;
    }
    record Sketch(GuardNetwork.Line line,TurnoutLayout.Piece base,List<TurnoutLayout.Track> tracks,TurnoutLayout.Plan plan,List<GuardNetwork.Line> neighbours){
        TurnoutScene.GuardRow preview(TurnoutScene.GuardRow row,com.omiyaplus.railx.switches.GuardPlan.Edit edit){
            var shape=GuardNetwork.edit(line,base,new com.omiyaplus.railx.switches.GuardPlan.Edit(
                edit.start(),edit.end(),true,edit.a(),edit.b()),tracks,plan,neighbours);
            var points=shape==null?List.<Vec3>of():shape.points().stream().map(GuardNetwork.Point::center).toList();
            return new TurnoutScene.GuardRow(row.node(),row.id(),row.closed(),points);
        }
    }
    static Map<Long,Sketch> sketches(List<TurnoutBinding> bindings,double joinDistance){
        var tracks=List.copyOf(owners(bindings).keySet());
        var plan=TurnoutLayout.plan(tracks,joinDistance);
        var network=GuardNetwork.connect(tracks,plan,joinDistance);
        Map<Long,Sketch> result=new HashMap<>();
        for(var line:network.lines()){
            var base=network.pieces().get(line);
            result.put(guardId(line,base),new Sketch(line,base,tracks,plan,network.lines()));
        }
        return result;
    }
    private static long guardId(GuardNetwork.Line line,TurnoutLayout.Piece base){
        Vec3 a=base==null?line.points().getFirst().center():base.center(base.from());
        Vec3 b=base==null?line.points().get(line.points().size()/2).center():base.center(base.to());
        return guardId(a,b);
    }
    private static boolean preferred(TurnoutLayout.Track a,TurnoutLayout.Track b,double sa,double sb) {
        double ca=a.route().at(sa-.5).forward().distanceToSqr(a.route().at(sa+.5).forward());
        double cb=b.route().at(sb-.5).forward().distanceToSqr(b.route().at(sb+.5).forward());
        if(Math.abs(ca-cb)>1e-7)return ca<cb;
        var fa=a.route().at(sa).forward();var fb=b.route().at(sb).forward();
        return Math.atan2(Math.abs(fa.x),Math.abs(fa.z))<=Math.atan2(Math.abs(fb.x),Math.abs(fb.z));
    }
    private static long guardId(Vec3 a,Vec3 b) {
        long hash=0xcbf29ce484222325L;
        for (double d : new double[]{a.x,a.y,a.z,b.x,b.y,b.z}) hash=(hash ^ Math.round(d*64))*0x100000001b3L;
        return hash;
    }
    private static boolean covers(RailRoute route,RailRoute other){
        for(double s:new double[]{0,other.length/2,other.length}){var p=other.at(s).center();var f=route.project(p);
            if(f.distance()<0||f.distance()>route.length||f.center().distanceToSqr(p)>.0004)return false;}
        return true;
    }
    static List<double[]> sectionBands(List<List<BladeMesh.Vertex>> model) {
        // Group the model's real head, web and foot levels; no full-width bounding-box plug.
        TreeSet<Double> levels = new TreeSet<>();
        for (var p : model) for (var v : p) levels.add(v.position().y);
        List<Double> ys = new ArrayList<>();
        // Float model transforms can split one physical level by a few microns.
        // Collapse only that numerical noise; the 0.1 mm envelope still contains
        // every source vertex, while real PH bevel/taper levels stay distinct.
        for(double y:levels)if(ys.isEmpty()||y-ys.getLast()>1e-5)ys.add(y);
        List<double[]> result = new ArrayList<>();
        for (int i = 1; i < ys.size(); i++) {
            double low = ys.get(i - 1), high = ys.get(i), y = (low + high) / 2;
            double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
            for (var polygon : model) {
                var prev = polygon.getLast().position();
                for (var vertex : polygon) {
                    var next = vertex.position();
                    if ((prev.y < y) != (next.y < y)) {
                        double x = prev.x + (next.x - prev.x) * (y - prev.y) / (next.y - prev.y);
                        min = Math.min(min, -x); max = Math.max(max, -x);
                    }
                    prev = next;
                }
            }
            if (max > min) {
                // Keep exact vertical breakpoints and encompass the model's slight end taper.
                result.add(new double[] {low - .0001, high + .0001, min - .0001, max + .0001});
            }
        }
        return result;
    }
    static Vec3 modelPosition(TurnoutLayout.Piece piece, double distance, Vec3 local) {
        var frame = piece.track().route().at(distance);
        // forward x up = right, so model +X is -right. This basis preserves winding and UV handedness.
        return piece.center(distance).add(0, 3 / 16.0, 0).subtract(frame.right().scale(local.x)).add(frame.up().scale(local.y - 0.12890625));
    }
}
