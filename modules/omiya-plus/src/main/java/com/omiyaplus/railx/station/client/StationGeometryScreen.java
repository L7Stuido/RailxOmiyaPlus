package com.omiyaplus.railx.station.client;

import com.omiyaplus.railx.board.client.FixtureGizmo;
import com.omiyaplus.railx.board.client.InspectorButton;
import com.omiyaplus.railx.station.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import static com.omiyaplus.railx.board.client.InspectorButton.Style.*;

final class StationGeometryScreen extends Screen implements FixtureGizmo.Editor {
    private final Screen parent;
    private final StationSpan span;
    private final BlockPos node;
    private final boolean end;
    private final int[] axes=new int[6];
    private final FixtureGizmo gizmo=new FixtureGizmo();
    private boolean rotate;
    private String message="";
    private StationSpan preview;
    StationGeometryScreen(Screen parent,StationSpan span,BlockPos node){
        super(Component.literal("节点位置与角度"));this.parent=parent;this.span=span;this.node=node;
        end=span.nodeB().equals(node);preview=span;
    }
    public FixtureGizmo gizmo(){return gizmo;}
    public int[] axes(){return axes;}
    public int translationLimit(){return 256;}
    public boolean rotating(){return rotate;}
    public Vec3 pivot(){return preview.pointAt(node);}
    public double yawRadians(){
        var d=preview.kind().curved()?(end?preview.b().subtract(preview.handleB()):preview.handleA().subtract(preview.a())):preview.b().subtract(preview.a());
        return Math.atan2(d.x,d.z);
    }
    private StationAdjust edit(){
        Vec3 tangent=span.kind().curved()?(end?span.b().subtract(span.handleB()):span.handleA().subtract(span.a())):span.b().subtract(span.a());
        double pitch=Math.atan2(tangent.y,tangent.horizontalDistance());
        double grade=100*(Math.tan(pitch-axes[3]*Math.PI/128)-Math.tan(pitch));
        return new StationAdjust(node,span.control(),span.save().hashCode(),end,axes[4],grade,axes[5]*360d/256,axes[1]/16d,axes[0]/16d,axes[2]/16d);
    }
    StationSpan preview(StationSpan original){
        if(original.control().equals(span.control()))return preview;
        if(!original.touches(node))return original;
        var delta=pivot().subtract(span.pointAt(node));
        var change=edit();
        try{return new StationAdjust(node,original.control(),0,original.nodeB().equals(node),
            original.kind().curved()?change.axes():0,original.kind().curved()?change.grade():0,change.cant(),delta.y,delta.x,delta.z).geometry(original);}
        catch(IllegalArgumentException ex){return original;}
    }
    private void refresh(){
        try{preview=edit().geometry(span);message="";}catch(IllegalArgumentException ex){message=ex.getMessage();}
        StationScreen.changed=true;
    }
    @Override protected void init(){
        button(6,28,45,"位移",rotate?NORMAL:SELECTED,()->{rotate=false;gizmo.release();rebuildWidgets();});
        button(53,28,45,"旋转",rotate?SELECTED:NORMAL,()->{rotate=true;gizmo.release();rebuildWidgets();});
        button(6,70,92,"复位",NORMAL,()->{java.util.Arrays.fill(axes,0);refresh();});
        button(6,91,45,"返回",NORMAL,this::onClose);
        button(53,91,45,"应用",PRIMARY,()->{refresh();if(message.isEmpty()){PacketDistributor.sendToServer(edit());minecraft.setScreen(null);}});
    }
    private void button(int x,int y,int w,String name,InspectorButton.Style style,Runnable action){
        addRenderableWidget(new InspectorButton(x,y,w,17,name,style,b->action.run()));
    }
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override public void removed(){gizmo.release();StationScreen.changed=true;}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float tick){}
    @Override public void render(GuiGraphics g,int mx,int my,float tick){
        gizmo.draw(this,g);g.fill(2,6,103,112,0xf0202428);g.drawString(font,title,6,12,-1,false);
        for(int i=0;i<3;i++)g.drawString(font,"XYZ".charAt(i)+String.format(java.util.Locale.ROOT,"%.1f",axes[i+(rotate?3:0)]*(rotate?360d/256:1d/16)),5+32*i,51,0xffdddddd,false);
        if(!message.isBlank())g.drawString(font,message,6,118,0xffffa49f,true);
        super.render(g,mx,my,tick);
    }
    @Override public boolean mouseClicked(double x,double y,int b){return b==0 && (x>103||y>112) && gizmo.press(this,x,y)||super.mouseClicked(x,y,b);}
    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy){
        if(!gizmo.move(this,x,y))return super.mouseDragged(x,y,b,dx,dy);
        refresh();return true;
    }
    @Override public boolean mouseReleased(double x,double y,int b){gizmo.release();return super.mouseReleased(x,y,b);}
}
