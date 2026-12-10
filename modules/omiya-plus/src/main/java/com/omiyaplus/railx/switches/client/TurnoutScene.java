package com.omiyaplus.railx.switches.client;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import com.simibubi.create.content.trains.track.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.joml.Matrix4f;
import java.util.*;

/** World/model capture runs on ticks; the worker sees immutable inputs and private geometry buffers. */
public final class TurnoutScene {
    public record GuardRow(String node, long id, boolean closed, List<Vec3> points) {}
    final List<GuardRow> guardRows = new ArrayList<>();
    public record StaticPart(AABB bounds, BladeMesh mesh, TurnoutSection.Detail detail) {
        StaticPart(AABB bounds, BladeMesh mesh) { this(bounds, mesh, TurnoutSection.Detail.STRUCTURE); }
    }
    final List<TurnoutSection> sections = new ArrayList<>();
    record BlockInput(BlockPos pos, List<BakedQuad> quads, List<Matrix4f> axes, Vec3 center) {}
    record RailInput(int index, int side, Matrix4f transform, List<BakedQuad> quads,
                     Vec3 start, Vec3 end, Vec3 startForward, Vec3 endForward) {}
    record TieInput(int index,Vec3 center) {}
    record CurveInput(TurnoutBinding.CurveMask source, Vec3 origin, AABB bounds, List<RailInput> rails,List<TieInput> ties) {}
    public final Map<BlockPos, BladeBlockMask> blocks = new HashMap<>();
    public final Set<BlockPos> flexi = new HashSet<>();
    public final Map<TurnoutBinding.CurveKey, TurnoutBinding.CurveMask> curves = new HashMap<>();
    public final List<StaticPart> staticParts = new ArrayList<>();
    final List<MovableFrog.Part> movingParts=new ArrayList<>();
    final List<TurnoutGeometryCache.Result> components=new ArrayList<>();
    public int frogs, diamonds, attachments, sleepers;

    static final class Prepared {
        final List<TurnoutBinding> bindings;
        final Map<BlockPos, BlockInput> blocks = new LinkedHashMap<>();
        final Map<TurnoutBinding.CurveKey, CurveInput> curves = new LinkedHashMap<>();
        final Map<RailRoute, List<List<List<BladeMesh.Vertex>>>> materials = new IdentityHashMap<>();
        final Map<RailRoute,List<List<BladeMesh.Vertex>>> tieMaterials=new IdentityHashMap<>();
        final Map<String,net.minecraft.client.renderer.texture.TextureAtlasSprite> sprites=new TreeMap<>();
        final ArrayDeque<Runnable> capture = new ArrayDeque<>();
        final boolean frogs;
        final double joinDistance;
        Prepared(Prepared source, List<TurnoutBinding> ready) {
            bindings = ready; frogs = source.frogs; joinDistance = source.joinDistance;
            for(var b:ready){for(var p:b.blockStates.keySet())if(source.blocks.containsKey(p))blocks.put(p,source.blocks.get(p));
                for(var k:b.curves.keySet())if(source.curves.containsKey(k))curves.put(k,source.curves.get(k));
                for(var r:b.routes){if(source.materials.containsKey(r))materials.put(r,source.materials.get(r));if(source.tieMaterials.containsKey(r))tieMaterials.put(r,source.tieMaterials.get(r));}}
            blocks.values().forEach(b->remember(b.quads()));
            curves.values().forEach(c->c.rails().forEach(r->remember(r.quads())));
            materials.values().forEach(models->models.forEach(model->rememberVertices(model,source)));
            tieMaterials.values().forEach(model->rememberVertices(model,source));
        }
        private void rememberVertices(List<List<BladeMesh.Vertex>> model,Prepared source){
            for(var polygon:model)for(var v:polygon)if(v.texture()!=null){var sprite=source.sprites.get(v.texture());if(sprite!=null)sprites.put(v.texture(),sprite);}
        }
        Prepared(Level level, List<TurnoutBinding> originals) {
            frogs = com.omiyaplus.railx.config.TurnoutConfig.FROGS.get();
            joinDistance = com.omiyaplus.railx.config.TurnoutConfig.GUARD_JOIN_DISTANCE.get();
            bindings = originals.stream().map(TurnoutBinding::new).toList();
            SlipBladeClearance.fit(bindings);
            Set<BlockPos> seenBlocks = new HashSet<>(); Set<TurnoutBinding.CurveKey> seenCurves = new HashSet<>();
            for (var b : bindings) {
                for (int branch = 0; branch < b.routes.length; branch++) {
                    int i = branch;
                    if(b.style.detailed())capture.add(() -> {
                        var h = b.edges[i].getTrackMaterial().getModelHolder();
                        tieMaterials.put(b.routes[i],remember(BladeMesh.quads(h.tie().get(),null)).stream().map(q->BladeMesh.read(q,null,Vec3.ZERO)).toList());
                        materials.put(b.routes[i], List.of(
                            remember(BladeMesh.quads(h.leftSegment().get(), null)).stream().map(q -> BladeMesh.read(q, null, Vec3.ZERO)).toList(),
                            remember(BladeMesh.quads(h.rightSegment().get(), null)).stream().map(q -> BladeMesh.read(q, null, Vec3.ZERO)).toList()));
                    });
                }
                for (var pos : b.blockStates.keySet()) if (seenBlocks.add(pos)) capture.add(() -> {
                    var state = level.getBlockState(pos); List<Matrix4f> axes = new ArrayList<>(); Vec3 origin = Vec3.atBottomCenterOf(pos);
                    if (level.getBlockEntity(pos) instanceof FlexiTrackBlockEntity be) {
                        state = be.getBlock().getNormalBlock().defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.XO);
                        Vec3 shift = FlexiTrackOffset.visual(be); var center = be.getCenter(); origin = origin.add(shift);
                        for (var axis : be.getState().getShapeCache()) axes.add(new Matrix4f().translation((float) shift.x, (float) shift.y, (float) shift.z)
                            .translate(center).rotate(axis.getRotationValue()).translate(-center.x, -center.y, -center.z));
                    }
                    var model = TurnoutBlockModel.unwrap(Minecraft.getInstance().getBlockRenderer().getBlockModel(state));
                    blocks.put(pos, new BlockInput(pos, remember(TrackModelMaterials.block(state,BladeMesh.quads(model, state))), List.copyOf(axes), origin));
                });
                b.curves.forEach((key, source) -> { if (seenCurves.add(key)) capture.add(() -> captureCurve(key, source)); });
            }
            // Match the template to the physical side and direction drawn by Create. A
            // reverse graph edge still uses the primary connection's left/right models.
            for (var b : bindings) if (b.style.detailed()) for (var route : b.routes)
                capture.add(() -> orientMaterial(route));
            for (var binding : bindings) if (!binding.crossingOnly)
                capture.add(() -> seatPoints(binding));
        }
        private void seatPoints(TurnoutBinding binding) {
            for (int i = 0; i < binding.paths.length; i++) {
                var path = binding.paths[i];
                var stock = binding.routes[1 - i];
                // Some packs leave a seam between segment ends. Sample just inside the first
                // available tread, on the same transverse plane for both pieces of steel.
                for (double inset : new double[] {.001, .025, .0625}) {
                    if (inset >= path.length) break;
                    double station = path.start + inset;
                    var frame = path.route.at(station);
                    Vec3 toe = path.route.rail(station, path.side);
                    Vec3 stockRail = stock.rail(stock.project(toe).distance(), path.side);
                    var fixed = treadSection(stock, stockRail, frame, toe);
                    var blade = treadSection(path.route, toe, frame, toe);
                    if (fixed.isEmpty() || blade.isEmpty()) continue;
                    Vec3 outward = frame.right().scale(path.side);
                    double edge = fixed.stream().mapToDouble(v -> v.subtract(toe).dot(outward)).min().orElseThrow();
                    double moving = blade.stream().mapToDouble(v -> path.motion(v).closed().subtract(toe).dot(outward)).max().orElseThrow();
                    binding.paths[i] = path.seated((edge - moving) * path.side);
                    break;
                }
            }
        }
        private List<Vec3> treadSection(RailRoute route,Vec3 rail,RailRoute.Frame plane,Vec3 origin) {
            var result=new ArrayList<Vec3>();
            for(var entry:curves.entrySet()){
                if(!owns(route,entry.getKey()))continue;
                var curve=entry.getValue();
                for(var segment:curve.rails()){
                    var mid=segment.start.lerp(segment.end,.5);
                    if(mid.distanceToSqr(rail)>1 || Math.abs(mid.subtract(rail).dot(plane.right()))>.32)continue;
                    var faces=segment.quads.stream().map(q->BladeMesh.read(q,segment.transform,curve.origin)).toList();
                    treadSection(faces,plane,origin,rail,result);
                }
            }
            if(result.isEmpty())for(var block:blocks.values()){
                if(block.center.distanceToSqr(rail)>5)continue;
                if (bindings.stream().noneMatch(b -> b.blockRoutes.getOrDefault(block.pos, Set.of()).contains(route))) continue;
                var transforms=block.axes.isEmpty()?Collections.<Matrix4f>singletonList(null):block.axes;
                for(var transform:transforms){
                    if (transform != null) {
                        var axis = transform.transformDirection(new org.joml.Vector3f(1, 0, 0));
                        if (Math.abs(route.project(block.center).forward().dot(new Vec3(axis.x, axis.y, axis.z))) < .999) continue;
                    }
                    var faces=block.quads.stream().map(q->BladeMesh.read(q,transform,Vec3.atLowerCornerOf(block.pos))).toList();
                    treadSection(faces,plane,origin,rail,result);
                }
            }
            return result;
        }
        static void treadSection(List<List<BladeMesh.Vertex>> faces,RailRoute.Frame plane,Vec3 origin,Vec3 rail,List<Vec3> result){
            List<List<Vec3>> spans = new ArrayList<>();
            double top = Double.NEGATIVE_INFINITY;
            for(var face:faces){
                if(face.size()<3)continue;
                var a=face.getFirst().position();
                var normal=face.get(1).position().subtract(a).cross(face.get(2).position().subtract(a));
                if(normal.dot(plane.up())<=.65*normal.length())continue;
                var hits = new ArrayList<Vec3>(2);
                var prev=face.getLast().position();
                for(var v:face){
                    var next=v.position();
                    double d=prev.subtract(origin).dot(plane.forward()),e=next.subtract(origin).dot(plane.forward());
                    if((d<0)!=(e<0)){
                        Vec3 hit=prev.lerp(next,d/(d-e));
                        if(Math.abs(hit.subtract(rail).dot(plane.right()))<.32) hits.add(hit);
                    }
                    prev=next;
                }
                if (hits.size() >= 2) {
                    spans.add(hits);
                    for (var hit : hits) top = Math.max(top, hit.dot(plane.up()));
                }
            }
            // Create's sloped tread drops 0.011 blocks across a single face. Follow
            // connected face sections to the lower rim, including triangulated models.
            double crown = top - .006;
            var tread = new ArrayList<Vec3>();
            boolean extended;
            do {
                extended = false;
                for (var it = spans.iterator(); it.hasNext();) {
                    var span = it.next();
                    if (span.stream().noneMatch(p -> p.dot(plane.up()) >= crown ||
                        tread.stream().anyMatch(q -> q.distanceToSqr(p) < 1e-12))) continue;
                    tread.addAll(span);
                    it.remove();
                    extended = true;
                }
            } while (extended && !spans.isEmpty());
            result.addAll(tread);
        }
        private void orientMaterial(RailRoute route) {
            for (var span : route.spans) {
                if (!span.edge().isTurn()) continue;
                var curve=curves.get(TurnoutBinding.CurveKey.of(span.edge().getTurn()));
                if (curve==null || curve.rails().size()<2) continue;
                int mid=(curve.rails().size()/4)*2;
                var models=new ArrayList<>(materials.get(route));
                for (var rail:curve.rails().subList(mid,mid+2)) {
                    var center=rail.start().lerp(rail.end(),.5);
                    var frame=route.project(center);
                    int side=center.subtract(frame.center()).dot(frame.right())<0 ? 0 : 1;
                    var z=rail.transform().transformDirection(new org.joml.Vector3f(0,0,1));
                    boolean reverse=frame.forward().dot(new Vec3(z.x,z.y,z.z))<0;
                    var polygons=rail.quads().stream().map(q->BladeMesh.read(q,null,Vec3.ZERO)).toList();
                    if (reverse && !polygons.isEmpty()) {
                        var bounds=meshBounds(polygons);
                        double sum=bounds.minZ+bounds.maxZ;
                        polygons=polygons.stream().map(face -> face.stream().map(v -> {
                            var local=v.position();
                            return new BladeMesh.Vertex(new Vec3(-local.x,local.y,sum-local.z),v.data(),v.texture());
                        }).toList()).toList();
                    }
                    models.set(side,polygons);
                }
                materials.put(route,List.copyOf(models));
                return;
            }
        }
        private List<BakedQuad> remember(List<BakedQuad> quads){for(var q:quads)sprites.put(q.getSprite().contents().name().toString(),q.getSprite());return quads;}
        private void captureCurve(TurnoutBinding.CurveKey key, TurnoutBinding.CurveMask source) {
            var c = source.curve(); var baked = c.getBakedSegments(); var holder = c.getMaterial().getModelHolder();
            var models = List.of(remember(BladeMesh.quads(holder.leftSegment().get(), null)), remember(BladeMesh.quads(holder.rightSegment().get(), null)));
            Vec3 origin = Vec3.atLowerCornerOf(c.bePositions.getFirst());
            List<Vec3> positions = new ArrayList<>(), normals = new ArrayList<>(), forwards = new ArrayList<>();
            for (var s : c) { positions.add(s.position.add(origin)); normals.add(s.normal); forwards.add(s.derivative); }
            List<RailInput> rails = new ArrayList<>();
            for (int i = 1; i < baked.length; i++) for (int side = 0; side < 2; side++) {
                double offset = (side == 0 ? 1 : -1) * TrackGauge.half(c.getMaterial());
                rails.add(new RailInput(i, side, new Matrix4f(baked.railTransforms[i].get(side == 0).pose()), models.get(side),
                    positions.get(i - 1).add(normals.get(i - 1).scale(offset)), positions.get(i).add(normals.get(i).scale(offset)), forwards.get(i - 1), forwards.get(i)));
            }
            List<TieInput> ties=new ArrayList<>();
            for(int i=1;i<baked.length;i++){var center=baked.tieTransform[i].pose().transformPosition(new org.joml.Vector3f(.5f,.12890625f,.25f));
                ties.add(new TieInput(i,new Vec3(center.x,center.y,center.z).add(origin)));}
            curves.put(key, new CurveInput(source, origin, c.getBounds(), List.copyOf(rails),List.copyOf(ties)));
        }
        boolean captureStep() {
            long deadline = System.nanoTime() + 2_000_000;
            do { if (capture.isEmpty()) return true; capture.removeFirst().run(); } while (System.nanoTime() < deadline);
            return capture.isEmpty();
        }
    }

    static TurnoutScene build(Prepared input) {
        TurnoutScene scene = new TurnoutScene();
        var bindings = input.bindings; bindings.forEach(TurnoutBinding::resetGeometry);
        Set<RailRoute> supported=Collections.newSetFromMap(new IdentityHashMap<>());
        input.tieMaterials.forEach((r,m)->{if(SleeperGeometry.supported(m))supported.add(r);});
        var sleeperPlan=SleeperGeometry.plan(bindings,supported);
        var frog = FrogGeometry.build(bindings, input.materials, input.frogs, input.joinDistance); scene.frogs = frog.crossings();
        // Batch nearby bearers so rendering does not add one draw-list entry per tie.
        record TieBatch(BlockPos cell, TurnoutSection.Detail detail) {}
        Map<TieBatch,BladeMesh> tieMeshes=new LinkedHashMap<>();Map<BlockPos,AABB> tieBounds=new HashMap<>();
        Map<RailRoute,SleeperGeometry.Template> tieTemplates=new IdentityHashMap<>();
        for(var tie:sleeperPlan.ties){var key=BlockPos.containing(tie.center().x/16,tie.center().y/16,tie.center().z/16);
            var template=tieTemplates.computeIfAbsent(tie.material(),r->new SleeperGeometry.Template(input.tieMaterials.get(r),r.gaugeHalf));
            List<List<BladeMesh.Vertex>> body=new ArrayList<>(), seats=new ArrayList<>(), fasteners=new ArrayList<>();
            template.build(tie,frog.cuts(),body,seats,fasteners);
            for(var detail:TurnoutSection.Detail.values()){
                var polygons=switch(detail){case STRUCTURE -> body; case SEAT -> seats; case FASTENER -> fasteners;};
                if(!polygons.isEmpty())polygons.forEach(tieMeshes.computeIfAbsent(new TieBatch(key,detail),k->new BladeMesh())::addStatic);
            }
            tieBounds.merge(key,tie.bounds(),AABB::minmax);scene.sleepers++;}
        tieMeshes.forEach((key,mesh)->scene.staticParts.add(new StaticPart(tieBounds.get(key.cell()),mesh,key.detail())));
        scene.diamonds = frog.diamonds(); scene.attachments = frog.attachments();
        for (var binding : bindings) for (var route : binding.routes)
            binding.rules.addAll(BladeWingJoin.rules(route, frog.replacements()));
        var joins = captureJoins(input, frog.joins(), frog.cuts());
        for(var nose:frog.noses())if(nose.shape().a()==nose.shape().b()){
            var arm=nose.shape().a();
            var volumes=FixedFrogNose.millingCuts(arm,input.materials.get(arm.track().route()).get(arm.side()==-1?0:1));
            joins.computeIfAbsent(arm.track().route(),r->new ArrayList<>()).addAll(volumes);
        }
        scene.movingParts.addAll(frog.moving().parts());
        for(var nose:frog.noses()){
            var polygons=nose.polygons();
            if(nose.owner().plan.modelWidth())polygons=trimToRunningSteel(polygons,nose.owner(),joins);
            polygons.forEach(nose.owner().details::addStatic);
        }
        var movingVolumes=MovableFrog.volumes(frog.moving().intervals());
        for (var guard : frog.guards()) {
            if (guard.row() != null) scene.guardRows.add(guard.row());
            if (guard.line() == null) continue;
            var line = guard.line();
            var source = line.attachedTo()==null && line.attachedEnd()==null
                ? GuardMesh.checkRailMaterial(guard.source()) : guard.source();
            var mesh = GuardMesh.build(line,source);
            if(guard.owner().plan.modelWidth())mesh=trimToRunningSteel(mesh,guard.owner(),joins);
            MeshClip.subtract(mesh,movingVolumes).forEach(guard.owner().details::addStatic);
        }
        Map<BlockPos, List<RailRule>> blockRules = new HashMap<>();
        Map<BlockPos, Set<RailRoute>> blockRoutes = new HashMap<>();
        Map<TurnoutBinding.CurveKey, List<RailRule>> curveRules = new HashMap<>();
        for (var binding : bindings) {
            for (var pos : binding.blockStates.keySet()) {
                var routes = binding.blockRoutes.getOrDefault(pos, Set.of());
                blockRoutes.computeIfAbsent(pos, ignored -> new HashSet<>()).addAll(routes);
                blockRules.computeIfAbsent(pos, ignored -> new ArrayList<>()).addAll(binding.rules.stream().filter(r -> routes.contains(r.path().route)).toList());
            }
            binding.curves.forEach((key, source) -> curveRules.computeIfAbsent(key, ignored -> new ArrayList<>())
                .addAll(binding.rules.stream().filter(r -> owns(r.path().route, key)).toList()));
        }
        for (var entry : blockRules.entrySet()) {
            BlockPos pos = entry.getKey(); var block = input.blocks.get(pos);
            var rules = ordered(entry.getValue()).stream().filter(r -> {
                double distance = r.path().project(block.center).distance();
                return distance >= r.from() - 2 && distance <= r.to() + 2;
            }).toList();
            List<FlangeCut> cuts = new ArrayList<>(frog.cuts().stream().filter(c -> c.bounds().intersects(new AABB(pos).inflate(2)))
                .filter(c->!c.sourceRoutes().containsAll(blockRoutes.get(pos))).toList());
            for (var join : joins.entrySet()) if (blockRoutes.get(pos).contains(join.getKey()))
                cuts.addAll(join.getValue().stream().filter(c -> c.bounds().intersects(new AABB(pos).inflate(2))).toList());
            if (rules.isEmpty() && cuts.isEmpty() && !sleeperPlan.near(new AABB(pos).inflate(2))) continue;
            var steel = steelRules(blockRoutes.get(pos)); BladeMesh remainder = new BladeMesh();
            if (!block.axes.isEmpty()) {
                for (Matrix4f transform : block.axes) {
                    var forward = transform.transformDirection(new org.joml.Vector3f(1, 0, 0));
                    Vec3 direction = new Vec3(forward.x, forward.y, forward.z).normalize();
                    var axisRules = rules.stream().filter(r -> Math.abs(r.path().route.project(block.center).forward().dot(direction)) > 0.999).toList();
                    List<List<BladeMesh.Vertex>> polygons = new ArrayList<>();
                    var world=block.quads.stream().map(q->BladeMesh.read(q,transform,Vec3.atLowerCornerOf(pos))).toList();
                    var removed=SleeperGeometry.removed(world,steel,sleeperPlan,direction);
                    for (int index=0;index<block.quads.size();index++) {
                        if(removed.contains(index))continue;
                        var quad=block.quads.get(index);var polygon = world.get(index);
                        if (quad.isTinted() || steel.stream().noneMatch(r -> r.matches(polygon))) remainder.addStatic(polygon);
                        else polygons.add(polygon);
                    }
                    var axisRoutes=blockRoutes.get(pos).stream().filter(r->Math.abs(r.project(block.center).forward().dot(direction))>.999).toList();
                    var axisCuts=cuts.stream().filter(c->axisRoutes.isEmpty()||!c.sourceRoutes().containsAll(axisRoutes)).toList();
                    RailRule.partitionSolid(polygons, axisRules, axisCuts, remainder).forEach(remainder::addStatic);
                }
                scene.flexi.add(pos); scene.staticParts.add(new StaticPart(new AABB(pos).inflate(3), remainder));
            } else {
                var removed=SleeperGeometry.removed(block.quads.stream().map(q->BladeMesh.read(q,null,Vec3.atLowerCornerOf(pos))).toList(),steel,sleeperPlan);
                Set<List<Integer>> sleeperFaces=new HashSet<>();removed.forEach(i->sleeperFaces.add(SleeperGeometry.key(block.quads.get(i))));
                var mask = new BladeBlockMask(pos, rules, steel, cuts,Set.copyOf(sleeperFaces)); mask.filter(block.quads, remainder); scene.blocks.put(pos, mask);
                if (!remainder.isEmpty()) scene.staticParts.add(new StaticPart(new AABB(pos).inflate(3), remainder));
            }
        }
        for (var entry : curveRules.entrySet()) {
            var curve = input.curves.get(entry.getKey()); var rules = ordered(entry.getValue());
            // A flange channel belongs beside its source rail. Its short prism
            // must never nibble that curved rail's own head/foot at sample joins.
            List<FlangeCut> cuts = new ArrayList<>(frog.cuts().stream().filter(c -> c.bounds().intersects(curve.bounds))
                .filter(c->c.sourceRoutes().stream().noneMatch(r->owns(r,entry.getKey()))).toList());
            for (var join : joins.entrySet()) if (owns(join.getKey(), entry.getKey()))
                cuts.addAll(join.getValue().stream().filter(c -> c.bounds().intersects(curve.bounds)).toList());
            BitSet[] hidden = {new BitSet(), new BitSet()}; BladeMesh remainder = new BladeMesh();
            for (var rail : curve.rails) {
                Vec3 center = rail.start.lerp(rail.end, 0.5);
                List<RailRule> local = rules.stream().filter(r -> {
                    var f = r.path().project(center);
                    return f.distance() >= r.from() - 1 && f.distance() <= r.to() + 1
                        && Math.abs(center.subtract(f.center()).dot(f.right()) - r.path().side * r.path().route.gaugeHalf) < 0.4;
                }).toList();
                if (local.isEmpty() && cuts.isEmpty()) continue;
                var polygons = rail.quads.stream().map(q -> BladeMesh.read(q, rail.transform, curve.origin)).toList();
                if (polygons.isEmpty()) continue;
                AABB box = meshBounds(polygons); var nearby = cuts.stream().filter(c -> c.bounds().intersects(box)).toList();
                if (local.isEmpty() && nearby.isEmpty()) continue;
                // Create intentionally overlaps neighbouring segment models. Give replacements a
                // single shared section boundary so cuts do not expose stacked end faces.
                List<List<BladeMesh.Vertex>> trimmed = new ArrayList<>();
                for (var p : polygons) {
                    var clipped = BladeMesh.clip(p, v -> v.position().subtract(rail.start).dot(rail.startForward), true);
                    clipped = BladeMesh.clip(clipped, v -> v.position().subtract(rail.end).dot(rail.endForward), false);
                    if (!clipped.isEmpty()) trimmed.add(clipped);
                }
                if (trimmed.isEmpty()) continue;
                hidden[rail.side].set(rail.index);
                RailRule.partitionSolid(trimmed, local, nearby, remainder).forEach(remainder::addStatic);
            }
            BitSet ties=new BitSet();for(var tie:curve.ties){boolean duplicate=false;
                for(var b:bindings)for(int i=0;i<b.routes.length;i++)if(b.sharedLead(i)&&owns(b.routes[i],entry.getKey())){var f=b.routes[i].project(tie.center);if(f.distance()<b.bladeStart-.05)duplicate=true;}
                if(duplicate||sleeperPlan.contains(tie.center))ties.set(tie.index);}
            if (hidden[0].isEmpty() && hidden[1].isEmpty() && ties.isEmpty()) continue;
            scene.curves.put(entry.getKey(), new TurnoutBinding.CurveMask(curve.source.curve(), hidden, curve.source.owner(),ties));
            scene.staticParts.add(new StaticPart(curve.bounds.inflate(3), remainder));
        }
        return scene;
    }
    private static List<List<BladeMesh.Vertex>> trimToRunningSteel(List<List<BladeMesh.Vertex>> polygons,
            TurnoutBinding owner,Map<RailRoute,List<FlangeCut>> joins) {
        if(polygons.isEmpty())return polygons;
        var bounds=meshBounds(polygons);
        var cuts=Arrays.stream(owner.routes).flatMap(route->joins.getOrDefault(route,List.of()).stream())
            .filter(c->c.bounds().intersects(bounds)).distinct().toList();
        return GuardMesh.trimAttachment(polygons,cuts);
    }
    private static Map<RailRoute, List<FlangeCut>> captureJoins(Prepared input, List<FrogGeometry.Join> joins, List<FlangeCut> channels) {
        Map<RailRoute,List<FlangeCut>> result=new IdentityHashMap<>();
        Set<RailRoute> fullWidthRoutes = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var binding : input.bindings) if (binding.plan.modelWidth()) Collections.addAll(fullWidthRoutes,binding.routes);
        for(var join:joins){
            boolean fullWidth=fullWidthRoutes.contains(join.owner().route()) || fullWidthRoutes.contains(join.target().route())
                || input.bindings.stream().filter(b->b.plan.modelWidth()).flatMap(b->Arrays.stream(b.routes))
                    .anyMatch(r->r.spans.stream().anyMatch(span->join.owner().route().spans.stream().anyMatch(s->
                        s.edge()==span.edge() || s.edge().node1==span.edge().node2 && s.edge().node2==span.edge().node1)));
            var stockRules = fullWidth ? input.bindings.stream().flatMap(b -> b.rules.stream())
                .filter(r -> r.path().route == join.owner().route() || join.owner().route().spans.stream()
                    .anyMatch(s -> s.edge().isTurn() && owns(r.path().route,TurnoutBinding.CurveKey.of(s.edge().getTurn()))))
                .toList() : List.<RailRule>of();
            List<FlangeCut> volumes=result.computeIfAbsent(join.target().route(),r->new ArrayList<>());
            for(var entry:input.curves.entrySet()){
                if(!owns(join.owner().route(),entry.getKey())||owns(join.target().route(),entry.getKey()))continue;
                var curve=entry.getValue();
                for(var rail:curve.rails){
                    Vec3 center=rail.start.lerp(rail.end,.5);var frame=join.owner().route().project(center);
                    if(Math.abs(frame.distance()-join.distance())>join.extent()+1
                        ||Math.abs(center.subtract(frame.center()).dot(frame.right())-join.side()*join.owner().gaugeHalf())>.2)continue;
                    var solids = RailSolid.modelVolumes(rail.quads,rail.transform,curve.origin,fullWidth);
                    if (fullWidth && !solids.isEmpty()) {
                        var faces = rail.quads.stream().map(q -> BladeMesh.read(q,rail.transform,curve.origin)).toList();
                        var applicable = channels.stream().filter(c -> c.sourceRoutes().stream().noneMatch(r -> owns(r,entry.getKey()))).toList();
                        var ownRules = stockRules.stream().filter(r -> owns(r.path().route,entry.getKey())).toList();
                        solids = RailSolid.retainedHead(faces,solids.getFirst(),ownRules,applicable);
                    }
                    for (var solid : solids) volumes.add(solid.protecting(join.movingRoutes()));
                }
            }
            for(var entry:input.blocks.entrySet()){
                boolean owner=input.bindings.stream().anyMatch(b->b.blockRoutes.getOrDefault(entry.getKey(),Set.of()).contains(join.owner().route()));
                boolean target=input.bindings.stream().anyMatch(b->b.blockRoutes.getOrDefault(entry.getKey(),Set.of()).contains(join.target().route()));
                if(!owner||target)continue;
                var block=entry.getValue();var f=join.owner().route().project(block.center);
                if(Math.abs(f.distance()-join.distance())>join.extent()+2)continue;
                var rule=new RailRule(new BladePath(join.owner().route(),null,join.owner().limit(),join.side(),join.owner().width(),0,.2),0,join.owner().limit(),null,false,List.of());
                List<Matrix4f> transforms=block.axes.isEmpty()?Collections.singletonList(null):block.axes;
                for(var transform:transforms){
                    var polygons=block.quads.stream().filter(q->!q.isTinted()).map(q->BladeMesh.read(q,transform,Vec3.atLowerCornerOf(block.pos)))
                        .filter(rule::matches).toList();
                    var solids = RailSolid.worldVolumes(polygons,f.center(),f.forward(),f.right(),f.up(),fullWidth);
                    if (fullWidth && !solids.isEmpty()) {
                        var applicable = channels.stream().filter(c -> !c.sourceRoutes().contains(join.owner().route())).toList();
                        solids = RailSolid.retainedHead(polygons,solids.getFirst(),stockRules,applicable);
                    }
                    for (var solid : solids) volumes.add(solid.protecting(join.movingRoutes()));
                }
            }
        }
        result.replaceAll((r,cuts)->new ArrayList<>(new LinkedHashSet<>(cuts)));
        return result;
    }
    private static List<RailRule> ordered(List<RailRule> rules) { return rules.stream().distinct().sorted(Comparator.comparing(r -> !r.deform())).toList(); }
    static boolean owns(RailRoute route, TurnoutBinding.CurveKey key) {
        return route.spans.stream().anyMatch(s -> s.edge().isTurn() && TurnoutBinding.CurveKey.of(s.edge().getTurn()).equals(key));
    }
    private static List<RailRule> steelRules(Collection<RailRoute> routes) {
        List<RailRule> result = new ArrayList<>();
        for (var route : routes) for (int side : new int[] {-1, 1})
            result.add(new RailRule(new BladePath(route, null, route.length, side, 0.3, 0, 0.2), 0, route.length, null, false, List.of()));
        return result;
    }
    static AABB meshBounds(List<List<BladeMesh.Vertex>> polygons) {
        Vec3 first = polygons.getFirst().getFirst().position(); AABB box = new AABB(first, first);
        for (var polygon : polygons) for (var v : polygon) box = box.minmax(new AABB(v.position(), v.position()));
        return box.inflate(0.0001);
    }
}
