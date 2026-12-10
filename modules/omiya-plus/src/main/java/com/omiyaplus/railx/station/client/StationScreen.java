package com.omiyaplus.railx.station.client;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.door.client.DoorClientAssets;
import com.omiyaplus.railx.station.*;
import com.simibubi.create.AllItems;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import com.omiyaplus.railx.board.client.InspectorButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import java.nio.file.Path;
import java.util.*;

@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class StationScreen extends Screen {
    static boolean changed;
    private final BlockPos node;
    private StationSpan span;
    private final List<StationSpan> links;
    private final List<UUID> curves;
    private int selected;
    private String initial,draft,label;
    private boolean reversed;
    private float yaw=150,zoom=1;
    private StationScreen(BlockPos pos){
        super(Component.literal("车站设施模型"));node=pos;
        var mc=Minecraft.getInstance();
        links=PlatformClientState.stations.links(pos);span=links.isEmpty()?null:links.getFirst();
        var idx=PlatformClientState.get(mc.level.dimension().location().toString());
        curves=idx==null?List.of():idx.geometries().stream().filter(g->g.curve.touches(pos)).map(g->g.curve.id()).toList();
        reset();
    }
    private UUID curve(){return span==null&&!curves.isEmpty()?curves.get(selected):null;}
    private void reset(){initial=span!=null?span.model():PlatformClientState.deckModels.getOrDefault(curve(),"");draft=initial;
        reversed=span!=null&&span.reverse();label=draft.isEmpty()?"内置模型":draft.substring(0,12);changed=true;}
    static StationSpan preview(StationSpan s){if(Minecraft.getInstance().screen instanceof StationGeometryScreen ui)return ui.preview(s);return Minecraft.getInstance().screen instanceof StationScreen ui && ui.span!=null&&s.control().equals(ui.span.control())?s.appearance(ui.draft,ui.reversed):s;}
    static String deckPreview(UUID curve,String model){return Minecraft.getInstance().screen instanceof StationScreen ui && curve.equals(ui.curve())?ui.draft:model;}
    @Override protected void init(){
        int top=40;
        button(top,"导入 .bbmodel…",this::pick);button(top+24,"内置模型",()->{draft="";label="内置模型";changed=true;});
        if(span!=null&&span.kind()==StationSpan.Kind.ESCALATOR)button(top+48,reversed?"下行":"上行",()->{reversed=!reversed;changed=true;rebuildWidgets();});
        if(links.size()>1)button(top+96,"设施 "+(selected+1)+" / "+links.size(),()->{
            selected=(selected+1)%links.size();span=links.get(selected);reset();rebuildWidgets();});
        if(span==null&&curves.size()>1)button(top+48,"连接 "+(selected+1)+" / "+curves.size(),()->{selected=(selected+1)%curves.size();reset();rebuildWidgets();});
        if(span!=null)button(top+72,"位置与角度",()->minecraft.setScreen(new StationGeometryScreen(this,span,node)));
        button(height-32,"应用",()->{
            if(span==null&&curve()==null)return;
            PacketDistributor.sendToServer(new StationEdit(node,span==null?node:span.control(),curve(),initial,draft,reversed,span!=null&&span.reverse()));onClose();});
    }
    private void button(int y,String name,Runnable action){addRenderableWidget(new InspectorButton(12,y,110,20,name,name.equals("应用")?InspectorButton.Style.PRIMARY:InspectorButton.Style.NORMAL,b->action.run()));}
    private void pick(){Thread.ofPlatform().daemon().name("station-model-picker").start(()->{
        String path;try(var stack=MemoryStack.stackPush()){path=TinyFileDialogs.tinyfd_openFileDialog("Station model",null,stack.pointers(stack.UTF8("*.bbmodel")),"Blockbench",false);}
        if(path!=null)Minecraft.getInstance().execute(()->{if(Minecraft.getInstance().screen==this)importModel(Path.of(path));});});}
    public void importModel(Path path){final int slot=selected;
        DoorClientAssets.importFile(node,path,false,id->{if(Minecraft.getInstance().screen!=this||selected!=slot)return;
            draft=id;label=path.getFileName().toString();changed=true;},true);}
    @Override public void onFilesDrop(List<Path> paths){if(!paths.isEmpty())importModel(paths.getFirst());}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float tick){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        g.fill(131,5,width-4,height-5,0xff374349);g.fill(4,5,130,height-5,0xf0202b30);g.drawString(font,title,12,16,-1,false);
        g.drawString(font,font.plainSubstrByWidth(label,106),12,links.size()>1?160:136,0xffefd684,false);
        String id=draft;
        if(draft.isEmpty()&&span!=null)id=span.appearance("",reversed).asset();
        if(!id.isEmpty())StationRenderer.miniature(g,id,(width+130)/2,height/2,Math.min(width-140,height-48)*zoom,yaw);
        if(id.isEmpty()&&span==null){
            var stack=g.pose();stack.pushPose();float scale=Math.min(width-140,height-48)*zoom*.36f;
            stack.translate((width+130)*.5,height*.58,180);stack.scale(scale,-scale,scale);
            stack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(22));stack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(yaw));stack.translate(-.5,-.5,-.5);
            var buffers=minecraft.renderBuffers().bufferSource();
            minecraft.getBlockRenderer().renderSingleBlock(PlatformContent.EDGE.get().defaultBlockState(),stack,buffers,net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
            buffers.endBatch();stack.popPose();
        }
        g.drawCenteredString(font,"拖动旋转 · 滚轮缩放",(width+130)/2,height-22,-1);
        super.render(g,mx,my,partial);
    }
    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy){if(x>132&&b==0){yaw+=(float)dx;return true;}return super.mouseDragged(x,y,b,dx,dy);}
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){if(x>132){zoom=Math.clamp(zoom+(float)dy*.1f,.35f,2);return true;}return super.mouseScrolled(x,y,dx,dy);}
    @Override public void removed(){changed=true;super.removed();}
    @SubscribeEvent public static void login(ClientPlayerNetworkEvent.LoggingIn e){StationKeys.send=()->PacketDistributor.sendToServer(new StationKeys(Screen.hasControlDown(),Screen.hasControlDown()&&Screen.hasShiftDown()));StationControl.editor=p->Minecraft.getInstance().setScreen(new StationScreen(p));}
    @SubscribeEvent public static void hideHand(RenderHandEvent e){if(Minecraft.getInstance().screen instanceof StationScreen)e.setCanceled(true);}
    @SubscribeEvent public static void platform(PlayerInteractEvent.RightClickBlock e){
        if(!e.getLevel().isClientSide||!Screen.hasAltDown()||!AllItems.WRENCH.isIn(e.getItemStack())||
            !(e.getLevel().getBlockState(e.getPos()).getBlock() instanceof PlatformBlock)||PlatformClientState.stations.hasNode(e.getPos()))return;
        var ui=new StationScreen(e.getPos());if(ui.curves.isEmpty())return;
        e.setCanceled(true);e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);Minecraft.getInstance().setScreen(ui);
    }
    @SubscribeEvent public static void guide(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return;
        var mc=Minecraft.getInstance();if(mc.player==null||mc.screen!=null)return;
        var stack=mc.player.getMainHandItem();if(!(stack.getItem() instanceof StationTool tool))return;
        var hit=StationTarget.surface(mc.level,mc.player,mc.hitResult instanceof BlockHitResult b?b:null);if(hit==null||hit.getType()!=HitResult.Type.BLOCK)return;
        var tag=StationTool.selection(stack);boolean fine=Screen.hasControlDown();
        var camera=e.getCamera().getPosition();var source=mc.renderBuffers().bufferSource();var output=source.getBuffer(RenderType.lines());var pose=new PoseStack();
        boolean sub=fine&&Screen.hasShiftDown();var cursor=StationTool.pick(tool,mc.level,hit,sub);
        Vec3 axis=StationTool.axis(mc.player.getLookAngle(),fine);
        if(!tag.isEmpty()&&!tool.kind.curved()){
            var first=StationSpan.vec(tag,"P");cursor=StationTool.endpoint(tool,first,hit,mc.level,fine,sub);
            axis=StationTool.axis(cursor.subtract(first),fine);
        }
        var anchor=cursor.subtract(camera);line(output,pose,anchor.subtract(axis.scale(.8)),anchor.add(axis.scale(.8)),.63f,.86f,1);
        line(output,pose,anchor,anchor.add(0,.35,0),.63f,.86f,1);
        if(tag.isEmpty()||!tag.getString("Dim").equals(mc.level.dimension().location().toString())){
            source.endBatch(RenderType.lines());return;
        }
        try{
            var span=StationTool.plan(tool,tag,hit,mc.player,fine,sub);
            for(int step=0;step<32;step++){
                Vec3 a=span.at(step/32d),b=span.at((step+1)/32d);var dir=b.subtract(a).multiply(1,0,1).normalize();
                var side=new Vec3(dir.z,0,-dir.x).scale(span.halfWidth());
                line(output,pose,a.subtract(camera),b.subtract(camera),.3f,1,.65f);
                for(int sign:new int[]{-1,1})line(output,pose,a.add(side.scale(sign)).subtract(camera),b.add(side.scale(sign)).subtract(camera),.35f,.72f,1);
            }
        }catch(IllegalArgumentException invalid){line(output,pose,StationSpan.vec(tag,"P").subtract(camera),hit.getLocation().subtract(camera),1,.18f,.12f);}
        source.endBatch(RenderType.lines());
    }
    @SubscribeEvent public static void placementHud(RenderGuiEvent.Post event){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.screen!=null||mc.options.hideGui||!(mc.player.getMainHandItem().getItem() instanceof StationTool tool))return;
        boolean fine=Screen.hasControlDown();var look=mc.player.getLookAngle();
        var tag=StationTool.selection(mc.player.getMainHandItem());
        if(!tool.kind.curved()&&!tag.isEmpty()&&mc.hitResult instanceof BlockHitResult block){
            var hit=StationTarget.surface(mc.level,mc.player,block);
            if(hit!=null)look=StationTool.endpoint(tool,StationSpan.vec(tag,"P"),hit,mc.level,fine,fine&&Screen.hasShiftDown()).subtract(StationSpan.vec(tag,"P"));
        }
        var axis=StationTool.axis(look,fine);double angle=com.omiyaplus.railx.placement.FineHeading.unsigned(com.omiyaplus.railx.placement.FineHeading.angle(axis));
        String label=com.omiyaplus.railx.placement.FineHeading.label(angle);
        boolean flight=!tool.kind.curved()&&!tag.isEmpty();
        double actual=flight?com.omiyaplus.railx.placement.FineHeading.unsigned(com.omiyaplus.railx.placement.FineHeading.angle(look)):angle;
        if(Math.abs(actual-angle)>1e-5)label="≈ "+label;
        String text=String.format(Locale.ROOT,"Axis = %s (%.2f°)   %s",label,Math.toDegrees(actual),fine?(Screen.hasShiftDown()?"Ctrl+Shift · 1/16":"Ctrl · 方块中心"):"方块中心");
        var gui=event.getGuiGraphics();gui.drawCenteredString(mc.font,text,gui.guiWidth()/2,gui.guiHeight()-76,0xffffff);
    }
    private static void line(VertexConsumer out,PoseStack pose,Vec3 a,Vec3 b,float r,float g,float blue){
        var n=b.subtract(a).normalize();for(var p:List.of(a,b))out.addVertex(pose.last().pose(),(float)p.x,(float)p.y+.025f,(float)p.z).setColor(r,g,blue,1).setNormal(pose.last(),(float)n.x,(float)n.y,(float)n.z);
    }
}
