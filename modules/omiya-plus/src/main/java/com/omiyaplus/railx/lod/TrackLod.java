package com.omiyaplus.railx.lod;

import com.omiyaplus.railx.config.TrackLodConfig;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.foundation.render.SpecialModels;
import dev.engine_room.flywheel.api.instance.Instancer;
import dev.engine_room.flywheel.api.event.ReloadLevelRendererEvent;
import dev.engine_room.flywheel.api.instance.InstancerProvider;
import dev.engine_room.flywheel.api.material.CardinalLightingMode;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.material.LightShaders;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.model.ModelUtil;
import dev.engine_room.flywheel.lib.model.baked.BakedModelBuilder;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import dev.engine_room.flywheel.lib.util.RendererReloadCache;
import net.createmod.catnip.render.SuperBufferFactory;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

import java.util.IdentityHashMap;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

@EventBusSubscriber(modid="railxomiyaplus", value=Dist.CLIENT)
public final class TrackLod {
    private static final Map<Object, Visual> VISUALS = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<Visual> NEW_VISUALS = new ConcurrentLinkedQueue<>();
    private static final Set<LevelChunk> trackChunks = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean reloadTracks;
    private static final RendererReloadCache<PartialModel, BakedModel> MODELS =
        new RendererReloadCache<>(p -> TrackLodModel.simplify(p.get()));
    private static final RendererReloadCache<PartialModel, SuperByteBuffer> BUFFERS =
        new RendererReloadCache<>(p -> SuperBufferFactory.getInstance().createForBlock(MODELS.get(p), Blocks.AIR.defaultBlockState()));
    private static final RendererReloadCache<PartialModel, Model> GPU = new RendererReloadCache<>(p ->
        new BakedModelBuilder(MODELS.get(p)).materialFunc((type, shaded, ao) -> {
            var material = ModelUtil.getMaterial(type,shaded,ao);
            return material == null ? null : SimpleMaterial.builderOf(material).light(LightShaders.FLAT)
                .cardinalLightingMode(shaded ? CardinalLightingMode.CHUNK : CardinalLightingMode.OFF).build();
        }).build());

    private static volatile View view = new View(Vec3.ZERO, false, 40, 80);
    private record View(Vec3 eye, boolean enabled, int ties, int rails) {
        boolean low(BezierConnection curve, int segment, boolean tie, boolean previouslyLow) {
            if (!enabled) return false;
            int limit = (tie ? ties : rails) + (previouslyLow ? -2 : 2);
            var p = curve.getBakedSegments().lightPosition[segment];
            var from = curve.bePositions.getFirst();
            return eye.distanceToSqr(from.getX()+p.getX()+0.5, from.getY()+p.getY()+0.5, from.getZ()+p.getZ()+0.5)
                >= (double)limit*limit;
        }
    }

    public static SuperByteBuffer buffer(PartialModel part, BlockState state, BezierConnection curve, int index, boolean tie, com.llamalad7.mixinextras.injector.wrapoperation.Operation<SuperByteBuffer> original) {
        return view.low(curve,index,tie,false) ? BUFFERS.get(part) : original.call(part,state);
    }

    public static void register(Object owner, InstancerProvider provider, BezierConnection curve,
                                List<TransformedInstance> left, List<TransformedInstance> right, List<TransformedInstance> ties) {
        var visual = new Visual(provider, curve, List.of(left, right, ties), new byte[ties.size()]);
        VISUALS.put(owner, visual);
        NEW_VISUALS.add(visual);
    }
    public static void remove(Object owner) {
        var visual = VISUALS.remove(owner);
        if (visual != null) visual.dispose();
    }

    @SubscribeEvent public static void chunkLoaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ClientLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        if (chunk.getBlockEntities().values().stream().noneMatch(TrackBlockEntity.class::isInstance)) return;
        trackChunks.add(chunk);
        // Flywheel checks the world when queuing a block entity. During initial packet
        // decoding the chunk may still be outside the client cache. This event fires
        // after insertion, and Flywheel deduplicates adds for the same block entity.
        enqueueTracks(VisualizationManager.get(level), chunk);
    }

    @SubscribeEvent public static void chunkUnloaded(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel && event.getChunk() instanceof LevelChunk chunk) trackChunks.remove(chunk);
    }

    @SubscribeEvent public static void rendererReloaded(ReloadLevelRendererEvent event) {
        reloadTracks = true;
    }

    private static void enqueueTracks(VisualizationManager manager, LevelChunk chunk) {
        if (manager == null) return;
        for (var entity : chunk.getBlockEntities().values()) {
            if (entity instanceof TrackBlockEntity track) manager.blockEntities().queueAdd(track);
        }
    }

    private static final class Visual {
        final InstancerProvider provider;
        final BezierConnection curve;
        final List<List<TransformedInstance>> instances;
        final List<PartialModel> parts;
        final byte[] masks;

        View last;
        boolean disposed;
        synchronized void dispose() { disposed = true; }
        Visual(InstancerProvider provider, BezierConnection curve,List<List<TransformedInstance>> instances,byte[] masks) {
            this.provider=provider; this.curve=curve; this.instances=instances; this.masks=masks;
            var holder=curve.getMaterial().getModelHolder();
            parts=List.of(holder.leftSegment(),holder.rightSegment(),holder.tie());
        }
        synchronized void update(View current) {
            if (disposed || last==current) return;
            last=current;
            // Flywheel evicts empty instancers when it flushes a frame. A later
            // transition must resolve the current owner through the provider.
            Map<PartialModel,Instancer<TransformedInstance>> near = new IdentityHashMap<>(), far = new IdentityHashMap<>();
            for (int i=0;i<masks.length;i++) {
                int previous=masks[i];
                boolean railLow=current.low(curve,i+1,false,(previous&1)!=0);
                boolean tieLow=current.low(curve,i+1,true,(previous&4)!=0);
                int next=(railLow?3:0)|(tieLow?4:0);
                if (previous==next) continue;
                for (int kind=0;kind<3;kind++) {
                    int bit=1<<kind;
                    if (((previous^next)&bit)==0) continue;
                    boolean low=(next&bit)!=0;
                    var cache=low?far:near;
                    var instancer=cache.computeIfAbsent(parts.get(kind),p->provider.instancer(InstanceTypes.TRANSFORMED,
                        low?GPU.get(p):SpecialModels.flatChunk(p)));
                    instancer.stealInstance(instances.get(kind).get(i));
                }
                masks[i]=(byte)next;
            }
        }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if (mc.level==null || !TrackLodConfig.SPEC.isLoaded()) return;
        if (reloadTracks) {
            reloadTracks = false;
            var manager = VisualizationManager.get(mc.level);
            for (var chunk : trackChunks) {
                if (chunk.getLevel() == mc.level) enqueueTracks(manager, chunk);
            }
        }
        var eye=mc.gameRenderer.getMainCamera().getPosition();
        int ties=TrackLodConfig.SLEEPERS.getAsInt(), rails=TrackLodConfig.RAILS.getAsInt();
        boolean enabled=TrackLodConfig.ENABLED.get();
        View current=view;
        if ((enabled && eye.distanceToSqr(current.eye)>=4) || enabled!=current.enabled || ties!=current.ties || rails!=current.rails) {
            current=new View(eye,enabled,ties,rails);
            view=current;
            for (var visual : VISUALS.values()) visual.update(current);
        }
        // Constructors can run on Flywheel workers, even while the camera is stationary.
        for (Visual visual; (visual = NEW_VISUALS.poll()) != null;) visual.update(current);
    }
    private TrackLod() {}
}
