package com.omiyaplus.railx.station.client;

import com.omiyaplus.railx.station.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class StationGeometryScreen extends Screen {
    private static final String[] LABELS={"方向 (1.40625°/档)","坡度 (百分点)","横倾 (°)","高度 (格)","X 偏移 (格)","Z 偏移 (格)"};
    private final Screen parent;
    private final StationSpan span;
    private final EditBox[] inputs=new EditBox[LABELS.length];
    private final boolean end;
    private final net.minecraft.core.BlockPos node;
    private String message="输入相对当前值的调整量";
    StationGeometryScreen(Screen parent,StationSpan span,net.minecraft.core.BlockPos node){super(Component.literal("设施位置与角度"));this.parent=parent;this.span=span;this.node=node;this.end=span.nodeB().equals(node);}
    @Override protected void init(){
        int x=width/2,y=height/2-70;
        for(int i=0;i<inputs.length;i++){
            String value=inputs[i]==null?"0":inputs[i].getValue();
            var box=new EditBox(font,x+18,y+i*21,74,18,Component.literal(LABELS[i]));
            box.setMaxLength(12);box.setValue(value);inputs[i]=addRenderableWidget(box);
        }
        addRenderableWidget(Button.builder(Component.literal("应用"),b->apply()).bounds(x-94,y+148,90,20).build());
        addRenderableWidget(Button.builder(Component.literal("返回"),b->onClose()).bounds(x+3,y+148,90,20).build());
    }
    private double value(int i){return Double.parseDouble(inputs[i].getValue().trim());}
    private void apply(){
        try{
            var edit=new StationAdjust(node,span.control(),span.save().hashCode(),end,Integer.parseInt(inputs[0].getValue().trim()),value(1),value(2),value(3),value(4),value(5));
            edit.geometry(span);PacketDistributor.sendToServer(edit);minecraft.setScreen(null);
        }catch(NumberFormatException ex){message="方向须为整档，其余参数须为数字";}
        catch(IllegalArgumentException ex){message=ex.getMessage();}
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public void render(GuiGraphics gui,int mx,int my,float tick){
        int x=width/2,y=height/2-70;
        gui.fill(x-106,y-45,x+106,y+174,0xf0232a30);
        gui.drawCenteredString(font,title,x,y-39,0xffffff);gui.drawCenteredString(font,(end?"B  ":"A  ")+node.toShortString(),x,y-21,0xe0e0e0);
        for(int i=0;i<LABELS.length;i++)gui.drawString(font,LABELS[i],x-91,y+i*21+5,0xffffff);
        gui.drawCenteredString(font,message,x,y+133,0xffe3ba);
        super.render(gui,mx,my,tick);
    }
}
