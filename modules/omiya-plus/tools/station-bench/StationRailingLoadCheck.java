package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.PlatformData;
import com.omiyaplus.railx.platform.PlatformClientState;
import com.omiyaplus.railx.station.StationSpan;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import java.util.*;

@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class StationRailingLoadCheck {
    private static final int COUNT=384;
    private static final long[] frames=new long[COUNT];
    private static final boolean ENABLED=Boolean.getBoolean("omiya.fenceLoad");
    private static int phase,ticks,index;
    private static long before;
    private static volatile boolean ready;
    private static void scene(ServerPlayer player,boolean populated){
        var l=player.serverLevel();
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(l,96,180,113,180,24);
        var data=PlatformData.get(l);
        for(int row=0;row<12;row++) for(int col=0;col<10;col++) {
            var pos=new BlockPos(76+col*4,171,68+row*3);
            if(!populated){if(data.stations.get(pos)!=null)data.stations.remove(pos);continue;}
            var kind=(row+col)%2==0?StationSpan.Kind.TUBE_RAIL:StationSpan.Kind.PICKET_RAIL;
            var a=Vec3.atBottomCenterOf(pos);var b=a.add(4,0,0);var tangent=new Vec3(1,0,0);
            var span=StationSpan.place(kind,pos,a,b,tangent,tangent).withNodes(pos,pos,pos.east(4));
            data.stations.put(span);
        }
        data.stationChanged(l);
        ready=true;
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();if(!ENABLED||mc.player==null||mc.getSingleplayerServer()==null)return;
        mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;
        if(mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen)mc.setScreen(null);
        if(phase==0||phase==2){
            boolean load=phase==2;phase++;ticks=0;index=0;before=0;ready=false;
            var id=mc.player.getUUID();var server=mc.getSingleplayerServer();server.execute(()->scene(server.getPlayerList().getPlayer(id),load));
        }
        if(ready && phase==3 && !PlatformClientState.stations.hasNode(new BlockPos(76,171,68)))return;
        if(ready)ticks++;
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post e){
        if(!ENABLED||!ready||ticks<100||phase!=1&&phase!=3)return;
        long now=System.nanoTime();if(before!=0)frames[index++]=now-before;before=now;
        if(index<COUNT)return;
        Arrays.sort(frames);
        System.out.printf(Locale.ROOT,"STATION_RAIL_LOAD n=%d frames=%d p50=%.3f p95=%.3f p99=%.3f ms%n",
            phase==1?0:120,COUNT,frames[COUNT/2]/1e6,frames[(int)(COUNT*.95)]/1e6,frames[(int)(COUNT*.99)]/1e6);
        ready=false;phase++;
        if(phase==4){System.out.println("STATION_RAIL_LOAD_PASS");Minecraft.getInstance().stop();}
    }
}
