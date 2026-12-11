package com.omiyaplus.railx.board.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import com.omiyaplus.railx.board.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class BoardRenderer implements BlockEntityRenderer<BoardEntity>{
    private static final ResourceLocation WHITE=ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(BoardContent.SEAT.get(),net.minecraft.client.renderer.entity.NoopRenderer::new);
        e.registerBlockEntityRenderer(BoardContent.ENTITY.get(),context->new BoardRenderer());
        BoardNetwork.clientOpen=msg->{var mc=Minecraft.getInstance();if(mc.level!=null&&mc.level.getBlockEntity(msg.pos()) instanceof BoardEntity b)mc.setScreen(b.fixture().isEmpty()||Fixture.display(b.fixture())||b.fixture().equals("speaker")?new BoardScreen(b,msg.catalog()):new FixtureScreen(b,msg.catalog()));};
        BoardNetwork.clientIcon=BoardFaces::receive;
    }
    @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent e){
        e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)manager->BoardFaces.reset());
    }
    @Override public AABB getRenderBoundingBox(BoardEntity b){return new AABB(b.getBlockPos()).inflate(b.placement().resized() || !b.placement().gateModel().isEmpty() || Minecraft.getInstance().screen instanceof FixtureScreen?48:6);}
    @Override public boolean shouldRender(BoardEntity board,net.minecraft.world.phys.Vec3 camera){
        if(!Fixture.sign(board.fixture()))return BlockEntityRenderer.super.shouldRender(board,camera);
        // Vanilla loads and draws terrain in chunk columns. A sign at the corner of a
        // visible chunk, or high on a station roof, must remain visible with that chunk.
        int radius=Minecraft.getInstance().options.getEffectiveRenderDistance();
        var viewer=net.minecraft.core.SectionPos.of(BlockPos.containing(camera));
        var owner=net.minecraft.core.SectionPos.of(board.getBlockPos());
        return Math.abs(viewer.x()-owner.x())<=radius && Math.abs(viewer.z()-owner.z())<=radius;
    }
    @Override public boolean shouldRenderOffScreen(BoardEntity b){return b.placement().resized();}
    @Override public void render(BoardEntity b,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        Fixture.Placement preview=Minecraft.getInstance().screen instanceof FixtureScreen editor ? editor.preview(b) : null;
        var design=preview!=null && Minecraft.getInstance().screen instanceof FixtureScreen ui?ui.design():b.design();
        if(!b.fixture().isEmpty()){
            var placed=preview==null?b.displayPlacement():((FixtureScreen)Minecraft.getInstance().screen).previewArtwork(preview);
            if(preview!=null || placed.resized() || !placed.gateModel().isEmpty()){
                var editor=preview!=null?(FixtureScreen)Minecraft.getInstance().screen:null;
                int count=editor==null||!Fixture.gate(b.fixture())?1:editor.previewCount();
                var step=count==1?new org.joml.Vector3f():Fixture.transform(b.fixture(),design,placed)
                    .transformDirection(new org.joml.Vector3f(1,0,0)).normalize().mul(editor.previewSpacing());
                pose.pushPose();
                for(int i=0;i<count;i++){
                    if(placed.gateModel().isEmpty() || !com.omiyaplus.railx.station.client.StationRenderer.drawGate(
                        placed.gateModel(),Fixture.transform(b.fixture(),design,placed),b.gatePhase(partial),pose,buffers,light))
                        FixtureArtwork.draw(b,design,placed,pose,buffers,light,true);
                    pose.translate(step.x,step.y,step.z);
                }
                pose.popPose();return;
            }
            if(b.displayPlacement().panels().isEmpty()&&!Fixture.display(b.fixture())&&!Fixture.gate(b.fixture()))return;
            FixtureArtwork.draw(b,b.design(),b.displayPlacement(),pose,buffers,light,false);
            return;
        }
        pose.pushPose();guidePose(pose,design,preview==null?b.placement():preview);
        boolean english=design.bilingual()&&b.getLevel().getGameTime()/100%2==1;
        var dimensions=preview==null?b.placement():preview;
        float sx=dimensions.width16()==0?1:dimensions.width16()/(16f*design.width());
        float sy=dimensions.height16()==0?1:dimensions.height16()/(16f*.58f);
        model(pose,buffers,design,b.kind(),b.feed(),light,english,b.getBlockPos(),sx,sy);pose.popPose();
    }
    static void guidePose(PoseStack pose,BoardDesign d,Fixture.Placement p){
        pose.mulPose(Fixture.transform("",d,p));
    }
    static void model(PoseStack pose,MultiBufferSource buffers,BoardDesign d,BoardDesign.Kind kind,BoardFeed feed,int light,boolean english,BlockPos pos){
        model(pose,buffers,d,kind,feed,light,english,pos,1,1);
    }
    private static void model(PoseStack pose,MultiBufferSource buffers,BoardDesign d,BoardDesign.Kind kind,BoardFeed feed,int light,boolean english,BlockPos pos,float sx,float sy){
        float x=d.width()/2f,y=kind==BoardDesign.Kind.CONCOURSE?.53f:.29f;
        var solid=buffers.getBuffer(RenderType.entityCutout(WHITE));
        box(pose,solid,-x,-y,-.075f,x,y,.075f,0xff384047,light);
        switch(d.mount()){
            case HANGING->{for(int side:new int[]{-1,1}){float a=x*.65f*side;box(pose,solid,a-.024f,y,-.025f,a+.024f,Math.max(.46f,y+.16f),.025f,0xff85898a,light);}}
            case WALL->box(pose,solid,-x*.55f,-.08f,-.49f,x*.55f,.08f,-.075f,0xff666a6b,light);
            case POST->box(pose,solid,-.055f,Math.min(-.55f,-y-.08f),-.055f,.055f,-y,.055f,0xff808385,light);
        }
        for(int side=0;side<2;side++){
            pose.pushPose();if(side==1)pose.mulPose(Axis.YP.rotationDegrees(180));
            var tex=BoardFaces.face(d,kind,feed,side==1,english,pos);
            var face=buffers.getBuffer(RenderType.entityCutout(tex));
            if(sx!=sy){
                var bg=buffers.getBuffer(RenderType.entityCutout(WHITE));
                quad(pose,bg,x-.028f,y-.025f,.076f,0xffecebde,light);
                pose.scale(Math.min(1,sy/sx),Math.min(1,sx/sy),1);
                face=buffers.getBuffer(RenderType.entityCutout(tex));
            }
            quad(pose,face,x-.028f,y-.025f,.077f,0xffffffff,kind==BoardDesign.Kind.GUIDE?light:LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
    }
    private static void box(PoseStack pose,VertexConsumer v,float x1,float y1,float z1,float x2,float y2,float z2,int color,int light){
        float x=(x2-x1)/2,y=(y2-y1)/2,z=(z2-z1)/2;
        pose.pushPose();pose.translate(x1+x,y1+y,z1+z);
        for(int i=0;i<6;i++){
            pose.pushPose();
            if(i<4){pose.mulPose(Axis.YP.rotationDegrees(90*i));quad(pose,v,(i%2==0)?x:z,y,(i%2==0)?z:x,color,light);}
            else{pose.mulPose(Axis.XP.rotationDegrees(i==4?-90:90));quad(pose,v,x,z,y,color,light);}
            pose.popPose();
        }
        pose.popPose();
    }
    private static void quad(PoseStack p,VertexConsumer v,float x,float y,float z,int color,int light){
        vertex(p,v,-x,-y,z,1,1,color,light);vertex(p,v,x,-y,z,0,1,color,light);
        vertex(p,v,x,y,z,0,0,color,light);vertex(p,v,-x,y,z,1,0,color,light);
    }
    private static void vertex(PoseStack p,VertexConsumer v,float x,float y,float z,float u,float t,int color,int light){
        v.addVertex(p.last(),x,y,z).setColor(color).setUv(1-u,t).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p.last(),0,0,1);
    }
}
