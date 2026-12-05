package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.door.*;
import com.omiyaplus.railx.platform.door.client.*;
import net.minecraft.client.*;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.glfw.GLFW;
import java.util.*;

@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class DoorLeafClientChecks {
    static int ticks,startup;static boolean started,done,sawIndependentMotion;static long uploads;
    static volatile UUID target;static ArmorStand obstacle;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!Boolean.getBoolean("omiya.doorLeafCheck")||done)return;
        var mc=Minecraft.getInstance();
        if(!started&&mc.getWindow()!=null)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null){if(++startup>2000)fail(new AssertionError("startup timeout"));return;}
        try{
            if(!started){started=true;mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;mc.options.bobView().set(false);mc.options.renderDistance().set(8);mc.setScreen(null);DoorClientAssets.initialize();
                mc.getSingleplayerServer().execute(()->DoorClientChecks.setup(mc));}
            ticks++;mc.player.setDeltaMovement(Vec3.ZERO);mc.player.setPos(105,221.3,16);mc.player.setYRot(90);mc.player.setXRot(10);mc.player.yRotO=90;mc.player.xRotO=10;
            if(ticks==100){
                if(!(boolean)Class.forName("net.irisshaders.iris.Iris").getMethod("isPackInUseQuick").invoke(null))throw new AssertionError("ITT not active");
                System.out.println("OMIYA_DOOR_LEAF_ITT_ACTIVE");uploads=DoorRenderer.uploads;power(true);
            }
            if(ticks==145){
                if(DoorClientState.GROUPS.values().stream().flatMap(g->g.doors.stream()).anyMatch(d->d.motion.phase!=1))throw new AssertionError("doors not opened");
                capture("opened");
                mc.getSingleplayerServer().execute(()->{
                    var level=mc.getSingleplayerServer().overworld();var group=DoorServer.find(DoorData.get(level),DoorClientChecks.A);
                    var d=group.doors.stream().min(Comparator.comparingDouble(v->Math.abs(v.origin.z-16))).orElseThrow();target=d.id;
                    var p=d.world(new Vec3(-1.8,.03,0));obstacle=new ArmorStand(level,p.x,p.y,p.z);obstacle.setNoGravity(true);level.addFreshEntity(obstacle);
                    level.setBlockAndUpdate(DoorClientChecks.A.below(),Blocks.STONE.defaultBlockState());DoorServer.signal(level);
                });
            }
            if(ticks>150&&ticks<185&&target!=null){var d=target();if(d.motion.blocked&&d.motion.moving())sawIndependentMotion=true;}
            if(ticks==195){
                var d=target();if(d.motion.parts().values().stream().filter(m->m.blocked).count()!=1||d.motion.parts().values().stream().filter(m->!m.blocked&&m.phase==0).count()!=1)
                    throw new AssertionError("one blocked / other closed states missing");
                if(!sawIndependentMotion)throw new AssertionError("free leaf did not continue while sibling blocked");
                var m=DoorAssets.model(d.model);var a=d.motion.phases(m,0);var b=d.motion.phases(m,4.5);
                if(!a.equals(b))throw new AssertionError("stationary leaves extrapolate");
                capture("one-blocked-one-closed");mc.getSingleplayerServer().execute(()->obstacle.discard());
            }
            if(ticks==225){if(!target().motion.blocked)throw new AssertionError("latch reset without redstone");capture("obstacle-removed-latched");power(true);}
            if(ticks==270){if(target().motion.blocked||target().motion.parts().values().stream().anyMatch(m->m.phase!=1))throw new AssertionError("reset did not reopen both leaves");capture("reset-opened");power(false);}
            if(ticks==315){if(target().motion.blocked||target().motion.parts().values().stream().anyMatch(m->m.phase!=0))throw new AssertionError("reclose failed");capture("reclosed");
                if(DoorRenderer.uploads!=uploads)throw new AssertionError("leaf animation rebuilt geometry");
                System.out.println("OMIYA_DOOR_LEAF_CLIENT_PASS: asymmetric motion packet, free leaf continues, blocked leaf holds, removal stays latched, reset opens, reclose, VBO uploads="+uploads);
                done=true;mc.stop();}
        }catch(Throwable t){fail(t);}
    }
    static DoorInstance target(){return DoorClientState.GROUPS.values().stream().flatMap(g->g.doors.stream()).filter(d->d.id.equals(target)).findFirst().orElseThrow();}
    static void power(boolean value){var mc=Minecraft.getInstance();mc.getSingleplayerServer().execute(()->{var l=mc.getSingleplayerServer().overworld();l.setBlockAndUpdate(DoorClientChecks.A.below(),value?Blocks.REDSTONE_BLOCK.defaultBlockState():Blocks.STONE.defaultBlockState());l.setBlockAndUpdate(DoorClientChecks.C.below(),value?Blocks.REDSTONE_BLOCK.defaultBlockState():Blocks.STONE.defaultBlockState());DoorServer.signal(l);});}
    static void capture(String name)throws Exception{try(var shot=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){shot.writeToFile(java.nio.file.Path.of("leaf-"+name+".png"));}}
    static void fail(Throwable t){t.printStackTrace();System.out.println("OMIYA_DOOR_LEAF_CLIENT_FAIL");done=true;Minecraft.getInstance().stop();}
}
