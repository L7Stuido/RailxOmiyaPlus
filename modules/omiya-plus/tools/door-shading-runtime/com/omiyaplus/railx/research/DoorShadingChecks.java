package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.door.*;
import com.omiyaplus.railx.platform.door.client.*;
import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.glfw.GLFW;
import java.nio.file.*;

@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class DoorShadingChecks {
    static int ticks,startup;static boolean started,done;static long uploads;
    static final String VARIANT=System.getProperty("omiya.shadingVariant","vanilla");
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!Boolean.getBoolean("omiya.doorShadingCheck")||done)return;
        var mc=Minecraft.getInstance();
        if(!started&&mc.getWindow()!=null)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null){if(++startup>2400)fail(new AssertionError("startup timeout"));return;}
        try{
            if(!started){
                started=true;mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;mc.options.bobView().set(false);mc.options.renderDistance().set(8);
                mc.options.gamma().set(.5);mc.options.guiScale().set(3);mc.resizeDisplay();mc.setScreen(null);DoorClientAssets.initialize();
                mc.getSingleplayerServer().execute(()->{
                    DoorClientChecks.setup(mc);var level=mc.getSingleplayerServer().overworld();
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,mc.getSingleplayerServer());level.setDayTime(6000);
                    for(int x=90;x<=112;x++)for(int z=-8;z<=56;z++){
                        level.setBlockAndUpdate(new BlockPos(x,219,z),Blocks.STONE.defaultBlockState());
                        for(int y=220;y<=228;y++)if(y==228||x==90||x==112||z==-8||z==56||x==98)
                            level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());
                    }
                    level.setBlockAndUpdate(new BlockPos(104,222,16),Blocks.AIR.defaultBlockState());
                    replace("user-middle.bbmodel");
                });
            }
            ticks++;mc.player.setDeltaMovement(Vec3.ZERO);mc.player.setPos(105,219.8,16);mc.player.setYRot(90);mc.player.setXRot(5);
            mc.player.yRotO=mc.player.getYRot();mc.player.xRotO=mc.player.getXRot();
            if(ticks==190){capture("parent-rotation");uploads=DoorRenderer.uploads;}
            if(ticks==210){if(DoorRenderer.uploads!=uploads)throw new AssertionError("VBO uploads not stable");mc.getSingleplayerServer().execute(()->replace("baked-middle.bbmodel"));}
            if(ticks==300){capture("element-rotation");uploads=DoorRenderer.uploads;}
            if(ticks==325){
                if(DoorRenderer.uploads!=uploads)throw new AssertionError("VBO uploads not stable");
                compare();mc.setScreen(new DoorScreen(DoorClientChecks.A));DoorPreview.playback(0);
            }
            if(ticks==355){capture("editor");if(DoorPreview.instances().isEmpty())throw new AssertionError("preview missing");
                System.out.println("OMIYA_DOOR_SHADING_PASS: "+VARIANT+" user mesh, equivalent rotations, editor, stable VBOs");done=true;mc.setScreen(null);mc.stop();}
        }catch(Throwable t){fail(t);}
    }
    static void replace(String name){
        try{
            var mc=Minecraft.getInstance();var level=mc.getSingleplayerServer().overworld();var bytes=Files.readAllBytes(Path.of(System.getProperty("omiya.shadingFixtures"),name));
            var id=DoorAssets.hash(bytes);DoorAssets.store(DoorServer.assets(level),id,bytes,false);
            DoorAssets.store(DoorClientAssets.root(),id,bytes,false);
            var group=DoorData.get(level).groups.values().stream().filter(g->g.root.equals(DoorClientChecks.A)).findFirst().orElseThrow();
            var old=group.config;var config=new DoorConfig(old.spacing(),old.lateral(),old.height(),old.margin(),old.shift(),old.reverse(),old.flashHz(),id,id,"","");
            var player=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();player.teleportTo(102,221,0);
            DoorServer.edit(player,new DoorPackets.Edit(DoorClientChecks.A,5,group.revision,config.save()));
            System.out.println("OMIYA_SHADING_MODEL: "+name+" "+id);
        }catch(Throwable t){fail(t);}
    }
    static void compare()throws Exception{
        var a=javax.imageio.ImageIO.read(Path.of(VARIANT+"-parent-rotation.png").toFile());
        var b=javax.imageio.ImageIO.read(Path.of(VARIANT+"-element-rotation.png").toFile());
        double error=0;int count=0;
        for(int y=270;y<430;y++)for(int x=350;x<760;x++)for(int shift:new int[]{0,8,16}){
            error+=Math.abs(((a.getRGB(x,y)>>shift)&255)-((b.getRGB(x,y)>>shift)&255));count++;
        }
        error/=count;System.out.println("OMIYA_SHADING_ROTATION_PIXEL_MAE: "+error);
        if(!VARIANT.equals("baseline")&&error>2)throw new AssertionError("equivalent geometry has different lighting: "+error);
    }
    static void capture(String name)throws Exception{try(var shot=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){shot.writeToFile(Path.of(VARIANT+"-"+name+".png"));}System.out.println("OMIYA_SHADING_CAPTURE: "+VARIANT+"-"+name);}
    static void fail(Throwable t){t.printStackTrace();System.out.println("OMIYA_DOOR_SHADING_FAIL: "+VARIANT);done=true;Minecraft.getInstance().stop();}
}
