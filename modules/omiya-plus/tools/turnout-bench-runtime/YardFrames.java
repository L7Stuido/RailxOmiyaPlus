package com.omiyaplus.railx.research;

import com.omiyaplus.railx.config.TurnoutConfig;
import com.omiyaplus.railx.switches.client.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import java.lang.reflect.Field;
import java.util.*;

/** Run only in the isolated yard at the reported player's camera. Times include frame presentation. */
@EventBusSubscriber(modid="omiyatrackchecks", value=Dist.CLIENT)
public final class YardFrames {
    private static final boolean[] ORDER = {true,false,false,true};
    private static final List<Double> frames = new ArrayList<>(), stage = new ArrayList<>();
    private static long started, previous, stageStart, stageNanos;
    private static int phase, ticks;
    private static boolean changing = true, ready;
    private static Field field(Class<?> type,String name) throws ReflectiveOperationException {
        var f=type.getDeclaredField(name); f.setAccessible(true); return f;
    }
    @SubscribeEvent public static void setup(ClientTickEvent.Post e) throws Exception {
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.getSingleplayerServer()==null || phase==ORDER.length)return;
        if(++ticks==1){
            mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;
            var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
            server.execute(()->{var player=server.getPlayerList().getPlayer(uuid);player.setGameMode(GameType.SPECTATOR);
                player.serverLevel().setDayTime(6000);player.teleportTo(player.serverLevel(),-426.5,-57,-36.5,0,18);});
        }
        if(changing){
            TurnoutConfig.ENABLED.set(ORDER[phase]);changing=false;ready=false;started=System.nanoTime();previous=0;
        }
        if(ready || (System.nanoTime()-started)<(phase==0?16:8)*1_000_000_000L)return;
        var bindings=(List<?>)field(TurnoutClient.class,"active").get(null);
        if(ORDER[phase] ? bindings.size()<8 : !bindings.isEmpty()){
            if(System.nanoTime()-started>75_000_000_000L)throw new AssertionError("Scene not ready: "+bindings.size());
            return;
        }
        var scene=(TurnoutScene)field(TurnoutClient.class,"scene").get(null);
        int fixed=scene.staticParts.stream().mapToInt(p->p.mesh().faceCount()).sum(),details=0,points=0;
        for(var item:bindings){var b=(TurnoutBinding)item;details+=b.details.faceCount();for(var m:b.meshes)points+=m.faceCount();}
        System.out.printf(Locale.ROOT,"YARD_SCENE phase=%d bindings=%d staticParts=%d staticFaces=%d detailFaces=%d bladeFaces=%d%n",
            phase,bindings.size(),scene.staticParts.size(),fixed,details,points);
        ready=true;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void begin(RenderLevelStageEvent e){
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)stageStart=System.nanoTime();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void end(RenderLevelStageEvent e){
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)stageNanos+=System.nanoTime()-stageStart;
    }
    @SubscribeEvent public static void sample(RenderFrameEvent.Post e){
        var mc=Minecraft.getInstance();long now=System.nanoTime(),inside=stageNanos;stageNanos=0;
        if(!ready || changing || phase==ORDER.length || mc.screen!=null || inside==0){previous=0;return;}
        if(previous!=0){frames.add((now-previous)*1e-6);stage.add(inside*1e-6);}
        previous=now;if(frames.size()<240)return;
        Collections.sort(frames);Collections.sort(stage);
        System.out.printf(Locale.ROOT,"YARD_RESULT phase=%d enabled=%b frames=%d median=%.3f p95=%.3f stageMedian=%.3f stageP95=%.3f%n",
            phase,ORDER[phase],frames.size(),(frames.get(119)+frames.get(120))*.5,frames.get(227),
            (stage.get(119)+stage.get(120))*.5,stage.get(227));
        frames.clear();stage.clear();ready=false;changing=true;
        if(++phase==ORDER.length) mc.stop();
    }
}
