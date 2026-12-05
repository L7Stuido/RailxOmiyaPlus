package com.omiyaplus.railx.platform.client;

import com.mojang.blaze3d.vertex.*;
import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.config.PlatformRenderConfig;
import com.omiyaplus.railx.platform.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.joml.Matrix4f;
import java.util.*;

/** Curves are baked once into local VBOs. Frames submit matrices, never replay every model face. */
@EventBusSubscriber(modid=RailxOmiyaPlus.MOD_ID,value=Dist.CLIENT)
public final class PlatformRenderer {
    private record Cached(PlatformGeometry geometry,VertexBuffer buffer,int lightHash,int bytes) {}
    private record Upload(VertexBuffer buffer,int bytes) {}
    private record Vertex(double x,double y,double z,float u,float v) {
        Vertex lerp(Vertex b,double f){return new Vertex(x+(b.x-x)*f,y+(b.y-y)*f,z+(b.z-z)*f,(float)(u+(b.u-u)*f),(float)(v+(b.v-v)*f));}
    }
    private static final Map<UUID,Cached> meshes=new LinkedHashMap<>(32,.75f,true);
    private static final long GPU_BUDGET=96L*1024*1024;
    private static ClientLevel level;
    private static volatile boolean reload;
    public static void reload(){reload=true;}
    private static void clear(){for(var mesh:meshes.values())mesh.buffer.close();meshes.clear();}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){clear();level=null;PlatformClientState.clear();}
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        if(level!=mc.level||reload){clear();level=mc.level;reload=false;}
        var index=PlatformClientState.get(level.dimension().location().toString());if(index==null)return;
        for(var it=meshes.entrySet().iterator();it.hasNext();){var entry=it.next();if(index.geometry(entry.getKey())!=entry.getValue().geometry){entry.getValue().buffer.close();it.remove();}}
        Vec3 camera=event.getCamera().getPosition();boolean built=false;
        double range=PlatformRenderConfig.blocks(PlatformRenderConfig.PLATFORM_DISTANCE.get(),mc.options.renderDistance().get());
        var renderType=RenderType.solid();renderType.setupRenderState();
        try{
            for(var geometry:index.geometries()){
                if(geometry.bounds.distanceToSqr(camera)>range*range||!event.getFrustum().isVisible(geometry.bounds))continue;
                var cached=meshes.get(geometry.curve.id());
                int light=cached==null?lightHash(geometry):(level.getGameTime()%20==0?lightHash(geometry):cached.lightHash);
                if((cached==null||cached.lightHash!=light)&&!built){
                    if(cached!=null)cached.buffer.close();
                    var upload=bake(geometry);cached=new Cached(geometry,upload.buffer,light,upload.bytes);meshes.put(geometry.curve.id(),cached);built=true;
                }
                if(cached==null)continue;
                // The stage's entity PoseStack is identity. drawWithShader does not apply
                // RenderSystem's view stack: explicitly use the camera model-view once.
                Matrix4f pose=PlatformRenderTransform.modelView(event.getModelViewMatrix(),geometry.curve.a(),camera);
                cached.buffer.bind();cached.buffer.drawWithShader(pose,event.getProjectionMatrix(),GameRenderer.getRendertypeSolidShader());
            }
        }finally{VertexBuffer.unbind();renderType.clearRenderState();}
        long bytes=meshes.values().stream().mapToLong(Cached::bytes).sum();
        var eviction=meshes.entrySet().iterator();while(bytes>GPU_BUDGET&&eviction.hasNext()){
            var cached=eviction.next().getValue();bytes-=cached.bytes;cached.buffer.close();eviction.remove();
        }
    }
    private static int lightHash(PlatformGeometry g){
        int hash=1;for(double s=.5;s<g.length;s+=1)hash=31*hash+LevelRenderer.getLightColor(level,BlockPos.containing(g.point(s,0,1.05)));return hash;
    }
    private static Upload bake(PlatformGeometry g){
        var state=PlatformContent.EDGE.get().defaultBlockState().setValue(PlatformBlock.STYLE,g.curve.style());
        var model=Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        List<net.minecraft.client.renderer.block.model.BakedQuad> quads=new ArrayList<>();
        quads.addAll(model.getQuads(state,null,RandomSource.create(0)));
        for(Direction side:Direction.values())quads.addAll(model.getQuads(state,side,RandomSource.create(0)));
        try(var bytes=new ByteBufferBuilder(256*1024)){
            var builder=new BufferBuilder(bytes,VertexFormat.Mode.QUADS,DefaultVertexFormat.BLOCK);
            for(double s=g.startInset();s<g.length-g.endInset()-1e-8;s+=1){
                double tile=Math.min(1,g.length-g.endInset()-s);
                for(var quad:quads){
                    int[] raw=quad.getVertices();int stride=raw.length/4;List<Vertex> vertices=new ArrayList<>();
                    for(int i=0;i<4;i++){int o=i*stride;vertices.add(new Vertex(Float.intBitsToFloat(raw[o]),Float.intBitsToFloat(raw[o+1]),Float.intBitsToFloat(raw[o+2]),Float.intBitsToFloat(raw[o+4]),Float.intBitsToFloat(raw[o+5])));}
                    vertices=clip(vertices,tile);if(vertices.size()<3)continue;
                    Vec3 normal=Vec3.atLowerCornerOf(quad.getDirection().getNormal());
                    // Clipped cuboid faces remain quads. A degenerate fourth vertex supports a triangular cap.
                    for(int i=1;i<vertices.size()-1;i++){
                        emit(builder,g,s,vertices.get(0),normal);emit(builder,g,s,vertices.get(i),normal);
                        emit(builder,g,s,vertices.get(i+1),normal);emit(builder,g,s,vertices.get(i+1),normal);
                    }
                }
            }
            var mesh=builder.buildOrThrow();int size=mesh.drawState().vertexCount()*DefaultVertexFormat.BLOCK.getVertexSize();
            var buffer=new VertexBuffer(VertexBuffer.Usage.STATIC);buffer.bind();buffer.upload(mesh);VertexBuffer.unbind();return new Upload(buffer,size);
        }
    }
    private static void emit(BufferBuilder out,PlatformGeometry g,double start,Vertex v,Vec3 n){
        double s=start+v.z;Vec3 p=g.point(s,v.x-.5,v.y).subtract(g.curve.a());Vec3 normal=g.frame(g.parameter(s)).transform(n.x,n.y,n.z);
        float nx=(float)normal.x,ny=(float)normal.y,nz=(float)normal.z;
        float shade=n.y>0?.98f:n.y<0?.5f:.75f;
        int light=LevelRenderer.getLightColor(level,BlockPos.containing(g.point(s,v.x-.5,Math.max(1.05,v.y))));
        out.addVertex((float)p.x,(float)p.y,(float)p.z).setColor(shade,shade,shade,1).setUv(v.u,v.v).setLight(light).setNormal(nx,ny,nz);
    }
    private static List<Vertex> clip(List<Vertex> input,double z){
        List<Vertex> out=new ArrayList<>();Vertex last=input.getLast();boolean was=last.z<=z;
        for(Vertex v:input){boolean in=v.z<=z;if(in!=was)out.add(last.lerp(v,(z-last.z)/(v.z-last.z)));if(in)out.add(v);last=v;was=in;}return out;
    }
    @EventBusSubscriber(modid=RailxOmiyaPlus.MOD_ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Resources {
        @SubscribeEvent public static void baked(ModelEvent.BakingCompleted event){reload();}
    }
}
