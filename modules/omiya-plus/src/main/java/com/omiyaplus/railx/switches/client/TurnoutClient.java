package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.config.TurnoutConfig;
import com.omiyaplus.railx.switches.*;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.BezierConnection;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.joml.Matrix4f;
import java.util.*;
import java.util.concurrent.*;

/** Budgeted topology discovery on ticks; rendering only consumes cached local geometry. */
@EventBusSubscriber(modid = RailxOmiyaPlus.MOD_ID, value = Dist.CLIENT)
public final class TurnoutClient {
    private static ClientLevel level;
    private static volatile boolean reload;
    private static final Map<String, Entry> entries = new LinkedHashMap<>();
    private static final Map<Object, VisualRails> VISUALS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<Object, VisualBlocks> FLEXI_VISUALS = Collections.synchronizedMap(new IdentityHashMap<>());
    private static volatile TurnoutScene scene = new TurnoutScene();
    private static List<TurnoutBinding> active = List.of();
    private static final TurnoutPlayback PLAYBACK = new TurnoutPlayback();
    private static TurnoutStateInbox.Snapshot playbackSnapshot;
    private static Iterator<TrackGraph> graphs = Collections.emptyIterator();
    private static Iterator<TrackNodeLocation> nodes = Collections.emptyIterator();
    private static TrackGraph scanningGraph;
    private static boolean scanning, dirty;
    private static long round, nextScan, nextPublish;
    private static long lastGeometryBuild = -20;
    private static final ExecutorService GEOMETRY = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "OmiyaPlus-turnout-geometry"); thread.setDaemon(true); thread.setPriority(Thread.NORM_PRIORITY - 1); return thread;
    });
    private static final TurnoutGeometryCache CACHE=new TurnoutGeometryCache(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("cache/railxomiyaplus/turnouts"));
    private static final TurnoutWarmCache WARM=new TurnoutWarmCache();
    private static String cacheContext="";
    private record Built(TurnoutScene scene, List<TurnoutBinding> bindings, int rejected, double millis) {}
    private static TurnoutScene.Prepared preparing;
    private static CompletableFuture<Built> building;
    private static List<TurnoutBinding> buildOrigins = List.of();
    private static double buildMillis, captureMaxMillis;
    private static double bindMaxMillis;
    private static int validated;
    private static int rejectedModels;
    private static CrossingSurvey surveying, detecting;
    private static final Map<String, CrossingEntry> crossings = new LinkedHashMap<>();
    private static long styleRevision=-1;
    private static Vec3 lastArea;
    private static long guardRevision;
    private static long layoutRevision=-1;
    private static boolean detailedRendering;
    private static boolean detailed(){return detailedRendering;}

    private TurnoutClient() {}
    @SubscribeEvent public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("omiyaplus").then(Commands.literal("turnouts").executes(context -> {
            long conflicts = active.stream().filter(b -> b.conflict).count();
            context.getSource().sendSuccess(() -> Component.literal("OmiyaPlus: " + active.stream().filter(b -> !b.crossingOnly).count() + " blade pairs / " + entries.size()
                + " discovered; frogs=" + scene.frogs + "; conflicts=" + conflicts + "; unsupported models=" + rejectedModels
                + "; independent crossing tracks=" + crossings.size()
                + "; diamonds=" + scene.diamonds + "; guard joins to blades=" + scene.attachments + "; turnout sleepers=" + scene.sleepers
                + "; server sync=" + !TurnoutStateInbox.get().dimension().isEmpty()
                + "; cache hits="+CACHE.hits+" (disk="+CACHE.diskHits+"); component builds="+CACHE.misses+"; cache MiB="+(CACHE.storedBytes/1048576)+"; cache rejected="+CACHE.invalid
                + "; immediate restores="+WARM.hits+"; ready cache MiB="+(WARM.bytes()/1048576)
                + String.format(Locale.ROOT, "; build=%.1fms(worker), capture max=%.1fms, bind max=%.1fms; pending=%s", buildMillis, captureMaxMillis, bindMaxMillis, preparing != null || building != null)), false);
            return active.size();
        }).then(Commands.literal("details").executes(context -> {
            entries.values().stream().limit(16).forEach(e -> context.getSource().sendSuccess(() -> Component.literal(
                TurnoutIds.node(e.fork.node().getLocation()) + ": " + (e.binding == null ? "waiting for loaded track / compatible geometry"
                : String.format(java.util.Locale.ROOT, "blade %.2fm / turnout %.2fm%s", e.binding.paths[0].length, e.binding.totalLength, e.binding.conflict ? " [ROUTE CONFLICT]" : ""))), false));
            return entries.size();
        }))));
    }
    public static BladeBlockMask blockMask(BlockPos pos) { return scene.blocks.get(pos); }
    /** Value-box rendering uses the already discovered local set. */
    public static TurnoutEndpoints.End endpoint(BlockPos pos){
        if(level==null)return null;
        var state=level.getBlockState(pos);if(!(state.getBlock() instanceof com.simibubi.create.content.trains.track.ITrackBlock track))return null;
        Vec3 center=Vec3.atBottomCenterOf(pos).add(0,track.getElevationAtCenter(level,pos,state),0);
        if(state.getBlock() instanceof com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlock flexi)center=flexi.getTrackBase(level,pos,state);
        TurnoutEndpoints.End result=null;double distance=2.26;
        for(var e:entries.values())if(e.fork!=null){double d=e.fork.node().getLocation().getLocation().distanceToSqr(center);
            if(d<distance){distance=d;result=new TurnoutEndpoints.End(e.fork.graph(),e.fork.node());}}
        if(result==null)for(var e:entries.values())if(e.binding!=null&&e.binding.curves.keySet().stream().anyMatch(k->k.owner().equals(pos)||k.other().equals(pos)))
            return new TurnoutEndpoints.End(e.fork.graph(),e.fork.node());
        return result;
    }
    public static List<TurnoutScene.GuardRow> guards(Set<String> nodes) {
        return scene.guardRows.stream().filter(g -> nodes.contains(g.node())).sorted(Comparator.comparing(TurnoutScene.GuardRow::node)
            .thenComparingLong(TurnoutScene.GuardRow::id)).toList();
    }
    public static java.util.function.BiFunction<TurnoutScene.GuardRow,com.omiyaplus.railx.switches.GuardPlan.Edit,TurnoutScene.GuardRow> guardPreview(Set<String> nodes) {
        Map<Long,FrogGeometry.Sketch> sketches=new HashMap<>();
        for(var component:scene.components) if(component.bindings().stream().anyMatch(b->nodes.contains(b.nodeId)))
            sketches.putAll(FrogGeometry.sketches(component.bindings(),TurnoutConfig.GUARD_JOIN_DISTANCE.get()));
        return (row,edit)->{
            var sketch=sketches.get(row.id());
            return sketch==null?row:sketch.preview(row,edit);
        };
    }
    public static List<Vec3> machinePoints(String node,com.omiyaplus.railx.switches.GuardPlan.Machine machine){
        for(var b:active)if(!b.crossingOnly && b.nodeId.equals(node))return PointMachine.plan(b,machine);
        return List.of();
    }
    public static List<List<Vec3>> planRails(Set<String> nodes) {
        List<List<Vec3>> rails = new ArrayList<>();
        for (var b : active) if (!b.crossingOnly && nodes.contains(b.nodeId)) for (var route : b.routes) {
            double length=b.surveyed.getOrDefault(route,route.length);
            for (int side : new int[]{-1,1}) {
                var rail = new ArrayList<Vec3>(); for (double d=0;d<length;d+=.5) rail.add(route.rail(d,side));
                rail.add(route.rail(length,side)); rails.add(rail);
            }
        }
        return rails;
    }
    public static boolean flexiHidden(BlockPos pos) { return scene.flexi.contains(pos); }
    public static void requestReload() { reload = true; }
    public static boolean hidden(BezierConnection curve, int segment, boolean first) {
        var mask = scene.curves.get(TurnoutBinding.CurveKey.of(curve));
        return mask != null && mask.hides(curve, segment, first);
    }
    public static boolean tieHidden(BezierConnection curve,int segment){
        var mask=scene.curves.get(TurnoutBinding.CurveKey.of(curve));return mask!=null&&mask.hidesTie(curve,segment);
    }
    private static void ensureLevel(ClientLevel next) {
        if (level == next) return;
        TurnoutBuffers.clear();
        BladeMesh.clearLightCache();
        WARM.clear(); lastArea=null;
        VISUALS.clear(); FLEXI_VISUALS.clear(); entries.clear();
        crossings.clear(); surveying = detecting = null;
        scene = new TurnoutScene(); active = List.of(); graphs = Collections.emptyIterator(); nodes = Collections.emptyIterator();
        PLAYBACK.clear();
        playbackSnapshot = null;
        scanning = dirty = false; nextScan = nextPublish = 0; lastGeometryBuild = -20; level = next;
        if(next!=null){var mc=Minecraft.getInstance();String world=mc.getSingleplayerServer()!=null?mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toString():mc.getCurrentServer()!=null?mc.getCurrentServer().ip:"local";
            cacheContext=world+"|"+next.dimension().location();}
        preparing = null; if (building != null) building.cancel(false); building = null; buildOrigins = List.of();
        buildMillis = captureMaxMillis = bindMaxMillis = 0;
        styleRevision=-1;detailedRendering=false;
        if (next == null) {com.omiyaplus.railx.network.GuardPlanPackets.clearClient();TurnoutStateInbox.clear();TurnoutStyleInbox.clear();TurnoutLayoutInbox.clear();}
    }
    private static void scan(long now) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (!scanning) {
            if (now < nextScan) return;
            graphs = new ArrayList<>(Create.RAILWAYS.sided(level).trackNetworks.values()).iterator();
            surveying = new CrossingSurvey();
            nodes = Collections.emptyIterator(); scanning = true; round++;
        }
        long deadline = System.nanoTime() + 1_000_000;
        try {
            for (int budget = 0; budget < 128; budget++) {
                if (System.nanoTime() >= deadline) return;
                while (!nodes.hasNext()) {
                    if (!graphs.hasNext()) {
                        scanning = false; nextScan = now + 40;
                        Set<String> removed=new HashSet<>();entries.forEach((id,e)->{if(e.round!=round)removed.add(id);});
                        removed.forEach(entries::remove);if(!removed.isEmpty()){dirty=true;withdraw(removed);}
                        if (detecting == null) { surveying.begin(); detecting = surveying; } surveying = null;
                        return;
                    }
                    scanningGraph = graphs.next(); nodes = scanningGraph.getNodes().iterator();
                }
                var location = nodes.next();
                if (Objects.equals(location.getDimension(), level.dimension()) && TurnoutConfig.FROGS.get() && detailed()) {
                    var scanned = scanningGraph.locateNode(location);
                    if (scanned != null) for (var edge : scanningGraph.getConnectionsFrom(scanned).values()) surveying.offer(scanningGraph, edge, mc.player.position());
                }
                if (!Objects.equals(location.getDimension(), level.dimension()) || location.getLocation().distanceToSqr(mc.player.position()) > 192 * 192
                    || !level.hasChunkAt(BlockPos.containing(location.getLocation()))) continue;
                var node = scanningGraph.locateNode(location);
                if (node == null) continue;
                for (var fork : TurnoutTopology.forks(scanningGraph, node)) {
                    var e = entries.computeIfAbsent(fork.id(), ignored -> new Entry());
                    if (e.fork == null || e.fork.graph() != fork.graph() || e.fork.first() != fork.first() || e.fork.second() != fork.second()) {
                        e.binding = null; e.nextAttempt = 0; dirty = true;
                    }
                    e.fork = fork; e.round = round;
                }
            }
        } catch (ConcurrentModificationException ignored) {
            scanning = false; nextScan = now + 1; // Network graph edit; restart safely on the next tick.
        }
    }
    private static int selected(TurnoutTopology.Fork fork) {
        var snapshot = TurnoutStateInbox.get();
        if (!snapshot.dimension().equals(level.dimension().location().toString())) return -1;
        var state = snapshot.states().get(TurnoutIds.node(fork.node().getLocation()));
        return state == null ? -1 : state.select(TurnoutIds.edge(fork.first()), TurnoutIds.edge(fork.second()));
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        ensureLevel(Minecraft.getInstance().level);
        if (level == null) return;
        long now = level.getGameTime();
        if(layoutRevision!=SlipRegistry.clientRevision){layoutRevision=SlipRegistry.clientRevision;reload=true;
            Set<com.simibubi.create.content.trains.track.TrackBlockEntity> changed=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            for(var center:SlipRegistry.takeClientRefresh(level.dimension().location().toString()))for(var pos:BlockPos.betweenClosed(center.offset(-2,-2,-2),center.offset(2,2,2)))
                if(level.hasChunkAt(pos)&&level.getBlockEntity(pos) instanceof com.simibubi.create.content.trains.track.TrackBlockEntity be)changed.add(be);
            for(var entry:entries.values())if(entry.binding!=null)for(var mask:entry.binding.curves.values()){
                SlipRegistry.attach(mask.curve(),level.dimension().location().toString(),true);
                changed.add(mask.owner());
            }
            for(var be:changed){be.getConnections();be.requestModelDataUpdate();level.sendBlockUpdated(be.getBlockPos(),be.getBlockState(),be.getBlockState(),3);
                if(dev.engine_room.flywheel.api.visualization.VisualizationManager.supportsVisualization(level))dev.engine_room.flywheel.api.visualization.VisualizationManager.get(level).blockEntities().queueUpdate(be);
            }
        }
        if (reload || (!TurnoutConfig.ENABLED.get() && (!entries.isEmpty() || !active.isEmpty()))) {
            WARM.clear();
            reload = false; entries.clear(); scanning = false; nextScan = 0;
            crossings.clear(); surveying = detecting = null;
            preparing = null; if (building != null) building.cancel(false); building = null;
            install(new TurnoutScene(), List.of()); dirty = false;
        }
        if (!TurnoutConfig.ENABLED.get()) return;
        var styles=TurnoutStyleInbox.get();
        if(styles.revision()!=styleRevision&&styles.dimension().equals(level.dimension().location().toString())){
            detailedRendering=styles.styles().values().stream().anyMatch(TurnoutStyle::detailed);
            styleRevision=styles.revision();entries.values().forEach(e->e.nextValidate=0);nextScan=0;scanning=false;
            if(!detailed()){crossings.clear();detecting=surveying=null;}dirty=true;
        }
        if (guardRevision != com.omiyaplus.railx.network.GuardPlanPackets.clientRevision) {
            guardRevision = com.omiyaplus.railx.network.GuardPlanPackets.clientRevision;
            entries.values().forEach(e -> e.nextValidate = 0);
        }
        // Restart a survey based on the previous neighbourhood immediately after a teleport.
        Vec3 camera=Minecraft.getInstance().player == null ? null : Minecraft.getInstance().player.position();
        if (camera != null && (lastArea==null || lastArea.distanceToSqr(camera)>64*64)) {
            lastArea=camera; scanning=false; nextScan=now; surveying=detecting=null;
            var context=cacheContext;
            GEOMETRY.execute(()->CACHE.prefetch(context,camera));
        }
        restoreWarm(now);
        scan(now);
        if (detecting != null && detecting.step()) {
            Set<String> keep = new HashSet<>();
            for (var source : detecting.hits()) {
                keep.add(source.id()); var old = crossings.get(source.id());
                if (old == null || old.source.edge() != source.edge() || old.source.graph() != source.graph()) {
                    crossings.put(source.id(), new CrossingEntry(source)); dirty = true;
                }
            }
            // A survey started before the player returned may contain no hits
            // here. Keep immediate restorations until a fresh survey can see them.
            var removed=crossings.keySet().stream().filter(id->!keep.contains(id)&&crossings.get(id).restoredRound!=round).collect(java.util.stream.Collectors.toSet());
            removed.forEach(crossings::remove);if(!removed.isEmpty()){withdraw(removed);dirty=true;}detecting = null;
        }
        long bindDeadline = System.nanoTime() + 2_000_000;
        long validationDeadline = System.nanoTime() + 1_000_000;
        for (Entry e : entries.values()) {
            if (e.binding != null && now >= e.nextValidate && System.nanoTime() < validationDeadline) {
                e.nextValidate = now + 20;
                if (!e.binding.valid(level) && !refreshComponent(e.binding,now)) { withdraw(Set.of(e.binding.id));e.binding = null; e.nextAttempt = 0; dirty = true; }
            }
            if (System.nanoTime() < bindDeadline && e.binding == null && now >= e.nextAttempt) {
                e.nextAttempt = now + 5;
                long began = System.nanoTime(); e.binding = TurnoutBinding.create(level, e.fork, selected(e.fork));
                bindMaxMillis = Math.max(bindMaxMillis, (System.nanoTime() - began) / 1e6); e.nextValidate = now + 20;
                if (e.binding != null) dirty = true;
            }
        }
        for (var e : crossings.values()) {
            if (e.binding != null && now >= e.nextValidate && System.nanoTime() < validationDeadline) {
                e.nextValidate = now + 40;
                if (!e.binding.valid(level) && !refreshComponent(e.binding,now)) { withdraw(Set.of(e.binding.id));e.binding = null; dirty = true; e.nextAttempt = 0; }
            }
            if (System.nanoTime() < bindDeadline && e.binding == null && now >= e.nextAttempt) {
                e.nextAttempt = now + 8; e.nextValidate = now + 40;
                long began = System.nanoTime();
                e.binding = TurnoutBinding.crossing(level, e.source);
                bindMaxMillis = Math.max(bindMaxMillis, (System.nanoTime() - began) / 1e6);
                if (e.binding != null) dirty = true;
            }
        }
        // Geometry is independent of a train's per-tick movement. Debounce scene
        // publication so a route snapshot or block update cannot cause a burst of
        // full model clipping while the camera is moving through a yard.
        progressBuild();
        if (dirty && preparing == null && building == null && now >= nextPublish && (active.isEmpty() || now - lastGeometryBuild >= 20)) {
            publish(); nextPublish = now + (active.isEmpty() ? 1 : 10); lastGeometryBuild = now;
        }
    }
    private static void publish() {
        buildOrigins = java.util.stream.Stream.concat(entries.values().stream().map(e -> e.binding), crossings.values().stream().map(e -> e.binding))
            .filter(Objects::nonNull).sorted(Comparator.comparing(b -> b.id)).toList();
        preparing = new TurnoutScene.Prepared(level, buildOrigins); dirty = false; validated = 0;
    }
    private static void restoreWarm(long now){
        var mc=Minecraft.getInstance();if(mc.player==null||WARM.size()==0)return;
        Set<String> present=new HashSet<>();active.forEach(b->present.add(b.id));
        var graphs=new HashSet<>(Create.RAILWAYS.sided(level).trackNetworks.values());
        var restored=WARM.restore(mc.player.position(),present,now,b->graphs.contains(b.graph)?b.restoreGeometry(level):null);
        if(restored.isEmpty())return;
        var replacement=new TurnoutScene();TurnoutGeometryCache.merge(replacement,scene);replacement.components.addAll(scene.components);
        var ready=new ArrayList<>(active);
        for(var part:restored){
            TurnoutGeometryCache.merge(replacement,part.scene());replacement.components.add(part);ready.addAll(part.bindings());
            for(var b:part.bindings())if(b.crossingOnly){
                var e=new CrossingEntry(b.crossingSource);e.binding=b;e.nextValidate=now+40;e.restoredRound=round;crossings.put(b.id,e);
            }else{
                var fork=TurnoutTopology.forks(b.graph,b.junction).stream().filter(f->f.id().equals(b.id)).findFirst().orElseThrow();
                var e=entries.computeIfAbsent(b.id,k->new Entry());e.fork=fork;e.binding=b;e.round=round;e.nextValidate=now+20;
            }
        }
        if (preparing!=null || building!=null) dirty=true;
        install(replacement,List.copyOf(ready));
    }
    // A chunk can replace its provisional BEs a few ticks after arrival. Rebind the
    // whole visible component in place when the registry, topology and inputs still match.
    private static boolean refreshComponent(TurnoutBinding changed,long now) {
        var part=scene.components.stream().filter(c -> c.bindings().stream().anyMatch(b -> b.id.equals(changed.id))).findFirst().orElse(null);
        if (part==null) return false;
        var bound=new ArrayList<TurnoutBinding>();
        for(var old:part.bindings()){
            var next=old.restoreGeometry(level);
            if (next==null || (next.crossingOnly ? !crossings.containsKey(next.id) : !entries.containsKey(next.id))) return false;
            bound.add(next);
        }
        var refreshed=TurnoutWarmCache.rebind(part,List.copyOf(bound));
        var replacement=new TurnoutScene();
        var ready=new ArrayList<TurnoutBinding>();
        for(var previous:scene.components){
            var current=previous==part?refreshed:previous;
            replacement.components.add(current); TurnoutGeometryCache.merge(replacement,current.scene()); ready.addAll(current.bindings());
        }
        for(var b:bound) {
            if(b.crossingOnly){var e=crossings.get(b.id);e.binding=b;e.nextValidate=now+40;}
            else {var e=entries.get(b.id);e.binding=b;e.nextValidate=now+20;}
        }
        if(preparing!=null || building!=null) dirty=true;
        install(replacement,List.copyOf(ready));
        return true;
    }
    private static void progressBuild() {
        if (preparing != null) {
            long start = System.nanoTime(); boolean captured = preparing.captureStep();
            captureMaxMillis = Math.max(captureMaxMillis, (System.nanoTime() - start) / 1e6);
            if (captured) {
                var input = preparing; preparing = null;String context=cacheContext;
                building = CompletableFuture.supplyAsync(() -> {
                    long began = System.nanoTime();var result=CACHE.build(input,context);
                    return new Built(result.scene(),result.bindings(),result.rejected(),(System.nanoTime()-began)/1e6);
                }, GEOMETRY);
            }
        }
        if (building == null || !building.isDone()) return;
        long deadline = System.nanoTime() + 1_000_000;
        while (validated < buildOrigins.size()) {
            var b = buildOrigins.get(validated++);
            if (!current(b) || !b.valid(level)) {
                building = null; buildOrigins = List.of(); dirty = true; return;
            }
            if (System.nanoTime() >= deadline) return;
        }
        try {
            Built result = building.join();
            boolean valid = !dirty&&buildOrigins.stream().allMatch(TurnoutClient::current);
            if (valid) { buildMillis = result.millis; rejectedModels = result.rejected;
                result.scene.components.forEach(WARM::remember);install(result.scene, result.bindings); }
            else dirty = true;
        } catch (CompletionException e) {
            com.mojang.logging.LogUtils.getLogger().warn("OmiyaPlus: turnout geometry rebuild failed; retaining the previous scene", e.getCause());
        } finally { building = null; buildOrigins = List.of(); }
    }
    private static boolean current(TurnoutBinding b) {
        return b.crossingOnly ? crossings.containsKey(b.id) && crossings.get(b.id).binding == b : entries.containsKey(b.id) && entries.get(b.id).binding == b;
    }
    /** Drop mesh and mask together; unrelated cached components remain visible. */
    private static void withdraw(Set<String> ids){
        if(scene.components.stream().noneMatch(c->c.bindings().stream().anyMatch(b->ids.contains(b.id))))return;
        var replacement=new TurnoutScene();List<TurnoutBinding> ready=new ArrayList<>();
        for(var part:scene.components)if(part.bindings().stream().noneMatch(b->ids.contains(b.id))){TurnoutGeometryCache.merge(replacement,part.scene());replacement.components.add(part);ready.addAll(part.bindings());}
        install(replacement,List.copyOf(ready));
    }
    private static void install(TurnoutScene replacement, List<TurnoutBinding> ready) {
        Set<BlockPos> changed = new HashSet<>(scene.blocks.keySet()); changed.addAll(replacement.blocks.keySet());
        Set<String> playbackIds = new HashSet<>();
        for (var b : ready) if (!b.crossingOnly) {
            b.animation = PLAYBACK.attach(b.id, b.animation); playbackIds.add(b.id);
        }
        entries.forEach((id, entry) -> entry.published = playbackIds.contains(id));
        PLAYBACK.retain(playbackIds);
        TurnoutBuffers.retain(replacement,ready);
        scene = replacement; active = ready;
        playbackSnapshot = null;
        synchronized (VISUALS) { VISUALS.values().forEach(VisualRails::refresh); }
        synchronized (FLEXI_VISUALS) { FLEXI_VISUALS.values().forEach(VisualBlocks::refresh); }
        if (level != null) for (BlockPos pos : changed) {
            var be = level.getBlockEntity(pos); if (be != null) be.requestModelDataUpdate();
            Minecraft.getInstance().levelRenderer.setBlocksDirty(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ());
        }
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || level == null) return;
        var mc = Minecraft.getInstance();
        double now = PLAYBACK.frame(System.nanoTime(), mc.isPaused());
        if (active.isEmpty() && entries.isEmpty()) return;
        var snapshot = TurnoutStateInbox.get();
        boolean targetChanged = snapshot != playbackSnapshot;
        boolean synchronizedDimension = snapshot.dimension().equals(level.dimension().location().toString());
        if (targetChanged && synchronizedDimension) {
            int duration = TurnoutConfig.ANIMATION_TICKS.get();
            for (var binding : active) {
                if (binding.crossingOnly) continue;
                var state = snapshot.states().get(binding.nodeId);
                binding.conflict = state != null && state.conflict();
                if (state == null) continue;
                int selected = state.select(binding.firstEdgeId,binding.secondEdgeId);
                if (selected >= 0) binding.animation.target(selected,now,duration);
            }
        }
        try (var frame = new TurnoutBuffers(event,level)) {
            drawBindings(event,frame,now);
            // A valid fork can wait for another component or have an unsupported blade model.
            // Its machine only needs the local route, the plan and the selected exit.
            if (TurnoutConfig.SHOW_POINT_MACHINES.get()) for (var entry : entries.values()) {
                var binding = entry.binding;
                if (entry.published || binding == null || !event.getFrustum().isVisible(binding.bounds)) continue;
                var state = synchronizedDimension ? snapshot.states().get(binding.nodeId) : null;
                if (state != null) {
                    int selected = state.select(binding.firstEdgeId, binding.secondEdgeId);
                    if (selected >= 0) binding.animation.target(selected, now, TurnoutConfig.ANIMATION_TICKS.get());
                }
                drawMachines(frame, binding, binding.animation.value(now));
            }
            scene.sections.forEach(frame::draw);
            for (var part:scene.movingParts) {
                if (!event.getFrustum().isVisible(part.bounds())) continue;
                double progress=part.value(now);
                boolean stable=progress==0 || progress==1;
                if (part.swingPoses().isEmpty()) {
                    frame.pose(part.first(),progress,stable);
                    frame.pose(part.second(),1-progress,stable);
                } else {
                    frame.pose(part.first(),0,true);
                    int step=Math.clamp((int)Math.round(progress*16),0,16);
                    frame.pose(part.swingPoses().get(step),0,step==0 || step==16);
                }
            }
        }
        playbackSnapshot = snapshot;
    }

    private static void drawBindings(RenderLevelStageEvent event,TurnoutBuffers frame,double now) {
        for (TurnoutBinding binding : active) {
            if (!event.getFrustum().isVisible(binding.bounds)) continue;
            if (!binding.crossingOnly) {
                double progress = binding.animation.value(now);
                if (TurnoutConfig.SHOW_POINT_MACHINES.get()) drawMachines(frame, binding, progress);
                boolean stable = progress==0 || progress==1;
                frame.pose(binding.meshes[0],binding.paths[0].throwDistance*progress,stable);
                frame.pose(binding.meshes[1],binding.paths[1].throwDistance*(1-progress),stable);
            }
        }
    }
    private static void drawMachines(TurnoutBuffers frame, TurnoutBinding binding, double progress) {
        if (binding.pointMachines == null) binding.pointMachines = binding.plan.machines().stream()
            .map(machine -> new PointMachine(binding, machine)).toList();
        for (var machine : binding.pointMachines) machine.render(frame, progress);
    }

    public static void registerVisual(Object owner, BezierConnection curve, List<TransformedInstance> left, List<TransformedInstance> right,List<TransformedInstance> ties) {
        synchronized (VISUALS) {
            var visual = new VisualRails(curve, left, right,ties);
            VISUALS.put(owner, visual);
            visual.refresh();
        }
    }
    public static void forgetVisual(Object owner) { VISUALS.remove(owner); }
    public static void registerFlexi(Object owner, BlockPos pos, List<TransformedInstance> instances) {
        synchronized (FLEXI_VISUALS) {
            var visual = new VisualBlocks(pos, instances);
            FLEXI_VISUALS.put(owner, visual);
            visual.refresh();
        }
    }
    public static void forgetFlexi(Object owner) { FLEXI_VISUALS.remove(owner); }
    private static final class VisualRails {
        final BezierConnection curve;
        final List<TransformedInstance> instances = new ArrayList<>();
        final Map<Integer, Matrix4f> original = new HashMap<>();
        final BitSet hidden = new BitSet();
        final int count;
        VisualRails(BezierConnection curve, List<TransformedInstance> left, List<TransformedInstance> right,List<TransformedInstance> ties) {
            this.curve = curve; count = left.size(); instances.addAll(left); instances.addAll(right);instances.addAll(ties);
        }
        void refresh() {
            if (count == 0 || hidden.isEmpty() && !scene.curves.containsKey(TurnoutBinding.CurveKey.of(curve))) return;
            for (int i = 0; i < instances.size(); i++) {
                boolean remove = i>=count*2?TurnoutClient.tieHidden(curve,i-count*2+1):TurnoutClient.hidden(curve, i % count + 1, i < count);
                if (remove == hidden.get(i)) continue;
                if (remove) { original.put(i, new Matrix4f(instances.get(i).pose)); instances.get(i).setZeroTransform(); }
                else instances.get(i).setTransform(original.remove(i));
                instances.get(i).setChanged(); hidden.set(i, remove);
            }
        }
    }
    private static final class VisualBlocks {
        final BlockPos pos;
        final List<TransformedInstance> instances;
        final List<Matrix4f> original = new ArrayList<>();
        boolean hidden;
        VisualBlocks(BlockPos pos, List<TransformedInstance> instances) { this.pos = pos.immutable(); this.instances = instances; }
        void refresh() {
            boolean remove = flexiHidden(pos); if (remove == hidden) return;
            if (remove) for (var instance : instances) { original.add(new Matrix4f(instance.pose)); instance.setZeroTransform(); instance.setChanged(); }
            else { for (int i = 0; i < instances.size(); i++) { instances.get(i).setTransform(original.get(i)); instances.get(i).setChanged(); } original.clear(); }
            hidden = remove;
        }
    }
    private static final class Entry {
        TurnoutTopology.Fork fork;
        boolean published;
        long round, nextAttempt, nextValidate;
        TurnoutBinding binding;
    }
    private static final class CrossingEntry {
        final CrossingSurvey.Edge source; TurnoutBinding binding; long nextAttempt, nextValidate,restoredRound=-1;
        CrossingEntry(CrossingSurvey.Edge source) { this.source = source; }
    }
}
