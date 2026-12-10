package com.omiyaplus.railx.board.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import java.awt.Color;
import java.util.Locale;
import java.util.function.Consumer;

/** Brightness/saturation field, hue strip and railway colour swatches. */
final class LinePalette extends AbstractWidget {
    private static final int[] PRESETS={0x217448,0x80c241,0x1572aa,0x00a7db,0xf15a22,0xf4c235,0xc12837,0x934b97};
    private final Consumer<String> changed;
    private float h,s,v;
    private int drag;
    LinePalette(int x,int y,int width,String hex,Consumer<String> changed){
        super(x,y,width,72,Component.literal("线路色调色盘"));this.changed=changed;set(hex);
    }
    void set(String hex){
        var color=Color.decode("#"+hex);float[] hsv=Color.RGBtoHSB(color.getRed(),color.getGreen(),color.getBlue(),null);
        if(hsv[1]>0)h=hsv[0];s=hsv[1];v=hsv[2];
    }
    private int fieldWidth(){return width-18;}
    protected void renderWidget(GuiGraphics g,int mx,int my,float dt){
        int x=getX(),y=getY(),w=fieldWidth();
        for(int i=0;i<w;i+=2){
            float sat=(float)i/(w-1);
            g.fillGradient(x+i,y,x+Math.min(i+2,w),y+52,Color.HSBtoRGB(h,sat,1),0xff000000);
        }
        for(int j=0;j<52;j++)g.fill(x+w+4,y+j,x+width,y+j+1,Color.HSBtoRGB(j/51f,1,1));
        int px=x+Math.round((w-1)*s),py=y+Math.round(51*(1-v));
        g.renderOutline(px-2,py-2,5,5,0xff000000);g.renderOutline(px-1,py-1,3,3,-1);
        g.renderOutline(x+w+3,y+Math.round(h*51)-1,width-w-2,3,-1);
        for(int i=0;i<PRESETS.length;i++)g.fill(x+width*i/8,y+57,x+width*(i+1)/8-1,y+71,0xff000000|PRESETS[i]);
    }
    @Override public void onClick(double x,double y){
        double dy=y-getY();
        drag=dy<52?(x-getX()<fieldWidth()?1:2):0;
        if(dy>=57)set(String.format(Locale.ROOT,"%06X",PRESETS[Math.clamp((int)((x-getX())*8/width),0,7)]));
        update(x,y);
    }
    @Override protected void onDrag(double x,double y,double dx,double dy){update(x,y);}
    private void update(double x,double y){
        float pos=(float)Math.clamp((y-getY())/51,0,1);
        if(drag==1){s=(float)Math.clamp((x-getX())/(fieldWidth()-1),0,1);v=1-pos;}
        if(drag==2)h=pos;
        changed.accept(String.format(Locale.ROOT,"%06X",Color.HSBtoRGB(h,s,v)&0xffffff));
    }
    @Override protected void updateWidgetNarration(NarrationElementOutput out){defaultButtonNarrationText(out);}
}
