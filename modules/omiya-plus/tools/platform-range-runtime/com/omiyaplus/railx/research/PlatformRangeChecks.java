package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.client.PlatformRenderer;
import com.omiyaplus.railx.platform.door.*;
import com.omiyaplus.railx.platform.door.client.*;
import com.omiyaplus.railx.config.PlatformRenderConfig;
import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.simibubi.create.content.trains.track.TrackBlockItem;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;
import java.util.*;
import java.nio.file.Path;

/** Isolated actual RailX resolver/commit and GPU draw-distance regression. Never shipped. */
@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class PlatformRangeChecks {
    static final BlockPos A=new BlockPos(400,220,0),B=new BlockPos(400,220,256);
    static volatile boolean ready,failed;static boolean started,done;static int ticks,startup,query;static long primitives,full,doorOnly,platformOnly,uploads;
    static Object platformBuffer;
    static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();if(done)return;
        if(!started&&mc.getWindow()!=null)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.level==null||mc.player==null||mc.getSingleplayerServer()==null){if(++startup>1600)fail(new AssertionError("startup timeout"));return;}
        try{
            if(failed)throw new AssertionError("server fixture failed");
            if(!started){
                started=true;mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;mc.options.bobView().set(false);mc.options.renderDistance().set(16);mc.setScreen(null);
                PlatformRenderConfig.PLATFORM_DISTANCE.set(64);PlatformRenderConfig.DOOR_DISTANCE.set(64);
                mc.getSingleplayerServer().execute(()->setup(mc));
            }
            if(!ready)return;
            mc.player.setPos(620,224,128);mc.player.setDeltaMovement(Vec3.ZERO);mc.player.setYRot(90);mc.player.setXRot(0);
            mc.player.xo=mc.player.getX();mc.player.yo=mc.player.getY();mc.player.zo=mc.player.getZ();
            mc.player.yRotO=90;mc.player.xRotO=0;
            ticks++;
            if(ticks==100){capture("override-64");require(primitives==0,"64m overrides must hide objects 220m away: "+primitives);set(0,0);}
            if(ticks==160){
                capture("follow-16");full=primitives;require(full>1000,"256m view must draw distant platform and doors: "+full);
                require(DoorClientState.GROUPS.values().stream().anyMatch(g->g.root.equals(A)&&g.doors.size()>32),"long door group synchronized");
                platformBuffer=buffer();uploads=DoorRenderer.uploads;mc.options.renderDistance().set(8);
            }
            if(ticks==200){capture("follow-8");require(primitives==0,"live 8-chunk slider must hide distant objects: "+primitives);mc.options.renderDistance().set(16);set(64,0);}
            if(ticks==240){capture("doors-only");doorOnly=primitives;require(doorOnly>0&&doorOnly<full,"independent platform override");set(0,64);}
            if(ticks==280){capture("platform-only");platformOnly=primitives;require(platformOnly>0&&platformOnly<full,"independent door override");require(platformOnly+doorOnly==full,"draw counts must separate platform and doors");set(0,0);}
            if(ticks==320){
                capture("restored");require(primitives==full,"restored auto range must restore same meshes");
                require(buffer()==platformBuffer&&DoorRenderer.uploads==uploads,"range changes must reuse VBOs");
                System.out.println("OMIYA_PLATFORM_RANGE_PASS: native 256m resolver/commit, 257m rejected, NBT/collision, live 16-8-16 chunks, independent overrides, GPU primitives="+full+" platform="+platformOnly+" doors="+doorOnly+", VBO reuse");done=true;mc.stop();
            }
        }catch(Throwable t){fail(t);}
    }
    static void set(int platform,int door){PlatformRenderConfig.PLATFORM_DISTANCE.set(platform);PlatformRenderConfig.DOOR_DISTANCE.set(door);}
    static Object buffer()throws Exception{
        var f=PlatformRenderer.class.getDeclaredField("meshes");f.setAccessible(true);
        var entry=((Map<?,?>)f.get(null)).get(PlatformNative.id(A,B));require(entry!=null,"long platform VBO missing");
        var m=entry.getClass().getDeclaredMethod("buffer");m.setAccessible(true);return m.invoke(entry);
    }
    static void setup(Minecraft mc){try{
        var level=mc.getSingleplayerServer().overworld();var player=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,mc.getSingleplayerServer());level.setDayTime(6000);
        for(int x=24;x<=26;x++)for(int z=-1;z<=17;z++)level.getChunk(x,z);
        var data=PlatformData.get(level);for(var c:new ArrayList<>(data.curves()))data.remove(c.id());
        var dd=DoorData.get(level);for(var id:new ArrayList<>(dd.groups.keySet()))dd.remove(id);
        for(var pos:List.of(A,B)){
            level.setBlockAndUpdate(pos,PlatformContent.EDGE.get().defaultBlockState());
            ((PlatformBlockEntity)level.getBlockEntity(pos)).updateState(new FlexiState(new FlexiShape.Single(com.omiyaplus.railx.placement.FinePlacement.direction(64)),null));
        }
        // Force a restrictive upstream limit; only the platform hook may raise it.
        var config=com.lhwdev.minecraft.railx.RailXConfig.Server.Value.getFlexiTrak().getPlacementLength();int old=config.getAsInt();config.set(64);
        player.setGameMode(GameType.CREATIVE);player.setPos(403,222,256);player.setYRot(0);
        var stack=new ItemStack(PlatformContent.ITEM.get(),64);player.setItemInHand(InteractionHand.MAIN_HAND,stack);
        TrackBlockItem.select(level,A,new Vec3(0,0,-1),stack);
        stack.set(com.lhwdev.minecraft.railx.registry.AllDataComponents.INSTANCE.getFlexiblePlacement(),true);
        var result=FlexiTrackPlacement.INSTANCE.resolveConnection(level,player,B,level.getBlockState(B),stack,new FlexiTrackPlacement.Parameter(true,true,false),null);
        require(result instanceof FlexiPlacementInfo&&result.getValid(),"256m resolver: "+result.getError());
        var info=(FlexiPlacementInfo)result;require(info.getCurve()!=null,"native curve exists");
        require(FlexiTrackPlacement.INSTANCE.connect(info,level,player).getValid(),"256m commit accepted");
        var geometry=data.index.geometry(PlatformNative.id(A,B));require(geometry!=null&&geometry.length>254,"durable long geometry");
        require(PlatformData.load(data.snapshot(),level.registryAccess()).index.geometry(geometry.curve.id())!=null,"long save reload");
        Vec3 p=geometry.point(128,0,PlatformGeometry.TOP);require(!data.index.collisions(new AABB(p.add(-.01,-.01,-.01),p.add(.01,.01,.01))).isEmpty(),"midpoint collision");
        var far=B.south();player.setPos(403,222,257);
        var bad=FlexiTrackPlacement.INSTANCE.resolveConnection(level,player,far,PlatformContent.EDGE.get().defaultBlockState(),stack,new FlexiTrackPlacement.Parameter(true,true,false),null);
        require(!bad.getValid(),"257m must be rejected");config.set(old);
        var group=new DoorGroup(UUID.randomUUID(),A,DoorConfig.DEFAULT);group.doors.addAll(DoorPaths.place(data.curves(),A,group.config));group.inputs.put(A,false);group.inputs.put(B,false);dd.put(group);
        PlatformServer.sync(level);player.setGameMode(GameType.SPECTATOR);player.teleportTo(620,224,128);player.setYRot(90);player.setXRot(0);
        System.out.println("OMIYA_PLATFORM_RANGE_SERVER_PASS: 256m native placement, 257m rejection, NBT, collision, "+group.doors.size()+" doors");ready=true;
    }catch(Throwable t){t.printStackTrace();failed=true;}}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void begin(RenderLevelStageEvent event){
        if(!ready||done||event.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return;
        if(query==0)query=GL15C.glGenQueries();GL15C.glBeginQuery(GL30C.GL_PRIMITIVES_GENERATED,query);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void end(RenderLevelStageEvent event){
        if(!ready||done||event.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return;
        GL15C.glEndQuery(GL30C.GL_PRIMITIVES_GENERATED);primitives=GL15C.glGetQueryObjecti(query,GL15C.GL_QUERY_RESULT);
    }
    static void capture(String name)throws Exception{try(var shot=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){shot.writeToFile(Path.of(name+".png"));}System.out.println("OMIYA_RANGE_CAPTURE: "+name+" primitives="+primitives);}
    static void fail(Throwable t){t.printStackTrace();System.out.println("OMIYA_PLATFORM_RANGE_FAIL");done=true;Minecraft.getInstance().stop();}
}
