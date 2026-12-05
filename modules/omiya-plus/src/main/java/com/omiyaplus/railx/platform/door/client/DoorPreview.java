package com.omiyaplus.railx.platform.door.client;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.door.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import com.mojang.blaze3d.vertex.*;
import java.util.*;

public final class DoorPreview {
    private static List<List<DoorPaths.Point>> lines=List.of();
    private static List<DoorInstance> points=List.of();
    private static long until;
    private static BlockPos editing;
    private static DoorConfig config=DoorConfig.DEFAULT;
    private static long epoch=System.nanoTime(),pausedAt;
    private static int playback=2;
    public static void clear(){lines=List.of();points=List.of();until=0;editing=null;epoch=System.nanoTime();playback=2;}
    public static List<DoorInstance> instances(){return active()?points:List.of();}
    private static boolean active(){return System.nanoTime()<until;}
    public static boolean replaces(DoorGroup group){return active()&&editing!=null&&(group.root.equals(editing)||group.inputs.containsKey(editing));}
    public static void playback(int mode){
        if(mode==3)pausedAt=System.nanoTime();
        else if(playback==3&&mode==2)epoch+=System.nanoTime()-pausedAt;
        playback=mode;
    }
    public static double phase(DoorModel model){
        if(playback<2)return playback;
        double seconds=((playback==3?pausedAt:System.nanoTime())-epoch)/1e9;
        double duration=Math.max(.1,model.ticks()/20d),leg=duration+.75,t=seconds%(2*leg);
        return t<leg?Math.clamp((t-.75)/duration,0,1):1-Math.clamp((t-leg-.75)/duration,0,1);
    }
    public static void edit(Collection<PlatformCurve> curves,BlockPos node,DoorConfig value,DoorGroup old,boolean preserve){
        var next=preserve&&old!=null&&value.count()==0?DoorPaths.reposition(curves,old.doors,value):DoorPaths.place(curves,node,value);
        var sampled=DoorPaths.paths(curves,node).stream().map(p->DoorPaths.sample(p,value)).toList();
        points=next;lines=sampled;config=value;editing=node.immutable();until=Long.MAX_VALUE;
    }
    public static void show(Collection<PlatformCurve> curves,BlockPos node,DoorConfig config){
        points=DoorPaths.place(curves,node,config);
        lines=DoorPaths.paths(curves,node).stream().map(p->DoorPaths.sample(p,config)).toList();
        until=System.nanoTime()+20_000_000_000L;
    }
    public static void render(RenderLevelStageEvent event){
        if(System.nanoTime()>until)return;
        var mc=Minecraft.getInstance();var source=mc.renderBuffers().bufferSource();var consumer=source.getBuffer(RenderType.lines());
        // RenderType's BufferUploader applies the camera rotation. Only subtract the camera here.
        var pose=new PoseStack();Vec3 camera=event.getCamera().getPosition();
        for(var path:lines)for(int i=1;i<path.size();i++)line(pose,consumer,path.get(i-1).position().subtract(camera),path.get(i).position().subtract(camera),1,.2f,.15f);
        for(var p:points){
            Vec3 at=p.origin.subtract(camera);line(pose,consumer,at.add(-.1,.04,0),at.add(.1,.04,0),1,1,0);
            line(pose,consumer,at.add(0,.04,-.1),at.add(0,.04,.1),1,1,0);
            line(pose,consumer,at,at.add(p.along.scale(.8)),.3f,1,1);
        }
        source.endBatch(RenderType.lines());
    }
    static void models(RenderLevelStageEvent event,List<DoorRenderer.Draw> draws){
        if(active()&&editing!=null)DoorRenderer.preview(event,points,config,draws);
    }
    private static void line(PoseStack pose,VertexConsumer out,Vec3 a,Vec3 b,float r,float g,float bl){
        Vec3 n=b.subtract(a).normalize();
        out.addVertex(pose.last().pose(),(float)a.x,(float)a.y,(float)a.z).setColor(r,g,bl,1).setNormal(pose.last(),(float)n.x,(float)n.y,(float)n.z);
        out.addVertex(pose.last().pose(),(float)b.x,(float)b.y,(float)b.z).setColor(r,g,bl,1).setNormal(pose.last(),(float)n.x,(float)n.y,(float)n.z);
    }
}

