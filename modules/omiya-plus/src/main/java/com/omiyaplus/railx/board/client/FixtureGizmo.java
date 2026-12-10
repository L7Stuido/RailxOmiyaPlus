package com.omiyaplus.railx.board.client;

import com.mojang.math.Axis;
import com.omiyaplus.railx.board.BoardEntity;
import com.omiyaplus.railx.board.Fixture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import java.util.*;

@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class FixtureGizmo {
    private static final int[] COLORS={0xffec565d,0xff55df75,0xff548eff};
    private static final Vec3[] UNIT={new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1)};
    record Point(double x,double y){}
    record Edge(int axis,Point a,Point b,double angle){}
    private final List<Edge> edges=new ArrayList<>();
    private List<Edge> dragEdges=List.of();
    private Edge drag;
    private double startX,startY,lastAngle,angle;
    private int initial;
    private static final double RADIUS=.68;

    @SubscribeEvent public static void frame(RenderLevelStageEvent e){
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL && Minecraft.getInstance().screen instanceof FixtureScreen editor)
            editor.gizmo.frame(editor,e);
    }
    private static Point project(Vec3 p,Matrix4f clip,int width,int height){
        var v=clip.transform(new Vector4f((float)p.x,(float)p.y,(float)p.z,1));
        if(v.w<=.01)return null;
        return new Point((1+v.x/v.w)*width*.5,(1-v.y/v.w)*height*.5);
    }
    private void frame(FixtureScreen ui,RenderLevelStageEvent event){
        BoardEntity board=ui.board;var p=ui.draft();
        var origin=Vec3.atLowerCornerOf(board.getBlockPos()).add(.5+p.x()/16d,p.y()/16d+(board.fixture().isEmpty()?.55:0),.5+p.z()/16d).subtract(event.getCamera().getPosition());
        var clip=new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        var center=project(origin,clip,ui.width,ui.height);edges.clear();if(center==null)return;
        double yaw=(board.design().heading()+p.yaw())*Math.PI/128+(board.fixture().isEmpty()?0:Math.PI);
        for(int axis=0;axis<3;axis++){
            if(!ui.rotate){
                var end=project(origin.add(UNIT[axis].scale(RADIUS)),clip,ui.width,ui.height);
                if(end!=null && Math.hypot(end.x-center.x,end.y-center.y)>3)edges.add(new Edge(axis,center,end,0));
                continue;
            }
            var basis=new Matrix4f();
            if(axis!=1)basis.rotateY((float)yaw);
            if(axis==2)basis.rotateX((float)(p.pitch()*Math.PI/128));
            Vec3 a=new Vec3(basis.transformDirection(UNIT[(axis+1)%3].toVector3f()));
            Vec3 b=new Vec3(basis.transformDirection(UNIT[(axis+2)%3].toVector3f()));
            Point prev=null;
            for(int i=0;i<=96;i++){
                double t=i*2*Math.PI/96;
                var next=project(origin.add(a.scale(RADIUS*Math.cos(t))).add(b.scale(RADIUS*Math.sin(t))),clip,ui.width,ui.height);
                if(prev!=null&&next!=null)edges.add(new Edge(axis,prev,next,t-2*Math.PI/96));
                prev=next;
            }
        }
    }
    private static double fraction(Edge e,double x,double y){
        double u=e.b.x-e.a.x,v=e.b.y-e.a.y;
        return ((x-e.a.x)*u+(y-e.a.y)*v)/Math.max(.00001,u*u+v*v);
    }
    private static double distance(Edge e,double x,double y){
        double t=Math.clamp(fraction(e,x,y),0,1);
        return Math.hypot(x-e.a.x-t*(e.b.x-e.a.x),y-e.a.y-t*(e.b.y-e.a.y));
    }
    private static double ringAngle(Edge e,double x,double y){return e.angle+Math.clamp(fraction(e,x,y),0,1)*2*Math.PI/96;}
    boolean press(FixtureScreen ui,double x,double y){
        var hit=edges.stream().min(Comparator.comparingDouble(e->distance(e,x,y))).orElse(null);
        if(hit==null||distance(hit,x,y)>6)return false;
        drag=hit;dragEdges=List.copyOf(edges);startX=x;startY=y;initial=ui.axes[hit.axis+(ui.rotate?3:0)];
        lastAngle=ringAngle(hit,x,y);angle=0;return true;
    }
    boolean move(FixtureScreen ui,double x,double y){
        if(drag==null)return false;
        int axis=drag.axis;
        if(ui.rotate){
            var hit=dragEdges.stream().filter(e->e.axis==axis).min(Comparator.comparingDouble(e->
                distance(e,x,y)+.08*Math.abs(Math.IEEEremainder(ringAngle(e,x,y)-lastAngle,2*Math.PI)))).orElseThrow();
            double t=ringAngle(hit,x,y);angle+=Math.IEEEremainder(t-lastAngle,2*Math.PI);lastAngle=t;
            ui.axes[axis+3]=Math.floorMod(initial+(int)Math.round(angle*128/Math.PI)+128,256)-128;
        }else{
            double delta=(fraction(drag,x,y)-fraction(drag,startX,startY))*RADIUS;
            ui.axes[axis]=Math.clamp(initial+(int)Math.round(delta*16),-32,32);
        }
        return true;
    }
    void release(){drag=null;dragEdges=List.of();}
    private static void line(GuiGraphics g,Point a,Point b,int color){
        double dx=b.x-a.x,dy=b.y-a.y;
        var pose=g.pose();pose.pushPose();pose.translate(a.x,a.y,0);pose.mulPose(Axis.ZP.rotation((float)Math.atan2(dy,dx)));
        g.fill(0,-1,Math.max(1,(int)Math.ceil(Math.hypot(dx,dy))),1,color);pose.popPose();
    }
    void draw(FixtureScreen ui,GuiGraphics g){
        for(var e:edges){
            int c=drag!=null&&e.axis==drag.axis?0xffffe085:COLORS[e.axis];
            line(g,e.a,e.b,c);
            if(!ui.rotate){
                double dx=e.b.x-e.a.x,dy=e.b.y-e.a.y,n=Math.hypot(dx,dy);dx/=n;dy/=n;
                for(int s:new int[]{-1,1})line(g,e.b,new Point(e.b.x-6*dx+s*3*dy,e.b.y-6*dy-s*3*dx),c);
                g.drawString(Minecraft.getInstance().font,"XYZ".substring(e.axis,e.axis+1),(int)e.b.x+3,(int)e.b.y-7,c,false);
            }
        }
    }
}