package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.door.*;
import com.omiyaplus.railx.platform.door.client.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.*;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;
import java.nio.*;

@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class DoorLightingChecks {
    static int ticks,startup;static boolean started,done,flashCaptured,attributesChecked;static long uploads;
    static final String VARIANT=System.getProperty("omiya.lightingVariant","vanilla");
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(!Boolean.getBoolean("omiya.doorLightingCheck")||done)return;
        var mc=Minecraft.getInstance();
        if(!started&&mc.getWindow()!=null)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null){if(++startup>2400)fail(new AssertionError("startup timeout"));return;}
        try{
            if(!started){
                started=true;mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;mc.options.bobView().set(false);mc.options.renderDistance().set(8);
                mc.options.gamma().set(.5);mc.options.guiScale().set(3);mc.resizeDisplay();mc.setScreen(null);
                DoorClientAssets.initialize();
                mc.getSingleplayerServer().execute(()->{
                    DoorClientChecks.setup(mc);var level=mc.getSingleplayerServer().overworld();
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,mc.getSingleplayerServer());
                    for(int x=90;x<=112;x++)for(int z=-8;z<=56;z++){
                        level.setBlockAndUpdate(new BlockPos(x,219,z),Blocks.STONE.defaultBlockState());
                        for(int y=220;y<=228;y++)if(y==228||x==90||x==112||z==-8||z==56)
                            level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());
                    }
                    level.setBlockAndUpdate(new BlockPos(104,222,16),Blocks.AIR.defaultBlockState());
                });
            }
            ticks++;mc.player.setDeltaMovement(Vec3.ZERO);mc.player.setPos(105,221.3,16);mc.player.setYRot(90);mc.player.setXRot(10);
            mc.player.yRotO=90;mc.player.xRotO=10;
            if(ticks==150){
                if(DoorRenderer.uploads<1)throw new AssertionError("door buffers not ready");uploads=DoorRenderer.uploads;
                capture("day");checkIris();time(18000);
            }
            if(ticks==220){capture("night-off");sample("night");}
            if(ticks>220&&ticks<270)DoorClientState.GROUPS.values().forEach(g->g.doors.forEach(d->d.motion.blocked=true));
            if(ticks==270){
                DoorClientState.GROUPS.values().forEach(g->g.doors.forEach(d->d.motion.blocked=false));
                if(!flashCaptured)throw new AssertionError("no lit warning frame");
                mc.getSingleplayerServer().execute(()->{var level=mc.getSingleplayerServer().overworld();
                    for(int x=90;x<=112;x++)for(int z=-8;z<=56;z++)for(int y=220;y<=228;y++)
                        if(y==228||x==90||x==112||z==-8||z==56)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.STONE.defaultBlockState());
                });
            }
            if(ticks==370){capture("room-dark");sample("room-dark");mc.getSingleplayerServer().execute(()->mc.getSingleplayerServer().overworld().setBlockAndUpdate(new BlockPos(104,222,16),Blocks.SEA_LANTERN.defaultBlockState()));}
            if(ticks==440){capture("room-lamp");sample("room-lamp");checkDoorAverage(mc);mc.setScreen(new DoorScreen(DoorClientChecks.A));}
            if(ticks==460)DoorPreview.playback(0);
            if(ticks==490){capture("preview-room");if(DoorPreview.instances().isEmpty())throw new AssertionError("preview missing");
                if(DoorRenderer.uploads!=uploads)throw new AssertionError("lighting/preview rebuilt model VBOs");
                if(!attributesChecked)throw new AssertionError("GL state checks not run");
                System.out.println("OMIYA_DOOR_LIGHTING_PASS: "+VARIANT+" day/night/room/lamp, designated warning flash, editor preview, unchanged shared VBO uploads="+uploads);
                done=true;mc.setScreen(null);mc.stop();
            }
        }catch(Throwable t){fail(t);}
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(!Boolean.getBoolean("omiya.doorLightingCheck")||done||event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        try{
            if(ticks>155&&!attributesChecked){checkAttributes();attributesChecked=true;}
            if(ticks>230&&ticks<265&&!flashCaptured&&(System.nanoTime()/1e9*.75)%1<.32){capture("night-warning");flashCaptured=true;}
        }catch(Throwable t){fail(t);}
    }
    static void checkAttributes()throws Exception{
        // NeoForge's startup window blit leaves a GL error before any world/door rendering.
        for(int error;(error=GL11C.glGetError())!=GL11C.GL_NO_ERROR;)System.out.println("OMIYA_GL_PREEXISTING: "+error);
        var type=Class.forName("com.omiyaplus.railx.platform.door.client.DoorLightAttributes");
        var ctor=type.getDeclaredConstructor();ctor.setAccessible(true);
        var set=type.getDeclaredMethod("set",int.class,int.class);set.setAccessible(true);
        var restore=type.getDeclaredMethod("restoreArray",int.class);restore.setAccessible(true);
        var field=DoorRenderer.class.getDeclaredField("CACHE");field.setAccessible(true);
        var cache=(java.util.Map<?,?>)field.get(null);var c=cache.values().iterator().next();
        var meshes=c.getClass().getDeclaredMethod("meshes");meshes.setAccessible(true);
        var mesh=((java.util.List<?>)meshes.invoke(c)).getFirst();
        var vbo=mesh.getClass().getDeclaredMethod("vbo");vbo.setAccessible(true);
        var attr=mesh.getClass().getDeclaredMethod("lightAttribute");attr.setAccessible(true);int index=(int)attr.invoke(mesh);
        var buffer=(VertexBuffer)vbo.invoke(mesh);buffer.bind();
        try(var stack=org.lwjgl.system.MemoryStack.stackPush()){
            IntBuffer previous=stack.mallocInt(4),current=stack.mallocInt(4);GL30C.glGetVertexAttribIiv(index,GL20C.GL_CURRENT_VERTEX_ATTRIB,previous);
            try{
                GL30C.glVertexAttribI4i(index,17,31,9,1);
                try(var lights=(AutoCloseable)ctor.newInstance()){
                    for(int packed:new int[]{LightTexture.pack(0,15),LightTexture.pack(0,0),LightTexture.pack(11,0),LightTexture.FULL_BRIGHT}){
                        set.invoke(lights,index,packed);GL30C.glGetVertexAttribIiv(index,GL20C.GL_CURRENT_VERTEX_ATTRIB,current);
                        if(current.get(0)!=(packed&0xffff)||current.get(1)!=(packed>>>16))throw new AssertionError("wrong GPU lightmap data");
                        if(GL20C.glGetVertexAttribi(index,GL20C.GL_VERTEX_ATTRIB_ARRAY_ENABLED)!=0)throw new AssertionError("baked light attribute still enabled");
                        restore.invoke(lights,index);
                        if(GL20C.glGetVertexAttribi(index,GL20C.GL_VERTEX_ATTRIB_ARRAY_ENABLED)!=1)throw new AssertionError("VAO not restored");
                    }
                }
                GL30C.glGetVertexAttribIiv(index,GL20C.GL_CURRENT_VERTEX_ATTRIB,current);
                if(current.get(0)!=17||current.get(1)!=31||current.get(2)!=9||current.get(3)!=1)throw new AssertionError("generic GL attribute leaked");
            }finally{GL30C.glVertexAttribI4iv(index,previous);VertexBuffer.unbind();}
        }
        if(GL11C.glGetError()!=GL11C.GL_NO_ERROR)throw new AssertionError("OpenGL error");
        System.out.println("OMIYA_DOOR_GL_PASS: UV2 values, VAO restoration, context restoration; format="+buffer.getFormat());
    }
    static void checkIris()throws Exception{
        if(!VARIANT.equals("itt"))return;
        if(!(boolean)Class.forName("net.irisshaders.iris.Iris").getMethod("isPackInUseQuick").invoke(null))throw new AssertionError("ITT shader not active");
        System.out.println("OMIYA_DOOR_ITT_ACTIVE");
    }
    static void checkDoorAverage(Minecraft mc) throws Exception {
        var sampler=Class.forName("com.omiyaplus.railx.platform.door.client.DoorAmbientLight").getDeclaredMethod(
            "sample",net.minecraft.world.level.Level.class,DoorInstance.class,net.minecraft.world.phys.AABB.class);
        sampler.setAccessible(true);
        int gradients=0;
        for (var group:DoorClientState.GROUPS.values()) for(var door:group.doors) {
            var model=DoorAssets.model(door.model);
            if(model==null || door.origin.distanceToSqr(new Vec3(100,220,16))>256) continue;
            var box=model.closedBounds;
            int[] lights=new int[3];
            for (int i=0;i<3;i++) {
                var point=door.world(new Vec3(box.minX+box.getXsize()*(i+.5)/3,1,box.getCenter().z));
                lights[i]=LevelRenderer.getLightColor(mc.level,BlockPos.containing(point));
            }
            int expectedBlock=(1+java.util.Arrays.stream(lights).map(v->v&65535).sum())/3;
            int expectedSky=(1+java.util.Arrays.stream(lights).map(v->v>>>16).sum())/3;
            int actual=(int)sampler.invoke(null,mc.level,door,box);
            if(actual!=((expectedSky<<16)|expectedBlock))throw new AssertionError("Unequal world sample");
            if(lights[0]!=lights[2] && (actual!=lights[0] || actual!=lights[1])) {
                gradients++;
                System.out.println("V41_DOOR_AVERAGE door="+door.origin+" raw="+java.util.Arrays.toString(lights)+" averaged="+actual);
            }
        }
        if(gradients==0) throw new AssertionError("Fixture did not exercise a light gradient");
    }
    static void time(long time){var mc=Minecraft.getInstance();mc.getSingleplayerServer().execute(()->mc.getSingleplayerServer().overworld().setDayTime(time));}
    static void sample(String name){
        var mc=Minecraft.getInstance();int light=LevelRenderer.getLightColor(mc.level,new BlockPos(100,221,16));
        System.out.println("OMIYA_DOOR_LIGHT_SAMPLE: "+name+" block="+LightTexture.block(light)+" sky="+LightTexture.sky(light));
        if(name.equals("night")&&LightTexture.block(light)!=0)throw new AssertionError("night fixture has artificial light");
        if(name.equals("room-dark")&&light!=0)throw new AssertionError("room is not dark");
        if(name.equals("room-lamp")&&LightTexture.block(light)<8)throw new AssertionError("lamp not propagated");
    }
    static void capture(String name)throws Exception{try(var shot=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){shot.writeToFile(java.nio.file.Path.of(VARIANT+"-"+name+".png"));}System.out.println("OMIYA_LIGHT_CAPTURE: "+VARIANT+"-"+name);}
    static void fail(Throwable t){t.printStackTrace();System.out.println("OMIYA_DOOR_LIGHTING_FAIL: "+VARIANT);done=true;Minecraft.getInstance().stop();}
}
