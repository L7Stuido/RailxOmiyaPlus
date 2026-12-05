package com.omiyaplus.railx.switches.client;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.omiyaplus.railx.config.TurnoutConfig;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import com.omiyaplus.railx.switches.*;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One oriented pair in a possibly compound turnout; resources may be shared by both ends. */
public final class TurnoutBinding {
    public final String id;
    public final TrackGraph graph;
    public final TrackNode junction;
    public final TrackEdge[] edges;
    public final RailRoute[] routes;
    public final BladePath[] paths;
    public final BladeMesh[] meshes = {new BladeMesh(), new BladeMesh()};
    List<PointMachine> pointMachines;
    public final BladeMesh details = new BladeMesh();
    public final List<RailRule> rules = new ArrayList<>();
    public final Map<BlockPos, BlockState> blockStates = new HashMap<>();
    public final Map<BlockPos, Set<RailRoute>> blockRoutes = new HashMap<>();
    public final Map<RailRoute, Double> surveyed = new IdentityHashMap<>();
    public final Map<BlockPos, com.lhwdev.minecraft.railx.flexiTrack.FlexiState> flexiStates = new HashMap<>();
    public final Map<BlockPos, Vec3> flexiOffsets = new HashMap<>();
    public final Map<CurveKey, CurveMask> curves = new LinkedHashMap<>();
    // Attached to client playback when the completed scene is installed; never changed by the worker.
    public BladeAnimation animation;
    public final String nodeId, firstEdgeId, secondEdgeId;
    public final double totalLength;
    public final AABB bounds;
    public boolean conflict;
    public final boolean crossingOnly;
    public final TurnoutStyle style;
    public final GuardPlan plan;
    public final double bladeStart;
    final CrossingSurvey.Edge crossingSource;
    private final List<Object> settings;

    /** Private geometry buffers for a background rebuild; the published scene remains immutable. */
    TurnoutBinding(TurnoutBinding source) {
        id = source.id; graph = source.graph; junction = source.junction; edges = source.edges;
        routes = source.routes; paths = source.paths.clone(); animation = source.animation; totalLength = source.totalLength;
        bounds = source.bounds; settings = source.settings; conflict = source.conflict; crossingOnly = source.crossingOnly;style=source.style; plan=source.plan;
        nodeId=source.nodeId; firstEdgeId=source.firstEdgeId; secondEdgeId=source.secondEdgeId;bladeStart=source.bladeStart;crossingSource=source.crossingSource;
        blockStates.putAll(source.blockStates); blockRoutes.putAll(source.blockRoutes); surveyed.putAll(source.surveyed);
        flexiStates.putAll(source.flexiStates); flexiOffsets.putAll(source.flexiOffsets); curves.putAll(source.curves);
    }

    private TurnoutBinding(TurnoutTopology.Fork fork, RailRoute[] routes, TurnoutDimensions dimensions, double width, int selected) {
        id = fork.id(); graph = fork.graph(); junction = fork.node();
        nodeId=TurnoutIds.node(junction.getLocation()); firstEdgeId=TurnoutIds.edge(fork.first()); secondEdgeId=TurnoutIds.edge(fork.second());
        crossingOnly = false;
        crossingSource=null;
        plan=com.omiyaplus.railx.network.GuardPlanPackets.client(nodeId);
        style=TurnoutStyleInbox.style(TurnoutIds.node(junction.getLocation()));
        bladeStart=Math.max(0,SlipRegistry.toe(junction.getLocation().getDimension().location().toString(),nodeId,true));
        edges = new TrackEdge[] {fork.first(), fork.second()}; this.routes = routes;
        settings = settings();
        if (selected < 0) selected = routes[0].at(0).forward().dot(routes[0].at(dimensions.bladeLength()).forward())
            >= routes[1].at(0).forward().dot(routes[1].at(dimensions.bladeLength()).forward()) ? 0 : 1;
        animation = new BladeAnimation(selected);
        totalLength = dimensions.totalLength();
        paths = new BladePath[2];
        AABB box = new AABB(routes[0].at(0).center(), routes[0].at(0).center());
        for (int i = 0; i < 2; i++) {
            paths[i] = new BladePath(routes[i], routes[1 - i], dimensions.bladeLength(), dimensions.side() * (i == 0 ? 1 : -1),
                width, TurnoutConfig.FLANGEWAY.get(), TurnoutConfig.THROW.get(),bladeStart);
            for (double d = 0; d <= routes[i].length + 0.5; d += 0.5) box = box.minmax(new AABB(routes[i].at(Math.min(d, routes[i].length)).center(), routes[i].at(Math.min(d, routes[i].length)).center()));
        }
        bounds = box.inflate(3);
    }
    private TurnoutBinding(String id, TrackGraph graph, TrackEdge edge, RailRoute route, double width,CrossingSurvey.Edge source) {
        this.id = id; this.graph = graph; junction = edge.node1; crossingOnly = true;
        crossingSource=source;
        nodeId=TurnoutIds.node(junction.getLocation()); firstEdgeId=secondEdgeId="";
        style=TurnoutStyle.NORMAL; plan=GuardPlan.DEFAULT;
        bladeStart=0;
        edges = new TrackEdge[] {edge}; routes = new RailRoute[] {route};
        paths = new BladePath[] {new BladePath(route, null, 0, 0, width, TurnoutConfig.FLANGEWAY.get(), TurnoutConfig.THROW.get())};
        totalLength = route.length; animation = new BladeAnimation(0); settings = settings();
        AABB box = new AABB(route.at(0).center(), route.at(0).center());
        for (double d = 0; d <= route.length; d += 0.5) box = box.minmax(new AABB(route.at(d).center(), route.at(d).center()));
        bounds = box.inflate(3);
    }
    static TurnoutBinding crossing(Level level, CrossingSurvey.Edge source) {
        var edge = source.edge();
        var adjacent = source.graph().getConnectionsFrom(edge.node1);
        if (adjacent == null || adjacent.get(edge.node2) != edge) return null;
        double width = railHalfWidth(edge.getTrackMaterial());
        if (width < .025 || width > .3) return null;
        RailRoute route;
        try { route = RailRoute.section(source.graph(), edge, source.from(), source.to()); }
        catch (IllegalArgumentException e) { return null; }
        var result = new TurnoutBinding(source.id(), source.graph(), edge, route, width,source);
        return result.collectSources(level, route) && result.surveyed.get(route) >= route.length - .1 ? result : null;
    }
    public static TurnoutBinding create(Level level, TurnoutTopology.Fork fork, int selected) {
        for (var e : List.of(fork.first(), fork.second()))
            if (e.isInterDimensional() || !TrackGauge.supported(e.getTrackMaterial())) return null;
        RailRoute[] routes;
        double toe=SlipRegistry.toe(fork.node().getLocation().getDimension().location().toString(),TurnoutIds.node(fork.node().getLocation()),true);
        double survey=toe<0?TurnoutConfig.LENGTH.get():256;
        try { routes = new RailRoute[] {new RailRoute(fork.graph(), fork.first(), survey), new RailRoute(fork.graph(), fork.second(), survey)}; }
        catch (IllegalArgumentException e) { return null; }
        double width = Math.max(railHalfWidth(fork.first().getTrackMaterial()), railHalfWidth(fork.second().getTrackMaterial()));
        if (width < 0.025 || width > 0.3) return null;
        TurnoutDimensions dimensions;
        if(toe>=0){
            double[] opposite=new double[2];
            for(int i=0;i<2;i++){
                var end=routes[i].spans.getLast().edge().node2.getLocation();
                opposite[i]=SlipRegistry.toe(end.getDimension().location().toString(),TurnoutIds.node(end),true);
                if(opposite[i]<0)return null; // Wait for the complete four-end layout.
            }
            dimensions=TurnoutDimensions.doubleSlip(routes[0],routes[1],toe,opposite[0],opposite[1],width,TurnoutConfig.FLANGEWAY.get());
            if(dimensions==null){
                double head=Math.max(railHeadHalfWidth(fork.first().getTrackMaterial()),railHeadHalfWidth(fork.second().getTrackMaterial()));
                dimensions=TurnoutDimensions.fitProfile(routes[0],routes[1],toe,opposite[0],opposite[1],width,head,TurnoutConfig.FLANGEWAY.get());
            }
        }else dimensions = TurnoutDimensions.solve(routes[0], routes[1], width, TurnoutConfig.FLANGEWAY.get(), TurnoutConfig.RATIO.get());
        if (dimensions == null) return null;
        var result = new TurnoutBinding(fork, routes, dimensions, width, selected);
        for (var route : routes) if (!result.collectSources(level, route)) return null;
        return result;
    }
    public void resetGeometry() {
        rules.clear(); details.clear();
        if (crossingOnly) return;
        for (int i = 0; i < 2; i++) {
            meshes[i].clear();
            rules.add(new RailRule(paths[i], paths[i].start, paths[i].start+paths[i].length, meshes[i], true, List.of()));
            if (paths[i].start > bladeStart) {
                rules.add(new RailRule(paths[i], bladeStart, paths[i].start, null, false, List.of(), true));
            }
            if(sharedLead(i))for(int side:new int[]{-1,1})rules.add(new RailRule(new BladePath(routes[i],null,bladeStart,side,paths[i].halfWidth,paths[i].gap,paths[i].throwDistance),0,bladeStart,null,false,List.of(),true));
        }
    }
    boolean sharedLead(int branch){return bladeStart>0&&routes[branch].spans.stream().anyMatch(s->s.edge().isTurn()&&SlipRegistry.curve(s.edge().getTurn())!=null&&SlipRegistry.curve(s.edge().getTurn()).sharedLead);}
    private static double railHalfWidth(TrackMaterial material) {
        double width = 0;
        for (var model : List.of(material.getModelHolder().leftSegment(), material.getModelHolder().rightSegment()))
            for (var quad : BladeMesh.quads(model.get(), null))
                for (var vertex : BladeMesh.read(quad, null, Vec3.ZERO)) width = Math.max(width, Math.abs(vertex.position().x));
        return width;
    }
    private static double railHeadHalfWidth(TrackMaterial material) {
        double width=0;
        for(var model:List.of(material.getModelHolder().leftSegment(),material.getModelHolder().rightSegment())){
            var vertices=BladeMesh.quads(model.get(),null).stream().flatMap(q->BladeMesh.read(q,null,Vec3.ZERO).stream()).toList();
            var heights=vertices.stream().mapToDouble(v->v.position().y).summaryStatistics();
            double head=heights.getMax()-(heights.getMax()-heights.getMin())*.25;
            for(var v:vertices)if(v.position().y>=head)width=Math.max(width,Math.abs(v.position().x));
        }
        return width;
    }
    private boolean collectSources(Level level, RailRoute route) {
        double covered = 0;
        survey:
        for (var span : route.spans) {
            if(!style.detailed()&&span.start()>paths[0].start+paths[0].length+.5)break;
            var edge = span.edge();
            if (edge.isTurn()) {
                BezierConnection c = edge.getTurn();
                var primary = c.isPrimary() ? c : c.secondary();
                BlockPos owner = primary.bePositions.getFirst(), other = primary.bePositions.getSecond();
                if (!level.hasChunkAt(owner) || !level.hasChunkAt(other)
                    || !(level.getBlockEntity(owner) instanceof TrackBlockEntity be)
                    || !(level.getBlockEntity(other) instanceof TrackBlockEntity)) break;
                var actual = be.getConnections().get(other);
                if (actual == null || !actual.isPrimary() || !actual.equalsSansMaterial(primary)) break;
                curves.put(CurveKey.of(actual), new CurveMask(actual, new BitSet[] {new BitSet(), new BitSet()}, be));
            } else {
                Set<BlockPos> scanned = new HashSet<>();
                for (double d = span.start(); d <= Math.min(span.end(),style.detailed()?span.end():paths[0].start+paths[0].length)+.5; d += 0.5) {
                    Vec3 point = route.at(Math.min(d, span.end())).center();
                    if (!level.hasChunkAt(BlockPos.containing(point))) break survey;
                    BlockPos near = BlockPos.containing(point);
                    for (BlockPos mutable : BlockPos.betweenClosed(near.offset(-2, -2, -2), near.offset(2, 1, 2))) {
                        BlockPos pos = mutable.immutable();
                        if (!scanned.add(pos) || !level.hasChunkAt(pos)) continue;
                        BlockState state = level.getBlockState(pos);
                        if (!(state.getBlock() instanceof ITrackBlock track)) continue;
                        Vec3 center = Vec3.atBottomCenterOf(pos).add(0, track.getElevationAtCenter(level, pos, state), 0);
                        if (level.getBlockEntity(pos) instanceof FlexiTrackBlockEntity flexi) {
                            center = flexi.getBlock().getTrackBase(level, pos, state);
                            var f = route.project(center);
                            if (Math.abs(center.subtract(f.center()).dot(f.right())) > 0.15 || Math.abs(center.subtract(f.center()).dot(f.up())) > 0.15) continue;
                            flexiStates.put(pos, flexi.getState()); flexiOffsets.put(pos, FlexiTrackOffset.visual(flexi));
                        } else {
                            var f = route.project(center);
                            if (Math.abs(center.subtract(f.center()).dot(f.right())) > 0.15 || Math.abs(center.subtract(f.center()).dot(f.up())) > 0.15) continue;
                        }
                        blockStates.put(pos, state);
                        blockRoutes.computeIfAbsent(pos, ignored -> Collections.newSetFromMap(new IdentityHashMap<>())).add(route);
                    }
                    covered = Math.min(d, span.end());
                }
            }
            covered = span.end();
        }
        surveyed.put(route, covered);
        return covered >= paths[0].start+paths[0].length;
    }
    private static List<Object> settings() {
        return List.of(TurnoutConfig.LENGTH.get(), TurnoutConfig.RATIO.get(), TurnoutConfig.THROW.get(), TurnoutConfig.FLANGEWAY.get(), TurnoutConfig.FROGS.get(), TurnoutConfig.GUARD_JOIN_DISTANCE.get());
    }
    public boolean valid(Level level) {
        if (!crossingOnly && !plan.equals(com.omiyaplus.railx.network.GuardPlanPackets.client(nodeId))) return false;
        if(!crossingOnly&&style!=TurnoutStyleInbox.style(TurnoutIds.node(junction.getLocation())))return false;
        if(!crossingOnly&&Math.abs(bladeStart-Math.max(0,SlipRegistry.toe(junction.getLocation().getDimension().location().toString(),nodeId,true)))>1e-7)return false;
        if (!settings.equals(settings()) || Arrays.stream(routes).anyMatch(r -> !r.valid(graph))) return false;
        for (var entry : blockStates.entrySet()) {
            if (!level.hasChunkAt(entry.getKey()) || level.getBlockState(entry.getKey()) != entry.getValue()) return false;
            if (flexiStates.containsKey(entry.getKey()) && (!(level.getBlockEntity(entry.getKey()) instanceof FlexiTrackBlockEntity be)
                || !sameShape(be.getState(), flexiStates.get(entry.getKey())) || !FlexiTrackOffset.visual(be).equals(flexiOffsets.get(entry.getKey())))) return false;
        }
        for (var mask : curves.values()) {
            var c = mask.curve;
            if (!level.hasChunkAt(c.bePositions.getFirst()) || !level.hasChunkAt(c.bePositions.getSecond())
                || level.getBlockEntity(c.bePositions.getFirst()) != mask.owner
                || mask.owner.getConnections().get(c.bePositions.getSecond()) != c) return false;
        }
        return true;
    }
    private static boolean sameShape(com.lhwdev.minecraft.railx.flexiTrack.FlexiState a, com.lhwdev.minecraft.railx.flexiTrack.FlexiState b) {
        return a == b || a.write().equals(b.write());
    }
    /** A session snapshot must not keep unloaded block entities (and their world) alive. */
    TurnoutBinding detachedGeometry() {
        var copy=new TurnoutBinding(this);
        for(int i=0;i<meshes.length;i++)copy.meshes[i].shareFrom(meshes[i]);
        copy.details.shareFrom(details);
        copy.curves.replaceAll((key,mask)->new CurveMask(mask.curve(),mask.hidden(),null,mask.ties()));
        return copy;
    }
    /** Revalidate values, then bind the cached masks to the newly loaded block entities. */
    TurnoutBinding restoreGeometry(Level level) {
        if (!crossingOnly && !plan.equals(com.omiyaplus.railx.network.GuardPlanPackets.client(nodeId))) return null;
        if(!crossingOnly&&(style!=TurnoutStyleInbox.style(nodeId)
            ||Math.abs(bladeStart-Math.max(0,SlipRegistry.toe(level.dimension().location().toString(),nodeId,true)))>1e-7))return null;
        if(!settings.equals(settings())||Arrays.stream(routes).anyMatch(r->!r.valid(graph)))return null;
        if(!crossingOnly&&TurnoutTopology.forks(graph,junction).stream().noneMatch(f->f.id().equals(id)&&f.first()==edges[0]&&f.second()==edges[1]))return null;
        Map<CurveKey,CurveMask> loadedCurves=new LinkedHashMap<>();Map<BlockPos,com.lhwdev.minecraft.railx.flexiTrack.FlexiState> loadedFlexi=new HashMap<>();
        for(var entry:blockStates.entrySet()){
            var pos=entry.getKey();if(!level.hasChunkAt(pos)||level.getBlockState(pos)!=entry.getValue())return null;
            if(flexiStates.containsKey(pos)){
                if(!(level.getBlockEntity(pos) instanceof FlexiTrackBlockEntity be)
                    ||!sameShape(be.getState(), flexiStates.get(pos))||!FlexiTrackOffset.visual(be).equals(flexiOffsets.get(pos)))return null;
                loadedFlexi.put(pos,be.getState());
            }
        }
        for(var entry:curves.entrySet()){
            var key=entry.getKey();var old=entry.getValue();
            if(!level.hasChunkAt(key.owner())||!level.hasChunkAt(key.other())
                ||!(level.getBlockEntity(key.owner()) instanceof TrackBlockEntity be)
                ||!(level.getBlockEntity(key.other()) instanceof TrackBlockEntity))return null;
            var actual=be.getConnections().get(key.other());
            if(actual==null||actual.getMaterial()!=old.curve().getMaterial()||!old.curve().equalsSansMaterial(actual))return null;
            loadedCurves.put(key,new CurveMask(actual,old.hidden(),be,old.ties()));
        }
        var copy=detachedGeometry();copy.curves.putAll(loadedCurves);copy.flexiStates.putAll(loadedFlexi);
        return copy;
    }
    public record CurveKey(BlockPos owner, BlockPos other) {
        public static CurveKey of(BezierConnection curve) {
            return curve.isPrimary() ? new CurveKey(curve.bePositions.getFirst(), curve.bePositions.getSecond())
                : new CurveKey(curve.bePositions.getSecond(), curve.bePositions.getFirst());
        }
    }
    public record CurveMask(BezierConnection curve, BitSet[] hidden, TrackBlockEntity owner,BitSet ties) {
        public CurveMask(BezierConnection curve,BitSet[] hidden,TrackBlockEntity owner){this(curve,hidden,owner,new BitSet());}
        public boolean hidesTie(BezierConnection candidate,int index){
            if(curve!=candidate&&!curve.equalsSansMaterial(candidate))return false;
            return ties.get(curve.bePositions.getFirst().equals(candidate.bePositions.getFirst())?index:curve.getSegmentCount()-index+1);
        }
        public boolean hides(BezierConnection candidate, int index, boolean first) {
            if (curve != candidate && !curve.equalsSansMaterial(candidate)) return false;
            boolean reversed = !curve.bePositions.getFirst().equals(candidate.bePositions.getFirst());
            return hidden[(first ^ reversed) ? 0 : 1].get(reversed ? curve.getSegmentCount() - index + 1 : index);
        }
    }
}
