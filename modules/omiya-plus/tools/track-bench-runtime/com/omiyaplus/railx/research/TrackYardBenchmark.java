package com.omiyaplus.railx.research;

import com.omiyaplus.railx.config.TrackLodConfig;
import com.omiyaplus.railx.lod.TrackLod;
import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.*;
import net.createmod.catnip.data.Couple;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.opengl.GL11;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class TrackYardBenchmark {
    static final String variant=System.getProperty("omiya.trackBench");
    static final int Y=180;
    static boolean submitted;
    static volatile boolean ready;
    static long phaseStart, last;
    static int phase;
    static final boolean[] order={false,true,true,false};
    static final List<Double> samples=new ArrayList<>();
    static final List<String> rows=new ArrayList<>();

    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        var mc=Minecraft.getInstance();
        if(variant==null || "v35".equals(variant) || mc.level==null || mc.player==null || mc.getSingleplayerServer()==null || submitted) return;
        submitted=true;
        mc.options.enableVsync().set(false);
        mc.options.framerateLimit().set(260);
        mc.options.pauseOnLostFocus=false;
        mc.getWindow().updateVsync(false);
        var server=mc.getSingleplayerServer();
        var playerId=mc.player.getUUID();
        server.execute(()->{
            var p=server.getPlayerList().getPlayer(playerId);
            var world=p.serverLevel();
            world.setDayTime(6000);
            world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);
            p.setGameMode(GameType.SPECTATOR);
            p.teleportTo(world,0.5,Y+14,-16.5,0,12);
            int count=0;
            for(int lane=-12;lane<=12;lane++) for(int section=0;section<3;section++) {
                int x=lane*3,z=section*32;
                var a=new BlockPos(x,Y,z); var b=new BlockPos(x,Y,z+32);
                join(world,a,b);
                count++;
                if(section==1 && lane%3==0){join(world,a,b.offset(3,0,0));count++;}
            }
            System.out.println("TRACK_BENCH_FIXTURE curves="+count);
            ready=true;
        });
    }
    static void join(ServerLevel world,BlockPos a,BlockPos b) {
        var state=AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.HAS_BE,true).setValue(TrackBlock.SHAPE,TrackShape.ZO);
        for(var p:List.of(a,b)) world.setBlockAndUpdate(p,state);
        var first=(TrackBlockEntity)world.getBlockEntity(a);
        var second=(TrackBlockEntity)world.getBlockEntity(b);
        var curve=new BezierConnection(Couple.create(a,b),Couple.create(Vec3.atBottomCenterOf(a).add(0,.125,.5),Vec3.atBottomCenterOf(b).add(0,.125,-.5)),
            Couple.create(new Vec3(0,0,1),new Vec3(0,0,-1)),Couple.create(new Vec3(0,1,0),new Vec3(0,1,0)),true,false,TrackMaterial.ANDESITE);
        first.addConnection(curve);second.addConnection(curve.secondary());first.notifyUpdate();second.notifyUpdate();
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post event) throws Exception {
        var mc=Minecraft.getInstance();
        if(!ready || mc.player==null || mc.level==null || phase>=order.length) return;
        if(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen || mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen) mc.setScreen(null);
        if(mc.screen!=null)return;
        long now=System.nanoTime();
        if(phaseStart==0){
            System.out.println("TRACK_BENCH_START phase="+phase); TrackLodConfig.ENABLED.set(order[phase]); TrackLodConfig.CULL.set(order[phase]);phaseStart=now;last=0;return;
        }
        if(now-phaseStart<(phase==0?16:4)*1_000_000_000L)return;
        if(last!=0)samples.add((now-last)/1e6);
        last=now;
        if(samples.size()<200)return;
        if(phase==0 || phase==1) net.minecraft.client.Screenshot.grab(mc.gameDirectory, "yard-"+phase+".png",
            mc.getMainRenderTarget(),m->System.out.println(m.getString()));
        var sorted=samples.stream().sorted().toList();
        String shader="unavailable";
        try {
            Class<?> api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            shader=String.valueOf(api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null)));
        } catch(ReflectiveOperationException ignored){}
        if (!shader.equals(String.valueOf(variant.equals("revelation"))))
            throw new IllegalStateException("Unexpected shader state for "+variant+": "+shader);
        String row=variant+","+phase+","+order[phase]+","+shader+","+((sorted.get(99)+sorted.get(100))/2)+","+sorted.get(189)
            +","+Backend.REGISTRY.getIdOrThrow(BackendManager.currentBackend())+","+instanceCounts()+","+GL11.glGetString(GL11.GL_RENDERER);
        System.out.println("TRACK_BENCH_RESULT "+row);rows.add(row);
        var raw=samples.stream().map(Object::toString).toList();
        Files.write(Path.of("frames-"+phase+".txt"),raw);
        samples.clear();phaseStart=0;phase++;
        if(phase==order.length){
            rows.add(0,"variant,phase,lod,shader,median_ms,p95_ms,backend,total_parts,lod_parts,gpu");
            Files.write(Path.of("track-results.csv"),rows);
            mc.stop();
        }
    }

    // Read the published visual tier masks after the timed sample, without instrumenting production render loops.
    private static String instanceCounts() throws ReflectiveOperationException {
        var registry=TrackLod.class.getDeclaredField("VISUALS");
        registry.setAccessible(true);
        int total=0, low=0;
        for (var visual : ((Map<?,?>)registry.get(null)).values()) {
            var field=visual.getClass().getDeclaredField("masks");
            field.setAccessible(true);
            synchronized (visual) {
                for (byte mask : (byte[])field.get(visual)) {
                    total+=3;
                    low+=Integer.bitCount(mask & 7);
                }
            }
        }
        return total+","+low;
    }
}
