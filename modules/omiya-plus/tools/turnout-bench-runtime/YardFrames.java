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
    private static final boolean BASELINE = System.getProperty("omiya.trackBench","").endsWith("reference");
    private static final boolean[] ORDER = BASELINE ? new boolean[]{true} : new boolean[]{true,false,false,true,true,true,true,true,true,true};
    private static long movingBefore,changeUploads;
    private static net.minecraft.core.BlockPos lamp;
    private static long uploadsBefore;
    private static long counter(String name) throws ReflectiveOperationException {
        var type=Class.forName("com.omiyaplus.railx.switches.client.TurnoutBuffers");
        return ((Number)field(type,name).get(null)).longValue();
    }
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
            TurnoutConfig.ENABLED.set(ORDER[phase]);
            if (!BASELINE) {
                TurnoutConfig.LOD.set(phase!=4);
                TurnoutConfig.FASTENER_DISTANCE.set(phase==5?8:40);
                TurnoutConfig.SEAT_DISTANCE.set(phase==5?8:80);
                if (phase==6 || phase==7) {
                    int yaw=phase==6?75:0;
                    var server=mc.getSingleplayerServer(); var uuid=mc.player.getUUID();
                    server.execute(()->{var p=server.getPlayerList().getPlayer(uuid);
                        p.teleportTo(p.serverLevel(),-426.5,-57,-36.5,yaw,18);});
                }
                if (phase==7) {
                    movingBefore=counter("movingDraws");
                    var states=new HashMap<String,com.omiyaplus.railx.switches.TurnoutState>();
                    for(var item:(List<?>)field(TurnoutClient.class,"active").get(null)){
                        var b=(TurnoutBinding)item;
                        if(!b.crossingOnly) states.put(b.nodeId,new com.omiyaplus.railx.switches.TurnoutState("",
                            List.of(b.animation.value(1e8)==0?b.secondEdgeId:b.firstEdgeId),List.of(),""));
                    }
                    var inbox=com.omiyaplus.railx.switches.TurnoutStateInbox.get();
                    com.omiyaplus.railx.switches.TurnoutStateInbox.receive(mc.level.dimension().location().toString(),inbox.revision()+1,0,1,states);
                }
                if (phase==8) {
                    var scene=field(TurnoutClient.class,"scene").get(null);
                    var sections=(List<?>)field(TurnoutScene.class,"sections").get(scene);
                    for (var section:sections) {
                        var samples=(net.minecraft.core.BlockPos[])field(section.getClass(),"samples").get(section);
                        for(var pos:samples) if(mc.level.isEmptyBlock(pos.above()) && pos.getZ()>-33 && pos.getZ()<-13){
                            lamp=pos.above();break;
                        }
                        if(lamp!=null) break;
                    }
                    if(lamp==null)throw new AssertionError("No local air block for lighting test");
                    changeUploads=counter("uploads");
                    var server=mc.getSingleplayerServer();
                    server.execute(()->server.overworld().setBlockAndUpdate(lamp,net.minecraft.world.level.block.Blocks.LIGHT.defaultBlockState()));
                }
                if (phase==9) {
                    var server=mc.getSingleplayerServer();
                    server.execute(()->server.overworld().removeBlock(lamp,false));
                    mc.reloadResourcePacks();
                }
            }
            changing=false;ready=false;started=System.nanoTime();previous=0;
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
        if (!BASELINE) {
            uploadsBefore=counter("uploads");
            if(phase==6 && counter("frustumCulled")==0)throw new AssertionError("Side view did not cull any sections");
            if(phase==7 && counter("movingDraws")<=movingBefore)throw new AssertionError("No animated draw");
            if(phase==8 && uploadsBefore<=changeUploads)throw new AssertionError("Lighting did not refresh");
            if(phase>=7)System.out.printf("YARD_CHECK phase=%d moving=%d totalUploads=%d lamp=%s%n",
                phase,counter("movingDraws"),uploadsBefore,lamp);
        }
        ready=true;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void begin(RenderLevelStageEvent e){
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)stageStart=System.nanoTime();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void end(RenderLevelStageEvent e){
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)stageNanos+=System.nanoTime()-stageStart;
    }
    @SubscribeEvent public static void sample(RenderFrameEvent.Post e) throws ReflectiveOperationException {
        var mc=Minecraft.getInstance();long now=System.nanoTime(),inside=stageNanos;stageNanos=0;
        if(!ready || changing || phase==ORDER.length || mc.screen!=null || inside==0){previous=0;return;}
        if(previous!=0){frames.add((now-previous)*1e-6);stage.add(inside*1e-6);}
        previous=now;if(frames.size()<240)return;
        Collections.sort(frames);Collections.sort(stage);
        System.out.printf(Locale.ROOT,"YARD_RESULT phase=%d enabled=%b frames=%d median=%.3f p95=%.3f stageMedian=%.3f stageP95=%.3f%n",
            phase,ORDER[phase],frames.size(),(frames.get(119)+frames.get(120))*.5,frames.get(227),
            (stage.get(119)+stage.get(120))*.5,stage.get(227));
        if(ORDER[phase]){
            if(!BASELINE) System.out.printf("YARD_GPU phase=%d draws=%d faces=%d culled=%d lod=%d lodFaces=%d uploadsDuring=%d residentBytes=%d%n",
                phase,counter("draws"),counter("drawnFaces"),counter("frustumCulled"),counter("lodCulled"),counter("lodFaces"),
                counter("uploads")-uploadsBefore,counter("bytes"));
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"v42-yard-"+phase+".png",mc.getMainRenderTarget(),m->{});
        }
        frames.clear();stage.clear();ready=false;changing=true;
        if(++phase==ORDER.length) mc.stop();
    }
}
