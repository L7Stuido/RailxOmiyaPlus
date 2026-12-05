package com.omiyaplus.railx.switches.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.omiyaplus.railx.config.TrackLodConfig;
import com.omiyaplus.railx.config.TurnoutConfig;
import com.omiyaplus.railx.platform.client.PlatformRenderTransform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.*;

/** All GPU state belongs to the render thread. Only stable poses enter the cache. */
final class TurnoutBuffers implements AutoCloseable {
    private record Pose(BladeMesh mesh, double opening) {}
    private static final Map<Pose,List<TurnoutSection>> poses = new HashMap<>();
    private static final Map<TurnoutSection,Resident> resident = new LinkedHashMap<>(128,.75f,true);
    private static final long BUDGET = 96L * 1024 * 1024;
    private static final int UPLOAD_BUDGET = 2*1024*1024;
    private static long pass;
    private int uploadedThisPass;
    private static ShaderInstance lastMainShader;
    static long bytes, uploads, uploadedBytes, movingDraws;
    static int draws, frustumCulled, lodCulled, drawnFaces, lodFaces;
    private final RenderLevelStageEvent event;
    private final ShaderInstance shader;
    private final Vec3 camera;
    private final Level level;
    private final long tick;
    private final boolean lod = TurnoutConfig.LOD.get();
    private final int fasteners = TurnoutConfig.FASTENER_DISTANCE.getAsInt();
    private final int seats = Math.max(fasteners,TurnoutConfig.SEAT_DISTANCE.getAsInt());
    private VertexConsumer immediate;

    TurnoutBuffers(RenderLevelStageEvent event, Level level) {
        this.event = event;
        this.level = level;
        tick = level.getGameTime();
        camera = event.getCamera().getPosition();
        TurnoutRenderType.TRACK.setupRenderState();
        shader = RenderSystem.getShader();
        if (!com.omiyaplus.railx.lod.TrackFaceCulling.shadowPass() && lastMainShader != shader) {
            releaseBuffers();
            lastMainShader = shader;
        }
        if (!TrackLodConfig.CULL.get()) RenderSystem.disableCull();
        pass++;
        draws = frustumCulled = lodCulled = drawnFaces = lodFaces = 0;
    }

    void pose(BladeMesh mesh, double opening, boolean stable) {
        if (mesh.isEmpty()) return;
        if (!stable) {
            movingDraws++;
            mesh.render(level,event.getPoseStack().last(),immediate(),camera,opening);
            return;
        }
        var sections = poses.computeIfAbsent(new Pose(mesh,opening), key -> {
            var builder = new TurnoutSection.Builder();
            builder.add(key.mesh,key.opening,TurnoutSection.Detail.STRUCTURE);
            return builder.finish();
        });
        sections.forEach(this::draw);
    }

    void draw(TurnoutSection section) {
        double distance = section.bounds.distanceToSqr(camera);
        // Published components still own the ordinary-track masks. A section at
        // the far end of a long visible component must keep its replacement.
        if (!event.getFrustum().isVisible(section.bounds)) {
            frustumCulled++;
            return;
        }
        if (lod && !section.inLod(distance,fasteners,seats)) {
            lodCulled++;
            lodFaces += section.faceCount();
            return;
        }
        if (lod && distance>(double)seats*seats) {
            lodFaces += section.faceCount()-section.distant.faceCount();
            section=section.distant;
        }
        var entry = resident.computeIfAbsent(section, Resident::new);
        entry.lastUse=pass;
        if (entry.updateLights(level,section,tick)) entry.dirty=true;
        if (entry.dirty || entry.buffer==null) {
            // Allow one large section to make progress. Draw a cold section immediately
            // while the upload queue drains so the published track masks remain valid.
            if (uploadedThisPass<UPLOAD_BUDGET && (entry.buffer!=null || roomFor(section))) {
                entry.upload(section);
                uploadedThisPass+=entry.size;
                entry.dirty=false;
            } else if (entry.buffer==null) {
                section.emit(immediate(),entry.lights,camera);
                drawnFaces+=section.faceCount();
                return;
            }
        }
        entry.buffer.bind();
        entry.buffer.drawWithShader(PlatformRenderTransform.modelView(event.getModelViewMatrix(),section.origin,camera),
            event.getProjectionMatrix(),shader);
        draws++;
        drawnFaces += section.faceCount();
    }

    private VertexConsumer immediate() {
        if (immediate==null) immediate=Minecraft.getInstance().renderBuffers().bufferSource().getBuffer(TurnoutRenderType.TRACK);
        return immediate;
    }

    private static boolean roomFor(TurnoutSection section) {
        // Reserve space for Iris's extended vertex format as well as vanilla BLOCK.
        long need=(long)section.faceCount()*4*64;
        if(bytes+need<=BUDGET) return true;
        for(var it=resident.values().iterator();it.hasNext() && bytes+need>BUDGET;) {
            var old=it.next();
            if(old.lastUse>=pass-1) break;
            old.close();
            it.remove();
        }
        return bytes+need<=BUDGET;
    }

    private static final class Resident {
        final int[] lights;
        final int phase;
        long nextLightCheck = Long.MIN_VALUE;
        int size;
        long lastUse;
        boolean dirty;
        VertexBuffer buffer;

        Resident(TurnoutSection section) {
            lights = new int[section.samples.length];
            phase = Math.floorMod(section.samples[0].hashCode(),5);
        }
        boolean updateLights(Level level, TurnoutSection section, long tick) {
            if (tick < nextLightCheck && nextLightCheck-tick<=5) return false;
            nextLightCheck = tick + 1 + Math.floorMod(phase-tick-1,5);
            boolean changed = false;
            for (int i=0;i<lights.length;i++) {
                int value = LevelRenderer.getLightColor(level,section.samples[i]);
                if (value != lights[i]) { lights[i]=value; changed=true; }
            }
            return changed;
        }
        void upload(TurnoutSection section) {
            try (var storage = new ByteBufferBuilder(section.faceCount()*4*DefaultVertexFormat.BLOCK.getVertexSize())) {
                var builder = new BufferBuilder(storage,VertexFormat.Mode.QUADS,DefaultVertexFormat.BLOCK);
                section.emit(builder,lights,section.origin);
                var data = builder.buildOrThrow();
                if (buffer == null) buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                buffer.bind();
                buffer.upload(data);
                bytes -= size;
                size = section.faceCount()*4*buffer.getFormat().getVertexSize();
                bytes += size;
                uploadedBytes += size;
                uploads++;
            }
        }
        void close() {
            if (buffer != null) buffer.close();
            bytes -= size;
        }
    }

    @Override public void close() {
        VertexBuffer.unbind();
        if (!TrackLodConfig.CULL.get()) RenderSystem.enableCull();
        TurnoutRenderType.TRACK.clearRenderState();
        if (immediate != null) Minecraft.getInstance().renderBuffers().bufferSource().endBatch(TurnoutRenderType.TRACK);

    }
    static void retain(TurnoutScene scene, List<TurnoutBinding> bindings) {
        Set<BladeMesh> meshes = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var b:bindings) {
            Collections.addAll(meshes,b.meshes);
            if (b.pointMachines!=null) b.pointMachines.forEach(m->m.retain(meshes));
        }
        for (var p:scene.movingParts) {
            meshes.add(p.first());
            meshes.add(p.second());
            if (!p.swingPoses().isEmpty()) {
                meshes.add(p.swingPoses().getFirst());
                meshes.add(p.swingPoses().getLast());
            }
        }
        poses.keySet().removeIf(p->!meshes.contains(p.mesh));
        Set<TurnoutSection> keep = Collections.newSetFromMap(new IdentityHashMap<>());
        keep.addAll(scene.sections);
        poses.values().forEach(keep::addAll);
        for (var section:List.copyOf(keep)) keep.add(section.distant);
        resident.entrySet().removeIf(e->{
            if (keep.contains(e.getKey())) return false;
            e.getValue().close();
            return true;
        });
    }
    private static void releaseBuffers() {
        resident.values().forEach(Resident::close);
        resident.clear();
    }
    static void clear() {
        releaseBuffers();
        poses.clear();
        lastMainShader=null;
    }
}
