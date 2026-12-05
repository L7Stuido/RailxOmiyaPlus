package com.omiyaplus.railx.client;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.network.GuardPlanPackets;
import com.omiyaplus.railx.switches.*;
import com.omiyaplus.railx.switches.client.TurnoutClient;
import com.omiyaplus.railx.switches.client.TurnoutScene.GuardRow;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

@EventBusSubscriber(modid=RailxOmiyaPlus.MOD_ID, value=Dist.CLIENT)
public final class TurnoutPlanScreen extends Screen {
    private final BlockPos pos;
    private final String node;
    private final Set<String> group;
    private List<GuardRow> rows;
    private List<List<Vec3>> rails;
    private final Map<String,GuardPlan> original = new HashMap<>(), draft = new HashMap<>();
    private boolean modelWidth,machineTab;
    private String machineNode;
    private int machineIndex;
    private final Map<String,List<List<Vec3>>> machineLines=new TreeMap<>();
    private java.util.function.BiFunction<GuardRow,GuardPlan.Edit,GuardRow> preview;
    private List<GuardRow> sourceRows;

    private int selected, controls, top, bottom;
    private double cx, cz, scale;
    private static Component label(String key, Object... args) { return Component.translatable("railxomiyaplus.plan."+key,args); }

    public TurnoutPlanScreen(BlockPos pos, TurnoutEndpoints.End end) {
        super(label("title"));
        this.pos = pos.immutable();
        node = TurnoutIds.node(end.node().getLocation());
        group = TurnoutEndpoints.group(end); machineNode=node;
        group.forEach(n -> original.put(n,GuardPlanPackets.client(n)));
        draft.putAll(original);
        modelWidth = original.get(node).modelWidth();
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void use(InputEvent.InteractionKeyMappingTriggered event) {
        var mc=Minecraft.getInstance();
        if (!event.isUseItem() || !Screen.hasControlDown() || mc.screen!=null || mc.level==null || mc.player==null
            || mc.player.isSpectator() || !(mc.player.getItemInHand(event.getHand()).getItem() instanceof WrenchItem)
            || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK) return;
        var end=TurnoutEndpoints.find(mc.level,hit.getBlockPos());
        if(end==null)return;
        event.setCanceled(true); event.setSwingHand(false);
        if(mc.getConnection()!=null && mc.getConnection().hasChannel(GuardPlanPackets.Change.TYPE))
            mc.setScreen(new TurnoutPlanScreen(hit.getBlockPos(),end));
        else mc.player.displayClientMessage(label("server"),true);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected void init() {
        controls=width-140; top=28; bottom=height-30;
        sourceRows=TurnoutClient.guards(group);rows=new ArrayList<>(sourceRows);
        preview=null; rails=TurnoutClient.planRails(group);refreshMachines();
        for(int i=0;i<rows.size();i++)if(!edit(rows.get(i)).equals(original.get(rows.get(i).node()).guard(rows.get(i).id())))refreshRow(i);
        selected=Math.clamp(selected,0,Math.max(0,rows.size()-1));
        double x0=Double.POSITIVE_INFINITY,z0=x0,x1=Double.NEGATIVE_INFINITY,z1=x1;
        for(var path : rails) for(var p : path) {
            x0=Math.min(x0,p.x); x1=Math.max(x1,p.x); z0=Math.min(z0,p.z); z1=Math.max(z1,p.z);
        }
        cx=(x0+x1)*.5; cz=(z0+z1)*.5;
        scale=Math.min((controls-28)/Math.max(1,x1-x0),(bottom-top-20)/Math.max(1,z1-z0));
        widgets();
    }
    @Override public void tick() {
        if(rows.isEmpty() && !TurnoutClient.guards(group).isEmpty()) init();
    }
    private void button(int x,int y,int w,Component name,Runnable action,boolean enabled) {
        var button=addRenderableWidget(Button.builder(name,b -> action.run()).bounds(x,y,w,18).build());
        button.active=enabled;
    }
    private GuardPlan.Edit edit(GuardRow row) { return draft.get(row.node()).guard(row.id()); }
    private void set(GuardPlan.Edit edit) {
        var row=rows.get(selected);
        draft.put(row.node(),draft.get(row.node()).with(row.id(),edit)); refreshRow(selected); widgets();
    }
    private void refreshRow(int i){
        if(preview==null)preview=TurnoutClient.guardPreview(group);
        var row=sourceRows.get(i);
        rows.set(i,preview.apply(row,edit(row)));
    }
    private void refreshMachines(){
        machineLines.clear();
        for(String owner:group) machineLines.put(owner,draft.get(owner).machines().stream()
            .map(machine->TurnoutClient.machinePoints(owner,machine)).toList());
    }
    private void machines(List<GuardPlan.Machine> list){
        draft.put(machineNode,draft.get(machineNode).withMachines(list));
        machineIndex=Math.clamp(machineIndex,0,Math.max(0,list.size()-1));
        refreshMachines();widgets();
    }
    private void adjustMachine(int step,boolean flip){
        var list=new ArrayList<>(draft.get(machineNode).machines());var old=list.get(machineIndex);
        list.set(machineIndex,new GuardPlan.Machine(old.offset()+step,flip!=old.opposite())); machines(list);
    }
    private void machineWidgets(int x,int y){
        var nodes=group.stream().sorted().toList();int ni=nodes.indexOf(machineNode);
        button(x,y,128,label("owner",ni+1,nodes.size()),()->{
            machineNode=nodes.get((ni+1)%nodes.size());machineIndex=0;widgets();
        },nodes.size()>1);
        var list=draft.get(machineNode).machines();
        button(x,y+21,128,label("machine",list.isEmpty()?0:machineIndex+1,list.size()),()->{
            machineIndex=(machineIndex+1)%list.size();widgets();
        },list.size()>1);
        button(x,y+42,62,label("add"),()->{
            var next=new ArrayList<>(list);
            var seed=next.isEmpty()?new GuardPlan.Machine(0,false):next.getLast();
            int offset=next.isEmpty()?0:Math.min(GuardPlan.Machine.LIMIT,seed.offset()+4);
            next.add(new GuardPlan.Machine(offset,seed.opposite()));machineIndex=next.size()-1;machines(next);
        },list.size()<GuardPlan.MAX_MACHINES);
        button(x+66,y+42,62,label("remove"),()->{
            var next=new ArrayList<>(list);next.remove(machineIndex);machines(next);
        },!list.isEmpty());
        if(list.isEmpty())return;
        var current=list.get(machineIndex);
        button(x,y+64,23,Component.literal("−"),()->adjustMachine(-1,false),current.offset()>-GuardPlan.Machine.LIMIT);
        button(x+105,y+64,23,Component.literal("+"),()->adjustMachine(1,false),current.offset()<GuardPlan.Machine.LIMIT);
        button(x,y+86,128,label("flip"),()->adjustMachine(0,true),true);
    }
    private void cycle(int step) { selected=Math.floorMod(selected+step,rows.size()); widgets(); }
    private void widgets() {
        clearWidgets();
        int x=controls+4, y=top+2;
        button(x,6,62,label("guards"),()->{machineTab=false;widgets();},machineTab);
        button(x+66,6,62,label("machines"),()->{machineTab=true;widgets();},!machineTab);
        button(x,height-25,62,label("apply"),this::apply,true);
        button(x+66,height-25,62,Component.translatable("gui.cancel"),this::onClose,true);
        if(machineTab){machineWidgets(x,y);return;}
        boolean any=!rows.isEmpty();
        button(x,y,23,Component.literal("‹"),()->cycle(-1),rows.size()>1);
        button(x+105,y,23,Component.literal("›"),()->cycle(1),rows.size()>1);
        if(any) {
            var row=rows.get(selected); var e=edit(row);
            for(int i=0;i<2;i++) {
                boolean a=i==0; int value=a?e.start():e.end();
                for(int step:new int[]{-1,1}) {
                    int next=value+step;
                    button(x+(step<0?0:105),y+23+i*22,23,Component.literal(step<0?"−":"+"),
                        ()->set(new GuardPlan.Edit(a?next:e.start(),a?e.end():next,e.visible(),e.a(),e.b())),
                        !row.closed() && Math.abs(next)<=GuardPlan.Edit.LIMIT);
                }
            }
            button(x,y+68,128,label(e.visible()?"visible":"hidden"),
                ()->set(new GuardPlan.Edit(e.start(),e.end(),!e.visible(),e.a(),e.b())),true);
            for(int i=0;i<2;i++){
                boolean a=i==0;var mode=a?e.a():e.b();
                button(x,y+89+20*i,128,label("join",a?"A":"B",label(mode.name().toLowerCase(Locale.ROOT))),
                    ()->set(new GuardPlan.Edit(e.start(),e.end(),e.visible(),a?mode.next():e.a(),a?e.b():mode.next())),!row.closed());
            }
        }
        button(x,y+132,128,label("width",label(modelWidth?"on":"off")),()->{modelWidth=!modelWidth;widgets();},true);
    }
    private void apply() {
        if(original.get(node).modelWidth()!=modelWidth) {
            var before=new GuardPlan.Edit(0,0,!modelWidth,true,true);
            var after=new GuardPlan.Edit(0,0,modelWidth,true,true);
            PacketDistributor.sendToServer(new GuardPlanPackets.Change(pos,node,true,0,before,after));
        }
        for(String owner:group) {
            var before=original.get(owner).machines();var after=draft.get(owner).machines();
            if(!before.equals(after))PacketDistributor.sendToServer(new GuardPlanPackets.Machines(pos,owner,before,after));
        }
        for(var row : rows) {
            var before=original.get(row.node()).guard(row.id()); var after=edit(row);
            if(!before.equals(after)) PacketDistributor.sendToServer(new GuardPlanPackets.Change(pos,row.node(),false,row.id(),before,after));
        }
        onClose();
    }
    @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical) {
        if (mx<6 || mx>=controls-4 || my<top || my>=bottom || rails.isEmpty()) return super.mouseScrolled(mx,my,horizontal,vertical);
        double next=Math.clamp(scale*Math.pow(1.3,vertical),.25,160);
        cx+=(mx-controls*.5)*(1/scale-1/next);
        cz+=(my-(top+bottom)*.5)*(1/scale-1/next);
        scale=next;
        return true;
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
        if(button==0 && mx>=6 && mx<controls-4 && my>=top && my<bottom){
            cx-=dx/scale; cz-=dy/scale;
            return true;
        }
        return super.mouseDragged(mx,my,button,dx,dy);
    }
    private int x(Vec3 p) { return (int)Math.round(controls*.5+(p.x-cx)*scale); }
    private int y(Vec3 p) { return (int)Math.round((top+bottom)*.5+(p.z-cz)*scale); }
    private void line(GuiGraphics g,List<Vec3> path,boolean loop,int color,int stroke) {
        for(int i=1;i<path.size()+(loop?1:0);i++){
            var a=path.get(i-1); var b=path.get(i%path.size());
            int x0=x(a),y0=y(a),dx=x(b)-x0,dy=y(b)-y0,steps=Math.max(1,Math.max(Math.abs(dx),Math.abs(dy)));
            for(int j=0;j<=steps;j++){int px=x0+dx*j/steps,py=y0+dy*j/steps; g.fill(px,py,px+stroke,py+stroke,color);}
        }
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if(button==0 && mx<controls && my>=top && my<bottom){
            if(machineTab){
                for(var entry:machineLines.entrySet())for(int i=0;i<entry.getValue().size();i++){
                    var path=entry.getValue().get(i);if(path.isEmpty())continue;
                    if(Math.hypot(mx-x(path.getLast()),my-y(path.getLast()))<=6){
                        machineNode=entry.getKey();machineIndex=i;widgets();return true;
                    }
                }
                return super.mouseClicked(mx,my,button);
            }
            double best=36; int nearest=-1;
            for(int i=0;i<rows.size();i++){var row=rows.get(i);var p=row.points();
                for(int j=1;j<p.size()+(row.closed()?1:0);j++){
                    var a=p.get(j-1);var b=p.get(j%p.size());int dx=x(b)-x(a),dy=y(b)-y(a);
                    double t=Math.clamp(((mx-x(a))*dx+(my-y(a))*dy)/Math.max(1,dx*dx+dy*dy),0,1);
                    double d=Math.pow(mx-x(a)-t*dx,2)+Math.pow(my-y(a)-t*dy,2);
                    if(d<best){best=d;nearest=i;}
                }
            }
            if(nearest>=0){selected=nearest;widgets();return true;}
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        super.render(g,mx,my,partial);
        g.drawString(font,title,10,10,0xffffff);
        g.fill(6,top,controls-4,bottom,0xff192327);
        g.enableScissor(6,top,controls-4,bottom);
        for(var path:rails)line(g,path,false,0xff758286,1);
        for(var entry:machineLines.entrySet())for(int i=0;i<entry.getValue().size();i++){
            var path=entry.getValue().get(i);if(path.isEmpty())continue;
            int color=machineTab && entry.getKey().equals(machineNode) && machineIndex==i?0xffffbe59:0xff85a4ca;
            line(g,path,false,color,1);int px=x(path.getLast()),py=y(path.getLast());g.fill(px-2,py-2,px+3,py+3,color);
        }
        g.drawString(font,label("north"),9,top+3,0xffffffff);
        for(int i=0;i<rows.size();i++) if(machineTab || i!=selected) {
            var row=rows.get(i);line(g,row.points(),row.closed(),edit(row).visible()?0xff73c2b4:0xff535d60,2);
        }
        if(machineTab){
            g.disableScissor();var list=draft.get(machineNode).machines();
            if(!list.isEmpty())g.drawCenteredString(font,String.format(Locale.ROOT,"%+.2f m",list.get(machineIndex).offset()*.25),controls+68,top+71,0xffffff);
            return;
        }
        if(rows.isEmpty()){g.disableScissor();g.drawWordWrap(font,label("empty"),12,top+8,controls-26,0xffe1e5e6);return;}
        var row=rows.get(selected); var p=row.points();line(g,p,row.closed(),edit(row).visible()?0xffffbe59:0xff7a7165,2);
        if(!row.closed() && !p.isEmpty()){g.drawString(font,"A",x(p.getFirst())+2,y(p.getFirst())-8,0xffffce80);
            g.drawString(font,"B",x(p.getLast())+2,y(p.getLast()),0xffffce80);}
        g.disableScissor();
        int center=controls+68;
        g.drawCenteredString(font,label("row",selected+1,rows.size()),center,top+7,0xffffff);
        var e=edit(row);
        for(int i=0;i<2;i++)g.drawCenteredString(font,Component.literal((i==0?"A  ":"B  ")+
            String.format(Locale.ROOT,"%+.2f m",(i==0?e.start():e.end())*.25)),center,top+30+i*22,0xffffff);
    }
}
