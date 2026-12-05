package com.omiyaplus.railx.platform.door.client;

import com.omiyaplus.railx.platform.door.*;
import com.omiyaplus.railx.config.PlatformRenderConfig;
import com.omiyaplus.railx.platform.client.PlatformRenderTransform;
import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.io.ByteArrayInputStream;
import java.util.*;
import java.util.concurrent.*;

/** Shared per-model/per-bone VBOs; instances submit matrices, never rebuild moving vertices. */
@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class DoorRenderer {
    private record Key(int bone,int texture,boolean glow,boolean translucent){}
    private record Mesh(Key key,VertexBuffer vbo,int lightAttribute){}
    private record Cached(DoorModel model,List<Mesh> meshes,List<ResourceLocation> textures,Matrix4f[] closed,Matrix4f[] opened){}
    private record PoseKey(String model,List<Double> phases){}
    record Draw(Cached cached,Matrix4f world,Matrix4f model,Matrix4f[] bones,int light,boolean lit,double distance){}
    private static final Map<String,Cached> CACHE=new LinkedHashMap<>(16,.75f,true);
    private static final Map<String,CompletableFuture<Map<Key,List<float[]>>>> PENDING=new HashMap<>();
    private static ShaderInstance geometryShader;
    public static long uploads;
    private static final int[][] CORNERS={
        {1,0,2,3},{5,1,3,7},{4,5,7,6},{0,4,6,2},{2,6,7,3},{0,1,5,4}};
    public static void clear(){
        for(var c:CACHE.values()){c.meshes.forEach(m->m.vbo.close());c.textures.forEach(t->Minecraft.getInstance().getTextureManager().release(t));}
        CACHE.clear();PENDING.clear();
    }
    private static Cached get(String id){
        Cached old=CACHE.get(id);if(old!=null)return old;var model=DoorAssets.model(id);if(model==null)return null;
        var pending=PENDING.get(id);
        if(pending==null){if(PENDING.size()>=4)return null;try{PENDING.put(id,CompletableFuture.supplyAsync(()->compile(model),DoorAssets.IO));}catch(RejectedExecutionException ignored){}return null;}
        if(!pending.isDone())return null;PENDING.remove(id);
        var textures=new ArrayList<ResourceLocation>();var meshes=new ArrayList<Mesh>();
        try{
            int i=0;for(var t:model.textures){
                var texture=new DynamicTexture(NativeImage.read(new ByteArrayInputStream(t.png())));
                ResourceLocation location=Minecraft.getInstance().getTextureManager().register("omiya_door_"+id.replace(':','_')+"_"+i++,texture);textures.add(location);
            }
            for(var part:pending.join().entrySet()){
                try(var bytes=new ByteBufferBuilder(64*1024)){
                    var builder=new BufferBuilder(bytes,VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
                    // Lighting is evaluated once by the active shader, never baked into albedo.
                    for(float[] v:part.getValue())builder.addVertex(v[0],v[1],v[2]).setColor(255,255,255,255).setUv(v[3],v[4])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0).setNormal(v[5],v[6],v[7]);
                    var data=builder.build();if(data==null)continue;
                    var buffer=new VertexBuffer(VertexBuffer.Usage.STATIC);buffer.bind();buffer.upload(data);VertexBuffer.unbind();
                    meshes.add(new Mesh(part.getKey(),buffer,buffer.getFormat().getElements().indexOf(VertexFormatElement.UV2)));
                }
            }
            var result=new Cached(model,List.copyOf(meshes),List.copyOf(textures),model.pose(0),model.pose(1));CACHE.put(id,result);uploads++;
            if(CACHE.size()>24){var first=CACHE.keySet().iterator().next();var removed=CACHE.remove(first);removed.meshes.forEach(m->m.vbo.close());removed.textures.forEach(t->Minecraft.getInstance().getTextureManager().release(t));}
            return result;
        }catch(Exception e){meshes.forEach(m->m.vbo.close());textures.forEach(t->Minecraft.getInstance().getTextureManager().release(t));com.mojang.logging.LogUtils.getLogger().error("Door mesh upload failed",e);return null;}
    }
    private static Map<Key,List<float[]>> compile(DoorModel model){
        Map<Key,List<float[]>> out=new LinkedHashMap<>();
        var alpha=model.textures.stream().map(t->new DoorTextureAlpha(t.png())).toList();
        for(var cube:model.cubes)for(var face:cube.faces()){
            boolean glow=cube.glow()||model.textures.get(face.texture()).glow();
            boolean translucent=alpha.get(face.texture()).translucent(face.u0(),face.v0(),face.u1(),face.v1());
            var vertices=out.computeIfAbsent(new Key(cube.bone(),face.texture(),glow,translucent),k->new ArrayList<>());
            Vector3f[] points=new Vector3f[4];
            for(int i=0;i<4;i++){int v=CORNERS[face.side()][i];points[i]=cube.local().transformPosition(new Vector3f(
                (v&1)==0?cube.from().x:cube.to().x,(v&2)==0?cube.from().y:cube.to().y,(v&4)==0?cube.from().z:cube.to().z));}
            var normal=new Vector3f(points[1]).sub(points[0]).cross(new Vector3f(points[2]).sub(points[0])).normalize();
            for(int i=0;i<4;i++){
                int uv=(i+face.rotation())%4;float u=uv==0||uv==3?face.u0():face.u1(),v=uv<2?face.v1():face.v0();
                vertices.add(new float[]{points[i].x,points[i].y,points[i].z,u,v,normal.x,normal.y,normal.z});
            }
        }
        for(var mesh:model.meshes)for(var triangle:mesh.triangles()){
            if(triangle.texture()<0)continue;
            boolean glow=mesh.glow()||model.textures.get(triangle.texture()).glow();
            // Conservative UV bounds also cover arbitrary Generic Model mesh triangles.
            boolean translucent=alpha.get(triangle.texture()).translucent(
                Math.min(triangle.a().u(),Math.min(triangle.b().u(),triangle.c().u())),
                Math.min(triangle.a().v(),Math.min(triangle.b().v(),triangle.c().v())),
                Math.max(triangle.a().u(),Math.max(triangle.b().u(),triangle.c().u())),
                Math.max(triangle.a().v(),Math.max(triangle.b().v(),triangle.c().v())));
            var vertices=out.computeIfAbsent(new Key(mesh.bone(),triangle.texture(),glow,translucent),k->new ArrayList<>());
            var a=mesh.local().transformPosition(new Vector3f(triangle.a().position()));
            var b=mesh.local().transformPosition(new Vector3f(triangle.b().position()));
            var c=mesh.local().transformPosition(new Vector3f(triangle.c().position()));
            var normal=new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a)).normalize();
            // Minecraft's quad buffer accepts a triangle by repeating its final vertex.
            DoorMesh.Vertex[] source={triangle.a(),triangle.b(),triangle.c(),triangle.c()};
            Vector3f[] position={a,b,c,c};
            for(int i=0;i<4;i++)vertices.add(new float[]{position[i].x,position[i].y,position[i].z,source[i].u(),source[i].v(),normal.x,normal.y,normal.z});
        }
        return out;
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()==RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS){DoorPreview.render(event);return;}
        // Iris snapshots opaque depth and runs deferred lighting before translucent terrain.
        // Entity shaders (including ITT's glass fallback) must write their G-buffer before that.
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        // Shader reload/toggle can switch NEW_ENTITY between vanilla and Iris's extended
        // layout without a model bake event. Never reuse a VAO compiled for the old shader.
        var shader=GameRenderer.getRendertypeEntityCutoutNoCullShader();
        if(shader!=geometryShader){clear();geometryShader=shader;}
        Vec3 camera=event.getCamera().getPosition();
        double range=renderDistance();
        var visible=new ArrayList<>(DoorClientState.index.query(new AABB(camera.add(-range,-range,-range),camera.add(range,range,range))));
        visible.removeIf(e->e.bounds.distanceToSqr(camera)>range*range||!event.getFrustum().isVisible(e.bounds));
        long uploadedBefore=uploads;
        Map<UUID,Double> clocks=new HashMap<>();Map<PoseKey,Matrix4f[]> poses=new HashMap<>();
        List<DoorInstance> placeholders=new ArrayList<>();
        List<Draw> draws=new ArrayList<>();
        for(var e:visible){
                var d=e.door;var g=DoorClientState.OWNERS.get(d.id);if(g==null||DoorPreview.replaces(g))continue;
                var c=CACHE.get(d.model);if(c==null&&uploads==uploadedBefore)c=get(d.model);if(c==null){placeholders.add(d);continue;}
                double elapsed=clocks.computeIfAbsent(g.id,k->DoorClientState.elapsed(g));
                var definition=c.model;
                d.motion.prepare(definition);
                var phases=d.motion.phases(definition,g.suspended?0:elapsed);
                var bone=definition.movingParts.stream().allMatch(i->phases.get(i)==0)?c.closed:
                    definition.movingParts.stream().allMatch(i->phases.get(i)==1)?c.opened:
                    poses.computeIfAbsent(new PoseKey(d.model,phases),k->definition.pose(phases));
                var model=d.transform();
                Matrix4f world=PlatformRenderTransform.modelView(event.getModelViewMatrix(),d.origin,camera).mul(model);
                int packed=DoorAmbientLight.sample(mc.level,d,definition.closedBounds);
                boolean moving=d.motion.moving()&&!g.suspended;double hz=d.motion.blocked?.75:g.config.flashHz();
                boolean lit=(moving||d.motion.blocked)&&((System.nanoTime()/1_000_000_000d*hz)%1<.5);
                draws.add(new Draw(c,world,model,bone,packed,lit,d.origin.distanceToSqr(camera)));
        }
        DoorPreview.models(event,draws);
        drawAll(draws,event.getProjectionMatrix());
        if(!placeholders.isEmpty()){
            var source=mc.renderBuffers().bufferSource();var lines=source.getBuffer(RenderType.lines());
            for(var d:placeholders){
                var m=DoorClientState.collisionModel(d.model);if(m==null)continue;
                var bone=m.pose(d.motion.phases(m,0));var world=PlatformRenderTransform.cameraRelative(d.origin,camera).mul(d.transform());
                for(var solid:m.solids){
                    var stack=new PoseStack();stack.mulPose(new Matrix4f(world).mul(bone[solid.bone()]).mul(solid.local()));
                    LevelRenderer.renderLineBox(stack,lines,solid.box(),.3f,.9f,1,1);
                }
            }
            source.endBatch(RenderType.lines());
        }
    }
    /** Editor ghosts share uploaded model/bone buffers with real doors; no server state is changed. */
    static void preview(RenderLevelStageEvent event,List<DoorInstance> doors,DoorConfig config,List<Draw> draws) {
        Vec3 camera=event.getCamera().getPosition();long before=uploads;
        double range=renderDistance();
        Map<String,Double> phases=new HashMap<>();
        Map<String,Matrix4f[]> poses=new HashMap<>();
        for(var d:doors){
                var model=DoorAssets.model(d.model);if(model==null)continue;
                var bounds=DoorCollision.bounds(d,model);
                if(bounds.distanceToSqr(camera)>range*range||!event.getFrustum().isVisible(bounds))continue;
                var c=CACHE.get(d.model);if(c==null&&uploads==before)c=get(d.model);if(c==null)continue;
                double phase=phases.computeIfAbsent(d.model,k->DoorPreview.phase(model));
                var bone=phase==0?c.closed:phase==1?c.opened:poses.computeIfAbsent(d.model,k->model.pose(phase));
                var modelTransform=d.transform();
                var world=PlatformRenderTransform.modelView(event.getModelViewMatrix(),d.origin,camera).mul(modelTransform);
                boolean lit=phase>0&&phase<1&&(System.nanoTime()/1e9*config.flashHz())%1<.5;
                int packed=DoorAmbientLight.sample(Minecraft.getInstance().level,d,model.closedBounds);
                draws.add(new Draw(c,world,modelTransform,bone,packed,lit,d.origin.distanceToSqr(camera)));
        }
    }
    private static void drawAll(List<Draw> draws,Matrix4f projection){
        // All solid frames first, then glass back-to-front across placed AND preview doors.
        draws.sort(Comparator.comparingDouble(Draw::distance).reversed());
        try(var lights=new DoorLightAttributes()){
            for(boolean translucent:new boolean[]{false,true})for(var d:draws)
                draw(d.cached,d.world,d.model,d.bones,projection,d.light,d.lit,lights,translucent);
        }finally{VertexBuffer.unbind();RenderSystem.setShaderColor(1,1,1,1);}
    }
    private static int renderDistance(){return PlatformRenderConfig.blocks(PlatformRenderConfig.DOOR_DISTANCE.get(),Minecraft.getInstance().options.renderDistance().get());}
    /** Both placed doors and editor previews use the same lightmap and emissive rules. */
    private static void draw(Cached c,Matrix4f world,Matrix4f model,Matrix4f[] bones,Matrix4f projection,int packed,boolean lit,DoorLightAttributes lights,boolean translucent){
        for(var mesh:c.meshes){
            if(mesh.key.translucent!=translucent)continue;
            boolean emissive=mesh.key.glow&&lit;
            var texture=c.textures.get(mesh.key.texture);
            var type=emissive?RenderType.entityTranslucentEmissive(texture):
                translucent?RenderType.entityTranslucent(texture):RenderType.entityCutoutNoCull(texture);
            type.setupRenderState();
            try{
                // Vanilla's emissive type disables depth writes; an opaque warning lamp
                // still occludes geometry behind it while illuminated.
                if(emissive&&!translucent)RenderSystem.depthMask(true);
                float shade=mesh.key.glow&&!lit?.32f:1;
                RenderSystem.setShaderColor(shade,shade,shade,1);
                mesh.vbo.bind();
                lights.set(mesh.lightAttribute,emissive?LightTexture.FULL_BRIGHT:packed);
                var modelPose=new Matrix4f(model).mul(bones[mesh.key.bone]);
                lights.frontFace(modelPose.determinant3x3()<0);
                try{
                    DoorModelLighting.draw(mesh.vbo,new Matrix4f(world).mul(bones[mesh.key.bone]),projection,modelPose,RenderSystem.getShader());
                }finally{lights.restoreArray(mesh.lightAttribute);}
            }finally{type.clearRenderState();}
        }
    }
    @EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Reload{
        @SubscribeEvent public static void reload(ModelEvent.BakingCompleted e){Minecraft.getInstance().execute(DoorRenderer::clear);}
    }
}

