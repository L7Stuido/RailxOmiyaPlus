package com.omiyaplus.railx.board.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public final class InspectorButton extends Button {
    public enum Style { NORMAL, SELECTED, PRIMARY, LIST }
    private final Style style;
    public InspectorButton(int x,int y,int width,int height,String text,Style style,OnPress press){
        super(x,y,width,height,Component.literal(text),press,DEFAULT_NARRATION);this.style=style;
    }
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt){
        var font=Minecraft.getInstance().font;int x=getX(),y=getY(),w=getWidth(),h=getHeight();
        int base=switch(style){case PRIMARY->0xffe26c68;case SELECTED->0xff634244;case LIST->0xff282b31;default->0xff33363e;};
        g.fill(x,y,x+w,y+h,isHovered()?style==Style.PRIMARY?0xffec817a:0xff424956:base);
        if(style==Style.SELECTED)g.fill(x,y,x+2,y+h,0xffe26c68);
        if(isFocused())g.renderOutline(x,y,w,h,0xffea8984);
        String s=font.plainSubstrByWidth(getMessage().getString(),Math.max(0,w-6));
        boolean leading=style==Style.LIST||style==Style.SELECTED;
        g.drawString(font,s,leading?x+5:x+(w-font.width(s))/2,y+(h-8)/2,style==Style.PRIMARY?0xff201a1a:style==Style.SELECTED?0xffffe4df:0xffe2e4ea,false);
    }
}
