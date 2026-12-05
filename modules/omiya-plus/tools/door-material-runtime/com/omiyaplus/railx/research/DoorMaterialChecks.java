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

@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class DoorMaterialChecks {
    static int ticks,startup;static boolean started,done;static long uploads;
    static final String VARIANT=System.getProperty("omiya.materialVariant","itt");
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!Boolean.getBoolean("omiya.doorMaterialCheck")||done)return;
        var mc=Minecraft.getInstance();
        if(!started&&mc.getWindow()!=null)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null){if(++startup>2400)fail(new AssertionError("startup timeout"));return;}
        try{
            if(!started){
                started=true;mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;mc.options.bobView().set(false);mc.options.renderDistance().set(8);
                mc.options.gamma().set(.5);mc.options.guiScale().set(3);mc.resizeDisplay();mc.setScreen(null);DoorClientAssets.initialize();
                mc.getSingleplayerServer().execute(()->{
                    DoorClientChecks.setup(mc);var level=mc.getSingleplayerServer().overworld();
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,mc.getSingleplayerServer());level.setDayTime(3000);
                    for(int x=90;x<=112;x++)for(int z=-8;z<=56;z++){
                        level.setBlockAndUpdate(new BlockPos(x,219,z),Blocks.STONE.defaultBlockState());
                        for(int y=220;y<=228;y++)if(y==228||x==90||x==112||z==-8||z==56||x==98)
                            level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());
                    }
                    // Distinct solid background for glass/frame occlusion, no artificial lighting.
                    for(int y=220;y<=223;y++)for(int z=8;z<24;z++)level.setBlockAndUpdate(new BlockPos(98,y,z),
                        ((z/2+y)%2==0?Blocks.RED_CONCRETE:Blocks.BLUE_CONCRETE).defaultBlockState());
                    level.setBlockAndUpdate(new BlockPos(104,222,16),Blocks.AIR.defaultBlockState());
                });
            }
            ticks++;mc.player.setDeltaMovement(Vec3.ZERO);
            if(ticks>=200&&ticks<250){mc.player.setPos(99.5,220.25,26);mc.player.setYRot(180);mc.player.setXRot(8);}
            else{mc.player.setPos(105,220.25,16);mc.player.setYRot(90);mc.player.setXRot(8);}
            mc.player.yRotO=mc.player.getYRot();mc.player.xRotO=mc.player.getXRot();
            if(ticks==150){if(DoorRenderer.uploads<1)throw new AssertionError("door buffers missing");uploads=DoorRenderer.uploads;capture("front");}
            if(ticks==195){capture("front-settled");if(DoorRenderer.uploads!=uploads)throw new AssertionError("static view rebuilt VBOs");layout(VARIANT.equals("vanilla")?36:54);}
            if(ticks==245)capture("reverse");
            if(ticks==260)mc.setScreen(new DoorScreen(DoorClientChecks.A));
            if(ticks==280){DoorPreview.playback(0);uploads=DoorRenderer.uploads;}
            if(ticks==300){capture("editor");if(DoorPreview.instances().isEmpty())throw new AssertionError("preview missing");mc.setScreen(null);
                if(DoorRenderer.uploads!=uploads)throw new AssertionError("editor rebuilt VBOs: "+uploads+" -> "+DoorRenderer.uploads);
                if(VARIANT.equals("baseline")||VARIANT.equals("vanilla")){finish();return;}
                toggle(false);
            }
            if(ticks==370){capture("shaders-off");layout(36);toggle(true);}
            if(ticks==450){capture("shaders-restored");layout(54);uploads=DoorRenderer.uploads;}
            if(ticks==485){if(DoorRenderer.uploads!=uploads)throw new AssertionError("VBO uploaded every frame");finish();}
        }catch(Throwable t){fail(t);}
    }
    static void toggle(boolean enabled)throws Exception{
        var apiClass=Class.forName("net.irisshaders.iris.api.v0.IrisApi");var api=apiClass.getMethod("getInstance").invoke(null);
        var config=apiClass.getMethod("getConfig").invoke(api);
        Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig").getMethod("setShadersEnabledAndApply",boolean.class).invoke(config,enabled);
        if((boolean)apiClass.getMethod("isShaderPackInUse").invoke(api)!=enabled)throw new AssertionError("shader toggle failed");
        System.out.println("OMIYA_MATERIAL_SHADER_TOGGLE: "+enabled);
    }
    static Object field(Object value,String name)throws Exception{
        var method=value.getClass().getDeclaredMethod(name);method.setAccessible(true);return method.invoke(value);
    }
    static void layout(int expected)throws Exception{
        if(VARIANT.equals("baseline"))return;
        var member=DoorRenderer.class.getDeclaredField("CACHE");member.setAccessible(true);
        int solid=0,glass=0;
        for(var cached:((java.util.Map<?,?>)member.get(null)).values())for(var mesh:(java.util.List<?>)field(cached,"meshes")){
            var vbo=(com.mojang.blaze3d.vertex.VertexBuffer)field(mesh,"vbo");
            if(vbo.getFormat().getVertexSize()!=expected)throw new AssertionError("stale shader vertex format: "+vbo.getFormat());
            if((boolean)field(field(mesh,"key"),"translucent"))glass++;else solid++;
        }
        if(solid==0||glass==0)throw new AssertionError("opaque/glass materials not separated");
        System.out.println("OMIYA_MATERIAL_LAYOUT_PASS: bytes="+expected+" solid="+solid+" glass="+glass);
    }
    static void capture(String name)throws Exception{try(var shot=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){shot.writeToFile(java.nio.file.Path.of(VARIANT+"-"+name+".png"));}System.out.println("OMIYA_MATERIAL_CAPTURE: "+VARIANT+"-"+name);}
    static void finish(){System.out.println("OMIYA_DOOR_MATERIAL_PASS: "+VARIANT+" opaque/glass background, reverse view, editor, stable VBOs, uploads="+DoorRenderer.uploads);done=true;Minecraft.getInstance().stop();}
    static void fail(Throwable t){t.printStackTrace();System.out.println("OMIYA_DOOR_MATERIAL_FAIL: "+VARIANT);done=true;Minecraft.getInstance().stop();}
}
