package com.omiyaplus.railx.client;

import com.simibubi.create.foundation.blockEntity.behaviour.*;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec2;
import org.lwjgl.glfw.GLFW;
import java.util.function.Consumer;

/** Discrete choices in the existing hold/release wrench screen, sized to translated text. */
public class TurnoutValueSettingsScreen extends ValueSettingsScreen {
    private final ValueSettingsBoard choices;
    private final ValueSettings initial;
    private final Consumer<ValueSettings> hover;
    private final int[][] values;
    private int labelWidth, choiceWidth, rowHeight;
    private ValueSettings last;

    public TurnoutValueSettingsScreen(BlockPos pos,ValueSettingsBoard board,ValueSettings settings,
            Consumer<ValueSettings> hover,int netId,int[][] values){
        super(pos,board,settings,hover,netId);
        this.choices=board;this.initial=settings;this.hover=hover;this.values=values;
    }
    @Override protected void init(){
        super.init();
        labelWidth=choices.rows().stream().mapToInt(font::width).max().orElse(0)+12;
        int columns=1;choiceWidth=48;
        for(int row=0;row<values.length;row++){
            columns=Math.max(columns,values[row].length);
            for(int value:values[row])choiceWidth=Math.max(choiceWidth,font.width(choices.formatter().format(new ValueSettings(row,value)))+18);
        }
        choiceWidth=Math.min(choiceWidth,Math.max(30,(width-labelWidth-40)/columns));
        rowHeight=24;
        for(int row=0;row<values.length;row++)for(int value:values[row])rowHeight=Math.max(rowHeight,
            font.split(choices.formatter().format(new ValueSettings(row,value)),choiceWidth-12).size()*font.lineHeight+12);
        setWindowSize(labelWidth+columns*choiceWidth,values.length*rowHeight);
        guiLeft=(width-windowWidth)/2;guiTop=(height-windowHeight)/2;
        cursor(getCoordinateOfValue(initial.row(),initial.value()));
    }
    @Override public Vec2 getCoordinateOfValue(int row,int value){
        row=Math.clamp(row,0,values.length-1);int index=0;
        for(int i=1;i<values[row].length;i++)if(Math.abs(values[row][i]-value)<Math.abs(values[row][index]-value))index=i;
        return new Vec2(guiLeft+labelWidth+(index+.5f)*choiceWidth,guiTop+(row+.5f)*rowHeight);
    }
    @Override public ValueSettings getClosestCoordinate(int x,int y){
        int row=Math.clamp((y-guiTop)/Math.max(1,rowHeight),0,values.length-1);
        int column=Math.clamp((x-guiLeft-labelWidth)/Math.max(1,choiceWidth),0,values[row].length-1);
        return new ValueSettings(row,values[row][column]);
    }
    @Override protected void renderWindow(GuiGraphics graphics,int mouseX,int mouseY,float partialTicks){
        var selected=getClosestCoordinate(mouseX,mouseY);
        if(!selected.equals(last)){hover.accept(selected);last=selected;}
        graphics.drawCenteredString(font,choices.title(),guiLeft+windowWidth/2,guiTop-20,0xffffff);
        for(int row=0;row<values.length;row++){
            int y=guiTop+row*rowHeight;
            graphics.drawString(font,choices.rows().get(row),guiLeft,y+(rowHeight-font.lineHeight)/2,0xffffff,true);
            for(int column=0;column<values[row].length;column++){
                var option=new ValueSettings(row,values[row][column]);int x=guiLeft+labelWidth+column*choiceWidth;
                boolean active=option.equals(selected);
                graphics.fill(x+2,y+2,x+choiceWidth-2,y+rowHeight-2,active?0xf2b58a36:0xe52d2821);
                renderBrassFrame(graphics,x+2,y+2,choiceWidth-4,rowHeight-4);
                var lines=font.split(choices.formatter().format(option),choiceWidth-12);
                int textY=y+(rowHeight-lines.size()*font.lineHeight)/2;
                for(var line:lines){graphics.drawString(font,line,x+(choiceWidth-font.width(line))/2,textY,active?0x292014:0xffe0a0,false);textY+=font.lineHeight;}
            }
        }
        graphics.drawCenteredString(font,Component.translatable("railxomiyaplus.turnout.release"),guiLeft+windowWidth/2,guiTop+windowHeight+10,0xdddddd);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        var current=getClosestCoordinate((int)x,(int)y);int row=current.row(),index=0;
        while(index<values[row].length-1&&values[row][index]!=current.value())index++;
        index=Math.clamp(index+(vertical>0?1:vertical<0?-1:0),0,values[row].length-1);
        cursor(getCoordinateOfValue(row,values[row][index]));return true;
    }
    private void cursor(Vec2 point){var window=minecraft.getWindow();GLFW.glfwSetCursorPos(window.getWindow(),point.x*window.getGuiScale(),point.y*window.getGuiScale());}
}
