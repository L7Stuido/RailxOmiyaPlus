package com.omiyaplus.railx.station.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.client.PlatformRenderTransform;
import com.omiyaplus.railx.platform.door.*;
import com.omiyaplus.railx.platform.door.client.*;
import com.omiyaplus.railx.station.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.joml.*;
import java.lang.Math;
import java.io.ByteArrayInputStream;
import java.util.*;
import java.util.concurrent.*;

/** Batches static module faces by section and texture. Only nearby tread belts have separate draws. */
@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class StationRenderer {
    record Part(StationSpan span,PlatformGeometry deck,String id,int i,int count,Vec3 start,Vec3 end,boolean startPost,boolean endPost){
        Part(StationSpan span,PlatformGeometry deck,String id,int i,int count,Vec3 start,Vec3 end) {
            this(span,deck,id,i,count,start,end,true,true);
        }
    }
    private static final double FINISH = 1d/32;
    enum Tread { RUN, LOWER, UPPER }
    private record Surface(ResourceLocation texture,boolean glass,boolean lamp,StationSpan belt,Tread tread){}
    private record Batch(Surface surface,VertexBuffer buffer,int vertices){}
    private record Definition(Map<DoorRenderer.Key,List<float[]>> faces,Matrix4f[] pose,DoorModel model){}
    private static final Map<String,CompletableFuture<Definition>> defs=new HashMap<>();
    private static final Map<String,List<ResourceLocation>> textures=new HashMap<>();
    private static final Map<Long,Section> sections=new LinkedHashMap<>();
    private static Object scene;
    private static long snapshot=-1;
    private static final ThreadPoolExecutor workers=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(2),r->{var t=new Thread(r,"ROP station geometry");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    private static ShaderInstance shader;
    public static long uploads,draws,verts,culled;
    private static final class Section {
        final List<Part> parts;
        final Vec3 origin;
        final AABB bounds;
        List<Batch> near,far;
        long lastDraw,lightTick;
        int light;
        CompletableFuture<Map<Surface,it.unimi.dsi.fastutil.floats.FloatArrayList>> pending;
        boolean pendingFar;
        Section(long key,List<Part> parts){
            this.parts=List.copyOf(parts);origin=Vec3.atLowerCornerOf(SectionPos.of(key).origin());
            AABB b=new AABB(parts.getFirst().start,parts.getFirst().end);
            for(var p:parts)b=b.minmax(new AABB(p.start,p.end));bounds=b.inflate(16);
        }
        void close(){if(pending!=null){pending.cancel(false);pending=null;}closeList(near);closeList(far);near=far=null;}
    }
    private static void closeList(List<Batch> list){if(list!=null)list.forEach(b->b.buffer.close());}
    public static void clear(){
        sections.values().forEach(Section::close);sections.clear();defs.clear();snapshot=-1;scene=null;
        for(var list:textures.values())list.forEach(Minecraft.getInstance().getTextureManager()::release);textures.clear();
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){clear();}
    @EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Reload{
        @SubscribeEvent public static void reload(ModelEvent.BakingCompleted e){Minecraft.getInstance().execute(StationRenderer::clear);}
    }
    private static Definition definition(String id){
        var future=defs.get(id);
        if(future==null){
            if(!id.startsWith("station:")&&DoorAssets.model(id)==null){DoorClientAssets.need(id,false);return null;}
            try{future=CompletableFuture.supplyAsync(()->{
                var m=DoorAssets.model(id);return new Definition(DoorRenderer.compile(m),m.pose(0),m);
            },DoorAssets.IO);defs.put(id,future);}catch(RejectedExecutionException busy){return null;}
        }
        return future.isCompletedExceptionally()?null:future.getNow(null);
    }
    private static List<ResourceLocation> textures(String id,DoorModel model){
        return textures.computeIfAbsent(id,k->{List<ResourceLocation> out=new ArrayList<>();
            for(var t:model.textures)try{out.add(Minecraft.getInstance().getTextureManager().register("omiya_station",new DynamicTexture(NativeImage.read(new ByteArrayInputStream(t.png())))));}
            catch(java.io.IOException e){throw new IllegalStateException(e);}return out;});
    }
    private static void add(Map<Long,List<Part>> groups,Part p){
        long key=SectionPos.asLong(BlockPos.containing(p.start.lerp(p.end,.5)));
        groups.computeIfAbsent(key,k->new ArrayList<>()).add(p);
    }
    private static void update(PlatformIndex decks){
        if(scene==PlatformClientState.stations && snapshot==PlatformClientState.version() && !StationScreen.changed)return;
        StationScreen.changed=false;Map<Long,List<Part>> groups=new LinkedHashMap<>();
        for(var actual:PlatformClientState.stations.all()){
            var s=StationScreen.preview(actual);int n=s.modules();
            boolean startPost=!s.kind().railing() || ownsFencePost(s,s.nodeA());
            boolean endPost=!s.kind().railing() || ownsFencePost(s,s.nodeB());
            for(int i=0;i<n;i++)add(groups,new Part(s,null,s.asset(),i,n,s.at(i/(double)n),s.at((i+1d)/n),
                i>0 || startPost,i==n-1 && endPost));
        }
        if(decks!=null)for(var g:decks.geometries()){
            String id=deckModel(g.curve.id());if(id.isEmpty())continue;
            int n=Math.max(1,(int)Math.ceil(g.length));for(int i=0;i<n;i++)add(groups,new Part(null,g,id,i,n,g.point(i*g.length/n,0,0),g.point((i+1)*g.length/n,0,0)));
        }
        sections.entrySet().removeIf(e->{if(e.getValue().parts.equals(groups.get(e.getKey())))return false;e.getValue().close();return true;});
        groups.forEach((k,v)->sections.computeIfAbsent(k,unused->new Section(k,v)));
        snapshot=PlatformClientState.version();scene=PlatformClientState.stations;
    }
    private static boolean ownsFencePost(StationSpan s,BlockPos node) {
        return PlatformClientState.stations.links(node).stream().filter(link->link.kind().railing() && link.model().isEmpty())
            .noneMatch(link->link.control().compareTo(s.control())<0);
    }
    public static String deckModel(UUID id){return StationScreen.deckPreview(id,PlatformClientState.deckModels.getOrDefault(id,""));}
    public static boolean drawGate(String id,Matrix4f matrix,float phase,PoseStack pose,MultiBufferSource buffers,int light){
        var d=definition(id);if(d==null)return false;
        var images=textures(id,d.model);var bones=d.model.pose(phase);
        pose.pushPose();pose.mulPose(matrix);
        for(var entry:d.faces.entrySet()){
            var k=entry.getKey();var out=buffers.getBuffer(k.translucent()?RenderType.entityTranslucent(images.get(k.texture())):RenderType.entityCutoutNoCull(images.get(k.texture())));
            pose.pushPose();pose.mulPose(bones[k.bone()]);
            for(var v:entry.getValue())out.addVertex(pose.last().pose(),v[0],v[1],v[2]).setColor(-1).setUv(v[3],v[4])
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(k.glow()?LightTexture.FULL_BRIGHT:light).setNormal(pose.last(),v[5],v[6],v[7]);
            pose.popPose();
        }
        pose.popPose();return true;
    }
    static void miniature(net.minecraft.client.gui.GuiGraphics gui,String id,int x,int y,float extent,float yaw){
        var d=definition(id);if(d==null)return;
        var images=textures(id,d.model);var box=d.model.closedBounds;
        var pose=gui.pose();var center=box.getCenter();float scale=(float)(extent*.65/Math.max(1,Math.max(box.getXsize(),Math.max(box.getYsize(),box.getZsize()))));
        gui.flush();pose.pushPose();pose.translate(x,y,180);pose.scale(scale,-scale,scale);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(22));pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(yaw));pose.translate(-center.x,-center.y,-center.z);
        var buffers=Minecraft.getInstance().renderBuffers().bufferSource();
        for(var e:d.faces.entrySet()){
            var k=e.getKey();var out=buffers.getBuffer(k.translucent()?RenderType.entityTranslucent(images.get(k.texture())):RenderType.entityCutoutNoCull(images.get(k.texture())));
            pose.pushPose();pose.mulPose(d.pose[k.bone()]);
            for(var v:e.getValue())out.addVertex(pose.last().pose(),v[0],v[1],v[2]).setColor(-1).setUv(v[3],v[4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(),v[5],v[6],v[7]);
            pose.popPose();
        }
        buffers.endBatch();pose.popPose();
    }
    private static String group(Definition def,int owner){
        for(int i=owner;i>0;i=def.model.bones.get(i).parent()){
            String name=def.model.groupNames.getOrDefault(def.model.bones.get(i).id(),"").toLowerCase(Locale.ROOT);
            if(Set.of("lower_landing","upper_landing","steps","lighting","services","start_post","end_post").contains(name))return name;
        }return "";
    }
    static Vec3 point(Part p,Vector3f v,String group,AABB modelBounds){
        if(p.deck!=null){
            double localZ=(v.z-modelBounds.minZ)/Math.max(.001,modelBounds.getZsize());
            double s=(p.i+localZ)*p.deck.length/p.count;
            return p.deck.point(s,StationDecks.side(p.deck)*(1+v.x-modelBounds.minX),PlatformGeometry.TOP+v.y-modelBounds.maxY);
        }
        var s=p.span;double t=v.z/4;
        Vec3 u=p.end.subtract(p.start).multiply(1,0,1).normalize();
        Vec3 right=new Vec3(u.z,0,-u.x);
        if(s.kind().railing()) {
            double at=v.z/2d;
            // Posts have a fixed cross-section and remain vertical on a grade.
            double anchor=group.equals("start_post")?0:group.equals("end_post")?1:at;
            return p.start.lerp(p.end,anchor).add(u.scale((at-anchor)*2)).add(right.scale(v.x))
                .add(0,v.y+s.crossRise(v.x,(p.i+anchor)/p.count),0);
        }
        if(s.kind()==StationSpan.Kind.CANOPY){
            return s.canopyPoint(p.i,p.count,v.x,v.y,v.z);
        }
        double run=p.start.distanceTo(new Vec3(p.end.x,p.start.y,p.end.z));
        double rise=p.end.y-p.start.y;
        double progress=(p.i+t)/p.count;
        boolean fitted=s.kind()==StationSpan.Kind.ESCALATOR && s.model().isEmpty();
        // Linear edge elevations allow the moving steps to share one shear transform.
        double cross=fitted ? net.minecraft.util.Mth.lerp(Math.clamp(progress,0,1),s.crossRise(v.x,0),s.crossRise(v.x,1))
                : s.crossRise(v.x,progress);
        // Lift the landing finish above the support block, including on imported models.
        if(group.equals("lower_landing"))return p.start.add(u.scale(v.z)).add(right.scale(v.x)).add(0,v.y+cross+FINISH,0);
        if(group.equals("upper_landing"))return p.end.add(u.scale(v.z-4)).add(right.scale(v.x)).add(0,v.y-2+cross+FINISH,0);
        // Keep the fitted cross section of the built-in balustrade at its installed height.
        // The reference flight rises 2 blocks over 4. Moving treads still meet the real step pitch.
        double y=v.y*rise/2;
        if(fitted) y=FINISH+(group.equals("steps") ? y : t*rise+(v.y-2*t));
        return p.start.add(u.scale(t*run)).add(right.scale(v.x)).add(0,y+cross,0);
    }
    private record Samples(int base,int underside,int exterior){}
    private static Samples sample(Part p,Definition def){
        var level=Minecraft.getInstance().level;
        var middle=p.start.lerp(p.end,.5);
        int base=LevelRenderer.getLightColor(level,BlockPos.containing(middle.add(0,.6,0)));
        if(p.span==null||p.span.kind()!=StationSpan.Kind.CANOPY)return new Samples(base,base,base);
        double top=def.model.closedBounds.maxY;
        var under=BlockPos.containing(middle.add(0,top-.8,0));
        var above=BlockPos.containing(middle.x,Math.ceil(middle.y+top)+1,middle.z);
        int outside=LevelRenderer.getLightColor(level,above);
        return new Samples(base,LevelRenderer.getLightColor(level,under),outside);
    }
    private record Input(Part part,Definition definition,List<ResourceLocation> images,Samples light){}
    private static final int VERTEX_FLOATS=9;
    private static List<Batch> bake(Section sec,boolean far){
        if(sec.pending==null){
            if(workers.getQueue().remainingCapacity()==0)return null;
            var inputs=new ArrayList<Input>();
            for(var p:sec.parts){var def=definition(p.id);if(def==null)return null;
                inputs.add(new Input(p,def,textures(p.id,def.model),sample(p,def)));
            }
            sec.pendingFar=far;
            try{sec.pending=CompletableFuture.supplyAsync(()->vertices(inputs,sec.origin,far),workers);}catch(RejectedExecutionException busy){return null;}
            return null;
        }
        if(!sec.pending.isDone())return null;
        var geometry=sec.pending.join();sec.pending=null;
        if(sec.pendingFar!=far)return null;
        List<Batch> out=new ArrayList<>();
        try{
            for(var entry:geometry.entrySet()){
                var values=entry.getValue();if(values.isEmpty())continue;
                try(var memory=new ByteBufferBuilder(32768)){
                    var builder=new BufferBuilder(memory,VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
                    var v=values.elements();
                    for(int i=0;i<values.size();i+=VERTEX_FLOATS)builder.addVertex(v[i],v[i+1],v[i+2]).setColor(-1).setUv(v[i+3],v[i+4])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight((int)v[i+8]).setNormal(v[i+5],v[i+6],v[i+7]);
                    var mesh=builder.buildOrThrow();var vbo=new VertexBuffer(VertexBuffer.Usage.STATIC);vbo.bind();vbo.upload(mesh);
                    out.add(new Batch(entry.getKey(),vbo,values.size()/VERTEX_FLOATS));
                }
            }
            uploads++;return out;
        }catch(RuntimeException e){closeList(out);throw e;}finally{VertexBuffer.unbind();}
    }
    private static Map<Surface,it.unimi.dsi.fastutil.floats.FloatArrayList> vertices(List<Input> inputs,Vec3 origin,boolean far){
        var buffers=new LinkedHashMap<Surface,it.unimi.dsi.fastutil.floats.FloatArrayList>();
        for(var input:inputs){
            var p=input.part;var def=input.definition;var images=input.images;
            for(var e:def.faces.entrySet()){
                var k=e.getKey();String g=group(def,k.bone());
                if(p.span!=null && p.span.kind().railing() && ((g.equals("start_post") && !p.startPost)
                    || (g.equals("end_post") && !p.endPost)))continue;
                if(g.equals("lower_landing")&&p.i!=0 || g.equals("upper_landing")&&p.i+1!=p.count)continue;
                if(far&&!k.glow()&&(g.equals("lighting")||g.equals("services")))continue;
                var belt=!far&&p.span!=null&&p.span.kind()==StationSpan.Kind.ESCALATOR&&g.equals("steps")?p.span:null;
                boolean comb=belt!=null && belt.model().isEmpty()
                        && "comb_tread".equals(def.model.groupNames.get(def.model.bones.get(k.bone()).id()));
                Tread tread=comb && p.i==0 ? Tread.LOWER : Tread.RUN;
                var material=new Surface(images.get(k.texture()),k.translucent(),k.glow(),belt,tread);
                if(comb && p.i+1==p.count){
                    // One extra tread emerges at the exit as the first one retracts.
                    var exit=new Surface(material.texture,false,false,belt,Tread.UPPER);
                    append(buffers,input,origin,exit,k,e.getValue(),g,far);
                }
                append(buffers,input,origin,material,k,e.getValue(),g,far);
            }
        }
        return buffers;
    }
    private static void append(Map<Surface,it.unimi.dsi.fastutil.floats.FloatArrayList> buffers,
                               Input input,Vec3 origin,Surface material,DoorRenderer.Key k,
                               List<float[]> vertices,String g,boolean far){
        var p=input.part;
        var def=input.definition;
        boolean simplify=far && !k.glow() && !(p.span!=null && p.span.kind()==StationSpan.Kind.ESCALATOR && p.span.model().isEmpty());
        var sink=buffers.computeIfAbsent(material,unused->new it.unimi.dsi.fastutil.floats.FloatArrayList());
        Vec3[] quad=new Vec3[4];for(int i=0;i<vertices.size();i+=4){
            for(int j=0;j<4;j++){
                var v=vertices.get(i+j);
                var local=def.pose[k.bone()].transformPosition(new Vector3f(v[0],v[1],v[2]));
                if(material.tread==Tread.UPPER)local.add(0,1.75f,3.5f);
                quad[j]=point(p,local,g,def.model.closedBounds).subtract(origin);
            }
            var cross=quad[1].subtract(quad[0]).cross(quad[2].subtract(quad[0]));
            if(simplify && cross.lengthSqr()<.0025)continue;
            Vec3 n=cross.normalize();
            double localHeight=(quad[0].y+quad[2].y)*.5+origin.y-(p.start.y+p.end.y)*.5;
            boolean canopy=p.span!=null&&p.span.kind()==StationSpan.Kind.CANOPY;
            int light=input.light.base;
            if(canopy&&localHeight>def.model.closedBounds.maxY*.45)
                light=n.y>.25&&localHeight>def.model.closedBounds.maxY-.5?input.light.exterior:input.light.underside;
            if(k.glow())light=LightTexture.FULL_BRIGHT;
            for(int j=0;j<4;j++){var q=quad[j];var v=vertices.get(i+j);
                sink.add((float)q.x);sink.add((float)q.y);sink.add((float)q.z);sink.add(v[3]);sink.add(v[4]);sink.add((float)n.x);sink.add((float)n.y);sink.add((float)n.z);sink.add(light);}
        }
    }
    // Each cycle leaves one pitch split between two end pieces. Scale only along
    // the run and rise about the comb line, keeping the full width and crossfall.
    static Matrix4f treadTransform(StationSpan span,Tread part,Vec3 origin,double phase) {
        Vec3 axis=span.along();
        double rightX=axis.z, rightZ=-axis.x;
        double scale=1, shear=0;
        Vec3 offset;
        if(part==Tread.RUN){
            double dt=(phase-1)/(span.modules()*8);
            offset=span.b().subtract(span.a()).scale(dt);
            shear=(span.crossRise(1,1)-span.crossRise(1,0))*dt;
            // Vertex buffers use section coordinates. Measure lateral distance
            // from the belt centreline even when a flight crosses sections.
            double lateral=(span.a().x-origin.x)*rightX+(span.a().z-origin.z)*rightZ;
            offset=offset.add(0,-shear*lateral,0);
        }else{
            boolean lower=part==Tread.LOWER;
            scale=lower?phase:1-phase;
            shear=(1-scale)*span.crossRise(1,lower?0:1);
            offset=(lower?span.a():span.b()).add(0,FINISH,0).subtract(origin);
        }
        double keep=1-scale;
        Matrix4f transform=new Matrix4f().translation((float)offset.x,(float)offset.y,(float)offset.z);
        transform.m00((float)(scale+keep*rightX*rightX)).m02((float)(keep*rightX*rightZ))
                .m20((float)(keep*rightX*rightZ)).m22((float)(scale+keep*rightZ*rightZ))
                .m01((float)(shear*rightX)).m11((float)scale).m21((float)(shear*rightZ));
        if(part!=Tread.RUN)transform.translate((float)-offset.x,(float)-offset.y,(float)-offset.z);
        return transform;
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return;
        if(com.omiyaplus.railx.lod.TrackFaceCulling.shadowPass())return;
        draw(e.getModelViewMatrix(),e.getProjectionMatrix(),e.getFrustum(),e.getCamera().getPosition(),e.getPartialTick().getGameTimeDeltaPartialTick(false),false);
    }
    public static void draw(Matrix4f modelView,Matrix4f projection,net.minecraft.client.renderer.culling.Frustum frustum,Vec3 camera,float partial,boolean shadow){
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        if(!shadow){var current=GameRenderer.getRendertypeEntityCutoutNoCullShader();if(shader!=current){clear();shader=current;}}
        update(PlatformClientState.get(mc.level.dimension().location().toString()));
        long tick=mc.level.getGameTime();
        double lod=com.omiyaplus.railx.config.PlatformRenderConfig.STATION_LOD.get();
        double range=com.omiyaplus.railx.config.PlatformRenderConfig.blocks(com.omiyaplus.railx.config.PlatformRenderConfig.PLATFORM_DISTANCE.get(),mc.options.renderDistance().get());
        boolean built=false;List<Section> visible=new ArrayList<>();
        for(var s:sections.values()){
            if(s.bounds.distanceToSqr(camera)>range*range||!frustum.isVisible(s.bounds)){culled++;if(!shadow&&tick-s.lastDraw>200&&(s.near!=null||s.far!=null))s.close();continue;}
            s.lastDraw=tick;
            if(!shadow&&tick-s.lightTick>=20){s.lightTick=tick;
                int light=0;for(var p:s.parts){var def=definition(p.id);if(def!=null)light=31*light+sample(p,def).hashCode();}
                if(s.light!=0&&light!=s.light)s.close();s.light=light;}
            visible.add(s);
        }
        if(visible.isEmpty())return;
        visible.sort(Comparator.comparingDouble(s->s.bounds.distanceToSqr(camera)));
        for(var s:visible){boolean far=s.bounds.distanceToSqr(camera)>lod*lod;
            if(!built&&(far?s.far:s.near)==null){
                var result=bake(s,far);if(result!=null){if(far)s.far=result;else s.near=result;built=true;}
            }
        }
        for(boolean translucent:new boolean[]{false,true}){
            for(int i=0;i<visible.size();i++){
                var s=visible.get(translucent?visible.size()-1-i:i);boolean far=s.bounds.distanceToSqr(camera)>lod*lod;
                var batches=far?s.far:s.near;if(batches==null)batches=far?s.near:s.far;if(batches==null)continue;
                var view=PlatformRenderTransform.modelView(modelView,s.origin,camera);
                for(var b:batches){
                    if(b.surface.glass!=translucent||(shadow&&translucent))continue;
                    var type=b.surface.lamp&&!shadow?RenderType.entityTranslucentEmissive(b.surface.texture):translucent?RenderType.entityTranslucent(b.surface.texture):RenderType.entityCutoutNoCull(b.surface.texture);
                    type.setupRenderState();
                    try{
                        if(b.surface.lamp&&!translucent)RenderSystem.depthMask(true);
                        var matrix=view;var belt=b.surface.belt;
                        if(belt!=null){
                            double pitch=belt.run()/(belt.modules()*8),grade=(belt.b().y-belt.a().y)/belt.run();
                            double t=(tick+partial)*.05/Math.sqrt(1+grade*grade)/pitch;
                            double phase=t-Math.floor(t);
                            boolean stopped=belt.powered(mc.level);
                            if(belt.model().isEmpty()){
                                if(belt.reverse())phase=1-phase;
                                if(stopped)phase=1;
                                if((phase==1&&b.surface.tread==Tread.UPPER)||(phase==0&&b.surface.tread==Tread.LOWER))continue;
                                matrix=new Matrix4f(view).mul(treadTransform(belt,b.surface.tread,s.origin,phase));
                            }else if(!stopped){
                                double shift=(phase-.5)*pitch*(belt.reverse()?-1:1);
                                Vec3 move=belt.along().scale(shift).add(0,shift*grade,0);
                                matrix=new Matrix4f(view).translate((float)move.x,(float)move.y,(float)move.z);
                            }
                        }
                        b.buffer.bind();b.buffer.drawWithShader(matrix,projection,RenderSystem.getShader());if(!shadow){draws++;verts+=b.vertices;}
                    }finally{type.clearRenderState();}
                }
            }
        }
        VertexBuffer.unbind();
    }
}
