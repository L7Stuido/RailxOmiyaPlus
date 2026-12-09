package com.omiyaplus.railx.platform.door.client;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.door.*;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.Util;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import java.nio.file.*;
import java.util.*;

/** World-space draft with side panels. Rebuild placement on edits, never on animation frames. */
public final class DoorScreen extends Screen {
    private final BlockPos node;
    private final DoorConfig initial;
    private final String[] resourceIds,resourceLabels;
    private final List<EditBox> values=new ArrayList<>();
    private final Set<InputConstants.Key> held=new HashSet<>();
    private EditBox end,middle,openSound,closeSound;
    private boolean reverse,preserve=true,looping=true,looking,dialog,dirty=true,sessionOpened;
    private long changedAt,lastRefresh;
    private static final java.util.concurrent.atomic.AtomicLong REQUESTS=new java.util.concurrent.atomic.AtomicLong();
    private long pendingRequest,pendingSince;
    private String status="修改参数后自动预览；应用才会保存";
    private int left,right,virtualWidth,virtualHeight,slot;
    private double uiScale=1;
    private Button flip,arrange,play;
    private boolean fixedCount;
    private int doorCount;
    private Button countToggle;
    private AbstractSliderButton countSlider;
    public DoorScreen(BlockPos node){
        super(Component.literal("站台屏蔽门"));this.node=node.immutable();
        var group=group();initial=group==null?DoorConfig.DEFAULT:group.config;reverse=initial.reverse();
        fixedCount=initial.count()>0;doorCount=fixedCount?initial.count():group==null?2:Math.clamp(group.doors.size(),2,256);
        resourceIds=new String[]{initial.endModel(),initial.middleModel(),initial.openSound(),initial.closeSound()};
        resourceLabels=new String[4];for(int i=0;i<4;i++)resourceLabels[i]=assetLabel(resourceIds[i],i);
        preserve=group!=null;DoorPreview.clear();
    }
    private DoorGroup group(){return DoorClientState.GROUPS.values().stream().filter(g->g.inputs.containsKey(node)||g.root.equals(node)).findFirst().orElse(null);}
    @Override protected void init(){
        String[] draft=values.stream().map(EditBox::getValue).toArray(String[]::new);
        uiScale=Math.min(1,Math.min(width/720d,height/430d));
        virtualWidth=(int)(width/uiScale);virtualHeight=(int)(height/uiScale);left=8;right=virtualWidth-184;values.clear();
        double[] nums={initial.spacing(),initial.lateral(),initial.height(),initial.margin(),initial.shift(),initial.flashHz()};
        for(int i=0;i<6;i++){
            var box=field(left+8,45+i*32,160,draft.length==6?draft[i]:String.format(Locale.ROOT,"%.3f",nums[i]));
            values.add(box);box.setResponder(v->invalidate());
        }
        countToggle=button("",left+8,240,160,()->{fixedCount=!fixedCount;if(fixedCount)preserve=false;updateCountControls();invalidate();});
        countSlider=addRenderableWidget(new AbstractSliderButton(left+8,264,160,20,text(""),(doorCount-2)/254d){
            {updateMessage();}
            @Override protected void updateMessage(){setMessage(text("站台门数量："+(2+(int)Math.round(value*254))));}
            @Override protected void applyValue(){doorCount=2+(int)Math.round(value*254);invalidate();}
            @Override public boolean keyPressed(int key,int scan,int modifiers){
                if(active&&(key==org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT||key==org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT)){
                    value=Math.clamp((doorCount-2+(key==org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT?1:-1))/254d,0,1);
                    applyValue();updateMessage();return true;
                }
                return super.keyPressed(key,scan,modifiers);
            }
        });
        countSlider.setTooltip(Tooltip.create(text("2 ~ 256 个模型单元，包含两端端门；保持间距，整组沿线居中")));
        flip=button(reverse?"朝向：反向":"朝向：正向",left+8,292,160,()->{reverse=!reverse;flip.setMessage(text(reverse?"朝向：反向":"朝向：正向"));invalidate();});
        arrange=button(preserve?"预览：保留现有门位":"预览：按间距重新排布",left+8,316,160,()->{
            preserve=!preserve;arrange.setMessage(text(preserve?"预览：保留现有门位":"预览：按间距重新排布"));invalidate();});
        button("应用当前预览",left+8,344,160,()->save(preserve&&!fixedCount?5:0));
        updateCountControls();
        String[] labels={"端门模型…","中间门模型…","开门音频…","关门音频…"};
        EditBox[] boxes=new EditBox[4];
        for(int i=0;i<4;i++){
            int target=i,y=34+i*54;
            button(labels[i],right+8,y,160,()->chooseFile(target));
            boxes[i]=field(right+8,y+23,132,resourceLabels[i]);boxes[i].setEditable(false);
            button("复位",right+142,y+23,26,()->{
                resourceIds[target]=target<2?(target==0?DoorConfig.DEFAULT.endModel():DoorConfig.DEFAULT.middleModel()):"";
                resourceLabels[target]=assetLabel(resourceIds[target],target);assetField(target).setValue(resourceLabels[target]);invalidate();});
            boxes[i].setTooltip(Tooltip.create(text(i<2?"点击上方按钮选择 .bbmodel（支持 cube / mesh）":"点击上方按钮选择 OGG 音频；留空则静音")));
        }
        end=boxes[0];middle=boxes[1];openSound=boxes[2];closeSound=boxes[3];
        button("实际开门",right+8,256,77,()->save(2));button("实际关门",right+91,256,77,()->save(3));
        button("恢复红石",right+8,280,77,()->save(4));button("移除门组",right+91,280,77,()->save(1));
        button("本地资源目录",right+8,307,160,()->{try{Files.createDirectories(DoorClientAssets.root().resolve("imports"));Util.getPlatform().openPath(DoorClientAssets.root().resolve("imports"));}catch(Exception e){status=e.getMessage();}});
        int center=virtualWidth/2;
        play=button(looping?"循环开关：开启":"循环开关：暂停",center-104,virtualHeight-58,208,()->{
            looping=!looping;DoorPreview.playback(looping?2:3);play.setMessage(text(looping?"循环开关：开启":"循环开关：暂停"));});
        button("预览关门",center-104,virtualHeight-32,100,()->previewState(0));
        button("预览开门",center+4,virtualHeight-32,100,()->previewState(1));
        if(!sessionOpened){PacketDistributor.sendToServer(new DoorPackets.Edit(node,6,-1,new net.minecraft.nbt.CompoundTag()));sessionOpened=true;}
        DoorPackets.editResultReceiver=this::result;
        invalidate();setFocused(null);
    }
    private static Component text(String s){return Component.literal(s==null?"":s);}
    private static String assetLabel(String id,int slot){return id.isEmpty()?"未设置音频":id.equals(DoorConfig.SS43_END)?"内置端侧组":id.equals(DoorConfig.SS43_MIDDLE)?"内置中段":id.equals("builtin:end")?"旧版端门":id.equals("builtin:middle")?"旧版中间门":slot<2?"已导入模型":"已导入音频";}
    private EditBox assetField(int slot){return switch(slot){case 0->end;case 1->middle;case 2->openSound;default->closeSound;};}
    private EditBox field(int x,int y,int w,String value){
        var b=new EditBox(font,x,y,w,18,text("参数"));b.setMaxLength(128);b.setValue(value);addRenderableWidget(b);return b;
    }
    private Button button(String name,int x,int y,int width,Runnable action){return addRenderableWidget(Button.builder(text(name),b->action.run()).bounds(x,y,width,20).build());}
    private void previewState(int state){looping=false;DoorPreview.playback(state);play.setMessage(text("循环开关：暂停"));}
    private void invalidate(){dirty=true;changedAt=System.nanoTime();}
    private void updateCountControls(){
        countToggle.setMessage(text(fixedCount?"固定门数量：开启":"固定门数量：关闭"));
        countSlider.active=fixedCount;
        values.get(4).setEditable(!fixedCount);values.get(4).active=!fixedCount;
        arrange.active=!fixedCount;
        arrange.setMessage(text(fixedCount?"预览：固定数量居中":preserve?"预览：保留现有门位":"预览：按间距重新排布"));
    }
    private DoorConfig config(){
        double[] n=new double[values.size()];
        for(int i=0;i<n.length;i++)n[i]=i==4&&fixedCount?0:Double.parseDouble(values.get(i).getValue());
        return new DoorConfig(n[0],n[1],n[2],n[3],n[4],reverse,n[5],resourceIds[0],resourceIds[1],resourceIds[2],resourceIds[3],fixedCount?doorCount:0);
    }
    private void save(int action){
        try{
            if(pendingRequest!=0){status="正在等待服务器确认，请稍候";return;}
            if(action==0||action==5)refresh();
            var tag=action>=1&&action<=4?new net.minecraft.nbt.CompoundTag():config().save();
            pendingRequest=REQUESTS.incrementAndGet();pendingSince=System.nanoTime();tag.putLong("EditorRequest",pendingRequest);
            var g=group();PacketDistributor.sendToServer(new DoorPackets.Edit(node,action,g==null?-1:g.revision,tag));
            status="等待服务器确认…";
        }catch(Exception e){pendingRequest=0;status="无法应用："+e.getMessage();}
    }
    private void result(DoorPackets.EditResult reply){
        if(minecraft.screen!=this||!node.equals(reply.node())||pendingRequest!=reply.request())return;
        pendingRequest=0;
        status=(reply.accepted()?"已完成：":"未保存：")+reply.message();
        // Keep the current widgets and draft on both success and failure, including edits made in flight.
    }
    private void refresh(){
        if(minecraft.level==null)return;
        var index=PlatformClientState.get(minecraft.level.dimension().location().toString());
        if(index==null)throw new IllegalArgumentException("站台数据未同步");
        var c=config();DoorClientAssets.need(c.endModel(),false);DoorClientAssets.need(c.middleModel(),false);
        DoorPreview.edit(index.geometries().stream().map(g->g.curve).toList(),node,c,group(),preserve);
        dirty=false;lastRefresh=System.nanoTime();status="预览 "+DoorPreview.instances().size()+" 单元 · 应用后生效";
    }
    @Override public void tick(){
        super.tick();
        if(pendingRequest!=0&&System.nanoTime()-pendingSince>15_000_000_000L){pendingRequest=0;status="尚未收到服务器确认，参数已保留；请确认连接后重试";}
        if(dirty&&System.nanoTime()-changedAt>120_000_000L&&System.nanoTime()-lastRefresh>250_000_000L){
            lastRefresh=System.nanoTime();try{refresh();}catch(Exception e){status="预览："+e.getMessage();}
        }
        if(!minecraft.isWindowActive()){held.clear();looking=false;}
    }
    private void chooseFile(int target){
        if(dialog)return;slot=target;dialog=true;held.clear();looking=false;setFocused(null);status="请选择 "+(target<2?".bbmodel 模型":".ogg 音频");
        // Native picker runs outside the render thread; the live world keeps rendering.
        Thread.ofPlatform().daemon().name("omiya-door-file-picker").start(()->{
            String selected=null,error=null;
            try(var stack=MemoryStack.stackPush()){
                String extension=target<2?"*.bbmodel":"*.ogg";
                selected=TinyFileDialogs.tinyfd_openFileDialog(target<2?"Import Blockbench model":"Import OGG audio",
                    DoorClientAssets.root().resolve("imports").toString()+java.io.File.separator,
                    stack.pointers(stack.UTF8(extension)),target<2?"Blockbench Generic / Cubes":"OGG Vorbis",false);
            }catch(Throwable e){error=e.getMessage();}
            String path=selected,failure=error;
            minecraft.execute(()->{dialog=false;if(minecraft.screen!=this)return;
                if(failure!=null)status="文件窗口失败："+failure;else if(path!=null&&!path.isBlank())importPath(Path.of(path),target);else status="已取消导入";});
        });
    }
    private void importPath(Path path,int target){
        String suffix=target<2?".bbmodel":".ogg";
        if(!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix)){status="请选择 "+suffix+" 文件";return;}
        status="正在导入并上传…";
        DoorClientAssets.importFile(node,path,target>=2,hash->{
            if(minecraft.screen!=this)return;
            resourceIds[target]=hash;resourceLabels[target]=path.getFileName().toString();assetField(target).setValue(resourceLabels[target]);
            assetField(target).setTooltip(Tooltip.create(text(resourceLabels[target])));
            status="服务器校验通过，预览已更新";invalidate();});
    }
    @Override public void onFilesDrop(List<Path> paths){if(!paths.isEmpty())importPath(paths.getFirst(),slot);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private boolean editingText(){return getFocused() instanceof EditBox b&&b.isFocused()&&values.contains(b);}
    private boolean movementKey(int code,int scan){var o=minecraft.options;return o.keyUp.matches(code,scan)||o.keyDown.matches(code,scan)||o.keyLeft.matches(code,scan)||o.keyRight.matches(code,scan)||o.keyJump.matches(code,scan)||o.keyShift.matches(code,scan)||o.keySprint.matches(code,scan);}
    @Override public boolean keyPressed(int code,int scan,int modifiers){
        if(!dialog&&!editingText()&&movementKey(code,scan)){held.add(InputConstants.getKey(code,scan));return true;}
        return super.keyPressed(code,scan,modifiers);
    }
    @Override public boolean keyReleased(int code,int scan,int modifiers){held.remove(InputConstants.getKey(code,scan));return super.keyReleased(code,scan,modifiers);}
    private boolean down(KeyMapping key){
        var k=key.getKey();if(held.contains(k))return true;
        return k.getType()==InputConstants.Type.KEYSYM&&k.getValue()>=0&&InputConstants.isKeyDown(minecraft.getWindow().getWindow(),k.getValue());
    }
    private void move(net.minecraft.client.player.Input input){
        boolean enabled=!dialog&&!editingText()&&minecraft.isWindowActive();var o=minecraft.options;
        input.up=enabled&&down(o.keyUp);input.down=enabled&&down(o.keyDown);input.left=enabled&&down(o.keyLeft);input.right=enabled&&down(o.keyRight);
        input.forwardImpulse=(input.up?1:0)-(input.down?1:0);input.leftImpulse=(input.left?1:0)-(input.right?1:0);
        input.jumping=enabled&&down(o.keyJump);input.shiftKeyDown=enabled&&down(o.keyShift);
        if(input.shiftKeyDown&&!minecraft.player.getAbilities().flying){input.forwardImpulse*=.3f;input.leftImpulse*=.3f;}
        o.keySprint.setDown(enabled&&down(o.keySprint));
    }
    private boolean center(double x){return x>left+176&&x<right;}
    @Override public boolean mouseClicked(double x,double y,int button){
        if(center(x/uiScale)){setFocused(null);held.clear();if(button==1){looking=true;return true;}}
        return super.mouseClicked(x/uiScale,y/uiScale,button);
    }
    @Override public boolean mouseReleased(double x,double y,int button){if(button==1)looking=false;return super.mouseReleased(x/uiScale,y/uiScale,button);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(looking&&button==1&&minecraft.player!=null){double s=minecraft.options.sensitivity().get()*.6+.2;double gain=s*s*s*8;
            minecraft.player.turn(dx*gain,dy*gain*(minecraft.options.invertYMouse().get()?-1:1));return true;}
        return super.mouseDragged(x/uiScale,y/uiScale,button,dx/uiScale,dy/uiScale);
    }
    @Override public void removed(){held.clear();looking=false;DoorPreview.clear();if(minecraft!=null){
        DoorPackets.editResultReceiver=p->{};
        if(minecraft.getConnection()!=null)PacketDistributor.sendToServer(new DoorPackets.Edit(node,7,-1,new net.minecraft.nbt.CompoundTag()));
        minecraft.options.keySprint.setDown(false);if(minecraft.player!=null){var input=minecraft.player.input;input.forwardImpulse=0;input.leftImpulse=0;input.jumping=false;input.shiftKeyDown=false;}}super.removed();}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        g.pose().pushPose();g.pose().scale((float)uiScale,(float)uiScale,1);mx=(int)(mx/uiScale);my=(int)(my/uiScale);
        g.fill(left,8,left+176,virtualHeight-8,0xd018222b);g.fill(right,8,right+176,virtualHeight-8,0xd018222b);
        g.drawString(font,title,left+8,18,0xfff4d582,false);g.drawString(font,"模型与音频",right+8,18,0xfff4d582,false);
        String[] names={"间距 m（0.5 ~ 16）","横移 m（-0.95 ~ 0.95）","高度 m（-0.02 ~ 2）","端部留量 m（0 ~ 16）","沿线偏移 m（-16 ~ 16）","闪烁 Hz（0.5 ~ 5）"};
        for(int i=0;i<6;i++)g.drawString(font,names[i],left+8,34+i*32,0xffdddddd,false);
        g.drawCenteredString(font,"实时摆放预览",virtualWidth/2,16,0xfff4d582);
        g.drawCenteredString(font,"WASD 移动 · 空格 / Shift 升降",virtualWidth/2,32,0xffeeeeee);
        g.drawCenteredString(font,"中央按住鼠标右键转动视角",virtualWidth/2,46,0xffeeeeee);
        g.drawCenteredString(font,"预览动画不改变实际门与碰撞",virtualWidth/2,62,0xffaaaaaa);
        int sy=374;for(var line:font.split(text(status),160)){if(sy>virtualHeight-17)break;g.drawString(font,line,left+8,sy,0xffffce71,false);sy+=11;}
        super.render(g,mx,my,partial);g.pose().popPose();
    }
    @EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
    public static final class Open {
        @SubscribeEvent public static void hand(net.neoforged.neoforge.client.event.RenderHandEvent e){if(Minecraft.getInstance().screen instanceof DoorScreen)e.setCanceled(true);}
        @SubscribeEvent public static void hud(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre e){
            if(Minecraft.getInstance().screen instanceof DoorScreen&&Set.of("minecraft:hotbar","minecraft:crosshair").contains(e.getName().toString()))e.setCanceled(true);
        }
        @SubscribeEvent public static void movement(MovementInputUpdateEvent e){if(Minecraft.getInstance().screen instanceof DoorScreen screen)screen.move(e.getInput());}
        @SubscribeEvent public static void interact(PlayerInteractEvent.RightClickBlock e){
            if(!e.getLevel().isClientSide||!e.getItemStack().is(PlatformContent.SCREEN_DOOR_ITEM.get())||!(e.getLevel().getBlockState(e.getPos()).getBlock() instanceof PlatformBlock))return;
            e.setCanceled(true);e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            DoorClientAssets.initialize();Minecraft.getInstance().setScreen(new DoorScreen(e.getPos()));
        }
    }
}
